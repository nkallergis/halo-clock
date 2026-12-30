package io.github.nkallergis.haloclock

import android.app.WallpaperColors
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Parcel
import android.text.Spanned
import android.text.style.TypefaceSpan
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
        return received.apply(context, FrameLayout(context)).apply {
            measure(MeasureSpec.makeMeasureSpec(px, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(px, MeasureSpec.EXACTLY))
            layout(0, 0, px, px)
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

    @Test fun `low color starts at the threshold`() {
        val palette = Palette.resolve(Style(), wallpapers.getValue("ocean"))
        // Just clockwise of 12 o'clock is always "remaining".
        fun pixel(percent: Int) = WidgetRenderer.ring(400, Style(), palette, percent).getPixel(210, 5)
        assertEquals(palette.low, pixel(20))
        assertEquals(palette.remaining, pixel(21))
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
            for (c in listOf(p.time, p.remaining, p.low)) {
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
        assertEquals(Wallpaper(Color.DKGRAY, Color.BLUE), w)
    }

    @Test fun `style survives saving`() {
        assertEquals(Style(), Style.load(context))
        val custom = Style(
            time = TextStyle(show = false, color = 0x12345678, font = "Serif", weight = 700, size = 12.5f),
            leadingZero = false, date = TextStyle(color = -1, size = 5f), dateFormat = "EEE d/M",
            battery = TextStyle(show = false, size = 7f), percentSign = false, gap = 1f, showBolt = false,
            showRing = false, remaining = 1, consumed = 2, low = 3, lowThreshold = 33, thickness = 4f,
            emptiesClockwise = true, startHour = 9, disc = 4, discOpacity = 77,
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
    }

    @Test fun screenshots() {
        for ((name, w) in wallpapers) {
            save(inflate(Style(), w, Battery(75, false)), w.dominant, name)
        }
        save(inflate(Style(), wallpapers.getValue("ocean"), Battery(15, true)), wallpapers.getValue("ocean").dominant, "low")
        save(inflate(Style(), wallpapers.getValue("red"), Battery(15, false)), wallpapers.getValue("red").dominant, "low-red")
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
    }
}
