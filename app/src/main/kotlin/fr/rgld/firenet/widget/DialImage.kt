package fr.rgld.firenet.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val START = 135f
private const val SWEEP = 270f
private const val EMBER = 0xFFD9480F.toInt()
private const val FLAME = 0xFFFFA94D.toInt()
private const val IDLE = 0xFF8E7F75.toInt()

/**
 * The dial of the stove screen as a picture, which is all a widget can show. Fits a light and a dark background,
 * since the launcher may switch between them without asking for a new one. [value] and [marker] go from 0 to 1.
 */
fun dialImage(size: Int, value: Float, marker: Float?, lit: Boolean): Bitmap {
    val image = createBitmap(size, size)
    val canvas = Canvas(image)
    val stroke = size * 0.075f
    val inset = stroke
    val radius = size / 2f - inset
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun tint(f: Float) = if (lit) ColorUtils.blendARGB(EMBER, FLAME, f) else IDLE
    fun dot(f: Float, r: Float) {
        val angle = (START + SWEEP * f) * PI.toFloat() / 180f
        canvas.drawCircle(size / 2f + cos(angle) * radius, size / 2f + sin(angle) * radius, r, paint)
    }
    fun arc(from: Float, sweep: Float) = canvas.drawArc(inset, inset, size - inset, size - inset, from, sweep, false, paint)

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = stroke
    paint.strokeCap = Paint.Cap.ROUND
    paint.color = ColorUtils.setAlphaComponent(IDLE, 70)
    arc(START, SWEEP)

    paint.strokeCap = Paint.Cap.BUTT
    val slices = (value * 90).toInt()
    for (i in 0 until slices) {
        paint.color = tint(i / 90f)
        arc(START + SWEEP * i / 90f, SWEEP / 90f + 0.6f)
    }
    paint.style = Paint.Style.FILL
    paint.color = tint(0f)
    dot(0f, stroke / 2)
    // Cut out rather than painted, so that the background shows whatever its colour.
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    dot(value, stroke * 0.95f)
    paint.xfermode = null
    paint.color = tint(value)
    dot(value, stroke * 0.7f)
    marker?.let {
        paint.color = 0xFF15110F.toInt()
        dot(it, stroke * 0.36f)
        paint.color = Color.WHITE
        dot(it, stroke * 0.25f)
    }
    return image
}
