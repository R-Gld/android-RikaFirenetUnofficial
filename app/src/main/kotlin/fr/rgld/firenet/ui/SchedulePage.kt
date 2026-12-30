package fr.rgld.firenet.ui

import android.text.format.DateFormat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.rgld.firenet.R
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.wholeNumber
import fr.rgld.firenet.core.model.TimeSlot
import fr.rgld.firenet.core.model.heatingTimes
import fr.rgld.firenet.core.model.withHeatingTimes

private val DAYS = listOf(
    R.string.monday, R.string.tuesday, R.string.wednesday, R.string.thursday, R.string.friday, R.string.saturday, R.string.sunday,
)

/** The week is edited locally, then sent as a single change. */
@Composable
fun SchedulePage(controls: StoveControls, enabled: Boolean, change: ((StoveControls) -> StoveControls) -> Unit) {
    val saved = controls.heatingTimes
    var draft by rememberSaveable(saved) { mutableStateOf(saved) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }

    Section {
        SwitchRow(
            stringResource(R.string.heating_schedule), controls.heatingTimesActiveForComfort, enabled,
            detail = stringResource(if (controls.heatingTimesActiveForComfort) R.string.active_in_comfort_mode else R.string.inactive),
        ) { on -> change { it.copy(heatingTimesActiveForComfort = on) } }
        SliderRow(
            stringResource(R.string.setpoint_temperature), controls.setBackTemperature.wholeNumber() ?: 16,
            14..30, enabled, format = { "$it °C" },
        ) { value -> change { it.copy(setBackTemperature = value.toString()) } }
    }
    Section {
        DAYS.forEachIndexed { day, name ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(name), style = MaterialTheme.typography.titleMedium)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                    ) {
                        val slots = listOf(day * 2, day * 2 + 1)
                        slots.forEach { index ->
                            TimeSlot.parse(draft[index])?.let { slot ->
                                InputChip(
                                    selected = true, onClick = { editing = index }, enabled = enabled,
                                    label = { Text("${clock(slot.start)} – ${clock(slot.end)}") },
                                )
                            }
                        }
                        slots.firstOrNull { TimeSlot.parse(draft[it]) == null }?.let { free ->
                            IconButton({ editing = free }, enabled = enabled) {
                                Icon(painterResource(R.drawable.ic_plus), stringResource(R.string.add_period))
                            }
                        }
                    }
                }
                IconButton({ draft = List(14) { draft[day * 2 + it % 2] } }, enabled = enabled) {
                    Icon(
                        painterResource(R.drawable.ic_copy), stringResource(R.string.copy_to_every_day),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    Button(
        { change { it.withHeatingTimes(draft) } },
        Modifier.fillMaxWidth().height(56.dp), enabled = enabled && draft != saved, shape = RoundedCornerShape(20.dp),
    ) { Text(stringResource(R.string.save)) }

    editing?.let { index ->
        SlotDialog(
            slot = TimeSlot.parse(draft[index]),
            onDismiss = { editing = null },
            onChange = { slot ->
                draft = draft.toMutableList().also { it[index] = slot?.encode() ?: TimeSlot.NONE }
                editing = null
            },
        )
    }
}

private fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlotDialog(slot: TimeSlot?, onDismiss: () -> Unit, onChange: (TimeSlot?) -> Unit) {
    val initial = slot ?: TimeSlot(8 * 60, 18 * 60)
    val lastMinute = initial.end.coerceAtMost(24 * 60 - 1) // the picker has no 24:00
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val start = rememberTimePickerState(initial.start / 60, initial.start % 60, is24Hour)
    val end = rememberTimePickerState(lastMinute / 60, lastMinute % 60, is24Hour)
    val chosen = TimeSlot(start.hour * 60 + start.minute, end.hour * 60 + end.minute)

    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TimeInput(start)
                TimeInput(end)
                if (!chosen.isValid) {
                    Text(stringResource(R.string.end_before_start), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton({ onChange(chosen) }, enabled = chosen.isValid) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            if (slot != null) TextButton({ onChange(null) }) { Text(stringResource(R.string.disable_this_slot)) }
            TextButton(onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
