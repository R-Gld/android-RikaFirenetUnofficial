package fr.rgld.firenet.core

import fr.rgld.firenet.core.model.StoveFault
import fr.rgld.firenet.core.model.TimeSlot
import fr.rgld.firenet.core.model.heatingTimes
import fr.rgld.firenet.core.model.parseStatus
import fr.rgld.firenet.core.model.withHeatingTimes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ModelTest {
    private val controls = parseStatus(javaClass.getResource("/status.json")!!.readText()).data.controls!!

    @Test fun `time slots use the API format`() {
        val slot = TimeSlot(8 * 60, 18 * 60 + 30)
        assertEquals("08001830", slot.encode())
        assertEquals(slot, TimeSlot.parse("08001830"))
        assertNull(TimeSlot.parse(TimeSlot.NONE))
        assertNull(TimeSlot.parse(""))
    }

    @Test fun `impossible times are ignored`() {
        for (text in listOf("99999999", "08601000", "25002600", "0800183", "08:01830")) assertNull(TimeSlot.parse(text), text)
        assertEquals(TimeSlot(360, 1440), TimeSlot.parse("06002400"))
    }

    @Test fun `only real differences count as changes`() {
        assertEquals(emptyMap(), controls.copy(targetTemperature = "21.0").changedFrom(controls))
        val wanted = controls.copy(targetTemperature = "23", roomPowerRequest = 2).changedFrom(controls)
        assertEquals(mapOf("targetTemperature" to "23", "RoomPowerRequest" to "2"), wanted)
        assertEquals(true, controls.copy(targetTemperature = "23.0", roomPowerRequest = 2, ecoMode = true).has(wanted))
        assertEquals(false, controls.has(wanted))
    }

    @Test fun `a slot must end after it starts`() {
        assertFalse(TimeSlot(600, 600).isValid)
        assertFalse(TimeSlot(700, 600).isValid)
    }

    @Test fun `each heating time goes to its own field`() {
        val times = List(14) { TimeSlot(it, it + 60).encode() }
        val changed = controls.withHeatingTimes(times)
        assertEquals(times, changed.heatingTimes)
        assertEquals(times[0], changed.heatingTimeMon1)
        assertEquals(times[7], changed.heatingTimeThu2)
        assertEquals(times[13], changed.heatingTimeSun2)
        assertEquals(controls, changed.withHeatingTimes(controls.heatingTimes))
    }

    @Test fun `faults are decoded from bits`() {
        assertEquals(emptySet(), StoveFault.of(0))
        assertEquals(setOf(StoveFault.DOOR_OPEN), StoveFault.of(4 + 8))
        assertEquals(setOf(StoveFault.LID_OR_DOOR_OPEN), StoveFault.of(8))
        assertEquals(setOf(StoveFault.PELLET_LID_OPEN, StoveFault.LOW_PRESSURE), StoveFault.of(16 + 32))
        assertEquals(emptySet(), StoveFault.of(1024))
    }
}
