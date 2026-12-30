package fr.rgld.firenet.alert

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import fr.rgld.firenet.core.EventLog
import fr.rgld.firenet.core.alert.AlertSettings
import fr.rgld.firenet.core.alert.StoveMemory
import fr.rgld.firenet.core.alert.Watch
import fr.rgld.firenet.core.alert.checkInterval
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Settings of the background checks, their schedule, and what they last saw of each stove. */
class AlertCenter(private val context: Context, private val journal: EventLog) {
    private val prefs = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(AlertSettings.fromJson(prefs.getString(SETTINGS, null)))
    val settings = _settings.asStateFlow()
    private val _watch = MutableStateFlow(Watch.fromJson(prefs.getString(WATCH, null)))

    /** How the background checks are doing. */
    val watch = _watch.asStateFlow()

    val notifier = Notifier(context, journal)

    fun update(settings: AlertSettings) {
        val previous = _settings.value
        if (settings == previous) return
        _settings.value = settings
        prefs.edit { putString(SETTINGS, settings.toJson()) }
        journal.log("Alert settings: $settings")
        when {
            !settings.enabled -> stop()
            !previous.enabled -> {
                remember(Watch())
                schedule(settings.intervalMinutes, ExistingPeriodicWorkPolicy.UPDATE)
            }
            previous.intervalMinutes != settings.intervalMinutes ->
                schedule(settings.intervalMinutes, ExistingPeriodicWorkPolicy.UPDATE)
        }
    }

    /** The app is opened or logged in: back to the chosen pace, and a refused login deserves a new try. */
    fun resume() {
        prefs.edit { putLong(OPENED, System.currentTimeMillis()) }
        // The user now sees the problem: if it lasts, it is worth another notification.
        val watch = _watch.value
        if (watch.failures > 0) remember(watch.copy(refusals = 0, warnedAt = null))
        val settings = _settings.value
        if (settings.enabled && prefs.getInt(SCHEDULED, 0) != settings.intervalMinutes) {
            schedule(settings.intervalMinutes, ExistingPeriodicWorkPolicy.UPDATE)
        }
    }

    /** Repairs a schedule lost for any reason; does nothing when it is in place. */
    fun ensureScheduled() {
        val settings = _settings.value
        if (settings.enabled) {
            schedule(prefs.getInt(SCHEDULED, 0).takeIf { it > 0 } ?: settings.intervalMinutes, ExistingPeriodicWorkPolicy.KEEP)
        }
    }

    /** Called after each check: gets rarer when the app stays closed, see [checkInterval]. */
    fun adaptPace(heats: Boolean) {
        val settings = _settings.value
        if (!settings.enabled) return
        val now = System.currentTimeMillis()
        val wanted = checkInterval(
            settings.intervalMinutes, now - prefs.getLong(OPENED, now), heats, failed = _watch.value.failures > 0,
        )
        if (wanted != prefs.getInt(SCHEDULED, 0)) schedule(wanted, ExistingPeriodicWorkPolicy.UPDATE)
    }

    fun checkNow() {
        val work = OneTimeWorkRequest.Builder(AlertWorker::class.java).setConstraints(NETWORK).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NOW, ExistingWorkPolicy.KEEP, work)
    }

    /** Logout: the next account must not inherit anything from this one. */
    fun forget() {
        update(_settings.value.copy(enabled = false))
        notifier.cancelAll()
    }

    fun memory(stoveId: String): StoveMemory? = StoveMemory.fromJson(prefs.getString(MEMORY + stoveId, null))

    // Written before going on: Android may stop the process as soon as the check ends.
    fun remember(stoveId: String, memory: StoveMemory) =
        prefs.edit(commit = true) { putString(MEMORY + stoveId, memory.toJson()) }

    fun remember(watch: Watch) {
        _watch.value = watch
        prefs.edit(commit = true) { putString(WATCH, watch.toJson()) }
    }

    fun describe(): String = "${_settings.value}\n${_watch.value}\nEvery ${prefs.getInt(SCHEDULED, 0)} min, app last opened " +
        "${Instant.ofEpochMilli(prefs.getLong(OPENED, 0))}\n" +
        prefs.all.filterKeys { it.startsWith(MEMORY) }.values.joinToString("\n")

    private fun schedule(minutes: Int, policy: ExistingPeriodicWorkPolicy) {
        if (policy != ExistingPeriodicWorkPolicy.KEEP) journal.log("Checking every $minutes min")
        val work = PeriodicWorkRequest.Builder(AlertWorker::class.java, minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(NETWORK).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, policy, work)
        prefs.edit { putInt(SCHEDULED, minutes) }
    }

    private fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        // Old observations would raise outdated alerts when the checks are enabled again.
        prefs.edit {
            prefs.all.keys.filter { it.startsWith(MEMORY) }.forEach(::remove)
            remove(SCHEDULED)
        }
        remember(Watch())
    }

    private companion object {
        const val WORK = "alerts"
        const val WORK_NOW = "alerts-now"
        const val SETTINGS = "settings"
        const val WATCH = "watch"
        const val OPENED = "opened"
        const val SCHEDULED = "scheduled"
        const val MEMORY = "stove:"
        val NETWORK = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}
