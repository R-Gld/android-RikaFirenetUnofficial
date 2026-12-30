package fr.rgld.firenet.core.model

import kotlinx.serialization.Serializable

/** Optional equipment available on this stove model. */
@Serializable
data class StoveFeatures(
    val multiAir1: Boolean,
    val multiAir2: Boolean,
    val insertionMotor: Boolean,
    val airFlaps: Boolean,
    val logRuntime: Boolean,
    val bakeMode: Boolean,
)
