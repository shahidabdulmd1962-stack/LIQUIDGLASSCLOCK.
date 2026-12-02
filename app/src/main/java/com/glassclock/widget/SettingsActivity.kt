package com.glassclock.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Opened (a) when a widget is added / reconfigured, and (b) from the app icon.
 * From the app icon the settings are applied to all widgets.
 */
class SettingsActivity : Activity() {

    private class SeekRow(val view: View, val setValue: (Int) -> Unit)

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var s = ClockSettings()
    private lateinit var preview: ClockPreviewView
    private lateinit var glassGroup: LinearLayout
    private var weightRow: SeekRow? = null
    private var widthRow: SeekRow? = null
    private val swatches = ArrayList<Pair<View, Int>>()
    private val palette = intArrayOf(
        Color.WHITE,
        0xFFCFE3FF.toInt(),
        0xFFFFE9C7.toInt(),
        0xFFFFD1DC.toInt(),
        0xFFCFF5E1.toInt(),
        Color.BLACK
    )

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        s = SettingsStore.load(this, widgetId)
        setContentView(buildUi())
    }

    private fun change(n: ClockSettings) {
        s = n
        preview.settings = n
    }

    private fun buildUi(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(0xFF0F1115.toInt())

        // ---- preview ----
        preview = ClockPreviewView(this)
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val o = AppWidgetManager.getInstance(this).getAppWidgetOptions(widgetId)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            if (w > 0 && h > 0) {
                preview.widgetWDp = w.toFloat()
                preview.widgetHDp = h.toFloat()
            }
        }
        preview.settings = s
        root.addView(
            preview,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.36f).toInt()
            )
        )

        // ---- backdrop buttons (preview only) ----
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(dp(8), dp(2), dp(8), dp(2))
        val labels = arrayOf("Sample", "Dark", "Light", "My photo")
        for (i in labels.indices) {
            val b = Button(this)
            b.text = labels[i]
            b.isAllCaps = false
            b.textSize = 12f
            b.setOnClickListener {
                if (i == 3) pickPhoto() else preview.backdrop = i
            }
            row.addView(
                b,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
        root.addView(row)

        // ---- controls ----
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(16), dp(4), dp(16), dp(16))

        glassGroup = LinearLayout(this)
        glassGroup.orientation = LinearLayout.VERTICAL

        content.addView(header("Style"))
        val rg = RadioGroup(this)
        rg.orientation = RadioGroup.HORIZONTAL
        val rbGlass = RadioButton(this)
        rbGlass.text = "Liquid glass"
        rbGlass.id = View.generateViewId()
        val rbSolid = RadioButton(this)
        rbSolid.text = "Solid color"
        rbSolid.id = View.generateViewId()
        rg.addView(rbGlass)
        rg.addView(rbSolid)
        rg.check(if (s.glass) rbGlass.id else rbSolid.id)
        rg.setOnCheckedChangeListener { _, checkedId ->
            change(s.copy(glass = checkedId == rbGlass.id))
            glassGroup.visibility = if (s.glass) View.VISIBLE else View.GONE
        }
        content.addView(rg)

        content.addView(header("Color (glass tint / solid color)"))
        content.addView(swatchRow())

        content.addView(header("Font"))
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            FontCatalog.names
        )
        sp.setSelection(s.font)
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?, view: View?, position: Int, id: Long
            ) {
                if (position != s.font) {
                    // every font has its own suggested weight; width goes back to 100%
                    val wt = FontCatalog.weight[position]
                    change(s.copy(font = position, weight = wt, width = 100))
                    weightRow?.setValue(wt)
                    widthRow?.setValue(100)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        content.addView(sp)

        content.addView(header("Size & shape"))
        content.addView(seekRow("Size", 10, 100, s.size, "%") { change(s.copy(size = it)) }.view)
        val wRow = seekRow("Width stretch", 50, 200, s.width, "%") { change(s.copy(width = it)) }
        widthRow = wRow
        content.addView(wRow.view)
        val tRow = seekRow("Weight (thin - bold)", 0, 100, s.weight, "") { change(s.copy(weight = it)) }
        weightRow = tRow
        content.addView(tRow.view)

        content.addView(header("Position"))
        content.addView(seekRow("Horizontal", 0, 100, s.posX, "") { change(s.copy(posX = it)) }.view)
        content.addView(seekRow("Vertical", 0, 100, s.posY, "") { change(s.copy(posY = it)) }.view)

        glassGroup.addView(header("Glass effect"))
        glassGroup.addView(
            seekRow("Glass opacity", 5, 90, s.opacity, "%") { change(s.copy(opacity = it)) }.view
        )
        glassGroup.addView(
            seekRow("Edge light", 0, 100, s.edge, "") { change(s.copy(edge = it)) }.view
        )
        glassGroup.addView(
            seekRow("Sheen", 0, 100, s.sheen, "") { change(s.copy(sheen = it)) }.view
        )
        glassGroup.visibility = if (s.glass) View.VISIBLE else View.GONE
        content.addView(glassGroup)

        content.addView(header("Other"))
        val swDate = Switch(this)
        swDate.text = "Show date"
        swDate.setTextColor(0xFFDDDDDD.toInt())
        swDate.isChecked = s.showDate
        swDate.setOnCheckedChangeListener { _, v -> change(s.copy(showDate = v)) }
        content.addView(swDate)

        val sw24 = Switch(this)
        sw24.text = "24-hour time"
        sw24.setTextColor(0xFFDDDDDD.toInt())
        sw24.isChecked = s.is24h
        sw24.setOnCheckedChangeListener { _, v -> change(s.copy(is24h = v)) }
        content.addView(sw24)

        val hint = TextView(this)
        hint.text = "To add the widget: long-press an empty spot on your home screen, " +
            "open Widgets, and pick Glass Clock. To resize it, long-press the widget " +
            "and drag its edges. The clock scales with the widget box."
        hint.setTextColor(0xFF8A8F98.toInt())
        hint.textSize = 12f
        hint.setPadding(0, dp(16), 0, 0)
        content.addView(hint)

        val scroll = ScrollView(this)
        scroll.addView(content)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val apply = Button(this)
        apply.text = "Apply"
        apply.setOnClickListener { applyAndFinish() }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(dp(16), dp(4), dp(16), dp(12))
        root.addView(apply, lp)

        return root
    }

    private fun header(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(0xFF4DA3FF.toInt())
        t.textSize = 13f
        t.setPadding(0, dp(16), 0, dp(2))
        return t
    }

    private fun seekRow(
        title: String,
        lo: Int,
        hi: Int,
        value: Int,
        unit: String,
        onChange: (Int) -> Unit
    ): SeekRow {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(0, dp(6), 0, 0)

        val label = TextView(this)
        label.text = "$title: $value$unit"
        label.setTextColor(0xFFCCCCCC.toInt())
        label.textSize = 13f

        val bar = SeekBar(this)
        bar.max = hi - lo
        bar.progress = value - lo
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                val v = p + lo
                label.text = "$title: $v$unit"
                if (fromUser) onChange(v)
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        box.addView(label)
        box.addView(bar)
        return SeekRow(box) { v -> bar.progress = v - lo }
    }

    private fun swatchRow(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(6), 0, dp(6))
        for (c in palette) {
            val v = View(this)
            v.setOnClickListener {
                change(s.copy(color = c))
                refreshSwatches()
            }
            val lp = LinearLayout.LayoutParams(dp(36), dp(36))
            lp.setMargins(0, 0, dp(12), 0)
            row.addView(v, lp)
            swatches.add(Pair(v, c))
        }
        refreshSwatches()
        return row
    }

    private fun refreshSwatches() {
        for ((v, c) in swatches) {
            val d = GradientDrawable()
            d.shape = GradientDrawable.OVAL
            d.setColor(c)
            val selected = c == s.color
            d.setStroke(
                dp(if (selected) 3 else 1),
                if (selected) 0xFF4DA3FF.toInt() else 0x66FFFFFF
            )
            v.background = d
        }
    }

    private fun pickPhoto() {
        val i = Intent(Intent.ACTION_GET_CONTENT)
        i.type = "image/*"
        startActivityForResult(Intent.createChooser(i, "Choose a preview background"), REQ_PHOTO)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PHOTO || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            val bmp = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            if (bmp != null) {
                preview.photo = bmp
                preview.backdrop = 3
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Could not load that image", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyAndFinish() {
        SettingsStore.save(this, 0, s) // defaults for future widgets
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            SettingsStore.save(this, widgetId, s)
        } else {
            val mgr = AppWidgetManager.getInstance(this)
            val ids = mgr.getAppWidgetIds(ComponentName(this, ClockWidgetProvider::class.java))
            for (id in ids) SettingsStore.save(this, id, s)
        }
        ClockWidgetProvider.updateAll(this)
        ClockWidgetProvider.scheduleNext(this)

        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        } else {
            Toast.makeText(this, "Saved. Widgets updated.", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val REQ_PHOTO = 42
    }
}
