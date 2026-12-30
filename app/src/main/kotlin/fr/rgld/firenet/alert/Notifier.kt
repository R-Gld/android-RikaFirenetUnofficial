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
import fr.rgld.firenet.core.alert.AlertCheck
import fr.rgld.firenet.core.alert.StoveAlert
import fr.rgld.firenet.core.model.Stove
import fr.rgld.firenet.ui.errorText
import fr.rgld.firenet.ui.label
import fr.rgld.firenet.ui.warningText

class Notifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    val allowed: Boolean get() = manager.areNotificationsEnabled()

    /** Shows the new alerts, and removes those that are over. */
    fun update(stove: Stove, check: AlertCheck) {
        val memory = check.memory
        if (memory.error == 0) manager.cancel(stove.id, ERROR)
        if (memory.warning == 0) manager.cancel(stove.id, WARNING)
        if (!memory.offline) manager.cancel(stove.id, OFFLINE)
        if (!memory.cold) manager.cancel(stove.id, COLD)

        val resources = context.resources
        check.alerts.forEach { alert ->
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
        }
    }

    fun loginNeeded() =
        show(null, LOGIN, ALERTS, context.getString(R.string.app_title), context.getString(R.string.notification_login))

    fun test() =
        show(null, TEST, ALERTS, context.getString(R.string.app_title), context.getString(R.string.notification_test))

    fun cancelAll() = manager.cancelAll()

    @SuppressLint("MissingPermission") // checked through [allowed]
    private fun show(stoveId: String?, id: Int, channel: String, title: String, text: String) {
        if (!allowed) return
        createChannels()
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
        manager.notify(stoveId, id, notification)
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
        const val LOGIN = 7
        const val TEST = 8
        const val EMBER = 0xFFD9480F.toInt()
    }
}
