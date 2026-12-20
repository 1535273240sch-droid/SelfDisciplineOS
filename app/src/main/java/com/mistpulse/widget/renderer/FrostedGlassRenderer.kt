package com.mistpulse.widget.renderer

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withClip
import com.mistpulse.ui.theme.MistColors
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/** Only small, immutable optical layers are cached. No labels or user content enter this cache. */
object FrostedGlassRenderer {
    enum class Surface { CARD, INNER, DONE, WARNING, PERFECT }
    enum class Mark { CIRCLE, CHECK, ADD, STAR, DOT, MOON }

    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val dust by lazy {
        val noise = Random(0x5175)
        val pixels = IntArray(128 * 128) { if (noise.nextBoolean()) 0x05FFFFFF else 0x05000000 }
        Bitmap.createBitmap(pixels, 128, 128, Bitmap.Config.ARGB_8888)
    }
    private val clamp = Shader.TileMode.CLAMP
    private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    private inline fun layer(key: String, width: Int, height: Int, draw: Canvas.() -> Unit): Bitmap {
        cache.get(key)?.let { return it }
        val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(bitmap).draw()
        cache.put(key, bitmap)
        return bitmap
    }

    fun glass(widthDp: Float, heightDp: Float, c: MistColors, surface: Surface, radius: Float = 26f): Bitmap {
        // Cap the sum of portrait/landscape RemoteViews bitmaps on low-memory launchers.
        val scale = (480f / max(widthDp, heightDp).coerceAtLeast(1f)).coerceAtMost(1.6f)
        val w = (widthDp * scale).roundToInt().coerceAtLeast(2)
        val h = (heightDp * scale).roundToInt().coerceAtLeast(2)
        val r = radius * scale
        return layer("g:$w:$h:$r:${c.dark}:$surface", w, h) {
            val p = paint()
            val rect = RectF(.5f, .5f, w - .5f, h - .5f)
            val inside = surface == Surface.INNER || surface == Surface.DONE
            val warning = surface == Surface.WARNING
            val glow = surface == Surface.PERFECT
            val light = if (warning) c.warning else c.accentEnd
            val path = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
            withClip(path) {
                if (inside) {
                    drawColor((if (surface == Surface.DONE) c.checked else c.inner).toArgb())
                } else {
                    val span = (w + h) / 2f
                    p.shader = LinearGradient(
                        0f, 0f, span, span, intArrayOf(c.start.toArgb(), c.mid.toArgb(), c.end.toArgb()), null, clamp,
                    )
                    drawRect(rect, p)
                    p.shader = BitmapShader(dust, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    drawRect(rect, p)
                    p.shader = RadialGradient(
                        w * .08f, 0f, w * .78f,
                        Color.White.copy(alpha = if (c.dark) .062f else .28f).toArgb(), 0x00FFFFFF, clamp,
                    )
                    drawRect(rect, p)
                    if (glow || warning) {
                        p.shader = RadialGradient(
                            w * .9f, h.toFloat(), w * .84f, light.copy(alpha = if (glow) .27f else .18f).toArgb(),
                            light.copy(alpha = 0f).toArgb(), clamp,
                        )
                        drawRect(rect, p)
                        p.shader = null
                        p.style = Paint.Style.STROKE
                        repeat(12) {
                            p.color = light.copy(alpha = .022f).toArgb()
                            p.strokeWidth = (2 + it) * scale
                            drawRoundRect(rect, r, r, p)
                        }
                    }
                }
            }
            p.alpha = 255
            p.style = Paint.Style.STROKE
            p.strokeWidth = if (warning || glow) 2.2f * scale else 1f
            p.shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                (if (warning) light else c.rimLight).toArgb(),
                (if (warning || glow) light else c.rimShade).toArgb(), clamp,
            )
            drawRoundRect(rect, r, r, p)
        }
    }

    fun bar(fraction: Float, c: MistColors, tint: Color = c.accent): Bitmap {
        val length = (fraction.coerceIn(0f, 1f) * 400).roundToInt()
        return layer("b:$length:${c.dark}:${tint.toArgb()}", 400, 10) {
            val p = paint()
            p.color = c.secondary.copy(alpha = .2f).toArgb()
            drawRoundRect(0f, 0f, 400f, 10f, 5f, 5f, p)
            if (length > 0) {
                p.alpha = 255
                p.shader = LinearGradient(0f, 0f, length.toFloat(), 0f, tint.toArgb(), c.accentEnd.toArgb(), clamp)
                drawRoundRect(0f, 0f, length.coerceAtLeast(6).toFloat(), 10f, 5f, 5f, p)
            }
        }
    }

    fun mark(type: Mark, c: MistColors, tint: Color, pixels: Int): Bitmap =
        layer("m:$type:${c.dark}:${tint.toArgb()}:$pixels", pixels, pixels) {
            // Rasterize small dots and circular strokes at the launcher's display resolution.
            scale(pixels / 80f, pixels / 80f)
            val p = paint().apply {
                color = tint.toArgb()
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = 5.5f
            }
            when (type) {
                Mark.CIRCLE -> {
                    p.style = Paint.Style.STROKE
                    p.shader = LinearGradient(12f, 8f, 70f, 68f, tint.toArgb(), c.accentEnd.toArgb(), clamp)
                    drawCircle(40f, 40f, 33f, p)
                }
                Mark.CHECK -> {
                    p.shader = LinearGradient(12f, 8f, 70f, 68f, tint.toArgb(), c.accentEnd.toArgb(), clamp)
                    drawCircle(40f, 40f, 37f, p)
                    p.shader = null
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 7f
                    p.color = c.onAccent.toArgb()
                    drawPath(Path().apply { moveTo(23f, 40f); lineTo(35f, 52f); lineTo(57f, 28f) }, p)
                }
                Mark.ADD -> {
                    drawLine(19f, 40f, 61f, 40f, p)
                    drawLine(40f, 19f, 40f, 61f, p)
                }
                Mark.STAR -> {
                    drawPath(Path().apply {
                        moveTo(38f, 4f)
                        quadTo(42f, 35f, 73f, 40f)
                        quadTo(42f, 45f, 38f, 76f)
                        quadTo(34f, 45f, 3f, 40f)
                        quadTo(34f, 35f, 38f, 4f)
                    }, p)
                    drawCircle(66f, 12f, 5f, p)
                }
                Mark.DOT -> drawCircle(40f, 40f, 38f, p)
                Mark.MOON -> drawPath(Path().apply {
                    moveTo(40f, 7f)
                    cubicTo(1f, 8f, -2f, 71f, 41f, 72f)
                    quadTo(69f, 71f, 73f, 46f)
                    cubicTo(49f, 60f, 21f, 34f, 40f, 7f)
                }, p)
            }
        }
}
