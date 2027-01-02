package io.github.nkallergis.haloclock

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.os.Parcel
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.alpha
import kotlin.math.abs
import kotlin.math.roundToInt

private fun lab(color: Int) = DoubleArray(3).also { ColorUtils.colorToLAB(color, it) }

/**
 * What we know about the wallpaper: its dominant color, its most colorful one, and its most prominent
 * ones, which are empty if the wallpaper doesn't report any.
 */
data class Wallpaper(val dominant: Int, val accent: Int, val prominent: List<Int> = emptyList()) {
    companion object {
        private const val MAX_PROMINENT = 10
        private const val MIN_PROMINENT = 5

        fun read(context: Context): Wallpaper {
            val colors = runCatching {
                WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            }.getOrNull()
            // Some live wallpapers report nothing; use the system's own wallpaper-derived palette.
            return colors?.let(::from) ?: Wallpaper(
                context.getColor(android.R.color.system_neutral1_800),
                context.getColor(android.R.color.system_accent1_500),
            )
        }

        fun from(colors: WallpaperColors): Wallpaper {
            val all = listOfNotNull(colors.primaryColor, colors.secondaryColor, colors.tertiaryColor)
                .map { it.toArgb() }
            return Wallpaper(all.first(), all.maxBy(::chroma), prominent(all, population(colors)))
        }

        /** [main] colors first, then the most common and colorful others, leaving out near-duplicates. */
        fun prominent(main: List<Int>, population: Map<Int, Int>): List<Int> {
            val ranked = main + population.entries
                .sortedByDescending { (color, count) -> count * (32.0 + chroma(color)) }.map { it.key }
            val result = mutableListOf<Int>()
            // Wallpapers with few distinct colors get a second pass that accepts closer shades.
            for ((distance, limit) in listOf(14.0 to MAX_PROMINENT, 6.0 to MIN_PROMINENT)) {
                for (color in ranked) {
                    if (result.size >= limit) break
                    if (result.all { distance(it, color) >= distance }) result += color
                }
            }
            return result
        }

        /**
         * Every color Android found in the wallpaper, with how common it is. There is no public getter
         * for these, but they are part of the parcel. Empty if a phone's parcel looks different.
         */
        private fun population(colors: WallpaperColors): Map<Int, Int> {
            val parcel = Parcel.obtain()
            return try {
                colors.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                repeat(parcel.readInt().also { check(it in 1..256) }) { parcel.readInt() }
                val count = parcel.readInt()
                // What remains is a color and a count for each, and then the hints.
                check(count >= 0 && parcel.dataAvail() == (count * 2 + 1) * Int.SIZE_BYTES)
                (0 until count).associate { (parcel.readInt() or (0xFF shl 24)) to parcel.readInt() }
            } catch (_: RuntimeException) {
                emptyMap()
            } finally {
                parcel.recycle()
            }
        }

        private fun distance(a: Int, b: Int) = ColorUtils.distanceEuclidean(lab(a), lab(b))

        private fun chroma(color: Int) =
            maxOf(Color.red(color), Color.green(color), Color.blue(color)) -
                minOf(Color.red(color), Color.green(color), Color.blue(color))
    }
}

/** Final colors: the user's own where set, otherwise derived from the wallpaper. */
data class Palette(
    val time: Int, val date: Int, val battery: Int,
    val remaining: Int, val consumed: Int, val halfway: Int, val low: Int,
    /** Includes the opacity. */
    val disc: Int,
    /** For analog mode: the circles, the line around them and the hour marks. */
    val hour: Int, val minute: Int, val outline: Int, val marks: Int,
) {
    /** The color of the ring's remaining part, which changes gradually as the battery gets low. */
    fun ring(style: Style, percent: Int): Int {
        if (percent <= style.lowThreshold) return low
        if (percent >= style.fadeFrom || style.lowThreshold == 0) return remaining
        val t = (style.fadeFrom - percent).toFloat() / (style.fadeFrom - style.lowThreshold)
        return when {
            !style.viaHalfway -> blend(remaining, low, t)
            t < 0.5f -> blend(remaining, halfway, t * 2)
            else -> blend(halfway, low, t * 2 - 1)
        }
    }

    companion object {
        /** LAB keeps the steps even and the colors in between clean, but leaves out the opacity. */
        private fun blend(from: Int, to: Int, t: Float): Int {
            val lab = lab(from)
            ColorUtils.blendLAB(lab, lab(to), t.toDouble(), lab)
            return ColorUtils.setAlphaComponent(
                ColorUtils.LABToColor(lab[0], lab[1], lab[2]), (from.alpha + (to.alpha - from.alpha) * t).roundToInt(),
            )
        }

        /** Relative luminance above which dark text reads better than light text. */
        private const val LIGHT = 0.36

        fun resolve(style: Style, wallpaper: Wallpaper): Palette {
            val hsl = FloatArray(3).also { ColorUtils.colorToHSL(wallpaper.accent, it) }
            val hue = hsl[0]
            // The hue of a near-gray wallpaper is noise, so stay gray.
            val gray = hsl[1] < 0.08f || hsl[2] < 0.03f || hsl[2] > 0.97f
            fun tint(saturation: Float, lightness: Float) =
                ColorUtils.HSLToColor(floatArrayOf(hue, if (gray) 0f else saturation, lightness))

            val wallpaperIsLight = ColorUtils.calculateLuminance(wallpaper.dominant) > LIGHT
            val discBase = style.disc ?: if (wallpaperIsLight) tint(0.4f, 0.95f) else tint(0.4f, 0.09f)
            val disc = ColorUtils.setAlphaComponent(discBase, style.discOpacity * 255 / 100)

            // What the text and ring are really seen against.
            val behind = ColorUtils.compositeColors(disc, ColorUtils.setAlphaComponent(wallpaper.dominant, 255))
            val light = ColorUtils.calculateLuminance(behind) > LIGHT

            val strong = if (light) tint(0.3f, 0.10f) else tint(0.3f, 0.97f)
            val soft = if (light) tint(0.25f, 0.20f) else tint(0.25f, 0.88f)
            val accent = readable(tint(hsl[1].coerceIn(0.35f, 0.85f), if (light) 0.42f else 0.66f), behind, light)
            // Red means low battery, unless the ring is already reddish.
            val reddish = !gray && minOf(hue, 360 - hue) < 25
            val warning = readable(
                ColorUtils.HSLToColor(floatArrayOf(if (reddish) 45f else 4f, 0.95f, if (light) 0.42f else 0.64f)),
                behind, light,
            )
            val orange = readable(ColorUtils.HSLToColor(floatArrayOf(33f, 0.8f, if (light) 0.42f else 0.54f)), behind, light)
            val remaining = style.remaining ?: accent
            return Palette(
                time = style.time.color ?: strong,
                date = style.date.color ?: soft,
                battery = style.battery.color ?: soft,
                remaining = remaining,
                consumed = style.consumed ?: ColorUtils.setAlphaComponent(remaining, 0x48),
                halfway = style.halfway ?: orange,
                low = style.low ?: warning,
                disc = disc,
                hour = style.hour ?: strong,
                minute = style.minute ?: remaining,
                outline = behind,
                marks = ColorUtils.setAlphaComponent(soft, 0xBF),
            )
        }

        /** Darkens or lightens [color] until it stands out (3:1) against [behind]. */
        private fun readable(color: Int, behind: Int, darken: Boolean): Int {
            val hsl = FloatArray(3).also { ColorUtils.colorToHSL(color, it) }
            var result = color
            while (ColorUtils.calculateContrast(result, behind) < 3.0 && abs(hsl[2] - 0.5f) < 0.47f) {
                hsl[2] += if (darken) -0.03f else 0.03f
                result = ColorUtils.HSLToColor(hsl)
            }
            return result
        }
    }
}
