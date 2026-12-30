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
        @Volatile var readsBeforeApplied = 0
        private var pending: String? = null

        @Synchronized
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.url.encodedPath
            if (path == "/web/login") {
                if (request.body!!.utf8() != "email=me%40example.org&password=secret") return MockResponse(code = 200)
                validSession = "s${logins.incrementAndGet()}"
                return MockResponse.Builder().code(302).addHeader("Location", "/web/summary")
                    .addHeader("Set-Cookie", "connect.sid=$validSession; Path=/; Max-Age=3600").build()
            }
            if (request.headers["Cookie"] != "connect.sid=$validSession") return expiredReply
            return when {
                path == "/web/summary" -> MockResponse(
                    body = """<ul id="stoveList"><li><a href="/web/stove/12345"> Salon </a></li></ul>""",
                )
                path.endsWith("/controls") -> {
                    val form = request.body!!.utf8()
                    forms += form
                    if (!ignoreControls) pending = Regex("targetTemperature=(\\d+)").find(form)!!.groupValues[1]
                    MockResponse(body = "OK")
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

    private fun client(storage: CookieStorage = InMemoryCookieStorage()) =
        FirenetClient(server.url("/").toString(), storage)

    private fun repository(client: FirenetClient = client(), password: String = "secret") =
        StoveRepository(client, { Credentials("me@example.org", password) })

    @Test fun `lists stoves`() = runTest {
        assertEquals(listOf(Stove("12345", "Salon")), repository().stoves())
    }

    @Test fun `decodes the status and ignores unknown fields`() = runTest {
        val data = repository().status("12345")
        assertEquals(20.4, data.sensors.roomTemperature)
        assertEquals(StoveStatus.RUNNING, data.sensors.status)
        assertEquals(3, data.controls.roomPowerRequest)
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
        assertEquals("23", assertIs<UpdateResult.Applied>(result).data.controls.targetTemperature)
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
}
