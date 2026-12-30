package fr.rgld.firenet.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import fr.rgld.firenet.core.history.Activity
import fr.rgld.firenet.core.history.Period
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.floor

/** Distinguishable by colour blind people, on the cards of both themes. */
@Composable
fun Activity.color(): Color = when (this) {
    Activity.PELLETS -> if (isSystemInDarkTheme()) Color(0xFFE8702A) else Color(0xFFD9480F)
    Activity.LOGS -> if (isSystemInDarkTheme()) Color(0xFF3A93C2) else Color(0xFF0B7FB5)
    Activity.IDLE -> MaterialTheme.colorScheme.surfaceContainerHighest
}

data class ChartPoint(val at: Long, val value: Double)

/** Round marks covering the values: 17.3 to 22.1 gives 16, 18, 20, 22, 24. */
fun ticks(min: Double, max: Double): List<Double> {
    val step = listOf(1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0).first { (max - min) / it <= 4 || it == 1000.0 }
    val from = floor(min / step).toInt()
    val to = maxOf(ceil(max / step).toInt(), from + 1)
    return (from..to).map { it * step }
}

private class Labels(val measurer: TextMeasurer, val style: TextStyle) {
    /** [x] is the right side, or the centre when [centered]; the text stays within the drawing. */
    fun DrawScope.write(text: String, x: Float, y: Float, centered: Boolean = false) {
        val layout = measurer.measure(text, style)
        val left = if (centered) x - layout.size.width / 2 else x - layout.size.width
        drawText(layout, topLeft = Offset(left.coerceIn(0f, maxOf(0f, size.width - layout.size.width)), y - layout.size.height / 2f))
    }
}

@Composable
private fun labels() = Labels(
    rememberTextMeasurer(), MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
)

/** Reports the horizontal position touched, from 0 to 1. Vertical movements still scroll the page. */
private fun Modifier.selecting(leftDp: Int, onSelect: (Float) -> Unit) = pointerInput(leftDp) {
    awaitEachGesture {
        fun select(x: Float) = onSelect(((x - leftDp.dp.toPx()) / (size.width - leftDp.dp.toPx())).coerceIn(0f, 1f))
        val down = awaitFirstDown()
        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume(); select(change.position.x) }
        if (drag != null) horizontalDrag(drag.id) { it.consume(); select(it.position.x) }
        else if (!currentEvent.changes.any { it.pressed } && !down.isConsumed) select(down.position.x)
    }
}

private const val LEFT = 34

/** Values over time, one line for each group so that holes show, with what heated along the time axis. */
@Composable
fun TimeChart(
    lines: List<List<ChartPoint>>,
    target: List<List<ChartPoint>>,
    periods: List<Period>,
    from: Long,
    to: Long,
    selected: Long?,
    description: String,
    onSelect: (Long) -> Unit,
) {
    val labels = labels()
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val card = MaterialTheme.colorScheme.surfaceContainer
    val colors = Activity.entries.associateWith { it.color() }
    val select by rememberUpdatedState(onSelect)
    val zone = ZoneId.systemDefault()
    val locale = LocalConfiguration.current.locales[0]
    val days = (to - from) / 86_400_000.0
    val pattern = if (days <= 1.1) (if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h a")
    else DateFormat.getBestDateTimePattern(locale, if (days <= 8) "EEE" else "d MMM")
    val format = DateTimeFormatter.ofPattern(pattern, locale)

    Canvas(
        Modifier.fillMaxWidth().height(190.dp).semantics { contentDescription = description }
            .selecting(LEFT) { select(from + ((to - from) * it).toLong()) },
    ) {
        val left = LEFT.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 38.dp.toPx()
        val values = (lines + target).flatten().map { it.value }
        val marks = ticks(values.minOrNull() ?: 0.0, values.maxOrNull() ?: 1.0)
        fun x(at: Long) = left + (size.width - left) * ((at - from).toFloat() / (to - from)).coerceIn(0f, 1f)
        fun y(value: Double) = bottom - (bottom - top) * ((value - marks.first()) / (marks.last() - marks.first())).toFloat()

        marks.forEach {
            drawLine(grid, Offset(left, y(it)), Offset(size.width, y(it)), 1.dp.toPx())
            with(labels) { write("${it.toInt()}°", left - 6.dp.toPx(), y(it)) }
        }
        fun trace(points: List<ChartPoint>, color: Color, stroke: Stroke, stepped: Boolean) {
            if (points.size == 1) return drawCircle(color, 3.dp.toPx(), Offset(x(points[0].at), y(points[0].value)))
            val path = Path()
            points.forEachIndexed { i, point ->
                if (i == 0) path.moveTo(x(point.at), y(point.value))
                else {
                    // A setting changes at once.
                    if (stepped) path.lineTo(x(point.at), y(points[i - 1].value))
                    path.lineTo(x(point.at), y(point.value))
                }
            }
            drawPath(path, color, style = stroke)
        }
        val dashes = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        target.forEach { trace(it, muted, Stroke(1.5.dp.toPx(), pathEffect = dashes), stepped = true) }
        lines.forEach { trace(it, ink, Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round), stepped = false) }

        val band = bottom + 8.dp.toPx()
        periods.forEach {
            val start = x(it.from)
            drawRect(colors.getValue(it.activity), Offset(start, band), Size((x(it.to) - start).coerceAtLeast(1f), 8.dp.toPx()))
        }
        val count = if (days <= 1.1) 4 else if (days <= 8) 7 else 5
        val first = Instant.ofEpochMilli(from).atZone(zone)
        val times = if (days <= 1.1) {
            generateSequence(first.toLocalDate().atStartOfDay(zone)) { it.plusHours(6) }
        } else {
            generateSequence(first.toLocalDate().plusDays(1).atStartOfDay(zone)) { it.plusDays((days / count).toLong().coerceAtLeast(1)) }
        }
        times.dropWhile { it.toInstant().toEpochMilli() < from }.takeWhile { it.toInstant().toEpochMilli() <= to }.forEach {
            with(labels) { write(format.format(it), x(it.toInstant().toEpochMilli()), size.height - 8.dp.toPx(), centered = true) }
        }

        if (selected != null) {
            drawLine(muted, Offset(x(selected), top), Offset(x(selected), band + 8.dp.toPx()), 1.dp.toPx())
            lines.flatten().firstOrNull { it.at == selected }?.let {
                drawCircle(card, 6.dp.toPx(), Offset(x(it.at), y(it.value)))
                drawCircle(ink, 4.dp.toPx(), Offset(x(it.at), y(it.value)))
            }
        }
    }
}

/** One bar a day. */
@Composable
fun DayChart(
    days: List<Pair<LocalDate, Double>>,
    unit: String,
    color: Color,
    selected: Int?,
    description: String,
    onSelect: (Int) -> Unit,
) {
    val labels = labels()
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val select by rememberUpdatedState(onSelect)
    val locale = LocalConfiguration.current.locales[0]
    val format = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (days.size <= 8) "EEE" else "d MMM"), locale)

    Canvas(
        Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = description }
            .selecting(LEFT) { select((it * days.size).toInt().coerceIn(days.indices)) },
    ) {
        val left = LEFT.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        val marks = ticks(0.0, maxOf(1.0, days.maxOf { it.second }))
        fun y(value: Double) = bottom - (bottom - top) * (value / marks.last()).toFloat()
        marks.forEach {
            drawLine(grid, Offset(left, y(it)), Offset(size.width, y(it)), 1.dp.toPx())
            with(labels) { write("${it.toInt()}" + if (it == marks.last()) " $unit" else "", left - 6.dp.toPx(), y(it)) }
        }
        val slot = (size.width - left) / days.size
        val width = minOf(slot - 2.dp.toPx(), 24.dp.toPx())
        val every = if (days.size <= 8) 1 else 7
        days.forEachIndexed { i, (day, value) ->
            val middle = left + slot * (i + 0.5f)
            if (value > 0) {
                val radius = CornerRadius(minOf(4.dp.toPx(), width / 2))
                val bar = Path().apply {
                    addRoundRect(
                        RoundRect(Rect(middle - width / 2, y(value), middle + width / 2, bottom), topLeft = radius, topRight = radius),
                    )
                }
                drawPath(bar, if (selected == null || selected == i) color else color.copy(alpha = 0.45f))
            }
            // Counted from today, which is always named.
            if ((days.lastIndex - i) % every == 0) with(labels) { write(format.format(day), middle, size.height - 8.dp.toPx(), centered = true) }
        }
    }
}
