package io.github.nkallergis.haloclock

import android.app.WallpaperColors
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Parcel
import android.text.Spanned
import android.text.style.TypefaceSpan
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextClock
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w393dp-h873dp-xxhdpi")
class WidgetTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private val wallpapers = mapOf(
        "ocean" to Wallpaper(0xFF1E6FD0.toInt(), 0xFF1E6FD0.toInt()),
        "night" to Wallpaper(0xFF0B0D12.toInt(), 0xFF3B4A7A.toInt()),
        "sand" to Wallpaper(0xFFEAD9B8.toInt(), 0xFFC98A3A.toInt()),
        "red" to Wallpaper(0xFF7A1420.toInt(), 0xFFD0303F.toInt()),
        "white" to Wallpaper(0xFFF5F5F5.toInt(), 0xFFF5F5F5.toInt()),
        "midgreen" to Wallpaper(0xFF6FA06A.toInt(), 0xFF4F9A48.toInt()),
    )

    /** Goes through a Parcel, as it does on its way to the launcher. */
    private fun inflate(style: Style, w: Wallpaper, battery: Battery, dp: Int = 200): View {
        val sent = WidgetRenderer.build(context, style, Palette.resolve(style, w), battery, dp.toFloat())
        val parcel = Parcel.obtain()
        sent.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val received = RemoteViews.CREATOR.createFromParcel(parcel)
        val px = (dp * context.resources.displayMetrics.density).toInt()
        // On a screen, because the analog clock doesn't read the time before that.
        val screen = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val parent = FrameLayout(screen).also(screen::setContentView)
        return received.apply(context, parent).apply {
            parent.addView(this)
            measure(MeasureSpec.makeMeasureSpec(px, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(px, MeasureSpec.EXACTLY))
            layout(0, 0, px, px)
            clock?.let { setTime(findViewById(R.id.analog), it) }
        }
    }

    private fun save(view: View, background: Int, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply { drawColor(background); view.draw(this) }
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `ring at 75 percent has its gap in the right quarter`() {
        val size = 400
        val palette = Palette.resolve(Style(), wallpapers.getValue("ocean"))
        fun quarter(style: Style, right: Boolean, top: Boolean): Int {
            val r = (size / 2 - size * 0.0125) * Math.sqrt(0.5)
            val b = WidgetRenderer.ring(size, style, palette, 75)
            return b.getPixel(
                (size / 2 + if (right) r else -r).toInt(), (size / 2 + if (top) -r else r).toInt(),
            )
        }
        fun consumed(c: Int) = Color.alpha(c) < 200
        val anti = Style()
        assertTrue(consumed(quarter(anti, right = false, top = true)))
        assertTrue(!consumed(quarter(anti, right = true, top = true)))
        assertTrue(!consumed(quarter(anti, right = false, top = false)))
        val clockwise = Style(emptiesClockwise = true)
        assertTrue(consumed(quarter(clockwise, right = true, top = true)))
        assertTrue(!consumed(quarter(clockwise, right = false, top = true)))
        val fromSix = Style(startHour = 6)
        assertTrue(consumed(quarter(fromSix, right = true, top = false)))
    }

    @Test fun `glow surrounds only the lit part and is never cut off`() {
        val palette = Palette.resolve(Style(), wallpapers.getValue("night"))
        val plain = WidgetRenderer.ring(400, Style(), palette, 50)
        // At 50% the right half is lit. The ring's outer edge is 36 px in from each side.
        val glowing = WidgetRenderer.ring(400, Style(glow = 100), palette, 50)
        fun alpha(b: Bitmap, x: Int, y: Int) = Color.alpha(b.getPixel(x, y))
        assertEquals(255, alpha(plain, 396, 200))
        assertTrue(alpha(glowing, 372, 200) > 60)
        assertEquals(0, alpha(glowing, 27, 200))
        for (i in 0 until 400) {
            for ((x, y) in listOf(i to 0, i to 399, 0 to i, 399 to i)) assertTrue(alpha(glowing, x, y) < 8)
        }
    }

    @Test fun `ring changes gradually to the low color`() {
        val w = wallpapers.getValue("ocean")
        // Just clockwise of 12 o'clock is always "remaining".
        fun pixel(style: Style, percent: Int) =
            WidgetRenderer.ring(400, style, Palette.resolve(style, w), percent).getPixel(210, 5)
        val palette = Palette.resolve(Style(), w)
        for (p in listOf(100, 41, 40)) assertEquals(palette.remaining, pixel(Style(), p))
        assertEquals(palette.halfway, pixel(Style(), 30))
        for (p in listOf(20, 19, 1)) assertEquals(palette.low, pixel(Style(), p))
        // At once if both levels are the same or the wrong way round.
        for (from in listOf(20, 5)) {
            assertEquals(palette.remaining, pixel(Style(fadeFrom = from), 21))
            assertEquals(palette.low, pixel(Style(fadeFrom = from), 20))
        }
        assertEquals(palette.remaining, pixel(Style(lowThreshold = 0), 1))
    }

    @Test fun `every step of the color change is small`() {
        val own = Style(remaining = 0xFF217592.toInt(), low = 0xFFCC301F.toInt(), halfway = 0x80D27E13.toInt())
        for (w in wallpapers.values) for (s in listOf(Style(), Style(viaHalfway = false), own)) {
            val palette = Palette.resolve(s, w)
            val colors = (100 downTo 0).map { palette.ring(s, it) }
            for ((a, b) in colors.zipWithNext()) for (shift in listOf(0, 8, 16, 24)) {
                val step = Math.abs((a ushr shift and 0xFF) - (b ushr shift and 0xFF))
                assertTrue("${ColorDialog.toHex(a)} to ${ColorDialog.toHex(b)} on $w", step <= 50)
            }
            assertEquals(s.viaHalfway, palette.halfway in colors)
        }
        assertEquals(0x80, Color.alpha(Palette.resolve(own, wallpapers.getValue("night")).ring(own, 30)))
    }

    @Test fun `automatic colors are readable on any wallpaper`() {
        val extra = (0 until 360 step 15).flatMap { h ->
            listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f).map { l ->
                ColorUtils.HSLToColor(floatArrayOf(h.toFloat(), 0.7f, l)).let { Wallpaper(it, it) }
            }
        }
        for (w in wallpapers.values + extra) for (opacity in listOf(0, 25, 100)) {
            val p = Palette.resolve(Style(discOpacity = opacity), w)
            val behind = ColorUtils.compositeColors(p.disc, w.dominant)
            for (c in listOf(p.time, p.remaining, p.halfway, p.low)) {
                val contrast = ColorUtils.calculateContrast(c, behind)
                assertTrue("${ColorDialog.toHex(c)} on ${ColorDialog.toHex(behind)} is $contrast", contrast >= 2.2)
            }
            assertNotEquals(p.low, p.remaining)
        }
    }

    @Test fun `own colors win over automatic ones`() {
        val p = Palette.resolve(
            Style(remaining = Color.GREEN, disc = Color.RED, discOpacity = 100), wallpapers.getValue("night"),
        )
        assertEquals(Color.GREEN, p.remaining)
        assertEquals(Color.RED, p.disc)
    }

    @Test fun `accent is the most colorful wallpaper color`() {
        val w = Wallpaper.from(
            WallpaperColors(Color.valueOf(Color.DKGRAY), Color.valueOf(Color.BLUE), Color.valueOf(Color.WHITE)),
        )
        assertEquals(Color.DKGRAY, w.dominant)
        assertEquals(Color.BLUE, w.accent)
        assertEquals(listOf(Color.DKGRAY, Color.BLUE, Color.WHITE), w.prominent)
    }

    @Test fun `prominent colors come from the whole wallpaper`() {
        val stripes = listOf(
            0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFDD835, 0xFF8E24AA, 0xFFFFFFFF, 0xFF101010,
        ).map { it.toInt() }
        val bitmap = Bitmap.createBitmap(70, 70, Bitmap.Config.ARGB_8888)
        for (x in 0 until 70) for (y in 0 until 70) bitmap.setPixel(x, y, stripes[x / 10])
        val found = Wallpaper.from(WallpaperColors.fromBitmap(bitmap)).prominent
        for (stripe in stripes) assertTrue(
            "${ColorDialog.toHex(stripe)} not in ${found.map(ColorDialog::toHex)}",
            found.any {
                maxOf(
                    Math.abs(Color.red(it) - Color.red(stripe)), Math.abs(Color.green(it) - Color.green(stripe)),
                    Math.abs(Color.blue(it) - Color.blue(stripe)),
                ) <= 8
            },
        )
        assertTrue(found.size <= 10)
    }

    @Test fun `prominent colors skip near duplicates`() {
        val shades = (0..255).associate { Color.rgb(it, it, 255) to 1 }
        val found = Wallpaper.prominent(listOf(Color.BLUE), shades)
        assertEquals(Color.BLUE, found.first())
        assertTrue(found.size in 5..10)
        assertEquals(1, Wallpaper.prominent(listOf(Color.BLUE), mapOf(Color.BLUE to 9, Color.rgb(0, 0, 252) to 5)).size)
    }

    @Test fun `style survives saving`() {
        assertEquals(Style(), Style.load(context))
        val custom = Style(
            time = TextStyle(show = false, color = 0x12345678, font = "Serif", weight = 700, size = 12.5f),
            leadingZero = false, date = TextStyle(color = -1, size = 5f), dateFormat = "EEE d/M",
            battery = TextStyle(show = false, size = 7f), percentSign = false, gap = 1f, showBolt = false,
            showRing = false, remaining = 1, consumed = 2, low = 3, lowThreshold = 33, fadeFrom = 66, viaHalfway = false, halfway = 7, thickness = 4f, glow = 35,
            emptiesClockwise = true, startHour = 9, disc = 4, discOpacity = 77,
            analog = true, hour = 5, minute = 6, hourSize = 14f, minuteSize = 5f, hourMarks = 4,
            analogDate = AnalogText(true, 8f), analogBattery = AnalogText(false, 12f),
        )
        custom.save(context)
        assertEquals(custom, Style.load(context))
        Style().save(context)
        assertEquals(Style(), Style.load(context))
    }

    @Test fun `text and fonts reach the launcher`() {
        val style = Style(time = TextStyle(font = "Serif", weight = 700, size = 29f))
        val view = inflate(style, wallpapers.getValue("ocean"), Battery(75, true))
        val time = view.findViewById<TextClock>(R.id.time)
        assertTrue(time.text.matches(Regex("\\d\\d:\\d\\d")))
        val span = (time.text as Spanned).getSpans(0, 5, TypefaceSpan::class.java).single()
        assertEquals("serif", span.family)
        assertEquals("75%", view.findViewById<TextView>(R.id.battery).text.toString())
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.bolt).visibility)
        assertTrue(view.findViewById<TextClock>(R.id.date).text.matches(Regex("\\w{3}, \\w{3} \\d+")))
    }

    @Test fun `eyedropper returns the touched pixel`() {
        // Half the view's size, so centered and scaled by 2, with 100 px bars above and below.
        val image = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.BLUE)
        image.setPixel(30, 40, 0xFF123456.toInt())
        image.setPixel(199, 299, Color.RED)
        var reported = 0
        val view = EyedropperView(context, image) { reported = it }
        view.layout(0, 0, 400, 800)
        fun touch(x: Float, y: Float) =
            view.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0))
        assertEquals(Color.BLUE, reported)
        touch(61f, 181f)
        assertEquals(0xFF123456.toInt(), reported)
        assertEquals(reported, view.color)
        save(view, Color.DKGRAY, "eyedropper")
        touch(5000f, 5000f)
        assertEquals(Color.RED, view.color)
    }

    @Test fun `bolt moves to 12 o'clock when the percentage is hidden`() {
        val style = Style(battery = TextStyle(show = false, size = 9f, color = Color.GREEN))
        val palette = Palette.resolve(style, wallpapers.getValue("night"))
        for (icon in listOf(R.drawable.ic_bolt, R.drawable.ic_bolt_double)) for (glow in listOf(0, 100)) {
            val s = style.copy(glow = glow)
            val with = WidgetRenderer.ring(400, s, palette, 60, context.getDrawable(icon))
            val without = WidgetRenderer.ring(400, s, palette, 60)
            val green = (0 until 400).flatMap { x -> (0 until 400).map { x to it } }
                .filter { (x, y) -> with.getPixel(x, y) == Color.GREEN }
            assertTrue(green.isNotEmpty() && green.all { (x, y) -> x in 160..240 && y in 1..70 })
            // Away from the bolt, plugging in changes nothing, apart from rounding when layers are combined.
            for (y in 80 until 400) for (x in 0 until 400) {
                val (a, b) = without.getPixel(x, y) to with.getPixel(x, y)
                for (shift in listOf(0, 8, 16, 24)) {
                    assertTrue(Math.abs((a ushr shift and 0xFF) - (b ushr shift and 0xFF)) <= 6)
                }
            }
        }
    }

    @Test fun `quick charging is recognized`() {
        fun battery(plugged: Int, microamps: Int, microvolts: Int) = context.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).putExtra("level", 50).putExtra("scale", 100)
                .putExtra("plugged", plugged)
                .putExtra("max_charging_current", microamps).putExtra("max_charging_voltage", microvolts),
        )
        fun xiaomi(type: Int) = context.sendStickyBroadcast(
            Intent("miui.intent.action.ACTION_QUICK_CHARGE_TYPE").putExtra("miui.intent.extra.quick_charge_type", type),
        )
        battery(1, 2_000_000, 5_000_000)
        assertEquals(Battery(50, charging = true, fast = false), Battery.read(context))
        battery(1, 3_000_000, 9_000_000)
        assertEquals(Battery(50, charging = true, fast = true), Battery.read(context))
        battery(0, 3_000_000, 9_000_000)
        assertEquals(Battery(50, charging = false, fast = false), Battery.read(context))
        // Xiaomi's own signal decides where there is one.
        battery(1, 500_000, 5_000_000)
        xiaomi(1)
        assertTrue(Battery.read(context).fast)
        battery(1, 3_000_000, 9_000_000)
        xiaomi(0)
        assertTrue(!Battery.read(context).fast)
    }

    private val analog = Style(analog = true, hour = Color.GREEN, minute = Color.RED, disc = Color.BLACK, discOpacity = 100)

    /** What analog clocks show, or null for the real time. */
    private var clock: Clock? = null

    private fun setTime(hour: Int, minute: Int) {
        val time = LocalDateTime.of(2026, 12, 30, hour, minute)
        clock = Clock.fixed(time.toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    }

    /** Robolectric's own way of setting the time doesn't reach this view. */
    private fun setTime(view: View, clock: Clock) {
        val type = Class.forName("android.widget.AnalogClock")
        type.getDeclaredField("mClock").apply { isAccessible = true }.set(view, clock)
        type.getDeclaredMethod("onTimeChanged").apply { isAccessible = true }.invoke(view)
    }

    private fun draw(view: View) = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        .also { view.draw(Canvas(it)) }

    @Test fun `analog circles sit on the ring at the right angles`() {
        for (s in listOf(analog, analog.copy(glow = 100), analog.copy(thickness = 10f), analog.copy(hourSize = 18f))) {
            for ((h, m) in listOf(10 to 10, 15 to 45, 0 to 30)) for (dp in listOf(120, 200, 330)) {
                setTime(h, m)
                val b = draw(inflate(s, wallpapers.getValue("night"), Battery(100, false), dp))
                fun center(color: Int): Pair<Double, Double> {
                    var n = 0; var sx = 0.0; var sy = 0.0
                    for (x in 0 until b.width) for (y in 0 until b.height) if (b.getPixel(x, y) == color) { n++; sx += x + 0.5; sy += y + 0.5 }
                    assertTrue("$h:$m at $dp dp", n > 20)
                    return (sx / n - b.width / 2.0) to (sy / n - b.height / 2.0)
                }
                // The middle of the ring's line, straight up from the center at a time without circles there.
                val overhang = maxOf(0f, maxOf(s.hourSize, s.minuteSize) * 1.16f - s.thickness) / 100
                val margin = maxOf(0.09f * s.glow / 100, overhang / 2 / (1 + overhang))
                val radius = b.width * ((1 - 2 * margin) * (1 - s.thickness / 100) / 2)
                for ((color, degrees) in listOf(Color.GREEN to (h % 12 + m / 60.0) * 30, Color.RED to m * 6.0)) {
                    val (x, y) = center(color)
                    val a = Math.toRadians(degrees)
                    assertEquals(radius * Math.sin(a), x, b.width * 0.006)
                    assertEquals(-radius * Math.cos(a), y, b.width * 0.006)
                }
                // Nothing is cut off at the edge.
                for (i in 0 until b.width) for ((x, y) in listOf(i to 0, i to b.width - 1, 0 to i, b.width - 1 to i)) {
                    assertTrue(Color.alpha(b.getPixel(x, y)) < 60)
                }
            }
        }
    }

    @Test fun `analog mode has its own date and percentage`() {
        fun visible(style: Style, battery: Battery) = inflate(style, wallpapers.getValue("night"), battery).let { v ->
            listOf(R.id.time, R.id.date, R.id.battery, R.id.bolt, R.id.battery_row, R.id.analog, R.id.ring)
                .filter { v.findViewById<View>(it).visibility == View.VISIBLE }
        }
        val idle = Battery(60, false)
        val plugged = Battery(60, true)
        assertEquals(listOf(R.id.battery, R.id.battery_row, R.id.analog), visible(analog, idle))
        assertEquals(listOf(R.id.time, R.id.date, R.id.battery, R.id.battery_row, R.id.ring), visible(Style(), idle))
        val withDate = analog.withDate(analog.shown().date.copy(show = true))
        assertTrue(R.id.date in visible(withDate, idle))
        // The bolt replaces a hidden percentage.
        val bare = analog.withBattery(analog.shown().battery.copy(show = false))
        assertEquals(listOf(R.id.analog), visible(bare, idle))
        assertEquals(listOf(R.id.bolt, R.id.battery_row, R.id.analog), visible(bare, plugged))
        // Digital mode is untouched by any of that, but colors are shared.
        assertEquals(Style(), withDate.copy(analog = false, analogDate = Style().analogDate, hour = null, minute = null, disc = null, discOpacity = 25))
        assertEquals(Color.CYAN, analog.withDate(analog.shown().date.copy(color = Color.CYAN)).date.color)
    }

    @Test fun `color change screenshots`() {
        setTime(10, 10)
        val own = Style(glow = 35, remaining = 0xFF2F93B5.toInt(), low = 0xFFE0402E.toInt())
        for (p in listOf(60, 40, 35, 30, 25, 20)) {
            val night = wallpapers.getValue("night")
            save(inflate(own.copy(analog = true), night, Battery(p, false)), night.dominant, "fade-own-$p")
            for (name in listOf("ocean", "sand")) {
                val w = wallpapers.getValue(name)
                save(inflate(Style(), w, Battery(p, false)), w.dominant, "fade-$name-$p")
            }
        }
    }

    @Test fun `analog screenshots`() {
        val plain = Style(analog = true, glow = 35)
        setTime(10, 10)
        fun shot(name: String, w: String, s: Style, b: Battery) =
            wallpapers.getValue(w).let { save(inflate(s, it, b), it.dominant, "analog-$name") }
        shot("night", "night", plain, Battery(68, false))
        shot("full", "night", plain, Battery(100, false))
        shot("low", "night", plain, Battery(14, false))
        shot("date", "ocean", plain.copy(analogDate = AnalogText(true, 9f)), Battery(68, true, true))
        shot("bolt", "ocean", plain.copy(analogBattery = AnalogText(false, 15f)), Battery(68, true, true))
        setTime(18, 33)
        shot("overlap", "sand", plain, Battery(68, false))
        shot("quarters", "midgreen", plain.copy(hourMarks = 4), Battery(40, false))
        shot("noring", "red", plain.copy(showRing = false), Battery(40, false))
    }

    @Test fun `hex codes`() {
        assertEquals(0xFF336699.toInt(), ColorDialog.parseHex("#336699", true))
        assertEquals(0x80336699.toInt(), ColorDialog.parseHex("80336699", true))
        assertEquals(0xFF336699.toInt(), ColorDialog.parseHex("80336699", false))
        assertNull(ColorDialog.parseHex("#12", true))
    }

    @Test fun `placing a widget draws it and starts the refresh alarm`() {
        val manager = shadowOf(AppWidgetManager.getInstance(context))
        val id = manager.createWidget(HaloWidget::class.java, R.layout.widget)
        HaloWidget.refresh(context)
        assertTrue(manager.getViewFor(id).findViewById<TextView>(R.id.battery).text.isNotEmpty())
        val alarms = shadowOf(context.getSystemService(android.app.AlarmManager::class.java))
        assertEquals(1, alarms.scheduledAlarms.size)
        val jobs = context.getSystemService(android.app.job.JobScheduler::class.java)
        assertTrue(jobs.allPendingJobs.isEmpty())
        context.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra("level", 50).putExtra("plugged", 1))
        HaloWidget.refresh(context)
        assertEquals(1, jobs.allPendingJobs.size)
    }

    @Test fun screenshots() {
        for ((name, w) in wallpapers) {
            save(inflate(Style(), w, Battery(75, false)), w.dominant, name)
        }
        save(inflate(Style(), wallpapers.getValue("ocean"), Battery(15, true)), wallpapers.getValue("ocean").dominant, "low")
        save(inflate(Style(), wallpapers.getValue("red"), Battery(15, false)), wallpapers.getValue("red").dominant, "low-red")
        for ((n, b) in listOf("off" to Battery(70, false), "slow" to Battery(70, true), "fast" to Battery(70, true, true))) {
            val w = wallpapers.getValue("ocean")
            save(inflate(Style(), w, b), w.dominant, "bolt-text-$n")
            val hidden = Style(battery = TextStyle(show = false, size = 9f))
            save(inflate(hidden, w, b), w.dominant, "bolt-ring-$n")
            save(inflate(hidden.copy(glow = 60), w, b), w.dominant, "bolt-glow-$n")
        }
        for (glow in listOf(0, 25, 50, 100)) for (name in listOf("night", "ocean", "sand")) {
            val w = wallpapers.getValue(name)
            save(inflate(Style(glow = glow), w, Battery(if (name == "ocean") 15 else 70, false)), w.dominant, "glow-$name-$glow")
        }
        save(
            inflate(
                Style(
                    time = TextStyle(font = "Condensed", weight = 700, size = 36f),
                    date = TextStyle(font = "Serif", size = 10f), dateFormat = "EEEE d MMMM",
                    battery = TextStyle(size = 9f, color = 0xFFFFC107.toInt()),
                    thickness = 5f, discOpacity = 100, emptiesClockwise = true, gap = 9f,
                ),
                wallpapers.getValue("ocean"), Battery(60, true),
            ), wallpapers.getValue("ocean").dominant, "custom",
        )
    }

    @Config(qualifiers = "w393dp-h2800dp-xhdpi")
    @Test fun `settings screen opens`() {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        save(activity.window.decorView, 0xFF1E6FD0.toInt(), "settings")
        assertTrue(Fonts.available().isNotEmpty())
        Style(analog = true).save(context)
        val other = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        save(other.window.decorView, 0xFF1E6FD0.toInt(), "settings-analog")
    }
}
