package fr.rgld.firenet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import fr.rgld.firenet.FirenetApp
import fr.rgld.firenet.MainActivity
import fr.rgld.firenet.R
import fr.rgld.firenet.core.EventLog
import fr.rgld.firenet.core.api.FirenetException
import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.wholeNumber
import fr.rgld.firenet.ui.errorText
import fr.rgld.firenet.ui.label
import fr.rgld.firenet.ui.roomTemperature
import fr.rgld.firenet.ui.warningText
import java.text.DateFormat

/** Home screen widget: the first stove of the account. Android asks for an update every 30 minutes and after a restart. */
class StoveWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val widgets = (context.applicationContext as FirenetApp).widgets
        widgets.draw()
        widgets.refresh()
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        (context.applicationContext as FirenetApp).widgets.draw()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != REFRESH) return super.onReceive(context, intent)
        val widgets = (context.applicationContext as FirenetApp).widgets
        widgets.draw(refreshing = true)
        widgets.refresh(tapped = true)
    }

    companion object {
        const val REFRESH = "fr.rgld.firenet.REFRESH_WIDGET"
    }
}

/** Keeps the widgets up to date with the latest reading. Does nothing when there is no widget. */
class WidgetCenter(private val app: FirenetApp, private val journal: EventLog) {
    /** What the widget displays, kept so that it still has something to show after a restart without network. */
    private data class Shown(
        val name: String, val temperature: String, val target: String, val status: String, val icon: Icon,
        val value: Float, val marker: Float?, val lit: Boolean,
    )

    private enum class Icon(val image: Int) {
        PROBLEM(R.drawable.ic_warning), LOGS(R.drawable.ic_logs), FLAME(R.drawable.ic_flame), IDLE(R.drawable.ic_power)
    }

    private val manager: AppWidgetManager? = AppWidgetManager.getInstance(app) // absent from a few devices
    private val prefs = app.getSharedPreferences("widget", Context.MODE_PRIVATE)

    private fun ids(): IntArray = manager?.getAppWidgetIds(ComponentName(app, StoveWidget::class.java)) ?: IntArray(0)

    fun show(stoveId: String, data: StoveData) = safely {
        val first = app.account.knownStoves.firstOrNull()?.id
        if (first != null && first != stoveId) return@safely
        val shown = describe(data)
        val now = System.currentTimeMillis()
        // Readings come every few seconds while the app is open.
        if (shown == load() && now - prefs.getLong(AT, 0) in 0 until 60_000) return@safely
        save(shown, now)
        if (ids().isNotEmpty()) draw()
    }

    /** When [tapped], tries at once even without network, so that the widget does not seem stuck. */
    fun refresh(tapped: Boolean = false) = safely {
        if (ids().isEmpty() || !app.account.hasCredentials) return@safely
        val work = OneTimeWorkRequest.Builder(WidgetWorker::class.java)
        if (!tapped) work.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        // Older versions would need a visible service.
        if (Build.VERSION.SDK_INT >= 31) work.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(app).enqueueUniqueWork(
            "widget", if (tapped) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, work.build(),
        )
    }

    fun forget() {
        prefs.edit { clear() }
        draw()
    }

    fun draw(refreshing: Boolean = false) = safely {
        val ids = ids()
        if (ids.isEmpty()) return@safely
        val shown = load()
        for (id in ids) {
            val views = if (Build.VERSION.SDK_INT >= 31) {
                RemoteViews(
                    mapOf(
                        SizeF(100f, 100f) to views(R.layout.widget_small, shown, refreshing),
                        SizeF(230f, 100f) to views(R.layout.widget_wide, shown, refreshing),
                    ),
                )
            } else {
                val width = manager!!.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                views(if (width >= 230) R.layout.widget_wide else R.layout.widget_small, shown, refreshing)
            }
            manager!!.updateAppWidget(id, views)
        }
    }

    private fun views(layout: Int, shown: Shown?, refreshing: Boolean) = RemoteViews(app.packageName, layout).apply {
        val wide = layout == R.layout.widget_wide
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        setOnClickPendingIntent(android.R.id.background, open)
        if (wide) {
            val refresh = Intent(app, StoveWidget::class.java).setAction(StoveWidget.REFRESH)
            setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(app, 1, refresh, PendingIntent.FLAG_IMMUTABLE))
        }

        if (shown == null) {
            setImageViewBitmap(R.id.widget_dial, dialImage(IMAGE_SIZE, 0f, null, lit = false))
            setTextViewText(R.id.widget_temperature, "—")
            setTextViewText(R.id.widget_target, "")
            setViewVisibility(R.id.widget_icon, View.GONE)
            if (wide) {
                setTextViewText(R.id.widget_name, app.getString(R.string.app_title))
                setTextViewText(R.id.widget_status, if (app.account.hasCredentials) "" else app.getString(R.string.widget_login))
                setTextViewText(R.id.widget_time, app.getString(if (refreshing) R.string.refreshing else R.string.refresh))
            }
            return@apply
        }

        setImageViewBitmap(R.id.widget_dial, dialImage(IMAGE_SIZE, shown.value, shown.marker, shown.lit))
        setTextViewText(R.id.widget_temperature, shown.temperature)
        setTextViewText(R.id.widget_target, shown.target)
        setImageViewResource(R.id.widget_icon, shown.icon.image)
        setViewVisibility(R.id.widget_icon, View.VISIBLE)
        setContentDescription(R.id.widget_dial_box, "${shown.name}, ${shown.temperature}, ${shown.status}")
        if (wide) {
            setTextViewText(R.id.widget_name, shown.name)
            setTextViewText(R.id.widget_status, shown.status)
            // An hour rather than "5 minutes ago", which would become wrong while nothing updates it.
            setTextViewText(
                R.id.widget_time,
                if (refreshing) app.getString(R.string.refreshing)
                else DateUtils.formatSameDayTime(
                    prefs.getLong(AT, 0), System.currentTimeMillis(), DateFormat.SHORT, DateFormat.SHORT,
                ),
            )
        }
    }

    private fun describe(data: StoveData): Shown {
        val sensors = data.sensors
        val controls = data.controls
        val comfort = controls == null || controls.operatingMode >= 2
        val target = if (comfort) controls?.targetTemperature?.wholeNumber() else controls.heatingPower
        fun onDial(value: Double) = (if (comfort) (value - 16) / 14 else value / 100).coerceIn(0.0, 1.0).toFloat()
        return Shown(
            name = data.name,
            temperature = roomTemperature(sensors),
            target = target?.let { if (comfort) "$it°" else "$it %" }.orEmpty(),
            status = when {
                !data.isOnline -> app.getString(R.string.offline_since, data.lastSeenMinutes)
                sensors.hasError -> app.resources.errorText(sensors.statusError)
                sensors.hasWarning -> app.resources.warningText(sensors.statusWarning)
                else -> app.getString(sensors.status.label, sensors.statusMainState)
            },
            icon = when {
                !data.isOnline || sensors.hasError || sensors.hasWarning -> Icon.PROBLEM
                sensors.usesLogs -> Icon.LOGS
                sensors.isBurning -> Icon.FLAME
                else -> Icon.IDLE
            },
            value = onDial((target ?: 0).toDouble()),
            marker = if (comfort) sensors.roomTemperature?.let(::onDial) else null,
            lit = data.isOnline && (controls?.onOff == true || sensors.isBurning),
        )
    }

    private fun save(shown: Shown, at: Long) = prefs.edit {
        putString("name", shown.name)
        putString("temperature", shown.temperature)
        putString("target", shown.target)
        putString("status", shown.status)
        putString("icon", shown.icon.name)
        putFloat("value", shown.value)
        putFloat("marker", shown.marker ?: -1f)
        putBoolean("lit", shown.lit)
        putLong(AT, at)
    }

    private fun load(): Shown? {
        val name = prefs.getString("name", null) ?: return null
        return Shown(
            name, prefs.getString("temperature", null).orEmpty(), prefs.getString("target", null).orEmpty(),
            prefs.getString("status", null).orEmpty(),
            Icon.entries.firstOrNull { it.name == prefs.getString("icon", null) } ?: Icon.IDLE,
            prefs.getFloat("value", 0f), prefs.getFloat("marker", -1f).takeIf { it >= 0 }, prefs.getBoolean("lit", false),
        )
    }

    /** A widget problem must never disturb the app or the alerts. */
    private fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            journal.log("Widget: $e")
        }
    }

    private companion object {
        const val IMAGE_SIZE = 360
        const val AT = "at"
    }
}

class WidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FirenetApp
        if (!app.account.hasCredentials) return Result.success()
        try {
            val stove = app.account.knownStoves.firstOrNull() ?: app.account.stoves().firstOrNull()
            // The reading itself updates the widget.
            if (stove != null) app.account.repository.status(stove.id)
        } catch (e: FirenetException) {
            app.journal.log("Widget not refreshed: ${e.message}")
            app.widgets.draw()
        }
        return Result.success()
    }
}
