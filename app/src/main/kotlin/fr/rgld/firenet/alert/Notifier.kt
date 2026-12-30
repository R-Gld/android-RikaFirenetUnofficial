package fr.rgld.firenet.alert

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import fr.rgld.firenet.MainActivity
import fr.rgld.firenet.R
import fr.rgld.firenet.core.EventLog
import fr.rgld.firenet.core.alert.AlertCheck
import fr.rgld.firenet.core.alert.StoveAlert
import fr.rgld.firenet.core.alert.Watch
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.ui.errorText
import fr.rgld.firenet.ui.label
import fr.rgld.firenet.ui.warningText

class Notifier(private val context: Context, private val journal: EventLog) {
    private val manager = NotificationManagerCompat.from(context)

    /** False also when only the category of the alerts was turned off in the Android settings. */
    val allowed: Boolean
        get() = manager.areNotificationsEnabled() &&
            manager.getNotificationChannelCompat(ALERTS)?.importance != NotificationManagerCompat.IMPORTANCE_NONE

    fun status(): String = "allowed ${manager.areNotificationsEnabled()}, " +
        manager.notificationChannelsCompat.joinToString { "${it.id} importance ${it.importance}" }

    /** Shows the new alerts, and removes those that are over. False when Android did not let show them. */
    fun update(stove: Stove, check: AlertCheck): Boolean {
        val memory = check.memory
        if (memory.error == 0) manager.cancel(stove.id, ERROR)
        if (memory.warning == 0) manager.cancel(stove.id, WARNING)
        if (!memory.offline) manager.cancel(stove.id, OFFLINE)
        if (!memory.cold) manager.cancel(stove.id, COLD)

        val resources = context.resources
        return check.alerts.map { alert ->
            when (alert) {
                is StoveAlert.Error -> show(stove.id, ERROR, ALERTS, stove.name, resources.errorText(alert.code))
                is StoveAlert.Warning -> show(stove.id, WARNING, ALERTS, stove.name, resources.warningText(alert.code))
                is StoveAlert.Offline ->
                    show(stove.id, OFFLINE, ALERTS, stove.name, context.getString(R.string.notification_offline))
                is StoveAlert.Cold ->
                    show(stove.id, COLD, ALERTS, stove.name, context.getString(R.string.notification_cold, "${alert.temperature}"))
                is StoveAlert.Power -> show(stove.id, POWER, ACTIVITY, stove.name, context.getString(alert.status.label))
                is StoveAlert.Service -> show(
                    stove.id, SERVICE, ACTIVITY, stove.name,
                    context.getString(R.string.notification_service, alert.remainingKg),
                )
            }
        }.all { it }
    }

    /** Nobody looks after the stove any more: true once the user has been told. */
    fun watchFailing(warning: Watch.Warning): Boolean {
        val text = if (warning == Watch.Warning.LOGIN) R.string.notification_login else R.string.notification_blind
        return show(null, WATCH, ALERTS, context.getString(R.string.app_title), context.getString(text))
    }

    fun watchRestored() = manager.cancel(null, WATCH)

    fun test() =
        show(null, TEST, ALERTS, context.getString(R.string.app_title), context.getString(R.string.notification_test))

    fun cancelAll() = manager.cancelAll()

    @SuppressLint("MissingPermission") // checked through [allowed]
    private fun show(stoveId: String?, id: Int, channel: String, title: String, text: String): Boolean {
        createChannels()
        if (!manager.areNotificationsEnabled()) {
            journal.log("Notification not allowed: $text")
            return false
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_flame)
            .setColor(EMBER)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        return try {
            manager.notify(stoveId, id, notification)
            journal.log("Notified: $text")
            true
        } catch (e: RuntimeException) { // the permission may have just been removed
            journal.log("Notification failed: $e")
            false
        }
    }

    private fun createChannels() = manager.createNotificationChannelsCompat(
        listOf(
            NotificationChannelCompat.Builder(ALERTS, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.channel_alerts)).build(),
            NotificationChannelCompat.Builder(ACTIVITY, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.channel_activity)).build(),
        ),
    )

    private companion object {
        const val ALERTS = "alerts"
        const val ACTIVITY = "activity"
        const val ERROR = 1
        const val WARNING = 2
        const val OFFLINE = 3
        const val COLD = 4
        const val POWER = 5
        const val SERVICE = 6
        const val WATCH = 7
        const val TEST = 8
        const val EMBER = 0xFFD9480F.toInt()
    }
}
