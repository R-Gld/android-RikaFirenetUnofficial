package fr.rgld.firenet.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import fr.rgld.firenet.R
import fr.rgld.firenet.StoveViewModel
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.StoveSensors
import fr.rgld.firenet.core.model.wholeNumber
import kotlinx.coroutines.delay

private const val MODE_COMFORT = 2

private enum class Mode(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    // In the order of the API values.
    MANUAL(R.string.manual_mode, R.drawable.ic_mode_manual),
    AUTO(R.string.auto_mode, R.drawable.ic_mode_auto),
    COMFORT(R.string.comfort_mode, R.drawable.ic_mode_comfort),
}

private enum class Page(@param:StringRes val title: Int?) {
    MAIN(null), HISTORY(R.string.history), SCHEDULE(R.string.heating_schedule), ADVANCED(R.string.advanced_controls), DETAILS(R.string.stove_details),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoveScreen(
    viewModel: StoveViewModel,
    name: String,
    /** Null when this is the first screen. */
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(Page.MAIN) }
    val back: (() -> Unit)? = if (page == Page.MAIN) onBack else ({ page = Page.MAIN })
    BackHandler(enabled = back != null) { back?.invoke() }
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
                title = {
                    Column {
                        Text(page.title?.let { stringResource(it) } ?: name, style = MaterialTheme.typography.titleLarge)
                        state.data?.let { Connection(it) }
                    }
                },
                navigationIcon = {
                    back?.let {
                        IconButton(it) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                    }
                },
                actions = { if (page == Page.MAIN) actions() },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // The space is always reserved, so that nothing moves when a change is sent.
            Box(Modifier.fillMaxWidth().height(4.dp)) {
                if (state.updating || state.renaming) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(remember(page) { ScrollState(0) }).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                state.readError?.let { Alert(stringResource(it)) }
                val data = state.data
                val controls = state.controls
                if (page == Page.HISTORY) {
                    HistoryPage(viewModel::history)
                } else if (data != null && controls != null) {
                    val enabled = data.isOnline && !state.updating
                    when (page) {
                        Page.MAIN -> StoveContent(data, controls, enabled, viewModel::change) { page = it }
                        Page.SCHEDULE -> SchedulePage(controls, enabled, viewModel::change)
                        Page.ADVANCED -> AdvancedPage(data, controls, enabled, viewModel::change)
                        Page.DETAILS -> {
                            RenameRow(name, !state.renaming, viewModel::rename)
                            DetailsPage(data)
                        }
                        Page.HISTORY -> Unit // shown above, even without network
                    }
                } else if (data != null) {
                    Alert(stringResource(R.string.controls_unreadable))
                    DetailsPage(data)
                } else if (state.readError == null) {
                    CircularProgressIndicator(Modifier.padding(96.dp))
                }
            }
        }
    }
}

@Composable
private fun StoveContent(
    data: StoveData,
    controls: StoveControls,
    enabled: Boolean,
    change: ((StoveControls) -> StoveControls) -> Unit,
    onOpen: (Page) -> Unit,
) {
    val sensors = data.sensors
    val resources = LocalResources.current
    if (sensors.hasError) Alert(resources.errorText(sensors.statusError))
    if (sensors.hasWarning) Alert(resources.warningText(sensors.statusWarning))

    val adjustable = enabled && controls.onOff
    if (controls.operatingMode == MODE_COMFORT) {
        Setting(
            data, controls, R.string.target_temperature, R.string.target_short, "°",
            controls.targetTemperature.wholeNumber() ?: 20, 16..30, 1, sensors.roomTemperature, adjustable,
        ) { value -> change { it.copy(targetTemperature = value.toString()) } }
    } else {
        Setting(
            data, controls, R.string.heating_power, R.string.power_short, " %",
            controls.heatingPower, 0..100, 5, null, adjustable,
        ) { value -> change { it.copy(heatingPower = value) } }
    }
    ModePicker(controls.operatingMode, adjustable) { mode -> change { it.copy(operatingMode = mode) } }
    PowerButton(controls.onOff, enabled) { on -> change { it.copy(onOff = on) } }
    LinkRow(
        R.drawable.ic_schedule, stringResource(R.string.heating_schedule),
        stringResource(if (controls.heatingTimesActiveForComfort) R.string.active_in_comfort_mode else R.string.inactive),
    ) { onOpen(Page.SCHEDULE) }
    LinkRow(R.drawable.ic_history, stringResource(R.string.history)) { onOpen(Page.HISTORY) }
    LinkRow(R.drawable.ic_advanced, stringResource(R.string.advanced_controls)) { onOpen(Page.ADVANCED) }
    LinkRow(R.drawable.ic_info, stringResource(R.string.stove_details)) { onOpen(Page.DETAILS) }
}

@Composable
private fun RenameRow(name: String, enabled: Boolean, onRename: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    LinkRow(R.drawable.ic_edit, stringResource(R.string.rename), name) { open = enabled }
    if (open) {
        var typed by rememberSaveable { mutableStateOf(name) }
        val wanted = typed.trim().replace(Regex("\\s+"), " ")
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(
                    typed, { typed = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.stove_name)) },
                    singleLine = true, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                )
            },
            confirmButton = {
                TextButton({ open = false; onRename(wanted) }, enabled = wanted.isNotEmpty() && wanted != name) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The dial and its buttons. Quick successive taps are sent as a single change. */
@Composable
private fun Setting(
    data: StoveData,
    controls: StoveControls,
    @StringRes label: Int,
    @StringRes shortLabel: Int,
    unit: String,
    value: Int,
    range: IntRange,
    step: Int,
    marker: Double?,
    enabled: Boolean,
    onCommit: (Int) -> Unit,
) {
    var chosen by remember(value, label) { mutableIntStateOf(value) }
    var tapped by remember(value, label) { mutableStateOf(false) }

    if (tapped) {
        LaunchedEffect(chosen) {
            delay(900)
            tapped = false
            if (chosen != value) onCommit(chosen)
        }
    }

    Dial(
        value = chosen, range = range, step = step, marker = marker,
        lit = (controls.onOff || data.sensors.isBurning) && data.isOnline, burning = data.sensors.isBurning && data.isOnline,
        enabled = enabled, label = stringResource(label),
        onChange = { chosen = it; tapped = false },
        onRelease = { if (chosen != value) onCommit(chosen) },
        modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            StatusBadge(data.sensors)
            Text(
                roomTemperature(data.sensors),
                fontSize = 68.sp, lineHeight = 76.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp,
            )
            Text(
                stringResource(shortLabel, "$chosen$unit"),
                style = MaterialTheme.typography.titleMedium,
                color = if (controls.onOff) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    fun nudge(by: Int) {
        chosen = (chosen + by).coerceIn(range)
        tapped = true
    }
    Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        FilledTonalIconButton({ nudge(-step) }, Modifier.size(60.dp), enabled && chosen > range.first) {
            Icon(painterResource(R.drawable.ic_minus), stringResource(R.string.decrease))
        }
        FilledTonalIconButton({ nudge(step) }, Modifier.size(60.dp), enabled && chosen < range.last) {
            Icon(painterResource(R.drawable.ic_plus), stringResource(R.string.increase))
        }
    }
}

@Composable
private fun ModePicker(selected: Int, enabled: Boolean, onSelect: (Int) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer).padding(6.dp).selectableGroup(),
    Arrangement.spacedBy(6.dp),
) {
    Mode.entries.forEach { mode ->
        val current = mode.ordinal == selected
        val tint = (if (current) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
            .copy(alpha = if (enabled) 1f else 0.5f)
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                .then(
                    if (current && enabled) Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                    else if (current) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    else Modifier,
                )
                .selectable(current, enabled, Role.RadioButton) { if (!current) onSelect(mode.ordinal) }
                .padding(vertical = 12.dp),
            Arrangement.spacedBy(4.dp),
            Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(mode.icon), null, tint = tint)
            Text(stringResource(mode.label), color = tint, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PowerButton(on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    var confirming by rememberSaveable(on) { mutableStateOf(false) }
    Button(
        { confirming = true },
        Modifier.fillMaxWidth().height(60.dp),
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        colors = if (on) {
            ButtonDefaults.buttonColors(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface)
        } else ButtonDefaults.buttonColors(),
    ) {
        Icon(painterResource(R.drawable.ic_power), null)
        Text(
            stringResource(if (on) R.string.turn_off else R.string.turn_on),
            Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium,
        )
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(if (on) R.string.turn_off_stove_question else R.string.turn_on_stove_question)) },
            text = {
                Text(stringResource(if (on) R.string.turn_off_stove_confirmation else R.string.turn_on_stove_confirmation))
            },
            confirmButton = {
                TextButton({ confirming = false; onChange(!on) }, enabled = enabled) {
                    Text(stringResource(if (on) R.string.turn_off else R.string.turn_on))
                }
            },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun Alert(message: String) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.errorContainer).padding(14.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(painterResource(R.drawable.ic_warning), null, tint = MaterialTheme.colorScheme.onErrorContainer)
    Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
}

@Composable
fun Connection(data: StoveData) = Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val color = if (data.isOnline) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    Box(Modifier.size(7.dp).background(color, CircleShape))
    Text(
        if (data.isOnline) stringResource(R.string.online)
        else stringResource(R.string.offline_since, data.lastSeenMinutes),
        style = MaterialTheme.typography.labelMedium, color = color,
    )
}

fun roomTemperature(sensors: StoveSensors) = if (sensors.roomTemperature == null) "—" else "${sensors.inputRoomTemperature}°"

/** What the stove is doing. Burning logs stands out from burning pellets. */
@Composable
private fun StatusBadge(sensors: StoveSensors) {
    val logs = sensors.usesLogs
    val color = if (logs) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.widthIn(max = 200.dp).then(
            if (logs) Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp)
            else Modifier,
        ),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        if (logs || sensors.isBurning) {
            Icon(
                painterResource(if (logs) R.drawable.ic_logs else R.drawable.ic_flame), null, Modifier.size(18.dp),
                tint = if (logs) color else MaterialTheme.colorScheme.primary,
            )
        }
        Text(statusText(sensors), color = color, style = MaterialTheme.typography.labelLarge, maxLines = 2)
    }
}

@Composable
fun statusText(sensors: StoveSensors): String = stringResource(sensors.status.label, sensors.statusMainState)
