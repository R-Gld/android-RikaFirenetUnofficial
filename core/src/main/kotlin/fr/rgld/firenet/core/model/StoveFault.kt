package fr.rgld.firenet.core.model

/** Problems reported by the stove. Errors and warnings are both bit fields using these bits. */
enum class StoveFault {
    ROOM_SENSOR_LOST, PELLET_LID_OPEN, DOOR_OPEN, LID_OR_DOOR_OPEN, LOW_PRESSURE,
    AIR_FLAPS_CALIBRATING, BURN_BACK_FLAP_OPEN, NOT_IN_POSITION;

    companion object {
        /** Empty for 0, and for a code this app does not know. */
        fun of(code: Int): Set<StoveFault> = buildSet {
            fun has(bit: Int) = code and bit != 0
            if (has(1)) add(ROOM_SENSOR_LOST)
            if (has(2) || has(16)) add(PELLET_LID_OPEN)
            if (has(4)) add(DOOR_OPEN)
            // Says nothing more when the lid or the door is already named.
            if (has(8) && !has(2) && !has(4)) add(LID_OR_DOOR_OPEN)
            if (has(32)) add(LOW_PRESSURE)
            if (has(64)) add(AIR_FLAPS_CALIBRATING)
            if (has(128)) add(BURN_BACK_FLAP_OPEN)
            if (has(256)) add(NOT_IN_POSITION)
        }
    }
}
