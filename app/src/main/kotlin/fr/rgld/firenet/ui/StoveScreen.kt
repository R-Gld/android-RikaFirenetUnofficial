package fr.rgld.firenet.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import fr.rgld.firenet.R
import fr.rgld.firenet.StoveViewModel
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.StoveSensors
import fr.rgld.firenet.core.model.StoveStatus
import kotlin.math.roundToInt

private const val MODE_COMFORT = 2
private val MODES = listOf(R.string.manual_mode, R.string.auto_mode, R.string.comfort_mode)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoveScreen(viewModel: StoveViewModel, name: String, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.poll() }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(resources.getString(it))
            viewModel.noticeShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(name) },
                navigationIcon = {
                    IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.updating) LinearProgressIndicator(Modifier.fillMaxWidth())
            val data = state.data
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.readError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                if (data != null) {
                    StatusCard(data)
                    ControlCards(data.controls, enabled = data.isOnline && !state.updating, viewModel::change)
                } else if (state.readError == null) {
                    Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(data: StoveData) = Section {
    val sensors = data.sensors
    Text(statusText(sensors), style = MaterialTheme.typography.headlineSmall)
    Text(
        if (data.isOnline) stringResource(R.string.online)
        else stringResource(R.string.offline_since, data.lastSeenMinutes),
        color = if (data.isOnline) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
    )
    Text(stringResource(R.string.current_temperature), style = MaterialTheme.typography.labelLarge)
    Text("${sensors.inputRoomTemperature} °C", style = MaterialTheme.typography.displayMedium)
    if (sensors.hasError) Alert(R.string.error_code, sensors.statusError)
    if (sensors.hasWarning) Alert(R.string.warning_code, sensors.statusWarning)
}

@Composable
private fun Alert(@StringRes label: Int, code: Int) =
    Text("${stringResource(label)} $code", color = MaterialTheme.colorScheme.error)

@Composable
private fun ControlCards(
    controls: StoveControls,
    enabled: Boolean,
    change: ((StoveControls) -> StoveControls) -> Unit,
) {
    PowerCard(controls.onOff, enabled) { on -> change { it.copy(onOff = on) } }

    val adjustable = enabled && controls.onOff
    Section {
        Text(stringResource(R.string.operating_mode), style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            MODES.forEachIndexed { mode, label ->
                SegmentedButton(
                    selected = controls.operatingMode == mode,
                    onClick = { if (controls.operatingMode != mode) change { it.copy(operatingMode = mode) } },
                    shape = SegmentedButtonDefaults.itemShape(mode, MODES.size),
                    enabled = adjustable,
                ) { Text(stringResource(label)) }
            }
        }
    }
    if (controls.operatingMode == MODE_COMFORT) {
        SliderCard(
            R.string.target_temperature, "°C", controls.targetTemperature.toIntOrNull() ?: 20, 16..30, 1, adjustable,
        ) { value -> change { it.copy(targetTemperature = value.toString()) } }
    } else {
        SliderCard(R.string.heating_power, "%", controls.heatingPower, 0..100, 5, adjustable) { value ->
            change { it.copy(heatingPower = value) }
        }
    }
}

@Composable
private fun PowerCard(on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    var requested by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val label = stringResource(R.string.power)
    Section {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(
                stringResource(if (on) R.string.stove_on else R.string.stove_off),
                style = MaterialTheme.typography.titleMedium,
            )
            Switch(on, { requested = it }, Modifier.semantics { contentDescription = label }, enabled = enabled)
        }
    }
    requested?.let { turnOn ->
        AlertDialog(
            onDismissRequest = { requested = null },
            title = { Text(stringResource(if (turnOn) R.string.turn_on_stove_question else R.string.turn_off_stove_question)) },
            text = {
                Text(stringResource(if (turnOn) R.string.turn_on_stove_confirmation else R.string.turn_off_stove_confirmation))
            },
            confirmButton = {
                TextButton({ requested = null; onChange(turnOn) }, enabled = enabled) {
                    Text(stringResource(if (turnOn) R.string.turn_on else R.string.turn_off))
                }
            },
            dismissButton = { TextButton({ requested = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The value is sent only when the finger is lifted. */
@Composable
private fun SliderCard(
    @StringRes label: Int,
    unit: String,
    value: Int,
    range: IntRange,
    step: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) = Section {
    // Follows the finger, then falls back to the reported value once the change has been handled.
    var position by remember(value, enabled) { mutableFloatStateOf(value.toFloat()) }
    val title = stringResource(label)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text("${position.roundToInt()} $unit", style = MaterialTheme.typography.titleMedium)
    }
    Slider(
        value = position,
        onValueChange = { position = it },
        onValueChangeFinished = { position.roundToInt().let { if (it != value) onChange(it) } },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = (range.last - range.first) / step - 1,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = title },
    )
}

@Composable
private fun Section(content: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun statusText(sensors: StoveSensors): String = when (sensors.status) {
    StoveStatus.OFF -> stringResource(R.string.status_stove_off)
    StoveStatus.STANDBY -> stringResource(R.string.status_standby)
    StoveStatus.EXTERNAL_REQUEST -> stringResource(R.string.status_external_request)
    StoveStatus.IGNITION -> stringResource(R.string.status_ignition_on)
    StoveStatus.STARTING -> stringResource(R.string.status_starting_up)
    StoveStatus.RUNNING -> stringResource(R.string.status_running)
    StoveStatus.CLEANING -> stringResource(R.string.status_cleaning)
    StoveStatus.BIG_CLEANING -> stringResource(R.string.status_big_clean)
    StoveStatus.BURN_OFF -> stringResource(R.string.status_burn_off)
    StoveStatus.SPLIT_LOG_CHECK -> stringResource(R.string.status_split_log_check)
    StoveStatus.SPLIT_LOG_MODE -> stringResource(R.string.status_split_log_mode)
    StoveStatus.FROST_PROTECTION -> stringResource(R.string.status_frost_protection)
    StoveStatus.UNKNOWN -> stringResource(R.string.status_unknown, sensors.statusMainState)
}
