package fr.rgld.firenet.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.rgld.firenet.R
import fr.rgld.firenet.core.history.Activity
import fr.rgld.firenet.core.history.DayUse
import fr.rgld.firenet.core.history.Reading
import fr.rgld.firenet.core.history.MAX_GAP_MS
import fr.rgld.firenet.core.history.dailyMeans
import fr.rgld.firenet.core.history.dailyUse
import fr.rgld.firenet.core.history.periods
import fr.rgld.firenet.core.history.thinned
import fr.rgld.firenet.core.history.withoutGaps
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val RANGES = listOf(1, 7, 30)
private const val MAX_POINTS = 600

@get:StringRes
private val Activity.label
    get() = when (this) {
        Activity.PELLETS -> R.string.pellets
        Activity.LOGS -> R.string.wood
        Activity.IDLE -> R.string.no_heating
    }

private class Shown(
    val from: Long,
    val to: Long,
    val readings: List<Reading>,
    val use: List<DayUse>,
    /** Each reading is the mean of a day. */
    val means: Boolean,
)

@Composable
fun HistoryPage(load: suspend (from: Long) -> List<Reading>) {
    var days by rememberSaveable { mutableIntStateOf(1) }
    val shown by produceState<Shown?>(null, days) {
        value = null
        while (true) {
            value = withContext(Dispatchers.Default) {
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val now = System.currentTimeMillis()
                // Whole days for the bars, the last 24 hours otherwise.
                val firstDay = today.minusDays(days - 1L)
                val from = if (days == 1) now - 86_400_000 else firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
                val all = load(from)
                val use = all.dailyUse(Instant.ofEpochMilli(from).atZone(zone).toLocalDate(), today, zone)
                val means = days > 7
                val readings = all.filter { it.at >= from }
                Shown(from, now, if (means) readings.dailyMeans(zone) else readings.thinned(MAX_POINTS), use, means)
            }
            delay(1.minutes)
        }
    }

    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        RANGES.forEachIndexed { index, range ->
            SegmentedButton(range == days, { days = range }, SegmentedButtonDefaults.itemShape(index, RANGES.size)) {
                Text(if (range == 1) stringResource(R.string.range_hours, 24) else stringResource(R.string.range_days, range))
            }
        }
    }
    val data = shown ?: return
    // One day has a single mean, but its use can already be shown.
    if (data.readings.size < if (data.means) 1 else 2) {
        Section {
            Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.history_info), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Total(Activity.PELLETS, "${data.use.sumOf { it.pelletsKg }} kg", Modifier.weight(1f))
        Total(Activity.LOGS, duration(data.use.sumOf { it.logMinutes }), Modifier.weight(1f))
    }

    var selected by remember(days) { mutableStateOf<Long?>(null) }
    val reading = selected?.let { at -> data.readings.minByOrNull { abs(it.at - at) } }
    TimeSection(
        if (data.means) R.string.mean_temperature else R.string.ambient_temperature, data, reading, value = { it.room }, target = { it.target?.toDouble() },
        onSelect = { selected = it },
    )
    if (!data.means) TimeSection(R.string.flame_temperature, data, reading, value = { it.flame.toDouble() }, target = { null }, onSelect = { selected = it })

    if (days > 1) {
        DaySection(R.string.pellets_per_day, data.use.map { it.day to it.pelletsKg.toDouble() }, "kg", Activity.PELLETS) { "${it.toInt()} kg" }
        DaySection(R.string.wood_per_day, data.use.map { it.day to it.logMinutes / 60.0 }, "h", Activity.LOGS) { duration((it * 60).toInt()) }
    }
    Text(
        stringResource(R.string.history_info), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Total(activity: Activity, value: String, modifier: Modifier) = Column(
    modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(24.dp)).padding(20.dp),
    Arrangement.spacedBy(4.dp),
) {
    Key(activity.color(), stringResource(activity.label))
    Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
}

@Composable
private fun TimeSection(
    @StringRes title: Int,
    data: Shown,
    reading: Reading?,
    value: (Reading) -> Double?,
    target: (Reading) -> Double?,
    onSelect: (Long) -> Unit,
) = Section(stringResource(title)) {
    val context = LocalContext.current
    val shown = reading ?: data.readings.last()
    val now = value(shown)?.let(::degrees) ?: "—"
    val targetText = target(shown)?.let { stringResource(R.string.target_short, degrees(it)) }
    val time = DateUtils.formatDateTime(
        context, shown.at,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL or if (data.means) 0 else DateUtils.FORMAT_SHOW_TIME,
    )
    // Always there, so that the chart does not move when touched.
    Column {
        Text(now, style = MaterialTheme.typography.headlineSmall)
        Text(
            listOfNotNull(time, if (data.means) null else stringResource(shown.activity.label), targetText).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    fun lines(of: (Reading) -> Double?) = data.readings.withoutGaps(if (data.means) 2 * 86_400_000L else MAX_GAP_MS).flatMap { group ->
        // A missing value also cuts the line.
        group.fold(mutableListOf(mutableListOf<ChartPoint>())) { parts, item ->
            val point = of(item)
            if (point == null) parts += mutableListOf<ChartPoint>() else parts.last() += ChartPoint(item.at, point)
            parts
        }
    }.filter { it.isNotEmpty() }
    val values = data.readings.mapNotNull(value)
    val summary = stringResource(title) + if (values.isEmpty()) "" else ": ${degrees(values.min())} – ${degrees(values.max())}, $now"
    TimeChart(lines(value), lines(target), if (data.means) emptyList() else data.readings.periods(), data.from, data.to, reading?.at, summary, onSelect)
    if (!data.means) FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Key(Activity.PELLETS.color(), stringResource(R.string.pellets))
        Key(Activity.LOGS.color(), stringResource(R.string.wood))
        if (data.readings.any { target(it) != null }) Key(null, stringResource(R.string.target_dashed))
    }
}

@Composable
private fun DaySection(
    @StringRes title: Int, days: List<Pair<LocalDate, Double>>, unit: String, activity: Activity, format: (Double) -> String,
) = Section(stringResource(title)) {
    var selected by remember(days.size) { mutableStateOf<Int?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val pattern = DateTimeFormatter.ofPattern(
        DateFormat.getBestDateTimePattern(locale, "EEE d MMM"), locale,
    )
    val (day, value) = days[(selected ?: days.lastIndex).coerceIn(days.indices)]
    Column {
        Text(format(value), style = MaterialTheme.typography.headlineSmall)
        Text(pattern.format(day), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val summary = days.filter { it.second > 0 }.joinToString { "${pattern.format(it.first)} ${format(it.second)}" }
    DayChart(days, unit, activity.color(), selected, stringResource(title) + ": " + summary) { selected = it }
}

/** A colour and what it means; a dash without colour. */
@Composable
private fun Key(color: Color?, text: String) = Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    if (color != null) Box(Modifier.size(10.dp).background(color, CircleShape))
    else Text("- -", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun degrees(value: Double) = (if (value % 1.0 == 0.0) "${value.toInt()}" else "$value") + "°"

private fun duration(minutes: Int) = if (minutes < 60) "$minutes min" else "${minutes / 60} h" + (minutes % 60).let { if (it == 0) "" else " %02d".format(it) }
