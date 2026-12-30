package fr.rgld.firenet.alert

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import fr.rgld.firenet.BuildConfig
import fr.rgld.firenet.FirenetApp
import fr.rgld.firenet.core.alert.checkAlerts
import fr.rgld.firenet.core.api.FirenetException

/** Checks every stove once and notifies what changed since the previous check. */
class AlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FirenetApp
        val alerts = app.alerts
        val settings = alerts.settings.value
        if (!settings.enabled || alerts.paused || !app.account.hasCredentials) return Result.success()

        return try {
            for (stove in app.account.repository.stoves()) {
                val data = app.account.repository.status(stove.id)
                // Alerts may have been turned off, or the user logged out, during the request.
                if (!alerts.settings.value.enabled) return Result.success()
                val check = checkAlerts(alerts.memory(stove.id), data, settings)
                alerts.remember(stove.id, check.memory)
                alerts.notifier.update(stove, check)
            }
            Result.success()
        } catch (e: FirenetException) {
            if (BuildConfig.DEBUG) Log.w("Firenet", "Background check: ${e.message}")
            when (e) {
                is FirenetException.InvalidCredentials, is FirenetException.SessionExpired -> {
                    alerts.paused = true
                    alerts.notifier.loginNeeded()
                    Result.success()
                }
                is FirenetException.Network, is FirenetException.Http -> Result.retry()
                else -> Result.success() // the next check will tell
            }
        }
    }
}
