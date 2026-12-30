package fr.rgld.firenet.core

import fr.rgld.firenet.core.history.Activity
import fr.rgld.firenet.core.history.DayUse
import fr.rgld.firenet.core.history.Period
import fr.rgld.firenet.core.history.Reading
import fr.rgld.firenet.core.history.dailyMeans
import fr.rgld.firenet.core.history.dailyUse
import fr.rgld.firenet.core.history.periods
import fr.rgld.firenet.core.history.thinned
import fr.rgld.firenet.core.history.toReading
import fr.rgld.firenet.core.history.withoutGaps
import fr.rgld.firenet.core.model.parseStatus
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HistoryTest {
    private val hour = 3_600_000L
    private fun reading(at: Long, activity: Activity = Activity.IDLE, kg: Int = 100, logs: Int = 600) =
        Reading(at, 20.0, 21, 0, activity, kg, logs)

    @Test fun `a status becomes a reading`() {
        val data = parseStatus(javaClass.getResource("/status.json")!!.readText()).data
        val reading = data.toReading(5)
        assertEquals(listOf<Any?>(5L, 20.4, 21, Activity.PELLETS), listOf(reading.at, reading.room, reading.target, reading.activity))
        assertEquals(null, data.copy(controls = data.controls!!.copy(onOff = false)).toReading(5).target)
    }

    @Test fun `a long silence is a hole`() {
        val groups = listOf(0L, 3, 6, 11, 12).map { reading(it * hour) }.withoutGaps()
        assertEquals(listOf(3, 2), groups.map { it.size })
        assertEquals(emptyList(), emptyList<Reading>().withoutGaps())
    }

    @Test fun `periods follow the activity and stop at holes`() {
        val readings = listOf(
            reading(0), reading(hour, Activity.PELLETS), reading(2 * hour, Activity.PELLETS), reading(3 * hour, Activity.LOGS),
            reading(10 * hour, Activity.LOGS), reading(11 * hour, Activity.LOGS),
        )
        assertEquals(
            listOf(
                Period(0, hour, Activity.IDLE), Period(hour, 3 * hour, Activity.PELLETS), Period(10 * hour, 11 * hour, Activity.LOGS),
            ),
            readings.periods(),
        )
    }

    @Test fun `daily use follows the counters, the time zone and resets`() {
        val zone = ZoneId.of("Europe/Paris")
        val day = LocalDate.of(2026, 10, 25) // 25 hours long there
        fun at(d: Int, h: Int) = ZonedDateTime.of(2026, 10, 25 + d, h, 30, 0, 0, zone).toInstant().toEpochMilli()
        val readings = listOf(
            reading(at(-1, 23), kg = 100, logs = 600), reading(at(0, 0), kg = 103, logs = 600), reading(at(0, 23), kg = 110, logs = 690),
            reading(at(1, 8), kg = 0, logs = 0), reading(at(1, 9), kg = 112, logs = 700), reading(at(2, 9), kg = 5, logs = 3),
            reading(at(2, 10), kg = 6, logs = 3),
        )
        assertEquals(
            listOf(DayUse(day, 10, 90), DayUse(day.plusDays(1), 0, 0), DayUse(day.plusDays(2), 1, 0), DayUse(day.plusDays(3), 0, 0)),
            readings.dailyUse(day, day.plusDays(3), zone),
        )
    }

    @Test fun `daily means are rounded and placed at noon`() {
        val zone = ZoneId.of("Europe/Paris")
        val start = ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
        val means = listOf(reading(start).copy(room = 20.0), reading(start + hour).copy(room = 20.5), reading(start + 2 * hour).copy(room = null), reading(start + 24 * hour).copy(room = null)).dailyMeans(zone)
        assertEquals(listOf(start + 12 * hour to 20.3, start + 36 * hour to null), means.map { it.at to it.room })
    }

    @Test fun `thinning keeps the ends and the changes`() {
        val readings = List(1000) { reading(it.toLong(), if (it == 501) Activity.LOGS else Activity.IDLE) }
        val thin = readings.thinned(100)
        assertTrue(thin.size <= 104)
        assertEquals(listOf(0L, 999L), listOf(thin.first().at, thin.last().at))
        assertTrue(thin.any { it.activity == Activity.LOGS })
    }
}
