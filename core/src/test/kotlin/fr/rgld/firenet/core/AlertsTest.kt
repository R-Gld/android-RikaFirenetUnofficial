package fr.rgld.firenet.core

import fr.rgld.firenet.core.alert.AlertSettings
import fr.rgld.firenet.core.alert.StoveAlert
import fr.rgld.firenet.core.alert.StoveMemory
import fr.rgld.firenet.core.alert.checkAlerts
import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.StoveSensors
import fr.rgld.firenet.core.model.StoveStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json

class AlertsTest {
    private val stove = Json { ignoreUnknownKeys = true }
        .decodeFromString<StoveData>(javaClass.getResource("/status.json")!!.readText())
        .with { copy(parameterServiceCountdownKg = 500) }

    private fun StoveData.with(change: StoveSensors.() -> StoveSensors) = copy(sensors = sensors.change())

    /** Alerts of each reading, one check after the other. */
    private fun run(vararg readings: StoveData, settings: AlertSettings = AlertSettings()): List<List<StoveAlert>> {
        var memory: StoveMemory? = null
        return readings.map { data -> checkAlerts(memory, data, settings).also { memory = it.memory }.alerts }
    }

    @Test fun `the first check never alerts`() {
        assertEquals(listOf(emptyList()), run(stove.with { copy(statusError = 4) }))
    }

    @Test fun `a fault alerts once, and again if it comes back`() {
        val open = stove.with { copy(statusError = 4) }
        assertEquals(
            listOf(emptyList(), listOf(StoveAlert.Error(4)), emptyList(), emptyList(), listOf(StoveAlert.Error(4))),
            run(stove, open, open, stove, open),
        )
    }

    @Test fun `cleaning is not reported as turning off`() {
        val cleaning = stove.with { copy(statusMainState = 5) }
        val unknown = stove.with { copy(statusMainState = 99) }
        val off = stove.with { copy(statusMainState = 1) }
        assertEquals(
            listOf(emptyList(), emptyList(), emptyList(), listOf(StoveAlert.Power(StoveStatus.OFF)), listOf(StoveAlert.Power(StoveStatus.RUNNING))),
            run(stove, cleaning, unknown, off, stove),
        )
    }

    @Test fun `a stove offline alerts once and its old values are ignored`() {
        val lost = stove.copy(lastSeenMinutes = 30).with { copy(statusError = 4) }
        assertEquals(
            listOf(emptyList(), emptyList(), listOf(StoveAlert.Offline), emptyList(), emptyList()),
            run(stove, stove.copy(lastSeenMinutes = 3), lost, lost, stove),
        )
    }

    @Test fun `a cold room alerts once until it is one degree warmer`() {
        fun at(t: String) = stove.with { copy(inputRoomTemperature = t) }
        assertEquals(
            listOf(emptyList(), listOf(StoveAlert.Cold(14.9)), emptyList(), emptyList(), emptyList(), listOf(StoveAlert.Cold(14.0))),
            run(at("16"), at("14.9"), at("15.2"), at("14.9"), at("16"), at("14.0"), settings = AlertSettings(coldBelow = 15)),
        )
    }

    @Test fun `maintenance alerts once`() {
        val due = stove.with { copy(parameterServiceCountdownKg = 49) }
        assertEquals(listOf(emptyList(), listOf(StoveAlert.Service(49)), emptyList()), run(stove, due, due))
    }

    @Test fun `disabled alerts stay silent`() {
        val settings = AlertSettings(faults = false, power = false, offline = false, service = false)
        val bad = stove.with { copy(statusError = 4, statusWarning = 2, statusMainState = 1, parameterServiceCountdownKg = 1) }
        assertEquals(List(3) { emptyList() }, run(stove, bad, stove.copy(lastSeenMinutes = 60), settings = settings))
    }

    @Test fun `settings and memory survive storage`() {
        val settings = AlertSettings(enabled = true, intervalMinutes = 60, coldBelow = 12)
        assertEquals(settings, AlertSettings.fromJson(settings.toJson()))
        assertEquals(AlertSettings(), AlertSettings.fromJson("broken"))
        assertNull(StoveMemory.fromJson(null))
        val memory = StoveMemory(error = 4, heating = true)
        assertEquals(memory, StoveMemory.fromJson(memory.toJson()))
    }
}
