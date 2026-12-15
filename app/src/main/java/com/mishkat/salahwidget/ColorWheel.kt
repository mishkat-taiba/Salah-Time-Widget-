package com.mishkat.salahwidget

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/** A hue and saturation wheel. Brightness comes from a slider below it. */
class ColorWheelView(context: Context) : View(context) {
    var hue = 0f
    var sat = 1f
    var value = 1f
    var onChange: (() -> Unit)? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = Color.WHITE }

    fun color(): Int = Color.HSVToColor(floatArrayOf(hue, sat, value))
    fun setColor(c: Int) {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hue = hsv[0]; sat = hsv[1]; value = hsv[2]
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(cx, cy) - 12f
        val sweep = SweepGradient(cx, cy, intArrayOf(Color.RED, Color.MAGENTA, Color.BLUE, Color.CYAN, Color.GREEN, Color.YELLOW, Color.RED), null)
        val radial = RadialGradient(cx, cy, r, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP)
        paint.shader = ComposeShader(sweep, radial, PorterDuff.Mode.SRC_OVER)
        canvas.drawCircle(cx, cy, r, paint)
        dimPaint.color = Color.argb(((1f - value) * 255).toInt(), 0, 0, 0)
        canvas.drawCircle(cx, cy, r, dimPaint)
        // SweepGradient runs clockwise from 3 o'clock; hue in it runs the other way.
        val a = Math.toRadians((360.0 - hue))
        val px = cx + (r * sat * Math.cos(a)).toFloat()
        val py = cy + (r * sat * Math.sin(a)).toFloat()
        ring.color = if (value > 0.5f) Color.BLACK else Color.WHITE
        canvas.drawCircle(px, py, 16f, ring)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(cx, cy) - 12f
        val dx = e.x - cx
        val dy = e.y - cy
        var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (deg < 0) deg += 360f
        hue = (360f - deg) % 360f
        sat = (hypot(dx, dy) / r).coerceIn(0f, 1f)
        invalidate()
        onChange?.invoke()
        parent?.requestDisallowInterceptTouchEvent(true)
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val s = min(w, (300 * resources.displayMetrics.density).toInt())
        setMeasuredDimension(w, s)
    }
}

object ColorPicker {
    private val PRESETS = intArrayOf(
        0xFFF6DF94.toInt(), 0xFF7BE3B0.toInt(), 0xFFFFFFFF.toInt(), 0xFF8CCBFF.toInt(),
        0xFFFFA97A.toInt(), 0xFFF48FB1.toInt(), 0xFFB39DDB.toInt(), 0xFFFFE082.toInt()
    )

    fun show(context: Context, title: String, start: Int, onPick: (Int) -> Unit) {
        val d = context.resources.displayMetrics.density
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0) }
        val wheel = ColorWheelView(context).apply { setColor(start) }
        val preview = View(context)
        fun paintPreview() {
            preview.background = GradientDrawable().apply { cornerRadius = 12 * d; setColor(wheel.color()) }
        }
        val slider = SeekBar(context).apply { max = 100; progress = (wheel.value * 100).toInt() }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) { wheel.value = p / 100f; wheel.invalidate(); paintPreview() }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        wheel.onChange = { paintPreview() }
        val swatches = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_HORIZONTAL }
        for (c in PRESETS) {
            val sw = View(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c); setStroke((1 * d).toInt(), Color.GRAY) }
                setOnClickListener { wheel.setColor(c); slider.progress = (wheel.value * 100).toInt(); paintPreview() }
            }
            swatches.addView(sw, LinearLayout.LayoutParams((30 * d).toInt(), (30 * d).toInt()).apply { setMargins((3 * d).toInt(), 0, (3 * d).toInt(), 0) })
        }
        box.addView(wheel)
        box.addView(slider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * d).toInt() })
        box.addView(swatches, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (12 * d).toInt() })
        box.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (36 * d).toInt()).apply { topMargin = (12 * d).toInt() })
        paintPreview()
        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Use colour") { _, _ -> onPick(wheel.color()) }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
