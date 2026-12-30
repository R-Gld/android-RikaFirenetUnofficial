package fr.rgld.firenet.core.model

/** Full response of `GET /api/client/{id}/status`. */
data class StoveData(
    val name: String,
    val stoveID: String,
    val lastSeenMinutes: Int,
    val lastConfirmedRevision: Int,
    /** Null when they cannot be read entirely, and so cannot be changed. */
    val controls: StoveControls?,
    val sensors: StoveSensors,
    val stoveFeatures: StoveFeatures,
    // Descriptive only, and not always sent.
    val stoveType: String? = null,
    val oem: String? = null,
) {
    /** Same limit as the website. */
    val isOnline: Boolean get() = lastSeenMinutes < 2
}
