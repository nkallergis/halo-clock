package io.github.nkallergis.haloclock

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import kotlin.math.roundToInt

/** Color picker: hue, saturation, brightness and opacity sliders kept in sync with a hex field. */
object ColorDialog {

    /** Calls [set] with the picked color, or null for "automatic". */
    fun show(context: Context, title: Int, initial: Int, alpha: Boolean, set: (Int?) -> Unit) {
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
