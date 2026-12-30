package fr.rgld.firenet.core

import fr.rgld.firenet.core.api.CookieStorage
import fr.rgld.firenet.core.api.FirenetClient
import fr.rgld.firenet.core.api.FirenetException
import fr.rgld.firenet.core.api.InMemoryCookieStorage
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.core.model.StoveStatus
import fr.rgld.firenet.core.repository.Credentials
import fr.rgld.firenet.core.repository.StoveRepository
import fr.rgld.firenet.core.repository.UpdateResult
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect

class StoveRepositoryTest {
    private var fixture = javaClass.getResource("/status.json")!!.readText()
    private val server = MockWebServer()
    private val site = FakeSite()

    /** Minimal Firenet: a session cookie, one stove, and settings that may or may not be applied. */
    private inner class FakeSite : Dispatcher() {
        val logins = AtomicInteger()
        val forms = mutableListOf<String>()
        @Volatile var validSession = "none"
        @Volatile var expiredReply = MockResponse(code = 401)
        @Volatile var target = "21"
        @Volatile var ignoreControls = false
        @Volatile var refuseSessions = false
        @Volatile var loginReply: MockResponse? = null
        @Volatile var controlsReply: MockResponse? = null
        @Volatile var page = """<ul id="stoveList"><li><a href="/web/stove/12345"> Salon </a></li></ul>"""
        @Volatile var readsBeforeApplied = 0
        private var pending: String? = null

        @Synchronized
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.url.encodedPath
            if (path == "/web/login") {
                loginReply?.let { logins.incrementAndGet(); return it }
                if (request.body!!.utf8() != "email=me%40example.org&password=secret") return MockResponse(code = 200)
                validSession = "s${logins.incrementAndGet()}"
                return MockResponse.Builder().code(302).addHeader("Location", "/web/summary")
                    .addHeader("Set-Cookie", "connect.sid=$validSession; Path=/; Max-Age=3600").build()
            }
            if (refuseSessions || request.headers["Cookie"] != "connect.sid=$validSession") return expiredReply
            return when {
                path == "/web/summary" -> MockResponse(body = page)
                path.endsWith("/controls") -> {
                    val form = request.body!!.utf8()
                    forms += form
                    if (!ignoreControls) pending = Regex("targetTemperature=(\\d+)").find(form)!!.groupValues[1]
                    controlsReply ?: MockResponse(body = "OK")
                }
                else -> {
                    pending?.let { if (readsBeforeApplied-- <= 0) { target = it; pending = null } }
                    MockResponse(body = fixture.replace("\"targetTemperature\": \"21\"", "\"targetTemperature\": \"$target\""))
                }
            }
        }
    }

    @BeforeTest fun start() { server.dispatcher = site; server.start() }
    @AfterTest fun stop() = server.close()

    private val journal = Collections.synchronizedList(mutableListOf<String>())
    private var now = 0L
    private val events = object : EventLog {
        override fun log(message: String) { journal += message }
        override fun snapshot(name: String, content: String) { journal += "$name $content" }
    }

    private fun client(storage: CookieStorage = InMemoryCookieStorage()) =
        FirenetClient(server.url("/").toString(), storage, events)

    private fun repository(client: FirenetClient = client(), password: String = "secret") =
        StoveRepository(client, { Credentials("me@example.org", password) }, events, clock = { now })

    @Test fun `lists stoves`() = runTest {
        assertEquals(listOf(Stove("12345", "Salon")), repository().stoves())
    }

    @Test fun `decodes the status and ignores unknown fields`() = runTest {
        val data = repository().status("12345")
        assertEquals(20.4, data.sensors.roomTemperature)
        assertEquals(StoveStatus.RUNNING, data.sensors.status)
        assertEquals(3, data.controls?.roomPowerRequest)
        assertTrue(data.isOnline)
    }

    @Test fun `status is readable without the manufacturer and model`() = runTest {
        fixture = fixture.replace(Regex(""",\s*"oem": "RIKA""""), "").replace(Regex(""""stoveType": "PARO II",\s*"""), "")
        val data = repository().status("12345")
        assertEquals(null, data.oem)
        assertEquals(null, data.stoveType)
        assertEquals(20.4, data.sensors.roomTemperature)
    }

    @Test fun `logs in again on 401`() = runTest {
        val repository = repository()
        repository.status("12345")
        site.validSession = "revoked"
        repository.status("12345")
        assertEquals(2, site.logins.get())
    }

    @Test fun `logs in again when redirected to the login page`() = runTest {
        site.expiredReply = MockResponse.Builder().code(302).addHeader("Location", "/web/login").build()
        repository().status("12345")
        assertEquals(1, site.logins.get())
    }

    @Test fun `concurrent calls share a single login`() = runTest {
        val repository = repository()
        List(5) { async { repository.status("12345") } }.awaitAll()
        assertEquals(1, site.logins.get())
    }

    @Test fun `wrong password is reported once, without retrying`() = runTest {
        assertFailsWith<FirenetException.InvalidCredentials> { repository(password = "bad").status("12345") }
        assertEquals(2, server.requestCount) // status, login
    }

    @Test fun `missing credentials report the expired session`() = runTest {
        val repository = StoveRepository(client(), { null })
        assertFailsWith<FirenetException.SessionExpired> { repository.status("12345") }
    }

    @Test fun `session survives a new client`() = runTest {
        val storage = InMemoryCookieStorage()
        repository(client(storage)).status("12345")
        repository(client(storage)).status("12345")
        assertEquals(1, site.logins.get())
    }

    @Test fun `update waits until the new value is reported`() = runTest {
        site.readsBeforeApplied = 2
        val result = repository().update("12345") { it.copy(targetTemperature = "23") }
        assertEquals("23", assertIs<UpdateResult.Applied>(result).data.controls?.targetTemperature)
    }

    @Test fun `update is unconfirmed when the value never changes`() = runTest {
        site.ignoreControls = true
        val result = repository().update("12345") { it.copy(targetTemperature = "23") }
        assertEquals("21", assertIs<UpdateResult.Unconfirmed>(result).last?.controls?.targetTemperature)
    }

    @Test fun `update sends every setting`() = runTest {
        repository().update("12345") { it.copy(targetTemperature = "23") }
        val fields = site.forms.single().split("&").associate { it.substringBefore("=") to it.substringAfter("=") }
        assertEquals(38, fields.size)
        assertEquals("true", fields["onOff"])
        assertEquals("3", fields["RoomPowerRequest"])
        assertEquals("00000000", fields["heatingTimeMon1"])
    }

    @Test fun `out of range settings are never sent`() = runTest {
        val error = assertFailsWith<FirenetException.InvalidControls> {
            repository().update("12345") { it.copy(targetTemperature = "35") }
        }
        assertEquals(listOf("targetTemperature"), error.fields)
        assertTrue(site.forms.isEmpty())
    }

    @Test fun `an odd value already in the stove does not prevent turning it off`() = runTest {
        fixture = fixture.replace("\"frostProtectionTemperature\": \"5\"", "\"frostProtectionTemperature\": \"99\"")
        repository().update("12345") { it.copy(onOff = false) }
        assertTrue("onOff=false" in site.forms.single())
    }

    @Test fun `a change whose answer is lost is confirmed by the stove`() = runTest {
        site.controlsReply = MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
        assertIs<UpdateResult.Applied>(repository().update("12345") { it.copy(targetTemperature = "23") })
    }

    @Test fun `nothing is sent when nothing changes`() = runTest {
        assertIs<UpdateResult.Applied>(repository().update("12345") { it.copy(targetTemperature = "21.0") })
        assertTrue(site.forms.isEmpty())
    }

    @Test fun `a failing website is not a wrong password`() = runTest {
        for (code in listOf(403, 404, 429, 500, 503)) {
            site.loginReply = MockResponse(code = code)
            assertEquals(code, assertFailsWith<FirenetException.Http> { repository().status("12345") }.code)
        }
    }

    @Test fun `a website refusing its own sessions does not cause a storm of logins`() = runTest {
        site.refuseSessions = true
        val repository = repository()
        repeat(20) { assertFailsWith<FirenetException.Http> { repository.status("12345") } }
        assertEquals(1, site.logins.get())
        now += 61_000
        site.refuseSessions = false
        site.validSession = "none"
        repository.status("12345")
        assertEquals(2, site.logins.get())
    }

    @Test fun `a refused password is not sent with every reading`() = runTest {
        site.loginReply = MockResponse(code = 200)
        val repository = repository()
        repeat(20) { assertFailsWith<FirenetException.InvalidCredentials> { repository.status("12345") } }
        assertEquals(1, site.logins.get())
    }

    @Test fun `every kind of broken answer is a clean error`() = runTest {
        val repository = repository()
        repository.stoves()
        for (junk in listOf("", "<html>", "{}", "[1]", "null", "\u0000")) {
            fixture = junk
            site.page = junk
            assertFailsWith<FirenetException.UnexpectedContent>(junk) { repository.status("12345") }
            assertFailsWith<FirenetException.UnexpectedContent>(junk) { repository.stoves() }
        }
    }

    @Test fun `a stove linked twice is listed once`() = runTest {
        site.page = """<ul id="stoveList"><li><a href="/web/stove/12345">Salon</a><a href="/web/stove/12345/?x=1">Voir</a></li></ul>"""
        assertEquals(listOf(Stove("12345", "Salon")), repository().stoves())
    }

    @Test fun `an unexpected failure never escapes as is`() = runTest {
        val broken = StoveRepository(client(), { error("bug") }, events)
        assertFailsWith<FirenetException.Internal> { broken.status("12345") }
    }

    @Test fun `the journal tells what happened without any secret`() = runTest {
        repository().update("12345") { it.copy(targetTemperature = "23") }
        val text = journal.joinToString("\n")
        for (expected in listOf("logging in again", "/web/login: 302", "{targetTemperature=23}", "confirmed", "state 4.0 RUNNING")) {
            assertTrue(expected in text, "$expected missing from:\n$text")
        }
        for (secret in listOf("me@", "me%40", "secret", "connect.sid", "12345", "Salon")) assertTrue(secret !in text, secret)
    }
}
