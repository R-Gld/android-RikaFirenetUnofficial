package fr.rgld.firenet.core.model

import kotlinx.serialization.Serializable

/** Optional equipment available on this stove model. */
@Serializable
data class StoveFeatures(
    val multiAir1: Boolean = false,
    val multiAir2: Boolean = false,
    val insertionMotor: Boolean = false,
    val airFlaps: Boolean = false,
    val logRuntime: Boolean = false,
    val bakeMode: Boolean = false,
)
