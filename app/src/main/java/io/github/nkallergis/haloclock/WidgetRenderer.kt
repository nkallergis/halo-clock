package io.github.nkallergis.haloclock

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.util.TypedValue.COMPLEX_UNIT_DIP
import android.view.View
import android.widget.RemoteViews
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object WidgetRenderer {
    /** Room left around the ring for the strongest glow, as a fraction of the widget's size. */
    private const val MAX_GLOW = 0.09f

    private fun glowMargin(style: Style) = if (style.showRing) MAX_GLOW * style.glow / 100 else 0f

    /** A bolt's height without the blank space around it in the drawable. */
    private const val BOLT_INK = 20f / 24

    /** In analog mode, the radius of a circle with the line around it, relative to the circle alone. */
    private const val OUTLINE = 1.16f

    /**
     * With the percentage hidden, the charging bolt sits on the ring at 12 o'clock instead. Not in
     * analog mode, where the circles would keep covering it: there it takes the percentage's place.
     */
    private fun boltOnRing(style: Style) = style.showBolt && !style.battery.show && !style.analog

    /**
     * Room around the ring as a fraction of the widget's size, for the glow and for the outer half
     * of the bolt or the analog circles. It doesn't depend on charging, so the ring keeps its size when the phone is plugged in.
     */
    private fun margin(style: Style): Float {
        val onRing = when {
            style.analog -> maxOf(style.hourSize, style.minuteSize) * OUTLINE
            boltOnRing(style) -> style.battery.size * BOLT_INK
            else -> return glowMargin(style)
        }
        val thickness = if (style.showRing) style.thickness else 0f
        val overhang = maxOf(0f, (onRing - thickness) / 100)
        return maxOf(glowMargin(style), overhang / 2 / (1 + overhang))
    }

    /** [size] is the widget's width and height in dp. */
    fun build(
        context: Context, savedStyle: Style, palette: Palette, battery: Battery, size: Float,
        opensAlarms: Boolean = true,
    ): RemoteViews {
        val style = savedStyle.shown()
        val views = RemoteViews(context.packageName, R.layout.widget)
        val density = context.resources.displayMetrics.density
        // The text shrinks along with the ring when something around it needs room.
        val diameter = size * (1 - 2 * margin(style))

        fun text(id: Int, t: TextStyle, color: Int) {
            views.setTextColor(id, color)
            views.setTextViewTextSize(id, COMPLEX_UNIT_DIP, diameter * t.size / 100)
        }
        fun visible(id: Int, show: Boolean) =
            views.setViewVisibility(id, if (show) View.VISIBLE else View.GONE)
        // Both formats, so it is 24-hour even if the phone is set to 12-hour.
        fun format(id: Int, pattern: String, t: TextStyle) {
            val format = Fonts.apply(pattern, t.font, t.weight)
            views.setCharSequence(id, "setFormat24Hour", format)
            views.setCharSequence(id, "setFormat12Hour", format)
        }

        visible(R.id.time, style.time.show)
        text(R.id.time, style.time, palette.time)
        format(R.id.time, if (style.leadingZero) "HH:mm" else "H:mm", style.time)

        visible(R.id.date, style.date.show)
        text(R.id.date, style.date, palette.date)
        format(R.id.date, style.dateFormat, style.date)

        val charging = style.showBolt && battery.charging
        visible(R.id.battery_row, style.battery.show || (style.analog && charging))
        visible(R.id.battery, style.battery.show)
        text(R.id.battery, style.battery, palette.battery)
        val percent = "${battery.percent}" + if (style.percentSign) "%" else ""
        views.setTextViewText(R.id.battery, Fonts.apply(percent, style.battery.font, style.battery.weight))
        // In analog mode, whatever is alone in the middle is exactly centered.
        val gap = if (style.analog && !style.date.show) 0f else style.gap
        views.setViewPadding(R.id.battery_row, 0, (diameter * gap / 100 * density).roundToInt(), 0, 0)

        val boltIcon = if (battery.fast) R.drawable.ic_bolt_double else R.drawable.ic_bolt
        visible(R.id.bolt, charging)
        views.setImageViewResource(R.id.bolt, boltIcon)
        views.setInt(R.id.bolt, "setColorFilter", palette.battery)
        // On its own in the middle, the bolt can be larger than next to the percentage.
        val bolt = diameter * style.battery.size / 100 * if (style.battery.show) 1f else 1.5f
        views.setViewLayoutWidth(R.id.bolt, bolt, COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.bolt, bolt, COMPLEX_UNIT_DIP)

        val px = (size * density).roundToInt().coerceIn(1, 1000)
        val ring = ring(
            px, style, palette, battery.percent,
            if (boltOnRing(style) && battery.charging) context.getDrawable(boltIcon) else null,
        )
        visible(R.id.ring, !style.analog)
        visible(R.id.analog, style.analog)
        if (style.analog) {
            // The launcher turns the hands by itself. It shrinks large images to fit but doesn't enlarge
            // small ones, so claim twice the size. Then the hands stay on the ring at any widget size.
            fun icon(bitmap: Bitmap): Icon {
                bitmap.density = context.resources.displayMetrics.densityDpi / 2
                return Icon.createWithBitmap(bitmap)
            }
            views.setIcon(R.id.analog, "setDial", icon(ring))
            views.setIcon(R.id.analog, "setHourHand", icon(hand(px, style, palette.hour, palette.outline, style.hourSize)))
            views.setIcon(R.id.analog, "setMinuteHand", icon(hand(px, style, palette.minute, palette.outline, style.minuteSize)))
        } else {
            views.setImageViewBitmap(R.id.ring, ring)
        }

        if (opensAlarms) views.setOnClickPendingIntent(
            R.id.root,
            PendingIntent.getActivity(
                context, 0,
                Intent(context, OpenAlarmsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        return views
    }

    /** The disc, the ring, its glow and maybe a [bolt] at 12 o'clock, on a [size] px square bitmap. */
    fun ring(size: Int, style: Style, palette: Palette, percent: Int, bolt: Drawable? = null): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val glow = size * glowMargin(style)
        val margin = size * margin(style)
        val stroke = if (style.showRing) (size - 2 * margin) * style.thickness / 100 else 0f
        val center = size / 2f

        paint.color = palette.disc
        canvas.drawCircle(center, center, center - margin - stroke, paint)
        if (style.analog) marks(canvas, size, stroke, margin, style, palette)
        if (bolt == null) {
            if (style.showRing) arcs(canvas, size, stroke, margin, glow, style, palette, percent)
            return bitmap
        }

        val height = (size - 2 * margin) * style.battery.size / 100
        val width = height * bolt.intrinsicWidth / bolt.intrinsicHeight
        val y = margin + stroke / 2
        // The ring goes on its own layer, so that a gap for the bolt can be cut out of it but not the disc.
        val layer = canvas.saveLayer(null, null)
        if (style.showRing) arcs(canvas, size, stroke, margin, glow, style, palette, percent)
        paint.blendMode = BlendMode.CLEAR
        canvas.drawOval(center - width * 0.55f, y - height * 0.7f, center + width * 0.55f, y + height * 0.7f, paint)
        canvas.restoreToCount(layer)

        bolt.setTint(palette.battery)
        bolt.setBounds(
            (center - width / 2).roundToInt(), (y - height / 2).roundToInt(),
            (center + width / 2).roundToInt(), (y + height / 2).roundToInt(),
        )
        bolt.draw(canvas)
        return bitmap
    }

    /** A "hand" for analog mode: just a circle, centered on the ring's line at 12 o'clock. */
    fun hand(size: Int, style: Style, color: Int, outline: Int, circle: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val margin = size * margin(style)
        val diameter = size - 2 * margin
        val y = margin + if (style.showRing) diameter * style.thickness / 200 else 0f
        val radius = diameter * circle / 200
        paint.color = outline
        canvas.drawCircle(size / 2f, y, radius * OUTLINE, paint)
        paint.color = color
        canvas.drawCircle(size / 2f, y, radius, paint)
        return bitmap
    }

    /** Dots for the hours, just inside the path of the circles. */
    private fun marks(canvas: Canvas, size: Int, stroke: Float, margin: Float, style: Style, palette: Palette) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = palette.marks
        val diameter = size - 2 * margin
        val circle = maxOf(style.hourSize, style.minuteSize) / 200
        val distance = (diameter - stroke) / 2 - diameter * (circle + 0.035f)
        for (i in 0 until style.hourMarks) {
            val hour = i * 12 / style.hourMarks
            val angle = Math.toRadians(hour * 30.0)
            canvas.drawCircle(
                size / 2f + distance * sin(angle).toFloat(), size / 2f - distance * cos(angle).toFloat(),
                diameter * if (hour % 3 == 0) 0.01f else 0.006f, paint,
            )
        }
    }

    private fun arcs(
        canvas: Canvas, size: Int, stroke: Float, margin: Float, glow: Float,
        style: Style, palette: Palette, percent: Int,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        val edge = margin + stroke / 2
        fun arc(color: Int, start: Float, sweep: Float) {
            paint.color = color
            canvas.drawArc(edge, edge, size - edge, size - edge, start, sweep, false, paint)
        }

        // Canvas angles start at 3 o'clock and grow clockwise.
        val start = style.startHour * 30f - 90f
        val gap = 360f * (100 - percent) / 100 * if (style.emptiesClockwise) 1 else -1
        val left = 360f * percent / 100 * if (style.emptiesClockwise) -1 else 1
        val lit = if (percent <= style.lowThreshold) palette.low else palette.remaining
        if (glow > 0) {
            // A blur fades out completely at about 1.7 times its radius.
            paint.maskFilter = BlurMaskFilter(glow / 1.7f, BlurMaskFilter.Blur.NORMAL)
            // A thin line all but vanishes when blurred, so draw it twice and at least as wide as the blur.
            paint.strokeWidth = maxOf(stroke, glow / 2)
            repeat(2) { arc(lit, start, left) }
            paint.maskFilter = null
            paint.strokeWidth = stroke
        }
        arc(palette.consumed, start, gap)
        arc(lit, start, left)
    }
}
