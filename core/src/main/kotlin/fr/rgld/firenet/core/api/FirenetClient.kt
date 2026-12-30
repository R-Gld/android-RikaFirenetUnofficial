package fr.rgld.firenet.core.api

import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.StoveData
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

/** Talks to the Rika Firenet website. Each call is a single attempt: retries belong to the repository. */
class FirenetClient(
    baseUrl: String = "https://www.rika-firenet.com",
    cookieStorage: CookieStorage = InMemoryCookieStorage(),
) {
    private val baseUrl: HttpUrl = baseUrl.toHttpUrl()
    private val cookieJar = SessionCookieJar(this.baseUrl, cookieStorage)

    // Redirects are not followed: a redirect is how the site reports a login success or a missing session.
    private val http = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun login(email: String, password: String) {
        val form = FormBody.Builder().add("email", email).add("password", password).build()
        val reply = send(Request.Builder().url(url("web/login")).post(form).build())
        when {
            reply.code >= 500 || reply.code == 429 -> throw FirenetException.Http(reply.code)
            reply.code != 302 || reply.location?.contains("/web/summary") != true ->
                throw FirenetException.InvalidCredentials()
        }
        // The website itself loads this page right after the login; it completes the session.
        get(url("web/summary"))
    }

    suspend fun stoves(): List<Stove> {
        val list = Jsoup.parse(get(url("web/summary"))).getElementById("stoveList")
            ?: throw FirenetException.UnexpectedContent()
        return list.select("li a[href]").mapNotNull { link ->
            val id = link.attr("href").substringAfterLast('/')
            val name = link.text().trim()
            if (id.isEmpty() || name.isEmpty()) null else Stove(id, name)
        }
    }

    suspend fun status(stoveId: String): StoveData {
        val url = url("api/client").newBuilder()
            .addPathSegment(stoveId).addPathSegment("status")
            .addQueryParameter("nocache", (System.currentTimeMillis() / 1000).toString())
            .build()
        val body = get(url)
        return try {
            json.decodeFromString<StoveData>(body)
        } catch (e: SerializationException) {
            throw FirenetException.UnexpectedContent(e)
        }
    }

    suspend fun sendControls(stoveId: String, controls: StoveControls) {
        val url = url("api/client").newBuilder().addPathSegment(stoveId).addPathSegment("controls").build()
        val form = FormBody.Builder()
        json.encodeToJsonElement(StoveControls.serializer(), controls).jsonObject
            .forEach { (name, value) -> form.add(name, value.jsonPrimitive.content) }
        val body = checked(send(Request.Builder().url(url).post(form.build()).build()))
        if (!body.contains("OK")) throw FirenetException.ControlsRejected()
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

    private suspend fun send(request: Request): Reply = try {
        runInterruptible(Dispatchers.IO) {
            http.newCall(request).execute().use { Reply(it.code, it.header("Location"), it.body.string()) }
        }
    } catch (e: IOException) {
        throw FirenetException.Network(e)
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
    }
}
