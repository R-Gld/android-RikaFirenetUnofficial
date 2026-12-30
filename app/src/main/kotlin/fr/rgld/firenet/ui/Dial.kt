package fr.rgld.firenet.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val START = 135f
private const val SWEEP = 270f

/**
 * Ring set by dragging along it. [marker] places a dot at another value of the same scale, such as the
 * room temperature. [onRelease] is called once, when the finger is lifted.
 */
@Composable
fun Dial(
    value: Int,
    range: IntRange,
    step: Int,
    marker: Double?,
    lit: Boolean,
    burning: Boolean,
    enabled: Boolean,
    label: String,
    onChange: (Int) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val idle = MaterialTheme.colorScheme.outline
    val markerColor = MaterialTheme.colorScheme.onSurface
    val background = MaterialTheme.colorScheme.background
    val change by rememberUpdatedState(onChange)
    val release by rememberUpdatedState(onRelease)

    fun fraction(v: Double) = ((v - range.first) / (range.last - range.first)).coerceIn(0.0, 1.0).toFloat()
    fun snap(f: Float) = range.first + ((range.last - range.first) * f / step).roundToInt() * step

    val shown by animateFloatAsState(fraction(value.toDouble()), tween(180), label = "value")
    val warmth by animateFloatAsState(if (lit) 1f else 0f, tween(700), label = "warmth")
    val glow = if (burning) {
        rememberInfiniteTransition(label = "fire").animateFloat(
            0.16f, 0.30f, infiniteRepeatable(tween(2400), RepeatMode.Reverse), label = "glow",
        ).value
    } else 0f

    Box(
        modifier
            .aspectRatio(1f)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(
                    value.toFloat(), range.first.toFloat()..range.last.toFloat(),
                    (range.last - range.first) / step - 1,
                )
                if (enabled) {
                    setProgress { target ->
                        change(snap(fraction(target.toDouble())))
                        release()
                        true
                    }
                } else disabled()
            }
            .pointerInput(enabled, range, step) {
                if (!enabled) return@pointerInput
                val middle = Offset(size.width / 2f, size.height / 2f)
                val radius = size.width / 2f - 28.dp.toPx()

                /** Position along the ring, or null in the gap at the bottom. */
                fun along(p: Offset): Float? {
                    val degrees = atan2(p.y - middle.y, p.x - middle.x) * 180f / PI.toFloat()
                    val turned = (degrees - START + 720f) % 360f
                    return if (turned <= SWEEP) turned / SWEEP else null
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Only the ring reacts: the rest of the dial still scrolls the page.
                    if (abs((down.position - middle).getDistance() - radius) > 32.dp.toPx()) return@awaitEachGesture
                    var last = along(down.position) ?: return@awaitEachGesture
                    down.consume()
                    change(snap(last))
                    drag(down.id) {
                        it.consume()
                        val next = along(it.position)
                        // Crossing the gap must not jump from one end to the other.
                        if (next != null && abs(next - last) < 0.5f) {
                            last = next
                            change(snap(next))
                        }
                    }
                    release()
                }
            }
            .drawBehind {
                val stroke = 20.dp.toPx()
                val inset = 28.dp.toPx()
                val arc = Size(size.width - 2 * inset, size.height - 2 * inset)
                val radius = arc.width / 2
                fun at(f: Float): Offset {
                    val angle = (START + SWEEP * f) * PI.toFloat() / 180f
                    return center + Offset(cos(angle), sin(angle)) * radius
                }
                if (glow > 0f) {
                    // The same glow looks much stronger on a light background.
                    val strength = if (background.luminance() > 0.5f) glow * 0.45f else glow
                    drawCircle(
                        Brush.radialGradient(
                            0f to Ember.Deep.copy(alpha = strength), 0.75f to Ember.Deep.copy(alpha = strength * 0.45f),
                            1f to Color.Transparent, center = center, radius = size.width / 2,
                        ),
                        radius = size.width / 2,
                    )
                }
                drawArc(track, START, SWEEP, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
                // Drawn in slices, so that the colour follows the ring from ember to flame.
                val slices = (shown * 90).toInt()
                fun tint(f: Float) = lerp(idle, lerp(Ember.Deep, Ember.Bright, f), warmth)
                drawCircle(tint(0f), stroke / 2, at(0f))
                for (i in 0 until slices) {
                    drawArc(
                        tint(i / 90f), START + SWEEP * i / 90f, SWEEP / 90f + 0.6f, false,
                        Offset(inset, inset), arc, style = Stroke(stroke),
                    )
                }
                val end = at(shown)
                val tail = START + SWEEP * slices / 90f
                drawArc(
                    tint(shown), tail, START + SWEEP * shown - tail, false,
                    Offset(inset, inset), arc, style = Stroke(stroke),
                )
                drawCircle(background, 17.dp.toPx(), end)
                drawCircle(tint(shown), 13.dp.toPx(), end)
                // Last, so that the handle never hides it. The outline keeps it visible on any colour.
                marker?.let {
                    drawCircle(background, 6.dp.toPx(), at(fraction(it)))
                    drawCircle(markerColor, 4.5.dp.toPx(), at(fraction(it)))
                }
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}
