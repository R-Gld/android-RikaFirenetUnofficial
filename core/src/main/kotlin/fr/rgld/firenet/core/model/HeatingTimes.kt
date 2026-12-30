package fr.rgld.firenet.core.model

/** A heating period, in minutes since midnight. */
data class TimeSlot(val start: Int, val end: Int) {
    val isValid: Boolean get() = start in 0 until end && end < 24 * 60

    /** The API writes 8:00 to 18:30 as "08001830". */
    fun encode(): String = listOf(start / 60, start % 60, end / 60, end % 60)
        .joinToString("") { it.toString().padStart(2, '0') }

    companion object {
        const val NONE = "00000000"

        /** Null for an unused slot. */
        fun parse(text: String): TimeSlot? {
            if (text == NONE || text.length != 8 || text.any { it !in '0'..'9' }) return null
            fun minutes(at: Int) = text.substring(at, at + 2).toInt() * 60 + text.substring(at + 2, at + 4).toInt()
            return TimeSlot(minutes(0), minutes(4))
        }
    }
}

/** The weekly schedule as sent by the API: two slots a day, from Monday to Sunday. */
val StoveControls.heatingTimes: List<String>
    get() = listOf(
        heatingTimeMon1, heatingTimeMon2, heatingTimeTue1, heatingTimeTue2, heatingTimeWed1, heatingTimeWed2,
        heatingTimeThu1, heatingTimeThu2, heatingTimeFri1, heatingTimeFri2, heatingTimeSat1, heatingTimeSat2,
        heatingTimeSun1, heatingTimeSun2,
    )

fun StoveControls.withHeatingTimes(times: List<String>): StoveControls {
    require(times.size == 14)
    return copy(
        heatingTimeMon1 = times[0], heatingTimeMon2 = times[1], heatingTimeTue1 = times[2], heatingTimeTue2 = times[3],
        heatingTimeWed1 = times[4], heatingTimeWed2 = times[5], heatingTimeThu1 = times[6], heatingTimeThu2 = times[7],
        heatingTimeFri1 = times[8], heatingTimeFri2 = times[9], heatingTimeSat1 = times[10], heatingTimeSat2 = times[11],
        heatingTimeSun1 = times[12], heatingTimeSun2 = times[13],
    )
}
