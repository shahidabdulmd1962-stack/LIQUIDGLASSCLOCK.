package com.glassclock.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the clock into a transparent bitmap.
 * Pipeline: glyph paths -> alpha mask -> glass layers clipped to the mask.
 */
object ClockRenderer {

    // Strokes are thickened / thinned mostly horizontally, so tall digits keep their
    // thin horizontal bars (like the lock-screen font).
    private const val ANISO = 5f

    private const val BEBAS_ASSET = "fonts/BebasNeue-Regular.ttf"

    private class FontData(
        val paths: Array<Path>,
        val widths: FloatArray,
        val top: Float,
        val bottom: Float
    )

    private class Cell(val digit: Int, val x: Float, val w: Float)

    private val fontCache = HashMap<Int, FontData>()

    private fun typefaceFor(ctx: Context, font: Int): Typeface = when (font) {
        0 -> try {
            Typeface.createFromAsset(ctx.applicationContext.assets, BEBAS_ASSET)
        } catch (e: Exception) {
            // font file missing: fall back to a condensed system font
            Typeface.create("sans-serif-condensed", Typeface.BOLD)
        }
        1 -> Typeface.create("sans-serif", Typeface.NORMAL)
        2 -> Typeface.create("sans-serif-black", Typeface.NORMAL)
        3 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        else -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
    }

    private fun fontData(ctx: Context, font: Int): FontData = synchronized(fontCache) {
        fontCache.getOrPut(font) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.typeface = typefaceFor(ctx, font)
            p.textSize = 200f
            val paths = Array(10) { Path() }
            val widths = FloatArray(10)
            val r = RectF()
            var top = 0f
            var bottom = 0f
            for (i in 0..9) {
                p.getTextPath(i.toString(), 0, 1, 0f, 0f, paths[i])
                paths[i].computeBounds(r, true)
                paths[i].offset(-r.left, 0f)
                widths[i] = r.width()
                if (r.top < top) top = r.top
                if (r.bottom > bottom) bottom = r.bottom
            }
            FontData(paths, widths, top, bottom)
        }
    }

    private fun clipped(oc: Canvas, mask: Bitmap, dstIn: Paint, draw: (Canvas) -> Unit) {
        val sc = oc.saveLayer(0f, 0f, mask.width.toFloat(), mask.height.toFloat(), null)
        draw(oc)
        oc.drawBitmap(mask, 0f, 0f, dstIn)
        oc.restoreToCount(sc)
    }

    fun render(ctx: Context, width: Int, height: Int, s: ClockSettings, now: Calendar): Bitmap {
        val bw = max(width, 1)
        val bh = max(height, 1)
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)

        // ---------- layout (all "base units" are font path units) ----------
        val fi = s.font.coerceIn(0, FontCatalog.names.size - 1)
        val fd = fontData(ctx, fi)
        val h0 = fd.bottom - fd.top
        val aspect = FontCatalog.aspect[fi]
        val w0 = fd.widths[0]
        val targetW0 = if (aspect > 0f) aspect * h0 else w0
        val sx = (targetW0 * (s.width / 100f)) / w0
        val dxU = ((s.weight - 50) / 50f) * 0.07f * h0   // horizontal thickening (<0 = thinning)
        val dyU = dxU / ANISO                             // vertical thickening
        val gap = if (aspect > 0f) 0.04f * h0 else 0.07f * h0
        val dotD = h0 * FontCatalog.dot[fi] * (0.5f + s.weight / 100f)

        val hr = now.get(Calendar.HOUR_OF_DAY)
        val minute = now.get(Calendar.MINUTE)
        val hourStr = if (s.is24h) {
            String.format(Locale.US, "%02d", hr)
        } else {
            val h12 = if (hr % 12 == 0) 12 else hr % 12
            h12.toString()
        }
        val minStr = String.format(Locale.US, "%02d", minute)

        val cells = ArrayList<Cell>()
        var cursor = 0f
        fun addDigit(ch: Char) {
            val d = ch - '0'
            val cw = fd.widths[d] * sx + dxU
            cells.add(Cell(d, cursor, cw))
            cursor += cw + gap
        }
        for (ch in hourStr) addDigit(ch)
        cells.add(Cell(-1, cursor, dotD))
        cursor += dotD + gap
        for (ch in minStr) addDigit(ch)

        val clockW = cursor - gap
        var maxCell = 0f
        for (i in 0..9) maxCell = max(maxCell, fd.widths[i] * sx + dxU)
        val refClockW = 4f * maxCell + dotD + 4f * gap   // widest possible time -> stable scale
        val clockH = h0 + dyU

        // date line
        val dateSizeU = 0.085f * h0
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        datePaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        datePaint.textAlign = Paint.Align.CENTER
        datePaint.textSize = 100f
        // Locale.ENGLISH keeps it like "Sun 29 Nov". Use Locale.getDefault() for the phone language.
        val dateText = SimpleDateFormat("EEE d MMM", Locale.ENGLISH).format(now.time)
        val dateW = datePaint.measureText(dateText) * dateSizeU / 100f
        val dateCap = dateSizeU * 0.72f
        val dateBlock = if (s.showDate) dateCap + 0.07f * h0 else 0f

        val totalW = max(refClockW, if (s.showDate) dateW else 0f)
        val totalH = dateBlock + clockH
        val scale = min(bw / totalW, bh / totalH) * (s.size / 100f)

        val contentW = totalW * scale
        val contentH = totalH * scale
        val left = (bw - contentW) * (s.posX / 100f)
        val top = (bh - contentH) * (s.posY / 100f)
        val clockLeft = left + (contentW - clockW * scale) / 2f
        val clockTop = top + dateBlock * scale
        val cTop = clockTop
        val cBot = clockTop + clockH * scale

        // ---------- alpha mask ----------
        val mask = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val mc = Canvas(mask)
        val dxDev = dxU * scale
        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        glyphPaint.color = Color.WHITE
        if (dxDev >= 0.5f) {
            glyphPaint.style = Paint.Style.FILL_AND_STROKE
            glyphPaint.strokeWidth = dxDev / ANISO
            glyphPaint.strokeJoin = Paint.Join.ROUND
        } else {
            glyphPaint.style = Paint.Style.FILL
        }
        // thinning: erase a stroke along the outline of every digit
        val erodePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val erode = dxDev <= -0.5f
        if (erode) {
            erodePaint.style = Paint.Style.STROKE
            erodePaint.strokeWidth = -dxDev / ANISO
            erodePaint.strokeJoin = Paint.Join.ROUND
            erodePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        dotPaint.color = Color.WHITE

        val baseline = clockTop + (dyU / 2f - fd.top) * scale
        val m = Matrix()
        val q = Path()
        for (c in cells) {
            if (c.digit < 0) {
                val cx = clockLeft + (c.x + c.w / 2f) * scale
                val r = dotD * scale / 2f
                mc.drawCircle(cx, clockTop + (dyU / 2f + 0.29f * h0) * scale, r, dotPaint)
                mc.drawCircle(cx, clockTop + (dyU / 2f + 0.71f * h0) * scale, r, dotPaint)
            } else {
                val gx = clockLeft + (c.x + dxU / 2f) * scale
                m.setScale(sx * scale / ANISO, scale)
                m.postTranslate(gx / ANISO, baseline)
                q.rewind()
                fd.paths[c.digit].transform(m, q)
                mc.save()
                mc.scale(ANISO, 1f)
                mc.drawPath(q, glyphPaint)
                if (erode) mc.drawPath(q, erodePaint)
                mc.restore()
            }
        }

        val dstIn = Paint()
        dstIn.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        val dstOut = Paint()
        dstOut.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)

        // ---------- fill ----------
        if (!s.glass) {
            val p = Paint()
            p.colorFilter = PorterDuffColorFilter(s.color, PorterDuff.Mode.SRC_IN)
            oc.drawBitmap(mask, 0f, 0f, p)
        } else {
            val op = s.opacity / 100f
            val edge = s.edge / 100f
            val sheen = s.sheen / 100f
            val cr = Color.red(s.color)
            val cg = Color.green(s.color)
            val cb = Color.blue(s.color)

            // 1) translucent body (wallpaper shows through)
            clipped(oc, mask, dstIn) { c ->
                val p = Paint()
                p.shader = LinearGradient(
                    0f, cTop, 0f, cBot,
                    Color.argb((255 * min(1f, op * 1.35f)).toInt(), cr, cg, cb),
                    Color.argb((255 * op * 0.75f).toInt(), cr, cg, cb),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), p)
            }

            // 2) soft inner glow along the edges
            val rg = max(1.5f, 0.018f * h0 * scale)
            val offG = IntArray(2)
            val pg = Paint()
            pg.maskFilter = BlurMaskFilter(rg, BlurMaskFilter.Blur.NORMAL)
            val bGlow = mask.extractAlpha(pg, offG)
            clipped(oc, mask, dstIn) { c ->
                c.drawColor(Color.argb((255 * edge * 0.55f).toInt(), 255, 255, 255))
                c.drawBitmap(bGlow, offG[0].toFloat(), offG[1].toFloat(), dstOut)
            }

            // 3) bevel: light on top-left, shade on bottom-right
            val rb = max(1.2f, 0.010f * h0 * scale)
            val offB = IntArray(2)
            val pb = Paint()
            pb.maskFilter = BlurMaskFilter(rb, BlurMaskFilter.Blur.NORMAL)
            val bBev = mask.extractAlpha(pb, offB)
            val k = rb * 0.9f
            clipped(oc, mask, dstIn) { c ->
                c.drawColor(Color.argb((255 * edge * 0.75f).toInt(), 255, 255, 255))
                c.drawBitmap(bBev, offB[0] + k, offB[1] + k, dstOut)
            }
            clipped(oc, mask, dstIn) { c ->
                c.drawColor(Color.argb((255 * edge * 0.45f).toInt(), 15, 25, 55))
                c.drawBitmap(bBev, offB[0] - k, offB[1] - k, dstOut)
            }

            // 4) thin bright rim
            val e = max(1f, 0.0035f * h0 * scale)
            val rims = arrayOf(
                floatArrayOf(e, 0f, 0.90f),
                floatArrayOf(0f, e, 0.90f),
                floatArrayOf(-e, 0f, 0.45f),
                floatArrayOf(0f, -e, 0.45f)
            )
            for (r in rims) {
                clipped(oc, mask, dstIn) { c ->
                    c.drawColor(Color.argb((255 * edge * 0.8f * r[2]).toInt(), 255, 255, 255))
                    c.drawBitmap(mask, r[0], r[1], dstOut)
                }
            }

            // 5) diagonal sheen
            if (sheen > 0f) {
                val a1 = (255 * sheen * 0.30f).toInt()
                val a2 = (255 * sheen * 0.55f).toInt()
                val a3 = (255 * sheen * 0.35f).toInt()
                val colors = intArrayOf(
                    Color.argb(0, 255, 255, 255),
                    Color.argb(a1, 255, 255, 255),
                    Color.argb(0, 255, 255, 255),
                    Color.argb(0, 255, 255, 255),
                    Color.argb(a2, 255, 255, 255),
                    Color.argb(a3, 255, 255, 255)
                )
                val pos = floatArrayOf(0f, 0.20f, 0.38f, 0.60f, 0.80f, 1f)
                val shader = LinearGradient(
                    clockLeft, cBot, clockLeft + clockW * scale, cTop,
                    colors, pos, Shader.TileMode.CLAMP
                )
                clipped(oc, mask, dstIn) { c ->
                    val p = Paint()
                    p.shader = shader
                    c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), p)
                }
            }

            bGlow.recycle()
            bBev.recycle()
        }

        // ---------- date ----------
        if (s.showDate) {
            datePaint.textSize = dateSizeU * scale
            datePaint.color = if (s.glass) {
                Color.argb(235, Color.red(s.color), Color.green(s.color), Color.blue(s.color))
            } else {
                s.color
            }
            oc.drawText(dateText, left + contentW / 2f, top + dateCap * scale, datePaint)
        }

        mask.recycle()
        return out
    }
}
