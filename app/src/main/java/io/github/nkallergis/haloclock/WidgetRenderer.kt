package io.github.nkallergis.haloclock

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue.COMPLEX_UNIT_DIP
import android.view.View
import android.widget.RemoteViews
import kotlin.math.roundToInt

object WidgetRenderer {
    /** Room left around the ring for the strongest glow, as a fraction of the widget's size. */
    private const val MAX_GLOW = 0.09f

    private fun glowMargin(style: Style) = if (style.showRing) MAX_GLOW * style.glow / 100 else 0f

    /** [size] is the widget's width and height in dp. */
    fun build(
        context: Context, style: Style, palette: Palette, battery: Battery, size: Float,
        opensAlarms: Boolean = true,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget)
        val density = context.resources.displayMetrics.density
        // The text shrinks along with the ring when a glow needs room.
        val diameter = size * (1 - 2 * glowMargin(style))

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

        visible(R.id.battery_row, style.battery.show)
        text(R.id.battery, style.battery, palette.battery)
        val percent = "${battery.percent}" + if (style.percentSign) "%" else ""
        views.setTextViewText(R.id.battery, Fonts.apply(percent, style.battery.font, style.battery.weight))
        views.setViewPadding(R.id.battery_row, 0, (diameter * style.gap / 100 * density).roundToInt(), 0, 0)

        visible(R.id.bolt, style.showBolt && battery.charging)
        views.setInt(R.id.bolt, "setColorFilter", palette.battery)
        val bolt = diameter * style.battery.size / 100
        views.setViewLayoutWidth(R.id.bolt, bolt, COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.bolt, bolt, COMPLEX_UNIT_DIP)

        val px = (size * density).roundToInt().coerceIn(1, 1000)
        views.setImageViewBitmap(R.id.ring, ring(px, style, palette, battery.percent))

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

    /** The disc, the ring and its glow, on a [size] px square bitmap. */
    fun ring(size: Int, style: Style, palette: Palette, percent: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val margin = size * glowMargin(style)
        val stroke = if (style.showRing) (size - 2 * margin) * style.thickness / 100 else 0f
        val center = size / 2f

        paint.color = palette.disc
        canvas.drawCircle(center, center, center - margin - stroke, paint)
        if (!style.showRing) return bitmap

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
        if (margin > 0) {
            // A blur fades out completely at about 1.7 times its radius.
            paint.maskFilter = BlurMaskFilter(margin / 1.7f, BlurMaskFilter.Blur.NORMAL)
            // A thin line all but vanishes when blurred, so draw it twice and at least as wide as the blur.
            paint.strokeWidth = maxOf(stroke, margin / 2)
            repeat(2) { arc(lit, start, left) }
            paint.maskFilter = null
            paint.strokeWidth = stroke
        }
        arc(palette.consumed, start, gap)
        arc(lit, start, left)
        return bitmap
    }
}
