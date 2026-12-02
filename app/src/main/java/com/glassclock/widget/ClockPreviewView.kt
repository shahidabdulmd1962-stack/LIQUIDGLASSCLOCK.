package com.glassclock.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

/** Live preview: a fake wallpaper + the widget box + the rendered clock. */
class ClockPreviewView(context: Context) : View(context) {

    var settings: ClockSettings = ClockSettings()
        set(value) {
            field = value
            invalidate()
        }

    /** 0 = sample, 1 = dark, 2 = light, 3 = photo */
    var backdrop: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    var photo: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }

    var widgetWDp: Float = 300f
    var widgetHDp: Float = 300f

    private val density = context.resources.displayMetrics.density
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cache: Bitmap? = null
    private var cacheKey = ""

    init {
        outline.style = Paint.Style.STROKE
        outline.color = Color.argb(120, 255, 255, 255)
        outline.strokeWidth = 1.5f * density
        outline.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        drawBackdrop(canvas, w, h)

        val pad = 20f * density
        val aspect = widgetWDp / widgetHDp
        var rw = w - 2f * pad
        var rh = rw / aspect
        if (rh > h - 2f * pad) {
            rh = h - 2f * pad
            rw = rh * aspect
        }
        val rl = (w - rw) / 2f
        val rt = (h - rh) / 2f

        // render at limited resolution so sliders stay smooth
        val rs = min(1f, 640f / rw)
        val bw = max(1, (rw * rs).toInt())
        val bh = max(1, (rh * rs).toInt())
        val now = Calendar.getInstance()
        val key = "$settings|$bw|$bh|${now.get(Calendar.HOUR_OF_DAY)}:${now.get(Calendar.MINUTE)}"

        val cached = cache
        val bmp: Bitmap = if (cached != null && key == cacheKey) {
            cached
        } else {
            val nb = ClockRenderer.render(context, bw, bh, settings, now)
            cache = nb
            cacheKey = key
            nb
        }

        canvas.drawBitmap(bmp, null, RectF(rl, rt, rl + rw, rt + rh), bmpPaint)
        canvas.drawRect(rl, rt, rl + rw, rt + rh, outline)
    }

    private fun drawBackdrop(c: Canvas, w: Float, h: Float) {
        when (backdrop) {
            1 -> {
                bg.shader = LinearGradient(
                    0f, 0f, w, h, 0xFF05070B.toInt(), 0xFF1B2230.toInt(), Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, w, h, bg)
            }
            2 -> {
                bg.shader = LinearGradient(
                    0f, 0f, w, h, 0xFFF6F0E4.toInt(), 0xFFD7CBB5.toInt(), Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, w, h, bg)
            }
            3 -> {
                val bm = photo
                if (bm != null) {
                    val sc = max(w / bm.width, h / bm.height)
                    val sw = w / sc
                    val sh = h / sc
                    val src = Rect(
                        ((bm.width - sw) / 2f).toInt(),
                        ((bm.height - sh) / 2f).toInt(),
                        ((bm.width + sw) / 2f).toInt(),
                        ((bm.height + sh) / 2f).toInt()
                    )
                    c.drawBitmap(bm, src, RectF(0f, 0f, w, h), bmpPaint)
                } else {
                    drawSample(c, w, h)
                }
            }
            else -> drawSample(c, w, h)
        }
        bg.shader = null
    }

    private fun drawSample(c: Canvas, w: Float, h: Float) {
        bg.shader = LinearGradient(
            0f, 0f, w, h, 0xFF0B1426.toInt(), 0xFF2A4067.toInt(), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w, h, bg)
        val p = Path()
        p.moveTo(w * 0.46f, 0f)
        p.cubicTo(w * 0.55f, h * 0.28f, w * 0.95f, h * 0.30f, w * 0.66f, h * 0.60f)
        p.cubicTo(w * 0.48f, h * 0.78f, w * 0.30f, h * 0.86f, w * 0.18f, h)
        p.lineTo(w, h)
        p.lineTo(w, 0f)
        p.close()
        bg.shader = LinearGradient(
            w * 0.4f, 0f, w, h, 0xFFEFE5D2.toInt(), 0xFFC9B797.toInt(), Shader.TileMode.CLAMP
        )
        c.drawPath(p, bg)
        bg.shader = null
    }
}
