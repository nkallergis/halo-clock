package io.github.nkallergis.haloclock

import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan

/**
 * Fonts built into Android. Widgets are drawn by the launcher, which refuses to load fonts bundled
 * with other apps, so these are the only ones that work with a clock that ticks by itself.
 */
object Fonts {
    const val DEFAULT = "Sans"

    val WEIGHTS = linkedMapOf(
        100 to "Thin", 300 to "Light", 400 to "Regular", 500 to "Medium", 700 to "Bold", 900 to "Black",
    )

    /** Font name to its system family per weight. Bold falls back to the regular family, emboldened. */
    private val families = linkedMapOf(
        DEFAULT to mapOf(
            100 to "sans-serif-thin", 300 to "sans-serif-light", 400 to "sans-serif",
            500 to "sans-serif-medium", 900 to "sans-serif-black",
        ),
        "Condensed" to mapOf(
            300 to "sans-serif-condensed-light", 400 to "sans-serif-condensed",
            500 to "sans-serif-condensed-medium",
        ),
        "Serif" to mapOf(400 to "serif"),
        "Monospace" to mapOf(400 to "monospace"),
        "Serif monospace" to mapOf(400 to "serif-monospace"),
        "Small caps" to mapOf(400 to "sans-serif-smallcaps"),
        "Casual" to mapOf(400 to "casual"),
        "Handwriting" to mapOf(400 to "cursive"),
    )

    /** Only the fonts this phone really has; unknown families silently resolve to the default one. */
    fun available(): List<String> = families.keys.filter {
        it == DEFAULT || Typeface.create(families.getValue(it)[400], Typeface.NORMAL) != Typeface.DEFAULT
    }

    fun weightsOf(font: String): List<Int> =
        ((families[font] ?: families.getValue(DEFAULT)).keys + 700).sorted()

    fun nearestWeight(font: String, weight: Int): Int =
        weightsOf(font).minBy { kotlin.math.abs(it - weight) }

    /** [text] may also be a date pattern: TextClock keeps the spans when it formats. */
    fun apply(text: String, font: String, weight: Int): CharSequence {
        val map = families[font] ?: families.getValue(DEFAULT)
        val w = nearestWeight(font, weight)
        return SpannableString(text).apply {
            setSpan(TypefaceSpan(map[w] ?: map.getValue(400)), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            if (w == 700) setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
    }
}
