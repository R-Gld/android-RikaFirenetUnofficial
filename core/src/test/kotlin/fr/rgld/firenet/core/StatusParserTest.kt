package fr.rgld.firenet.core

import fr.rgld.firenet.core.model.StoveStatus
import fr.rgld.firenet.core.model.fields
import fr.rgld.firenet.core.model.parseStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

class StatusParserTest {
    private val body = javaClass.getResource("/status.json")!!.readText()
    private val root = Json.parseToJsonElement(body).jsonObject

    private fun section(name: String, change: (Map<String, kotlinx.serialization.json.JsonElement>) -> Map<String, kotlinx.serialization.json.JsonElement>) =
        JsonObject(root + (name to JsonObject(change(root.getValue(name).jsonObject)))).toString()

    @Test fun `the reference status has no problem`() {
        assertEquals(emptyList(), parseStatus(body).problems)
    }

    @Test fun `every sensor may vanish, be null or change type, except the essential ones`() {
        val essential = setOf("statusMainState", "statusError", "statusWarning")
        val names = root.getValue("sensors").jsonObject.keys - essential
        assertTrue(names.size > 60)
        for (name in names) {
            listOf(
                section("sensors") { it - name },
                section("sensors") { it + (name to JsonNull) },
                section("sensors") { it + (name to JsonObject(emptyMap())) },
            ).forEach { assertEquals(StoveStatus.RUNNING, parseStatus(it).data.sensors.status, name) }
        }
        for (name in essential) {
            assertFailsWith<SerializationException>(name) { parseStatus(section("sensors") { it - name }) }
        }
    }

    @Test fun `without a setting the stove is still readable but not controllable`() {
        for (name in root.getValue("controls").jsonObject.keys.filter { it in parseStatus(body).data.controls!!.fields() }) {
            val parsed = parseStatus(section("controls") { it - name })
            assertNull(parsed.data.controls, name)
            assertEquals(20.4, parsed.data.sensors.roomTemperature)
        }
    }

    @Test fun `numbers and booleans are accepted in other forms`() {
        val parsed = parseStatus(
            section("sensors") {
                it + mapOf(
                    "statusError" to JsonPrimitive("4"), "outputIDFan" to JsonPrimitive(1200.6),
                    "inputDoor" to JsonPrimitive(1), "inputRoomTemperature" to JsonPrimitive(19.5),
                )
            },
        )
        assertEquals(emptyList(), parsed.problems)
        assertEquals(4, parsed.data.sensors.statusError)
        assertEquals(1201, parsed.data.sensors.outputIDFan)
        assertTrue(parsed.data.sensors.inputDoor)
        assertEquals(19.5, parsed.data.sensors.roomTemperature)
    }

    @Test fun `anything else than a status is refused cleanly`() {
        for (junk in listOf("", "null", "[]", "{}", "<html>Maintenance</html>", body.take(500), "\u0000")) {
            assertFailsWith<SerializationException>(junk) { parseStatus(junk) }
        }
    }

    @Test fun `absurd room temperatures are not shown as real`() {
        fun room(text: String) = parseStatus(section("sensors") { it + ("inputRoomTemperature" to JsonPrimitive(text)) }).data.sensors.roomTemperature
        assertEquals(listOf(null, null, null, 20.5, -3.0), listOf("1024", "NaN", "", "20,5", "-3").map(::room))
    }

    @Test fun `online has the same limit as the website`() {
        fun online(minutes: Int) = parseStatus(JsonObject(root + ("lastSeenMinutes" to JsonPrimitive(minutes))).toString()).data.isOnline
        assertEquals(listOf(true, true, false), listOf(0, 1, 2).map(::online))
    }

    @Test fun `burning logs is burning`() {
        fun state(value: Int) = parseStatus(section("sensors") { it + ("statusMainState" to JsonPrimitive(value)) }).data.sensors
        assertTrue(state(20).isBurning && state(20).usesLogs)
        assertTrue(state(21).isBurning && state(21).usesLogs)
        assertTrue(state(11).usesLogs)
        assertFalse(state(11).isBurning)
        assertFalse(state(4).usesLogs)
    }

    @Test fun `the kept copy identifies nobody`() {
        val redacted = parseStatus(body).redacted
        assertFalse("Salon" in redacted || "12345" in redacted)
        assertNotNull(Json.parseToJsonElement(redacted).jsonObject["sensors"])
    }
}
