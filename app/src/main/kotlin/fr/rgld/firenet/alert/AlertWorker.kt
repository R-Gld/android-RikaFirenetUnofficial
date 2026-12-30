package fr.rgld.firenet.alert

import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import fr.rgld.firenet.FirenetApp
import fr.rgld.firenet.core.alert.StoveMemory
import fr.rgld.firenet.core.alert.checkAlerts
import fr.rgld.firenet.core.api.FirenetException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Checks every stove once and notifies what changed since the previous check. Always succeeds for WorkManager,
 * whose own retries would delay the next checks by up to five hours.
 */
class AlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = applicationContext as FirenetApp
    private val alerts = app.alerts
    private val journal = app.journal

    override suspend fun doWork(): Result = oneAtATime.withLock {
        try {
            check()
        } catch (e: CancellationException) {
            journal.log("Check interrupted" + if (Build.VERSION.SDK_INT >= 31) ", reason $stopReason" else "")
            throw e
        } catch (e: Exception) {
            journal.log("Check failed: ${e.stackTraceToString().take(3000)}")
        }
        Result.success()
    }

    private suspend fun check() {
        val now = System.currentTimeMillis()
        val watch = alerts.watch.value
        val skipped = when {
            !alerts.settings.value.enabled -> "alerts are off"
            !app.account.hasCredentials -> "logged out"
            !watch.mayTry(now) -> "login refused ${watch.refusals} times, waiting"
            else -> null
        }
        if (skipped != null) return journal.log("Check skipped: $skipped")

        var failure = checkStoves()
        if (failure != null && failure !is FirenetException.InvalidCredentials) {
            delay(20.seconds) // often a passing problem
            failure = checkStoves()
        }
        // Alerts may have been turned off, or the user logged out, during the requests.
        if (!alerts.settings.value.enabled) return

        if (failure == null) {
            journal.log("Check done")
            alerts.remember(watch.succeeded(now))
            alerts.notifier.watchRestored()
        } else {
            // Without readable credentials, only the user can help.
            val refused = failure is FirenetException.InvalidCredentials || failure is FirenetException.SessionExpired
            var failed = watch.failed(now, refused)
            failed.warning(now)?.let { warning ->
                if (alerts.notifier.watchFailing(warning)) failed = failed.copy(warnedAt = now)
            }
            alerts.remember(failed)
            journal.log("Check failed ${failed.failures} times: ${failure.message}")
        }
        alerts.adaptPace(heats = app.account.knownStoves.any { alerts.memory(it.id)?.heating == true })
    }

    /** A stove that cannot be read does not prevent checking the others. Returns the last failure. */
    private suspend fun checkStoves(): FirenetException? {
        val stoves = try {
            app.account.stoves()
        } catch (e: FirenetException) {
            return e
        }
        // The website lists nothing although stoves are known: rather a problem than stoves sold.
        val known = stoves.ifEmpty { app.account.knownStoves }
        if (known.isEmpty()) return FirenetException.UnexpectedContent()
        var failure: FirenetException? = null
        for (stove in known) {
            try {
                val data = app.account.repository.status(stove.id)
                val settings = alerts.settings.value
                if (!settings.enabled) return null
                val previous: StoveMemory? = alerts.memory(stove.id)
                val check = checkAlerts(previous, data, settings)
                if (check.alerts.isNotEmpty()) journal.log("Alerts: ${check.alerts}")
                // Remembered only once shown: an alert given twice is better than one lost.
                if (alerts.notifier.update(stove, check)) alerts.remember(stove.id, check.memory)
            } catch (e: FirenetException) {
                failure = e
            }
        }
        return failure
    }

    private companion object {
        val oneAtATime = Mutex()
    }
}
