package fr.rgld.firenet.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.rgld.firenet.R
import fr.rgld.firenet.alert.AlertCenter
import fr.rgld.firenet.diagnostics.BackgroundAccess

private val INTERVALS = listOf(15, 30, 60)
private const val DEFAULT_COLD = 15

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsScreen(alerts: AlertCenter, onBack: () -> Unit, onJournal: () -> Unit) {
    BackHandler(onBack = onBack)
    val settings by alerts.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val watch by alerts.watch.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(BackgroundAccess(context)) }
    var allowed by remember { mutableStateOf(alerts.notifier.allowed) }
    LifecycleResumeEffect(alerts) {
        access = BackgroundAccess(context)
        allowed = alerts.notifier.allowed // may have changed in the Android settings
        onPauseOrDispose {}
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.notifications)) },
                navigationIcon = {
                    IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            Arrangement.spacedBy(20.dp),
        ) {
            Section {
                SwitchRow(
                    stringResource(R.string.enable_notifications), settings.enabled, enabled = true,
                    detail = stringResource(R.string.notification_delay_info),
                ) { on ->
                    alerts.update(settings.copy(enabled = on))
                    if (on && !allowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            if (settings.enabled && !allowed) {
                Alert(stringResource(R.string.permission_denied))
                TextButton({
                    context.open(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }) { Text(stringResource(R.string.open_settings)) }
            }
            if (settings.enabled) {
                Section {
                    SwitchRow(stringResource(R.string.alert_faults), settings.faults, true) {
                        alerts.update(settings.copy(faults = it))
                    }
                    SwitchRow(stringResource(R.string.alert_offline), settings.offline, true) {
                        alerts.update(settings.copy(offline = it))
                    }
                    SwitchRow(stringResource(R.string.alert_power), settings.power, true) {
                        alerts.update(settings.copy(power = it))
                    }
                    SwitchRow(stringResource(R.string.alert_service), settings.service, true) {
                        alerts.update(settings.copy(service = it))
                    }
                    val cold = settings.coldBelow
                    SwitchRow(stringResource(R.string.alert_cold), cold != null, true) {
                        alerts.update(settings.copy(coldBelow = if (it) DEFAULT_COLD else null))
                    }
                    if (cold != null) {
                        SliderRow(stringResource(R.string.alert_cold_below), cold, 5..25, true, format = { "$it °C" }) {
                            alerts.update(settings.copy(coldBelow = it))
                        }
                    }
                }
                Section {
                    Text(stringResource(R.string.check_every), style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        INTERVALS.forEachIndexed { index, minutes ->
                            SegmentedButton(
                                selected = settings.intervalMinutes == minutes,
                                onClick = { alerts.update(settings.copy(intervalMinutes = minutes)) },
                                shape = SegmentedButtonDefaults.itemShape(index, INTERVALS.size),
                            ) { Text(stringResource(R.string.minutes, minutes)) }
                        }
                    }
                }
                Section(stringResource(R.string.reliability)) {
                    val last = watch.lastSuccess
                    Text(
                        if (last == null) stringResource(R.string.never_checked)
                        else stringResource(R.string.last_check, DateUtils.getRelativeTimeSpanString(last)),
                    )
                    if (watch.failures > 0) {
                        Text(stringResource(R.string.checks_failing, watch.failures), color = MaterialTheme.colorScheme.error)
                    }
                    if (!access.unrestricted) {
                        Fix(R.string.battery_restricted) { context.open(batteryRequest(context)) }
                    }
                    if (!access.keptWhenUnused) {
                        Fix(R.string.paused_when_unused) {
                            context.open(Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, "package:${context.packageName}".toUri()))
                        }
                    }
                    if (access.unrestricted && access.keptWhenUnused) Text(stringResource(R.string.background_allowed))
                    Text(
                        stringResource(R.string.pace_info), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton({ alerts.notifier.test(); alerts.checkNow() }, Modifier.fillMaxWidth(), enabled = allowed) {
                    Text(stringResource(R.string.test_now))
                }
            }
            LinkRow(R.drawable.ic_info, stringResource(R.string.diagnostic_journal), onClick = onJournal)
        }
    }
}

@Composable
private fun Fix(@StringRes problem: Int, onFix: () -> Unit) {
    Text(stringResource(problem), color = MaterialTheme.colorScheme.error)
    FilledTonalButton(onFix) { Text(stringResource(R.string.fix)) }
}

// The app is not on Google Play, which restricts this request, and alerts are what it is meant for.
@SuppressLint("BatteryLife")
private fun batteryRequest(context: Context) =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())

/** Some phones lack some of the Android settings screens: the page of the app always exists. */
private fun Context.open(screen: Intent) {
    try {
        startActivity(screen)
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
    }
}
