package fr.rgld.firenet.core.model

/** What the stove is doing, decoded from its raw state codes. The UI provides the translated labels. */
enum class StoveStatus {
    OFF, STANDBY, EXTERNAL_REQUEST, IGNITION, STARTING, RUNNING, CLEANING, BIG_CLEANING,
    BURN_OFF, SPLIT_LOG_CHECK, SPLIT_LOG_MODE, FROST_PROTECTION, UNKNOWN;

    companion object {
        fun of(mainState: Int, subState: Int, frostStarted: Boolean): StoveStatus = when {
            frostStarted -> FROST_PROTECTION
            else -> when (mainState) {
                1 -> when (subState) {
                    1, 3 -> STANDBY
                    2 -> EXTERNAL_REQUEST
                    else -> OFF
                }
                2 -> IGNITION
                3 -> STARTING
                4 -> RUNNING
                5 -> if (subState == 3 || subState == 4) BIG_CLEANING else CLEANING
                6 -> BURN_OFF
                11, 13, 14, 16, 17, 50 -> SPLIT_LOG_CHECK
                20, 21 -> SPLIT_LOG_MODE
                else -> UNKNOWN
            }
        }
    }
}
