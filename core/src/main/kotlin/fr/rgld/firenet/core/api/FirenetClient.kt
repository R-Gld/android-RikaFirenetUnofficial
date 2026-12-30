package fr.rgld.firenet.core.api

import fr.rgld.firenet.core.EventLog
import fr.rgld.firenet.core.model.Profile
import fr.rgld.firenet.core.model.ProfileForm
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.fields
import fr.rgld.firenet.core.model.parseStatus
import fr.rgld.firenet.core.shortId
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** Talks to the Rika Firenet website. Each call is a single attempt: retries belong to the repository. */
class FirenetClient(
    baseUrl: String = "https://www.rika-firenet.com",
    cookieStorage: CookieStorage = InMemoryCookieStorage(),
    private val events: EventLog = EventLog.None,
) {
    private val baseUrl: HttpUrl = baseUrl.toHttpUrl()
    private val problems = ConcurrentHashMap<String, List<String>>()
    private val cookieJar = SessionCookieJar(this.baseUrl, cookieStorage)

    // Redirects are not followed: a redirect is how the site reports a login success or a missing session.
    private val http = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        // The other limits restart with each byte received.
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun login(email: String, password: String) {
        val form = FormBody.Builder().add("email", email).add("password", password).build()
        val reply = send(Request.Builder().url(url("web/login")).post(form).build())
        when {
            // Anything else than a page or a redirect says nothing about the password.
            reply.code !in setOf(200, 302, 303, 400, 401) -> throw FirenetException.Http(reply.code)
            reply.code !in 302..303 || reply.location?.contains("/web/summary") != true ->
                throw FirenetException.InvalidCredentials()
        }
        // The website itself loads this page right after the login; it completes the session.
        try {
            get(url("web/summary"))
        } catch (_: FirenetException.SessionExpired) {
            throw FirenetException.Http(401) // the password was accepted: the website is at fault
        }
    }

    suspend fun stoves(): List<Stove> {
        val page = Jsoup.parse(get(url("web/summary")))
        val list = page.getElementById("stoveList")
        if (list == null) {
            events.log("No stove list on the page titled '${page.title().take(80)}', ids: ${page.select("[id]").take(20).map { it.id() }}")
            throw FirenetException.UnexpectedContent()
        }
        return list.select("li a[href]").mapNotNull { link ->
            val id = link.attr("href").substringBefore('?').trimEnd('/').substringAfterLast('/')
            val name = link.text().trim()
            if (id.isEmpty() || name.isEmpty()) null else Stove(id, name)
        }.distinctBy { it.id }.also { events.log("${it.size} stove(s) listed") }
    }

    suspend fun status(stoveId: String): StoveData {
        val url = url("api/client").newBuilder()
            .addPathSegment(stoveId).addPathSegment("status")
            .addQueryParameter("nocache", (System.currentTimeMillis() / 1000).toString())
            .build()
        val body = get(url)
        val parsed = try {
            parseStatus(body)
        } catch (e: SerializationException) {
            events.log("Unreadable status, ${body.length} characters: ${e.message?.lineSequence()?.first()?.take(200)}")
            throw FirenetException.UnexpectedContent(e)
        }
        if (problems.put(stoveId, parsed.problems) != parsed.problems && parsed.problems.isNotEmpty()) {
            events.log("Status fields missing or changed: ${parsed.problems}")
        }
        events.snapshot("status ${shortId(stoveId)}", parsed.redacted)
        return parsed.data
    }

    suspend fun sendControls(stoveId: String, controls: StoveControls) {
        val url = url("api/client").newBuilder().addPathSegment(stoveId).addPathSegment("controls").build()
        val form = FormBody.Builder()
        controls.fields().forEach { (name, value) -> form.add(name, value) }
        val body = checked(send(Request.Builder().url(url).post(form.build()).build()))
        if (!body.contains("OK")) events.log("Controls answered: ${body.take(100)}")
        if (!body.contains("OK")) throw FirenetException.ControlsRejected()
    }

    suspend fun rename(stoveId: String, name: String) {
        val path = "web/edit"
        val fields = formFields(form(url(path).newBuilder().addPathSegment(stoveId).build(), "editStove"))
        if (name.isBlank() || fields["stoveID"] != stoveId || "name" !in fields || "token" !in fields) {
            events.log("Unexpected form to rename a stove: ${fields.keys}")
            throw FirenetException.UnexpectedContent()
        }
        submit(path, fields + ("name" to name))
    }

    suspend fun profile(): ProfileForm {
        val form = form(url("web/profile"), "profileForm")
        val fields = formFields(form)
        val missing = PROFILE_FIELDS - fields.keys
        if (missing.isNotEmpty()) events.log("Profile fields missing: $missing")
        fun options(name: String) = form.select("select[name=$name] option").filter { it.`val`().isNotEmpty() }
        fun field(name: String) = fields[name].orEmpty()
        return ProfileForm(
            Profile(
                field("language"), field("country"), field("firstName"), field("lastName"),
                field("street"), field("streetNumber"), field("zip"), field("city"), field("phone"),
            ),
            languages = options("language").associate { it.`val`() to it.text() },
            countries = options("country").map { it.`val`() },
        )
    }

    /**
     * [anonymous] is the box "I do not want to share my personal data". The website never shows it ticked again, so
     * there is no such choice to read: ticking it, which also empties the fields there, only erases the data.
     */
    suspend fun saveProfile(profile: Profile, anonymous: Boolean) {
        val current = formFields(form(url("web/profile"), "profileForm"))
        val wanted = with(profile) {
            mapOf(
                "language" to language, "country" to country, "firstName" to firstName, "lastName" to lastName,
                "street" to street, "streetNumber" to streetNumber, "zip" to zip, "city" to city, "phone" to phone,
            )
        }
        val fields = current - ANONYMOUS + wanted.filterKeys { it in current }
        submit("web/profile", if (anonymous) fields + (ANONYMOUS to "on") else fields)
    }

    private suspend fun form(url: HttpUrl, id: String): Element {
        val page = Jsoup.parse(get(url))
        return page.getElementById(id) ?: run {
            events.log("No form $id, ids: ${page.select("[id]").take(20).map { it.id() }}")
            throw FirenetException.UnexpectedContent()
        }
    }

    /** The website answers an accepted form by going back to the list of stoves. */
    private suspend fun submit(path: String, fields: Map<String, String>) {
        val form = FormBody.Builder().apply { fields.forEach { (name, value) -> add(name, value) } }.build()
        val reply = send(Request.Builder().url(url(path)).post(form).build())
        if (reply.code in 302..303 && reply.location?.contains("/web/summary") == true) return
        checked(reply)
        throw FirenetException.FormRejected()
    }

    fun clearSession() = cookieJar.clear()

    private fun url(path: String): HttpUrl = baseUrl.newBuilder().addPathSegments(path).build()

    private suspend fun get(url: HttpUrl): String = checked(send(Request.Builder().url(url).build()))

    private fun checked(reply: Reply): String = when (reply.code) {
        200 -> reply.body
        401, 403, in 300..399 -> throw FirenetException.SessionExpired()
        else -> throw FirenetException.Http(reply.code)
    }

    private class Reply(val code: Int, val location: String?, val body: String)

    private suspend fun send(request: Request): Reply {
        val start = System.nanoTime()
        fun report(outcome: String) {
            val path = request.url.encodedPath.replace(STOVE_ID) { shortId(it.value) }
            events.log("${request.method} $path: $outcome, ${(System.nanoTime() - start) / 1_000_000} ms")
        }
        return try {
            val reply = runInterruptible(Dispatchers.IO) {
                http.newCall(request).execute().use { Reply(it.code, it.header("Location"), it.body.string()) }
            }
            // Successful readings happen every few seconds.
            if (reply.code != 200 || request.method != "GET") report("${reply.code}")
            reply
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive() // an interrupted request also fails, but nobody waits for it
            report("$e")
            // Android throws a SecurityException when it forbids the network to this app.
            throw FirenetException.Network(e as? IOException ?: IOException(e))
        }
    }

    private companion object {
        const val ANONYMOUS = "anonymize"
        val PROFILE_FIELDS = setOf("language", "country", "firstName", "lastName", "street", "streetNumber", "zip", "city", "phone")
        val STOVE_ID = Regex("(?<=api/client/|web/edit/)[^/]+")
    }
}
