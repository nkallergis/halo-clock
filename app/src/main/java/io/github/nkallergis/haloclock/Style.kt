package io.github.nkallergis.haloclock

import android.content.Context
import androidx.core.content.edit

/** One line of text. [color] is null when it should follow the wallpaper. [size] is a % of the ring diameter. */
data class TextStyle(
    val show: Boolean = true,
    val color: Int? = null,
    val font: String = Fonts.DEFAULT,
    val weight: Int = 400,
    val size: Float,
)

/** Everything configurable. Colors are null when automatic, lengths are a % of the ring diameter. */
data class Style(
    val time: TextStyle = TextStyle(weight = 300, size = 29f),
    val leadingZero: Boolean = true,

    val date: TextStyle = TextStyle(size = 9f),
    val dateFormat: String = DATE_FORMATS.first(),

    val battery: TextStyle = TextStyle(size = 9f),
    val percentSign: Boolean = true,
    val gap: Float = 6f,
    val showBolt: Boolean = true,

    val showRing: Boolean = true,
    val remaining: Int? = null,
    val consumed: Int? = null,
    val low: Int? = null,
    val lowThreshold: Int = 20,
    val thickness: Float = 2.5f,
    /** 0 (off) to 100. */
    val glow: Int = 0,
    val emptiesClockwise: Boolean = false,
    val startHour: Int = 12,

    val disc: Int? = null,
    val discOpacity: Int = 25,
) {
    fun save(context: Context) = prefs(context).edit {
        clear()
        fun color(key: String, value: Int?) { if (value != null) putInt(key, value) }
        fun text(key: String, t: TextStyle) {
            putBoolean("$key.show", t.show)
            color("$key.color", t.color)
            putString("$key.font", t.font)
            putInt("$key.weight", t.weight)
            putFloat("$key.size", t.size)
        }
        text("time", time)
        text("date", date)
        text("battery", battery)
        putBoolean("leadingZero", leadingZero)
        putString("dateFormat", dateFormat)
        putBoolean("percentSign", percentSign)
        putFloat("gap", gap)
        putBoolean("showBolt", showBolt)
        putBoolean("showRing", showRing)
        color("remaining", remaining)
        color("consumed", consumed)
        color("low", low)
        putInt("lowThreshold", lowThreshold)
        putFloat("thickness", thickness)
        putInt("glow", glow)
        putBoolean("emptiesClockwise", emptiesClockwise)
        putInt("startHour", startHour)
        color("disc", disc)
        putInt("discOpacity", discOpacity)
    }

    companion object {
        val DATE_FORMATS = listOf(
            "EEE, MMM d", "EEE d MMM", "EEE d/M", "EEE dd/MM", "EEE d MMM yyyy",
            "EEE, MMM d, yyyy", "EEEE d MMMM", "EEE yyyy-MM-dd",
        )

        private fun prefs(context: Context) =
            context.getSharedPreferences("style", Context.MODE_PRIVATE)

        fun load(context: Context): Style {
            val p = prefs(context)
            val d = Style()
            fun color(key: String) = if (p.contains(key)) p.getInt(key, 0) else null
            fun text(key: String, t: TextStyle) = TextStyle(
                show = p.getBoolean("$key.show", t.show),
                color = color("$key.color"),
                font = p.getString("$key.font", null) ?: t.font,
                weight = p.getInt("$key.weight", t.weight),
                size = p.getFloat("$key.size", t.size),
            )
            return Style(
                time = text("time", d.time),
                leadingZero = p.getBoolean("leadingZero", d.leadingZero),
                date = text("date", d.date),
                dateFormat = p.getString("dateFormat", null) ?: d.dateFormat,
                battery = text("battery", d.battery),
                percentSign = p.getBoolean("percentSign", d.percentSign),
                gap = p.getFloat("gap", d.gap),
                showBolt = p.getBoolean("showBolt", d.showBolt),
                showRing = p.getBoolean("showRing", d.showRing),
                remaining = color("remaining"),
                consumed = color("consumed"),
                low = color("low"),
                lowThreshold = p.getInt("lowThreshold", d.lowThreshold),
                thickness = p.getFloat("thickness", d.thickness),
                glow = p.getInt("glow", d.glow),
                emptiesClockwise = p.getBoolean("emptiesClockwise", d.emptiesClockwise),
                startHour = p.getInt("startHour", d.startHour),
                disc = color("disc"),
                discOpacity = p.getInt("discOpacity", d.discOpacity),
            )
        }
    }
}
