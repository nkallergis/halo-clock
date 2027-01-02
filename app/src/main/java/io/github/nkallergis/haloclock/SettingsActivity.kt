package io.github.nkallergis.haloclock

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.slider.TickVisibilityMode
import java.util.Date
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import com.google.android.material.R as M

/** Live preview over the real wallpaper, with every style option below it. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var style: Style
    private lateinit var preview: FrameLayout
    private lateinit var options: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var wallpaper: Wallpaper
    private var previewLevel: Int? = null

    /** Kept so that several colors can be picked from the same image. */
    private var image: Bitmap? = null
    private var onPicked: ((Int) -> Unit)? = null
    private val imagePicker = registerForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) openImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        style = Style.load(this)
        wallpaper = Wallpaper.read(this)

        preview = FrameLayout(this)
        options = column()
        scroll = ScrollView(this).apply {
            clipToPadding = false
            background = GradientDrawable().apply {
                setColor(themeColor(M.attr.colorSurface))
                cornerRadii = floatArrayOf(24.dpf, 24.dpf, 24.dpf, 24.dpf, 0f, 0f, 0f, 0f)
            }
            clipToOutline = true
            addView(options)
        }
        val root = column().apply {
            addView(preview, LinearLayout.LayoutParams(MATCH_PARENT, (PREVIEW_SIZE + 32).dp))
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            scroll.updatePadding(bottom = bars.bottom)
            insets
        }
        setContentView(root)
        rebuild()
    }

    override fun onResume() {
        super.onResume()
        wallpaper = Wallpaper.read(this)
        rebuild()
    }

    override fun onPause() {
        super.onPause()
        HaloWidget.refresh(this)
    }

    private fun change(newStyle: Style) {
        style = newStyle
        style.save(this)
        updatePreview()
    }

    private fun updatePreview() {
        val real = Battery.read(this)
        val battery = previewLevel?.let { real.copy(percent = it) } ?: real
        val views = WidgetRenderer.build(
            this, style, palette(), battery, PREVIEW_SIZE.toFloat(), opensAlarms = false,
        )
        // The app context, because AppCompat replaces the views this activity inflates with ones
        // that RemoteViews rejects.
        val current = preview.getChildAt(0)
        if (current != null) views.reapply(applicationContext, current) else preview.addView(
            views.apply(applicationContext, preview),
            FrameLayout.LayoutParams(PREVIEW_SIZE.dp, PREVIEW_SIZE.dp, Gravity.CENTER),
        )
    }

    private fun pickFromImage(picked: (Int) -> Unit) {
        onPicked = picked
        if (image == null) chooseImage() else showEyedropper()
    }

    private fun chooseImage() = imagePicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))

    private fun openImage(uri: Uri) = thread {
        val decoded = runCatching { Eyedropper.decode(this, uri) }.getOrNull()
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            if (decoded == null) {
                Toast.makeText(this, R.string.image_error, Toast.LENGTH_SHORT).show()
            } else {
                image = decoded
                showEyedropper()
            }
        }
    }

    private fun showEyedropper() {
        val picked = onPicked ?: return // The color dialog is gone, e.g. after a rotation.
        Eyedropper.show(this, image ?: return, ::chooseImage, picked)
    }

    private fun palette() = Palette.resolve(style, wallpaper)

    /** Recreates the option rows, for when a change affects which rows exist or what they say. */
    private fun rebuild() {
        updatePreview()
        options.removeAllViews()
        options.setPadding(20.dp, 12.dp, 20.dp, 24.dp)

        if (HaloWidget.ids(this).isEmpty()) {
            button(R.string.add_widget, tonal = false) {
                AppWidgetManager.getInstance(this)
                    .requestPinAppWidget(ComponentName(this, HaloWidget::class.java), null, null)
            }
            options.addView(label(getString(R.string.add_widget_help), M.attr.textAppearanceBodySmall))
        }

        modeSwitch()
        if (style.analog) {
            header(R.string.section_circles)
            color(R.string.hour_color, style.hour, { palette().hour }) { change(style.copy(hour = it)) }
            slider(R.string.hour_size, style.hourSize, 6f..18f, 0.5f) { change(style.copy(hourSize = it)) }
            color(R.string.minute_color, style.minute, { palette().minute }) { change(style.copy(minute = it)) }
            slider(R.string.minute_size, style.minuteSize, 4f..14f, 0.5f) { change(style.copy(minuteSize = it)) }
            choice(R.string.hour_marks, listOf(0, 4, 12), style.hourMarks, {
                getString(when (it) { 0 -> R.string.marks_none; 4 -> R.string.marks_quarters; else -> R.string.marks_all })
            }) { change(style.copy(hourMarks = it)) }
        } else {
            header(R.string.section_time)
            textRows(style.time, { palette().time }, 10f..40f) { change(style.copy(time = it)) }
            switch(R.string.leading_zero, style.leadingZero) { change(style.copy(leadingZero = it)) }
        }

        header(R.string.section_date)
        textRows(style.shown().date, { palette().date }, 4f..20f) { change(style.withDate(it)) }
        val now = Date()
        choice(
            R.string.format, Style.DATE_FORMATS, style.dateFormat, { DateFormat.format(it, now).toString() },
        ) { change(style.copy(dateFormat = it)) }

        header(R.string.section_battery)
        textRows(style.shown().battery, { palette().battery }, 4f..20f) { change(style.withBattery(it)) }
        slider(R.string.gap_above, style.gap, 0f..20f, 0.5f) { change(style.copy(gap = it)) }
        switch(R.string.percent_sign, style.percentSign) { change(style.copy(percentSign = it)) }
        switch(R.string.show_bolt, style.showBolt) { change(style.copy(showBolt = it)) }

        header(R.string.section_ring)
        switch(R.string.show, style.showRing) { change(style.copy(showRing = it)) }
        color(R.string.remaining, style.remaining, { palette().remaining }) { change(style.copy(remaining = it)) }
        color(R.string.consumed, style.consumed, { palette().consumed }) { change(style.copy(consumed = it)) }
        slider(R.string.fade_from, style.fadeFrom.toFloat(), 0f..100f, 1f) {
            change(style.copy(fadeFrom = it.roundToInt()))
        }
        switch(R.string.via_halfway, style.viaHalfway) { change(style.copy(viaHalfway = it)); rebuild() }
        if (style.viaHalfway) color(R.string.halfway_color, style.halfway, { palette().halfway }, auto = R.string.orange) {
            change(style.copy(halfway = it))
        }
        color(R.string.low_color, style.low, { palette().low }) { change(style.copy(low = it)) }
        slider(R.string.low_threshold, style.lowThreshold.toFloat(), 0f..50f, 1f) {
            change(style.copy(lowThreshold = it.roundToInt()))
        }
        slider(R.string.thickness, style.thickness, 0.5f..10f, 0.5f) { change(style.copy(thickness = it)) }
        slider(R.string.glow, style.glow.toFloat(), 0f..100f, 5f) { change(style.copy(glow = it.roundToInt())) }
        choice(R.string.direction, listOf(false, true), style.emptiesClockwise, {
            getString(if (it) R.string.clockwise else R.string.anticlockwise)
        }) { change(style.copy(emptiesClockwise = it)) }
        choice(R.string.start_point, listOf(12, 3, 6, 9), style.startHour, { "$it o'clock" }) {
            change(style.copy(startHour = it))
        }
        slider(
            R.string.preview_level, (previewLevel ?: Battery.read(this).percent).toFloat(), 0f..100f, 1f,
        ) {
            previewLevel = it.roundToInt()
            updatePreview()
        }

        header(R.string.section_background)
        color(R.string.color, style.disc, { palette().disc or OPAQUE }, alpha = false) {
            change(style.copy(disc = it))
        }
        slider(R.string.opacity, style.discOpacity.toFloat(), 0f..100f, 1f) {
            change(style.copy(discOpacity = it.roundToInt()))
        }

        button(R.string.reset, tonal = true) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.reset_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok) { _, _ ->
                    previewLevel = null
                    change(Style())
                    rebuild()
                }
                .show()
        }
    }

    private fun textRows(
        initial: TextStyle, shown: () -> Int, sizes: ClosedFloatingPointRange<Float>, set: (TextStyle) -> Unit,
    ) {
        var t = initial
        fun update(new: TextStyle) { t = new; set(new) }
        switch(R.string.show, t.show) { update(t.copy(show = it)) }
        color(R.string.color, t.color, shown) { update(t.copy(color = it)) }
        choice(R.string.font, Fonts.available(), t.font, { Fonts.apply(it, it, 400) }) {
            update(t.copy(font = it, weight = Fonts.nearestWeight(it, t.weight)))
        }
        val weights = Fonts.weightsOf(t.font)
        choice(R.string.weight, weights, Fonts.nearestWeight(t.font, t.weight), {
            Fonts.apply(Fonts.WEIGHTS.getValue(it), t.font, it)
        }) { update(t.copy(weight = it)) }
        slider(R.string.size, t.size, sizes, 0.5f) { update(t.copy(size = it)) }
    }

    // Row builders. Each adds itself to [options].

    private fun modeSwitch() {
        val group = MaterialButtonToggleGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        for (analog in listOf(false, true)) {
            val button = MaterialButton(this, null, M.attr.materialButtonOutlinedStyle).apply {
                id = View.generateViewId()
                setText(if (analog) R.string.analog else R.string.digital)
            }
            group.addView(button, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            if (style.analog == analog) group.check(button.id)
            button.setOnClickListener {
                if (style.analog != analog) {
                    change(style.copy(analog = analog))
                    rebuild()
                }
            }
        }
        options.addView(group, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 8.dp })
    }

    private fun header(title: Int) {
        options.addView(label(getString(title), M.attr.textAppearanceTitleMedium).apply {
            setTextColor(themeColor(androidx.appcompat.R.attr.colorPrimary))
            setPadding(0, 24.dp, 0, 4.dp)
            ViewCompat.setAccessibilityHeading(this, true)
        })
    }

    private fun switch(title: Int, value: Boolean, set: (Boolean) -> Unit) {
        options.addView(MaterialSwitch(this).apply {
            setText(title)
            setTextAppearance(textAppearance(M.attr.textAppearanceBodyLarge))
            minHeight = 52.dp
            isChecked = value
            setOnCheckedChangeListener { _, checked -> set(checked) }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun slider(
        title: Int, value: Float, range: ClosedFloatingPointRange<Float>, step: Float, set: (Float) -> Unit,
    ) {
        fun text(v: Float) = "$v".removeSuffix(".0") + "%"
        val shown = label(text(value), M.attr.textAppearanceBodyMedium)
        options.addView(row(getString(title), shown).apply { minimumHeight = 32.dp })
        options.addView(Slider(this).apply {
            valueFrom = range.start
            valueTo = range.endInclusive
            stepSize = step
            tickVisibilityMode = TickVisibilityMode.TICK_VISIBILITY_HIDDEN
            this.value = value.coerceIn(range)
            contentDescription = getString(title)
            setLabelFormatter(::text)
            addOnChangeListener { _, v, _ -> shown.text = text(v); set(v) }
        })
    }

    private fun <T> choice(
        title: Int, values: List<T>, selected: T, name: (T) -> CharSequence, set: (T) -> Unit,
    ) {
        options.addView(row(getString(title), label(name(selected), M.attr.textAppearanceBodyMedium)).apply {
            clickable {
                MaterialAlertDialogBuilder(this@SettingsActivity)
                    .setTitle(title)
                    .setSingleChoiceItems(
                        values.map(name).toTypedArray(), values.indexOf(selected),
                    ) { dialog, which ->
                        dialog.dismiss()
                        set(values[which])
                        rebuild()
                    }
                    .show()
            }
        })
    }

    private fun color(
        title: Int, value: Int?, shown: () -> Int, alpha: Boolean = true, auto: Int = R.string.from_wallpaper,
        set: (Int?) -> Unit,
    ) {
        val end = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            val text = if (value == null) getString(auto) else ColorDialog.toHex(value)
            addView(label(text, M.attr.textAppearanceBodyMedium))
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(shown())
                    setStroke(1.dp, themeColor(M.attr.colorOutline))
                }
            }, LinearLayout.LayoutParams(28.dp, 28.dp).apply { marginStart = 12.dp })
        }
        options.addView(row(getString(title), end).apply {
            clickable {
                ColorDialog.show(this@SettingsActivity, title, shown(), alpha, wallpaper.prominent, ::pickFromImage) { set(it); rebuild() }
            }
        })
    }

    private fun button(title: Int, tonal: Boolean, action: () -> Unit) {
        val attr = if (tonal) M.attr.materialButtonTonalStyle else M.attr.materialButtonStyle
        options.addView(MaterialButton(this, null, attr).apply {
            setText(title)
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 16.dp })
    }

    private fun row(title: String, end: View) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = 52.dp
        addView(
            label(title, M.attr.textAppearanceBodyLarge),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = 12.dp },
        )
        addView(end)
    }

    private fun View.clickable(action: () -> Unit) {
        val ripple = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        setBackgroundResource(ripple.resourceId)
        setOnClickListener { action() }
    }

    private fun label(text: CharSequence, appearance: Int) = TextView(this).apply {
        this.text = text
        setTextAppearance(textAppearance(appearance))
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun textAppearance(attr: Int) =
        android.util.TypedValue().also { theme.resolveAttribute(attr, it, true) }.resourceId

    private fun themeColor(attr: Int) = MaterialColors.getColor(this, attr, 0)

    private val Int.dpf get() = this * resources.displayMetrics.density
    private val Int.dp get() = dpf.roundToInt()

    private companion object {
        const val PREVIEW_SIZE = 200
        const val OPAQUE = 0xFF shl 24
    }
}
