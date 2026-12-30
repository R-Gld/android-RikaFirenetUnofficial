package fr.rgld.firenet.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.core.content.edit
import androidx.work.WorkManager
import fr.rgld.firenet.BuildConfig
import fr.rgld.firenet.FirenetApp
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Whether Android lets the background checks run however long the app stays closed. */
class BackgroundAccess(context: Context) {
    /** Exempt from battery optimization: never slowed down nor put to sleep. */
    val unrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) &&
        !(Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java).isBackgroundRestricted)

    /** Otherwise Android stops the app and removes its permissions after a few months unused. */
    val keptWhenUnused = Build.VERSION.SDK_INT < 30 || context.packageManager.isAutoRevokeWhitelisted
}

/** Writes crashes to the journal, then lets Android handle them as usual. */
fun recordCrashes(journal: Journal) {
    val next = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        try {
            journal.logNow("CRASH on ${thread.name}: ${error.stackTraceToString().take(8000)}")
        } finally {
            next?.uncaughtException(thread, error)
        }
    }
}

/** Android remembers why the app stopped, even when the app itself could not write anything. */
fun recordPastExits(context: Context, journal: Journal) {
    if (Build.VERSION.SDK_INT < 30) return
    val prefs = context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE)
    val seen = prefs.getLong("exits", 0)
    val exits = context.getSystemService(ActivityManager::class.java)
        .getHistoricalProcessExitReasons(null, 0, 10).filter { it.timestamp > seen }.sortedBy { it.timestamp }
    exits.forEach { exit ->
        journal.log("Previous stop at ${Instant.ofEpochMilli(exit.timestamp)}: ${reason(exit.reason)}, ${exit.description}")
        if (exit.reason == ApplicationExitInfo.REASON_ANR) {
            exit.traceInputStream?.bufferedReader()?.use { trace ->
                journal.log("Frozen at: " + trace.lineSequence().dropWhile { "\"main\"" !in it }.take(40).joinToString("\n"))
            }
        }
    }
    exits.lastOrNull()?.let { prefs.edit { putLong("exits", it.timestamp) } }
}

private fun reason(code: Int) = when (code) {
    ApplicationExitInfo.REASON_ANR -> "frozen (ANR)"
    ApplicationExitInfo.REASON_CRASH -> "crash"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "closed by the user"
    ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "too many resources used"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission changed"
    ApplicationExitInfo.REASON_SIGNALED -> "killed by the system"
    else -> "reason $code"
}

/** Everything needed to understand a problem afterwards, without any secret. To be called off the main thread. */
fun FirenetApp.report(): String = buildString {
    fun part(title: String, content: () -> Any?) {
        val text = try {
            content().toString()
        } catch (e: Exception) {
            "unavailable: $e"
        }
        append("== ").append(title).append("\n").append(text.trimEnd()).append("\n\n")
    }
    part("App") {
        "${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), " +
            "Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Now ${Instant.now()}, credentials saved: ${account.hasCredentials}, stoves known: ${account.knownStoves.size}"
    }
    part("Background") {
        val access = BackgroundAccess(this@report)
        val bucket = if (Build.VERSION.SDK_INT >= 28) getSystemService(UsageStatsManager::class.java).appStandbyBucket else null
        "Unrestricted battery: ${access.unrestricted}, kept when unused: ${access.keptWhenUnused}, standby bucket: $bucket\n" +
            "Notifications: ${alerts.notifier.status()}"
    }
    part("Alerts") { alerts.describe() }
    part("Scheduled work") {
        WorkManager.getInstance(this@report).getWorkInfosByTag(fr.rgld.firenet.alert.AlertWorker::class.java.name)
            .get(5, TimeUnit.SECONDS).joinToString("\n") {
                "${it.state}, attempt ${it.runAttemptCount}, next ${Instant.ofEpochMilli(it.nextScheduleTimeMillis.coerceIn(0, 253402300799999))}, " +
                    "every ${it.periodicityInfo?.repeatIntervalMillis?.div(60_000)} min, last stop reason ${it.stopReason}"
            }.ifEmpty { "none" }
    }
    part("Latest answers of Firenet") { journal.snapshots() }
    part("Journal") { journal.read() }
}
