package io.github.nkallergis.haloclock

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import kotlin.math.roundToInt
import com.google.android.material.R as M

/** Color picker: hue, saturation, brightness and opacity sliders kept in sync with a hex field. */
object ColorDialog {
    private const val SWATCHES_PER_ROW = 5

    /**
     * Calls [set] with the picked color, or null for "automatic". [suggestions] are offered as
     * one-tap swatches. [pickFromImage] lets the user pick a
     * color from an image and passes it to its argument.
     */
    fun show(
        context: Context, title: Int, initial: Int, alpha: Boolean, suggestions: List<Int>,
        pickFromImage: ((Int) -> Unit) -> Unit, set: (Int?) -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        var color = initial
        var syncing = false
        val swatch = GradientDrawable().apply { cornerRadius = 12 * density }
        val hex = EditText(context).apply {
            hint = context.getString(R.string.hex)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine()
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), 0)
            addView(View(context).apply { background = swatch }, LinearLayout.LayoutParams(MATCH_PARENT, dp(48)))
        }
        val swatches = suggestions.map { suggestion ->
            View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(suggestion)
                    setStroke(dp(1), MaterialColors.getColor(context, M.attr.colorOutline, Color.GRAY))
                }
                contentDescription = toHex(suggestion)
                tag = suggestion
            }
        }
        if (swatches.isNotEmpty()) {
            content.addView(TextView(context).apply {
                setText(R.string.wallpaper_colors)
                setPadding(0, dp(12), 0, dp(4))
            })
            for (row in swatches.chunked(SWATCHES_PER_ROW)) {
                content.addView(LinearLayout(context).apply {
                    for (view in row) addView(FrameLayout(context).apply {
                        addView(view, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
                    }, LinearLayout.LayoutParams(0, dp(48), 1f))
                    // Keeps a short last row aligned with the one above.
                    if (row.size < SWATCHES_PER_ROW) {
                        addView(Space(context), LinearLayout.LayoutParams(0, 0, (SWATCHES_PER_ROW - row.size).toFloat()))
                    }
                })
            }
        }
        val fromImage = MaterialButton(context, null, M.attr.materialButtonTonalStyle).apply {
            setText(R.string.pick_from_image)
        }
        content.addView(fromImage, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        content.addView(TextView(context).apply { setText(R.string.pick_help) })
        fun slider(label: Int, max: Float): Slider {
            content.addView(TextView(context).apply { setText(label); setPadding(0, dp(12), 0, 0) })
            return Slider(context).apply {
                valueTo = max
                contentDescription = context.getString(label)
                setLabelFormatter { it.roundToInt().toString() }
                content.addView(this)
            }
        }
        val hue = slider(R.string.hue, 360f)
        val saturation = slider(R.string.saturation, 100f)
        val brightness = slider(R.string.brightness, 100f)
        val opacity = if (alpha) slider(R.string.opacity, 100f) else null
        content.addView(hex)

        fun showColor(fromSliders: Boolean, fromText: Boolean) {
            syncing = true
            swatch.setColor(color)
            if (!fromSliders) {
                val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
                hue.value = hsv[0].coerceIn(0f, 360f)
                saturation.value = (hsv[1] * 100).coerceIn(0f, 100f)
                brightness.value = (hsv[2] * 100).coerceIn(0f, 100f)
                opacity?.value = Color.alpha(color) * 100f / 255
            }
            if (!fromText) hex.setText(toHex(color))
            hex.error = null
            syncing = false
        }
        for (slider in listOfNotNull(hue, saturation, brightness, opacity)) {
            slider.addOnChangeListener { _, _, _ ->
                if (!syncing) {
                    color = Color.HSVToColor(
                        ((opacity?.value ?: 100f) * 2.55f).roundToInt(),
                        floatArrayOf(hue.value, saturation.value / 100, brightness.value / 100),
                    )
                    showColor(fromSliders = true, fromText = false)
                }
            }
        }
        hex.doAfterTextChanged {
            if (!syncing) {
                val parsed = parseHex(it.toString(), alpha)
                if (parsed == null) hex.error = context.getString(R.string.hex_error) else {
                    color = parsed
                    showColor(fromSliders = false, fromText = true)
                }
            }
        }
        fun choose(chosen: Int) {
            color = chosen
            showColor(fromSliders = false, fromText = false)
        }
        for (view in swatches) view.setOnClickListener { choose(it.tag as Int) }
        fromImage.setOnClickListener { pickFromImage(::choose) }
        showColor(fromSliders = false, fromText = false)

        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(ScrollView(context).apply { addView(content) })
            .setNeutralButton(R.string.automatic) { _, _ -> set(null) }
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ok) { _, _ -> set(color) }
            .show()
    }

    fun toHex(color: Int) =
        if (Color.alpha(color) == 255) "#%06X".format(color and 0xFFFFFF) else "#%08X".format(color)

    /** Null if [text] isn't RRGGBB or AARRGGBB, with or without a #. */
    fun parseHex(text: String, alpha: Boolean): Int? {
        val digits = text.trim().removePrefix("#")
        if (!digits.matches(Regex("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))) return null
        val value = digits.toLong(16).toInt()
        return if (digits.length == 6 || !alpha) value or (0xFF shl 24) else value
    }
}
