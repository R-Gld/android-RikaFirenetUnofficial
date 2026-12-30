package fr.rgld.firenet.core.history

import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.StoveStatus
import fr.rgld.firenet.core.model.wholeNumber
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** What heats the room. */
enum class Activity { IDLE, PELLETS, LOGS }

/** The values worth keeping of a reading made [at] this time, in ms. The last two only ever grow. */
data class Reading(
    val at: Long,
    val room: Double?,
    /** Null when the stove does not aim at a temperature. */
    val target: Int?,
    val flame: Int,
    val activity: Activity,
    val pelletsKg: Int,
    val logMinutes: Int,
)

fun StoveData.toReading(at: Long) = Reading(
    at = at,
    room = sensors.roomTemperature,
    target = controls?.takeIf { it.onOff && it.operatingMode == 2 }?.targetTemperature?.wholeNumber(),
    flame = sensors.inputFlameTemperature,
    activity = when (sensors.status) {
        StoveStatus.IGNITION, StoveStatus.STARTING, StoveStatus.RUNNING, StoveStatus.CLEANING, StoveStatus.BIG_CLEANING,
        StoveStatus.FROST_PROTECTION -> Activity.PELLETS
        StoveStatus.SPLIT_LOG_CHECK, StoveStatus.SPLIT_LOG_MODE -> Activity.LOGS
        else -> Activity.IDLE
    },
    pelletsKg = sensors.parameterFeedRateTotal,
    logMinutes = sensors.parameterRuntimeLogs,
)

/** Beyond this, nobody knows what happened between two readings: a chart must show a hole. */
const val MAX_GAP_MS = 4 * 3_600_000L

/** Groups of readings close enough to be joined by a line. */
fun List<Reading>.withoutGaps(maxGap: Long = MAX_GAP_MS): List<List<Reading>> {
    val groups = mutableListOf<MutableList<Reading>>()
    for (reading in this) {
        val group = groups.lastOrNull()
        if (group != null && reading.at - group.last().at <= maxGap) group += reading else groups += mutableListOf(reading)
    }
    return groups
}

data class Period(val from: Long, val to: Long, val activity: Activity)

/** Each reading holds until the next one. */
fun List<Reading>.periods(): List<Period> = buildList {
    for (group in withoutGaps()) {
        var from = group.first()
        for (reading in group.drop(1)) {
            if (reading.activity != from.activity) {
                add(Period(from.at, reading.at, from.activity))
                from = reading
            }
        }
        if (group.last().at > from.at) add(Period(from.at, group.last().at, from.activity))
    }
}

data class DayUse(val day: LocalDate, val pelletsKg: Int, val logMinutes: Int)

/**
 * What was burnt each day from [first] to [last], from the counters of the stove. After a hole, everything counts for
 * the day of the reading that ends it.
 */
fun List<Reading>.dailyUse(first: LocalDate, last: LocalDate, zone: ZoneId): List<DayUse> {
    val pellets = HashMap<LocalDate, Int>()
    val logs = HashMap<LocalDate, Int>()
    // A counter at 0 was not sent, and one that goes back was reset.
    fun used(before: Int, after: Int) = if (before <= 0 || after < before) 0 else after - before
    zipWithNext { before, after ->
        val day = Instant.ofEpochMilli(after.at).atZone(zone).toLocalDate()
        pellets.merge(day, used(before.pelletsKg, after.pelletsKg), Int::plus)
        logs.merge(day, used(before.logMinutes, after.logMinutes), Int::plus)
    }
    return generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }
        .map { DayUse(it, pellets[it] ?: 0, logs[it] ?: 0) }.toList()
}

/** One reading a day, at noon, with the mean of the room. For periods where the days themselves would only be noise. */
fun List<Reading>.dailyMeans(zone: ZoneId): List<Reading> =
    groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.map { (day, readings) ->
        val rooms = readings.mapNotNull { it.room }
        readings.last().copy(
            at = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            room = if (rooms.isEmpty()) null else (rooms.average() * 10).roundToInt() / 10.0,
            target = null,
        )
    }

/** At most about [max] readings, keeping the first and last ones and every change of activity. */
fun List<Reading>.thinned(max: Int): List<Reading> {
    if (size <= max) return this
    val step = (size + max - 1) / max
    return filterIndexed { i, reading ->
        i % step == 0 || i == lastIndex || (i > 0 && this[i - 1].activity != reading.activity)
    }
}
