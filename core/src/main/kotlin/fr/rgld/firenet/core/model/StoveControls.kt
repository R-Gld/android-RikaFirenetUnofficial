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
    /** Names of the settings outside the range the stove accepts; empty when everything can be sent. */
    fun invalidFields(): List<String> = buildList {
        fun check(name: String, ok: Boolean) { if (!ok) add(name) }
        check("targetTemperature", targetTemperature.toIntOrNull() in 16..30)
        check("setBackTemperature", setBackTemperature.toIntOrNull() in 14..30)
        check("frostProtectionTemperature", frostProtectionTemperature.toIntOrNull() in 4..10)
        check("temperatureOffset", temperatureOffset.toIntOrNull() in -3..3)
        check("heatingPower", heatingPower in 0..100)
        check("roomPowerRequest", roomPowerRequest in 1..4)
        check("operatingMode", operatingMode in 0..2)
        check("convectionFan1Level", convectionFan1Level in 0..5)
        check("convectionFan2Level", convectionFan2Level in 0..5)
        check("convectionFan1Area", convectionFan1Area in -30..30)
        check("convectionFan2Area", convectionFan2Area in -30..30)
    }

    /** True when both hold the same user settings, whatever the revision and debug values. */
    fun sameSettingsAs(other: StoveControls): Boolean = normalized() == other.normalized()

    private fun normalized() =
        copy(revision = 0, debug0 = 0, debug1 = 0, debug2 = 0, debug3 = 0, debug4 = 0)

    private operator fun IntRange.contains(value: Int?): Boolean = value != null && value in first..last
}
