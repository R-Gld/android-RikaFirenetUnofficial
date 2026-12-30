package fr.rgld.firenet.ui

import androidx.annotation.StringRes
import fr.rgld.firenet.R
import fr.rgld.firenet.core.model.StoveStatus

/** Only [StoveStatus.UNKNOWN] takes an argument: the raw state code. */
@get:StringRes
val StoveStatus.label: Int
    get() = when (this) {
        StoveStatus.OFF -> R.string.status_stove_off
        StoveStatus.STANDBY -> R.string.status_standby
        StoveStatus.EXTERNAL_REQUEST -> R.string.status_external_request
        StoveStatus.IGNITION -> R.string.status_ignition_on
        StoveStatus.STARTING -> R.string.status_starting_up
        StoveStatus.RUNNING -> R.string.status_running
        StoveStatus.CLEANING -> R.string.status_cleaning
        StoveStatus.BIG_CLEANING -> R.string.status_big_clean
        StoveStatus.BURN_OFF -> R.string.status_burn_off
        StoveStatus.SPLIT_LOG_CHECK -> R.string.status_split_log_check
        StoveStatus.SPLIT_LOG_MODE -> R.string.status_split_log_mode
        StoveStatus.FROST_PROTECTION -> R.string.status_frost_protection
        StoveStatus.UNKNOWN -> R.string.status_unknown
    }
