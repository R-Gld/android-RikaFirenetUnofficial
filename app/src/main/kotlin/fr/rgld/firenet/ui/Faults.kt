package fr.rgld.firenet.ui

import android.content.res.Resources
import fr.rgld.firenet.R
import fr.rgld.firenet.core.model.StoveFault

/** What an error code means, or the bare code when it is unknown. */
fun Resources.errorText(code: Int): String = faultText(code, R.string.system_error) {
    when (it) {
        StoveFault.ROOM_SENSOR_LOST -> R.string.error_room_sensor_signal_lost
        StoveFault.PELLET_LID_OPEN -> R.string.error_pellet_lid_open
        StoveFault.DOOR_OPEN -> R.string.error_door_open
        StoveFault.LID_OR_DOOR_OPEN -> R.string.error_pellet_lid_or_door_open
        StoveFault.LOW_PRESSURE -> R.string.error_not_enough_low_pressure
        StoveFault.AIR_FLAPS_CALIBRATING -> R.string.error_air_flaps_calibrating
        StoveFault.BURN_BACK_FLAP_OPEN -> R.string.error_burn_back_flap_open
        StoveFault.NOT_IN_POSITION -> R.string.error_stove_not_in_position
    }
}

fun Resources.warningText(code: Int): String = faultText(code, R.string.system_warning) {
    when (it) {
        StoveFault.ROOM_SENSOR_LOST -> R.string.warning_room_sensor_signal_lost
        StoveFault.PELLET_LID_OPEN -> R.string.warning_pellet_lid_open
        StoveFault.DOOR_OPEN -> R.string.warning_door_open
        StoveFault.LID_OR_DOOR_OPEN -> R.string.warning_pellet_lid_or_door_open
        StoveFault.LOW_PRESSURE -> R.string.warning_not_enough_low_pressure
        StoveFault.AIR_FLAPS_CALIBRATING -> R.string.warning_air_flaps_calibrating
        StoveFault.BURN_BACK_FLAP_OPEN -> R.string.warning_burn_back_flap_open
        StoveFault.NOT_IN_POSITION -> R.string.warning_stove_not_in_position
    }
}

private fun Resources.faultText(code: Int, unknown: Int, label: (StoveFault) -> Int): String {
    val faults = StoveFault.of(code)
    return if (faults.isEmpty()) getString(unknown, code) else faults.joinToString("\n") { getString(label(it)) }
}
