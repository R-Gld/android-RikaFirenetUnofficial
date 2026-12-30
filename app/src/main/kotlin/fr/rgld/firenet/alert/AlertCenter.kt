package fr.rgld.firenet.alert

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import fr.rgld.firenet.core.alert.AlertSettings
import fr.rgld.firenet.core.alert.StoveMemory
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Settings of the background checks, their schedule, and what they last saw of each stove. */
class AlertCenter(private val context: Context) {
    private val prefs = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(AlertSettings.fromJson(prefs.getString(SETTINGS, null)))
    val settings = _settings.asStateFlow()

    val notifier = Notifier(context)

    /** Set when the saved login was refused: insisting could get the account locked. */
    var paused: Boolean
        get() = prefs.getBoolean(PAUSED, false)
        set(value) = prefs.edit { putBoolean(PAUSED, value) }

    fun update(settings: AlertSettings) {
        val previous = _settings.value
        _settings.value = settings
        prefs.edit { putString(SETTINGS, settings.toJson()) }
        when {
            !settings.enabled -> stop()
            !previous.enabled || previous.intervalMinutes != settings.intervalMinutes -> schedule()
        }
    }

    /** Called when the app is opened or logged in: the user can see and fix a refused login. */
    fun resume() {
        paused = false
    }

    /** Logout: the next account must not inherit anything from this one. */
    fun forget() {
        update(_settings.value.copy(enabled = false))
        notifier.cancelAll()
    }

    fun memory(stoveId: String): StoveMemory? = StoveMemory.fromJson(prefs.getString(MEMORY + stoveId, null))

    fun remember(stoveId: String, memory: StoveMemory) = prefs.edit { putString(MEMORY + stoveId, memory.toJson()) }

    private fun schedule() {
        val work = PeriodicWorkRequest.Builder(
            AlertWorker::class.java, _settings.value.intervalMinutes.toLong(), TimeUnit.MINUTES,
        ).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, work)
    }

    private fun stop() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        // Old observations would raise outdated alerts when the checks are enabled again.
        prefs.edit { prefs.all.keys.filter { it.startsWith(MEMORY) }.forEach(::remove) }
    }

    private companion object {
        const val WORK = "alerts"
        const val SETTINGS = "settings"
        const val PAUSED = "paused"
        const val MEMORY = "stove:"
    }
}
