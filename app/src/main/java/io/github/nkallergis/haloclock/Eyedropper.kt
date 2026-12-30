package io.github.nkallergis.haloclock

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.R as A
import com.google.android.material.button.MaterialButton
import kotlin.math.min
import kotlin.math.roundToInt

/** Full-screen picker for the color of a single pixel in an image. */
object Eyedropper {
    private const val MAX_SIDE = 4096

    /** Slow; call it off the main thread. Throws if [uri] isn't a readable image. */
    fun decode(context: Context, uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            // Hardware bitmaps can't be read pixel by pixel.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) + MAX_SIDE - 1) / MAX_SIDE)
        }

    fun show(context: Context, image: Bitmap, otherImage: () -> Unit, picked: (Int) -> Unit): Dialog {
        val dialog = Dialog(context, R.style.Theme_HaloClock_Eyedropper)
        val themed = dialog.context
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val swatch = GradientDrawable().apply { cornerRadius = 8 * density }
        val hex = TextView(themed)
        val view = EyedropperView(themed, image) {
            swatch.setColor(it)
            hex.text = ColorDialog.toHex(it)
        }
        val bar = LinearLayout(themed).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(View(themed).apply { background = swatch }, LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(hex, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
            addView(MaterialButton(themed, null, A.attr.borderlessButtonStyle).apply {
                setText(R.string.other_image)
                setOnClickListener { dialog.dismiss(); otherImage() }
            })
            addView(MaterialButton(themed).apply {
                setText(R.string.use_color)
                setOnClickListener { dialog.dismiss(); picked(view.color) }
            })
        }
        dialog.setContentView(LinearLayout(themed).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(TextView(themed).apply {
                setText(R.string.eyedropper_hint)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(view, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        })
        dialog.show()
        return dialog
    }
}

/** Shows [image] with a magnifier that follows the finger. [color] is the pixel in its center. */
@SuppressLint("ViewConstructor")
class EyedropperView(
    context: Context, private val image: Bitmap, private val onColor: (Int) -> Unit,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val radius = 60 * density
    private val shown = RectF()
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val sharp = Paint()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** The chosen pixel. */
    private var x = image.width / 2
    private var y = image.height / 2

    val color get() = image.getPixel(x, y) or (0xFF shl 24)

    init {
        contentDescription = context.getString(R.string.eyedropper_hint)
        onColor(color)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val scale = min(w / image.width.toFloat(), h / image.height.toFloat())
        val left = (w - image.width * scale) / 2
        val top = (h - image.height * scale) / 2
        shown.set(left, top, left + image.width * scale, top + image.height * scale)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN && event.actionMasked != MotionEvent.ACTION_MOVE) return true
        x = ((event.x - shown.left) / shown.width() * image.width).toInt().coerceIn(0, image.width - 1)
        y = ((event.y - shown.top) / shown.height() * image.height).toInt().coerceIn(0, image.height - 1)
        onColor(color)
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(image, null, shown, smooth)

        // Above the finger, or below it when there is no room.
        val px = shown.left + (x + 0.5f) / image.width * shown.width()
        val py = shown.top + (y + 0.5f) / image.height * shown.height()
        val cx = px.coerceIn(radius, maxOf(radius, width - radius))
        val above = py - radius - LIFT * density
        val cy = if (above >= radius) above else py + radius + LIFT * density
        val cell = radius / (PIXELS + 0.5f)

        canvas.save()
        canvas.clipPath(Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) })
        canvas.drawColor(Color.BLACK)
        val source = Rect(
            maxOf(0, x - PIXELS), maxOf(0, y - PIXELS),
            min(image.width, x + PIXELS + 1), min(image.height, y + PIXELS + 1),
        )
        canvas.drawBitmap(
            image, source,
            RectF(
                cx + (source.left - x - 0.5f) * cell, cy + (source.top - y - 0.5f) * cell,
                cx + (source.right - x - 0.5f) * cell, cy + (source.bottom - y - 0.5f) * cell,
            ),
            sharp,
        )
        canvas.restore()

        // Black and white outlines, so one of them shows on any color.
        for ((color, width) in listOf(Color.BLACK to 4f, Color.WHITE to 2f)) {
            line.color = color
            line.strokeWidth = width * density
            canvas.drawCircle(cx, cy, radius, line)
            canvas.drawCircle(px, py, 5 * density, line)
            canvas.drawRect(cx - cell / 2, cy - cell / 2, cx + cell / 2, cy + cell / 2, line)
        }
    }

    private companion object {
        /** Pixels visible on each side of the chosen one. */
        const val PIXELS = 7
        const val LIFT = 32
    }
}
