package fr.rgld.firenet.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Writable stove settings. The API only accepts the complete object, never a partial update. */
@Serializable
data class StoveControls(
    val revision: Int,
    val onOff: Boolean,
    val operatingMode: Int,
    val heatingPower: Int,
    val targetTemperature: String,
    val bakeTemperature: String,
    val ecoMode: Boolean,
    val heatingTimeMon1: String,
    val heatingTimeMon2: String,
    val heatingTimeTue1: String,
    val heatingTimeTue2: String,
    val heatingTimeWed1: String,
    val heatingTimeWed2: String,
    val heatingTimeThu1: String,
    val heatingTimeThu2: String,
    val heatingTimeFri1: String,
    val heatingTimeFri2: String,
    val heatingTimeSat1: String,
    val heatingTimeSat2: String,
    val heatingTimeSun1: String,
    val heatingTimeSun2: String,
    val heatingTimesActiveForComfort: Boolean,
    val setBackTemperature: String,
    val convectionFan1Active: Boolean,
    val convectionFan1Level: Int,
    val convectionFan1Area: Int,
    val convectionFan2Active: Boolean,
    val convectionFan2Level: Int,
    val convectionFan2Area: Int,
    val frostProtectionActive: Boolean,
    val frostProtectionTemperature: String,
    val temperatureOffset: String,
    @SerialName("RoomPowerRequest") val roomPowerRequest: Int,
    val debug0: Int,
    val debug1: Int,
    val debug2: Int,
    val debug3: Int,
    val debug4: Int,
) {
    /** API names of the settings outside the range the stove accepts. */
    fun invalidFields(): List<String> = buildList {
        fun check(name: String, ok: Boolean) { if (!ok) add(name) }
        check("targetTemperature", targetTemperature.wholeNumber() in 16..30)
        check("setBackTemperature", setBackTemperature.wholeNumber() in 14..30)
        check("frostProtectionTemperature", frostProtectionTemperature.wholeNumber() in 4..10)
        check("temperatureOffset", temperatureOffset.wholeNumber() in -3..3)
        check("heatingPower", heatingPower in 0..100)
        check("RoomPowerRequest", roomPowerRequest in 1..4)
        check("operatingMode", operatingMode in 0..2)
        check("convectionFan1Level", convectionFan1Level in 0..5)
        check("convectionFan2Level", convectionFan2Level in 0..5)
        check("convectionFan1Area", convectionFan1Area in -30..30)
        check("convectionFan2Area", convectionFan2Area in -30..30)
    }

    /** The settings that differ from [other], with their API names. "21" and "21.0" are the same. */
    fun changedFrom(other: StoveControls): Map<String, String> {
        val before = other.fields()
        return fields().filter { (name, value) -> !sameValue(value, before[name]) }
    }

    /** True when every one of the [wanted] settings is in place, whatever the others. */
    fun has(wanted: Map<String, String>): Boolean {
        val current = fields()
        return wanted.all { (name, value) -> sameValue(value, current[name]) }
    }

    // Heating times are digits too, but "00000800" and "00800000" must stay different: they are, as numbers.
    private fun sameValue(a: String, b: String?) =
        a == b || (b != null && a.toDoubleOrNull().let { it != null && it == b.toDoubleOrNull() })

    private operator fun IntRange.contains(value: Int?): Boolean = value != null && value in first..last
}
