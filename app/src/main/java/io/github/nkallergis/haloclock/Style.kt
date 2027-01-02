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

/** What analog mode sets separately for a line of text. The rest is shared with digital mode. */
data class AnalogText(val show: Boolean, val size: Float)

/** Everything configurable. Colors are null when automatic, lengths are a % of the ring diameter. */
data class Style(
    /** Shows the time as two circles orbiting on the ring instead of as digits. */
    val analog: Boolean = false,
    val hour: Int? = null,
    val minute: Int? = null,
    val hourSize: Float = 11f,
    val minuteSize: Float = 7f,
    /** 0, 4 or 12. */
    val hourMarks: Int = 12,
    val analogDate: AnalogText = AnalogText(show = false, size = 9f),
    val analogBattery: AnalogText = AnalogText(show = true, size = 15f),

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
    /** 0 means the ring never changes color. */
    val lowThreshold: Int = 20,
    /** The level where the ring starts changing to the low color. At or below [lowThreshold], it changes at once. */
    val fadeFrom: Int = 40,
    /** Whether the ring passes through the [halfway] color on its way to the low one. */
    val viaHalfway: Boolean = true,
    val halfway: Int? = null,
    val thickness: Float = 2.5f,
    /** 0 (off) to 100. */
    val glow: Int = 0,
    val emptiesClockwise: Boolean = false,
    val startHour: Int = 12,

    val disc: Int? = null,
    val discOpacity: Int = 25,
) {
    /** This style with the text as it is in the current mode. */
    fun shown() = if (!analog) this else copy(
        time = time.copy(show = false),
        date = date.copy(show = analogDate.show, size = analogDate.size),
        battery = battery.copy(show = analogBattery.show, size = analogBattery.size),
    )

    /** Changes the date's text in the current mode. */
    fun withDate(t: TextStyle) = if (!analog) copy(date = t) else copy(
        date = t.copy(show = date.show, size = date.size), analogDate = AnalogText(t.show, t.size),
    )

    /** Changes the percentage's text in the current mode. */
    fun withBattery(t: TextStyle) = if (!analog) copy(battery = t) else copy(
        battery = t.copy(show = battery.show, size = battery.size), analogBattery = AnalogText(t.show, t.size),
    )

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
        fun text(key: String, t: AnalogText) {
            putBoolean("$key.show", t.show)
            putFloat("$key.size", t.size)
        }
        putBoolean("analog", analog)
        color("hour", hour)
        color("minute", minute)
        putFloat("hourSize", hourSize)
        putFloat("minuteSize", minuteSize)
        putInt("hourMarks", hourMarks)
        text("analogDate", analogDate)
        text("analogBattery", analogBattery)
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
        putInt("fadeFrom", fadeFrom)
        putBoolean("viaHalfway", viaHalfway)
        color("halfway", halfway)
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
            fun text(key: String, t: AnalogText) =
                AnalogText(p.getBoolean("$key.show", t.show), p.getFloat("$key.size", t.size))
            return Style(
                analog = p.getBoolean("analog", d.analog),
                hour = color("hour"),
                minute = color("minute"),
                hourSize = p.getFloat("hourSize", d.hourSize),
                minuteSize = p.getFloat("minuteSize", d.minuteSize),
                hourMarks = p.getInt("hourMarks", d.hourMarks),
                analogDate = text("analogDate", d.analogDate),
                analogBattery = text("analogBattery", d.analogBattery),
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
                fadeFrom = p.getInt("fadeFrom", d.fadeFrom),
                viaHalfway = p.getBoolean("viaHalfway", d.viaHalfway),
                halfway = color("halfway"),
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
