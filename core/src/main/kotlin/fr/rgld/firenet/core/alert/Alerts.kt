package fr.rgld.firenet.core.alert

import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.StoveStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class AlertSettings(
    val enabled: Boolean = false,
    val intervalMinutes: Int = 15,
    val faults: Boolean = true,
    val power: Boolean = true,
    val offline: Boolean = true,
    val service: Boolean = true,
    /** Alerts when the room gets colder than this; null when unused. */
    val coldBelow: Int? = null,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        fun fromJson(text: String?): AlertSettings = decode(text, serializer()) ?: AlertSettings()
    }
}

sealed interface StoveAlert {
    data class Error(val code: Int) : StoveAlert
    data class Warning(val code: Int) : StoveAlert
    data class Power(val status: StoveStatus) : StoveAlert
    data object Offline : StoveAlert
    data class Cold(val temperature: Double) : StoveAlert
    data class Service(val remainingKg: Int) : StoveAlert
}

/** What the previous check found, so that each problem is reported once. */
@Serializable
data class StoveMemory(
    val error: Int = 0,
    val warning: Int = 0,
    val heating: Boolean? = null,
    val offline: Boolean = false,
    val cold: Boolean = false,
    val serviceDue: Boolean = false,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        fun fromJson(text: String?): StoveMemory? = decode(text, serializer())
    }
}

data class AlertCheck(val memory: StoveMemory, val alerts: List<StoveAlert>)

/** Compares [data] with the [previous] check. The first check only takes note of the situation. */
fun checkAlerts(previous: StoveMemory?, data: StoveData, settings: AlertSettings): AlertCheck {
    val sensors = data.sensors
    // The website already reports a few minutes without news as offline: a short cut is not worth an alert.
    val offline = data.lastSeenMinutes >= OFFLINE_MINUTES
    if (offline) {
        // Everything else is outdated until the stove is back.
        val alerts = if (previous != null && !previous.offline && settings.offline) listOf(StoveAlert.Offline) else emptyList()
        return AlertCheck((previous ?: StoveMemory()).copy(offline = true), alerts)
    }

    val temperature = sensors.roomTemperature
    val limit = settings.coldBelow
    val cold = when {
        limit == null -> false
        temperature == null -> previous?.cold == true
        // One degree of margin, so that hovering around the limit alerts only once.
        previous?.cold == true -> temperature < limit + 1
        else -> temperature < limit
    }
    val current = StoveMemory(
        error = sensors.statusError,
        warning = sensors.statusWarning,
        heating = isHeating(sensors.status) ?: previous?.heating,
        offline = false,
        cold = cold,
        serviceDue = sensors.parameterServiceCountdownKg?.let { it < SERVICE_KG } ?: (previous?.serviceDue == true),
    )
    if (previous == null) return AlertCheck(current, emptyList())

    val alerts = buildList {
        if (settings.faults && current.error != 0 && current.error != previous.error) add(StoveAlert.Error(current.error))
        if (settings.faults && current.warning != 0 && current.warning != previous.warning) add(StoveAlert.Warning(current.warning))
        if (settings.power && previous.heating != null && current.heating != previous.heating) add(StoveAlert.Power(sensors.status))
        if (cold && !previous.cold && temperature != null) add(StoveAlert.Cold(temperature))
        val remaining = sensors.parameterServiceCountdownKg
        if (settings.service && current.serviceDue && !previous.serviceDue && remaining != null) add(StoveAlert.Service(remaining))
    }
    return AlertCheck(current, alerts)
}

/** Null when the state says nothing about it. Cleaning is part of heating. */
private fun isHeating(status: StoveStatus): Boolean? = when (status) {
    StoveStatus.OFF, StoveStatus.STANDBY, StoveStatus.EXTERNAL_REQUEST, StoveStatus.BURN_OFF -> false
    StoveStatus.UNKNOWN -> null
    else -> true
}

private const val OFFLINE_MINUTES = 10
private const val SERVICE_KG = 50

internal val json = Json { ignoreUnknownKeys = true }

internal fun <T> decode(text: String?, serializer: kotlinx.serialization.KSerializer<T>): T? = try {
    text?.let { json.decodeFromString(serializer, it) }
} catch (_: SerializationException) {
    null
}
