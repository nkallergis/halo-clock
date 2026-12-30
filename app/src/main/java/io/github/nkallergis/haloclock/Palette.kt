package io.github.nkallergis.haloclock

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlin.math.abs

/** What we know about the wallpaper: its dominant color and its most colorful one. */
data class Wallpaper(val dominant: Int, val accent: Int) {
    companion object {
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
            return Wallpaper(all.first(), all.maxBy(::chroma))
        }

        private fun chroma(color: Int) =
            maxOf(Color.red(color), Color.green(color), Color.blue(color)) -
                minOf(Color.red(color), Color.green(color), Color.blue(color))
    }
}

/** Final colors: the user's own where set, otherwise derived from the wallpaper. */
data class Palette(
    val time: Int, val date: Int, val battery: Int,
    val remaining: Int, val consumed: Int, val low: Int,
    /** Includes the opacity. */
    val disc: Int,
) {
    companion object {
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
            val remaining = style.remaining ?: accent
            return Palette(
                time = style.time.color ?: strong,
                date = style.date.color ?: soft,
                battery = style.battery.color ?: soft,
                remaining = remaining,
                consumed = style.consumed ?: ColorUtils.setAlphaComponent(remaining, 0x48),
                low = style.low ?: warning,
                disc = disc,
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
