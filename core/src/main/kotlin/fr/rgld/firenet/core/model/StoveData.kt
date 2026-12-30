package fr.rgld.firenet.core.model

import kotlinx.serialization.Serializable

/** Full response of `GET /api/client/{id}/status`. */
@Serializable
data class StoveData(
    val name: String,
    val stoveID: String,
    val lastSeenMinutes: Int,
    val lastConfirmedRevision: Int,
    val controls: StoveControls,
    val sensors: StoveSensors,
    val stoveType: String,
    val stoveFeatures: StoveFeatures,
    val oem: String,
) {
    val isOnline: Boolean get() = lastSeenMinutes == 0
}
