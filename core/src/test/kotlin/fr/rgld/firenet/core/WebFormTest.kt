package fr.rgld.firenet.core

import fr.rgld.firenet.core.api.FirenetClient
import fr.rgld.firenet.core.api.FirenetException
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.repository.Credentials
import fr.rgld.firenet.core.repository.StoveRepository
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect

/** The forms of the website: name of a stove, profile of the account. */
class WebFormTest {
    private val server = MockWebServer()
    private val sent = mutableListOf<Map<String, String>>()
    private val journal = mutableListOf<String>()
    private var name = "Salon"
    private var firstName = "Zoé"
    private var country = "FR"
    private var loggedIn = true
    private var formReply: MockResponse? = null
    private var applied = true
    private var editPage = { """<form id="editStove" method="POST"><input name="name" value="$name"><input name="stoveID" readonly="true" value="12345">
        <input name="token" value="S3CRETKY"><button type="submit">OK</button></form>""" }

    private fun redirect(to: String) = MockResponse.Builder().code(302).addHeader("Location", to).build()

    @BeforeTest fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path == "/web/login") { loggedIn = true; return redirect("/web/summary") }
                if (!loggedIn) return redirect("/web/")
                if (request.method == "POST") {
                    val form = request.body!!.utf8().split('&').associate { field ->
                        field.split('=').map { URLDecoder.decode(it, "UTF-8") }.let { it[0] to it[1] }
                    }
                    sent += form
                    if (applied) {
                        form["name"]?.let { name = it }
                        if ("language" in form) { firstName = form.getValue("firstName"); country = form.getValue("country") }
                    }
                    return formReply ?: redirect("/web/summary")
                }
                return MockResponse(body = when (path) {
                    "/web/edit/12345" -> editPage()
                    "/web/profile" -> """<form id="profileForm"><select name="language"><option value="de">Deutsch</option>
                        <option value="fr" selected="selected">Français</option></select>
                        <select name="country" storedValue="$country"><option value=""></option><option value="AF">Afghanistan</option><option value="FR">France</option></select>
                        <input name="anonymize" type="checkbox">
                        <input type="text" name="firstName" value="$firstName"><input type="text" name="lastName" value="D&amp;D"><input name="street" value="">
                        <input name="streetNumber" value=""><input name="zip" value=""><input name="city" value=""><input name="phone" value="0601020304">
                        <input type="hidden" name="future" value="kept"></form>"""
                    else -> """<ul id="stoveList"><li><a href="/web/stove/12345">$name</a></li></ul>"""
                })
            }
        }
        server.start()
    }

    @AfterTest fun stop() = server.close()

    private val events = object : EventLog {
        override fun log(message: String) { journal += message }
        override fun snapshot(name: String, content: String) { journal += "$name $content" }
    }
    private val repository by lazy {
        StoveRepository(FirenetClient(server.url("/").toString(), events = events), { Credentials("me@example.org", "secret") }, events)
    }

    @Test fun `renames a stove and keeps its key`() = runTest {
        loggedIn = false
        assertEquals(listOf(Stove("12345", "Pièce à vivre")), repository.rename("12345", "  Pièce  à vivre "))
        assertEquals(listOf(mapOf("name" to "Pièce à vivre", "stoveID" to "12345", "token" to "S3CRETKY")), sent)
    }

    @Test fun `a stove is not renamed through an unexpected form`() = runTest {
        for (page in listOf("<p>Maintenance</p>", editPage().replace("12345", "99999"), editPage().replace("token", "other"))) {
            editPage = { page }
            assertFailsWith<FirenetException.UnexpectedContent> { repository.rename("12345", "Atelier") }
        }
        assertFailsWith<FirenetException.UnexpectedContent> { repository.rename("12345", "  ") }
        assertTrue(sent.isEmpty())
    }

    @Test fun `a refused or lost change is reported, unless it was applied`() = runTest {
        applied = false
        formReply = MockResponse(body = "<form id='editStove'>")
        assertFailsWith<FirenetException.FormRejected> { repository.rename("12345", "A") }
        formReply = MockResponse(code = 500)
        assertFailsWith<FirenetException.Http> { repository.rename("12345", "B") }
        formReply = MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
        assertFailsWith<FirenetException.Network> { repository.rename("12345", "C") }
        applied = true
        assertEquals("D", repository.rename("12345", "D").single().name)
    }

    @Test fun `reads the profile and its choices`() = runTest {
        val form = repository.profile()
        assertEquals(mapOf("de" to "Deutsch", "fr" to "Français"), form.languages)
        assertEquals(listOf("AF", "FR"), form.countries)
        with(form.profile) { assertEquals(listOf("fr", "FR", "Zoé", "D&D", "0601020304"), listOf(language, country, firstName, lastName, phone)) }
    }

    @Test fun `saving the profile keeps the rest of the form`() = runTest {
        val before = repository.profile().profile
        val saved = repository.saveProfile(before.copy(firstName = " Léa "))
        assertEquals(before.copy(firstName = "Léa"), saved.profile)
        assertEquals("FR", sent.last()["country"])
        assertEquals("kept", sent.last()["future"])
        assertFalse("anonymize" in sent.last())
    }

    @Test fun `erasing the personal data sends none and keeps the rest`() = runTest {
        repository.erasePersonalData()
        val personal = listOf("firstName", "lastName", "street", "streetNumber", "zip", "city", "phone")
        val expected = personal.associateWith { "" } + mapOf("language" to "fr", "country" to "FR", "anonymize" to "on", "future" to "kept")
        assertEquals(expected, sent.single())
        // This fake website keeps the last name and phone it had.
        assertTrue(journal.any { it.endsWith("[lastName, phone]") }, "$journal")
    }

    @Test fun `the journal has no personal data`() = runTest {
        repository.rename("12345", "Chambre")
        repository.saveProfile(repository.profile().profile.copy(firstName = "Léa"))
        val text = journal.joinToString("\n")
        for (secret in listOf("S3CRETKY", "12345", "Chambre", "Zoé", "Léa", "0601020304", "D&D")) assertFalse(secret in text, "$secret in $text")
        assertFalse("Léa" in repository.profile().toString())
    }
}
