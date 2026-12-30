package fr.rgld.firenet.core

import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.StoveFault
import fr.rgld.firenet.core.model.TimeSlot
import fr.rgld.firenet.core.model.heatingTimes
import fr.rgld.firenet.core.model.withHeatingTimes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.serialization.json.Json

class ModelTest {
    private val controls = Json { ignoreUnknownKeys = true }
        .decodeFromString<StoveData>(javaClass.getResource("/status.json")!!.readText()).controls

    @Test fun `time slots use the API format`() {
        val slot = TimeSlot(8 * 60, 18 * 60 + 30)
        assertEquals("08001830", slot.encode())
        assertEquals(slot, TimeSlot.parse("08001830"))
        assertNull(TimeSlot.parse(TimeSlot.NONE))
        assertNull(TimeSlot.parse(""))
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
