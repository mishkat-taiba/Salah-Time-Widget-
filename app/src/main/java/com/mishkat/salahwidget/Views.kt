package com.mishkat.salahwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Arabic forms for the Hijri date: Arabic-Indic digits and the month names. */
object Arabic {
    val MONTHS = listOf("محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
        "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة")
    fun digits(n: Int): String = n.toString().map { if (it in '0'..'9') ('\u0660' + (it - '0')) else it }.joinToString("")
    fun hijri(h: Triple<Int, Int, Int>) = "${digits(h.first)} ${MONTHS[h.second]} ${digits(h.third)}"
}

private fun dim(c: Int, a: Float) = Color.argb((255 * a).toInt(), Color.red(c), Color.green(c), Color.blue(c))

/** Bottom-tab icons, drawn as lines in a 24-unit square so they follow the theme's colours. */
class TabIcon(context: Context, private val kind: String, var color: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    override fun onDraw(c: Canvas) {
        val s = width / 24f
        c.save(); c.scale(s, s)
        p.color = color; p.strokeWidth = 1.8f; p.style = Paint.Style.STROKE
        when (kind) {
            "prayers" -> { c.drawCircle(12f, 13f, 7f, p); c.drawLine(3f, 13f, 21f, 13f, p); c.drawLine(12f, 13f, 16f, 8f, p) }
            "map" -> {
                // a folded map in outline
                val m = Path().apply { moveTo(3.5f, 6.5f); lineTo(9f, 4.5f); lineTo(15f, 6.5f); lineTo(20.5f, 4.5f); lineTo(20.5f, 17.5f); lineTo(15f, 19.5f); lineTo(9f, 17.5f); lineTo(3.5f, 19.5f); close() }
                c.drawPath(m, p); c.drawLine(9f, 4.5f, 9f, 17.5f, p); c.drawLine(15f, 6.5f, 15f, 19.5f, p)
            }
            "camera" -> {
                // a camera in outline: body, lens and the top bump
                c.drawRoundRect(RectF(3f, 7.5f, 21f, 19.5f), 2.8f, 2.8f, p)
                c.drawCircle(12f, 13.5f, 3.6f, p)
                val top = Path().apply { moveTo(8.2f, 7.5f); lineTo(9.6f, 5f); lineTo(14.4f, 5f); lineTo(15.8f, 7.5f) }
                c.drawPath(top, p)
            }
            "sunnah" -> {
                // an open book
                c.drawLine(12f, 6.5f, 12f, 19.5f, p)
                val l = Path().apply { moveTo(12f, 6.5f); cubicTo(9.5f, 5f, 6f, 5f, 3.5f, 5.8f); lineTo(3.5f, 18.4f); cubicTo(6f, 17.6f, 9.5f, 17.8f, 12f, 19.5f) }
                val r = Path().apply { moveTo(12f, 6.5f); cubicTo(14.5f, 5f, 18f, 5f, 20.5f, 5.8f); lineTo(20.5f, 18.4f); cubicTo(18f, 17.6f, 14.5f, 17.8f, 12f, 19.5f) }
                c.drawPath(l, p); c.drawPath(r, p)
            }
            "calendar" -> { c.drawRoundRect(RectF(4f, 5f, 20f, 20f), 3f, 3f, p); c.drawLine(4f, 10f, 20f, 10f, p); c.drawLine(9f, 3f, 9f, 7f, p); c.drawLine(15f, 3f, 15f, 7f, p) }
            "weather" -> {
                c.drawCircle(9f, 10f, 4f, p)
                val cloud = Path().apply { moveTo(8f, 19f); lineTo(17f, 19f); cubicTo(21.6f, 19f, 21.6f, 12f, 17f, 12f); cubicTo(15.8f, 8.6f, 9.6f, 9f, 7.5f, 13.5f); cubicTo(4.6f, 13.6f, 4.8f, 19f, 8f, 19f); close() }
                c.drawPath(cloud, p)
            }
            "gear" -> {
                // a cog: eight square teeth on a ring, and the hole in the middle (rays alone read as a sun)
                val cog = Path()
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    fun pt(r: Float, da: Double) = (12f + r * cos(a + da).toFloat()) to (12f + r * sin(a + da).toFloat())
                    val pts = listOf(pt(7.0f, -0.30), pt(9.6f, -0.19), pt(9.6f, 0.19), pt(7.0f, 0.30))
                    pts.forEachIndexed { k, (x, y) -> if (i == 0 && k == 0) cog.moveTo(x, y) else cog.lineTo(x, y) }
                }
                cog.close()
                c.drawPath(cog, p)
                c.drawCircle(12f, 12f, 3.0f, p)
            }
            "back" -> c.drawPath(Path().apply { moveTo(14.5f, 6f); lineTo(8.5f, 12f); lineTo(14.5f, 18f) }, p)
            "next" -> c.drawPath(Path().apply { moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f) }, p)
            "refresh" -> {
                c.drawArc(RectF(5f, 5f, 19f, 19f), -30f, 300f, false, p)
                c.drawPath(Path().apply { moveTo(19.5f, 3.5f); lineTo(19.5f, 8f); lineTo(15f, 8f) }, p)
            }
            "swap" -> {
                c.drawPath(Path().apply { moveTo(8f, 19f); lineTo(8f, 5f); moveTo(4.5f, 8.5f); lineTo(8f, 5f); lineTo(11.5f, 8.5f) }, p)
                c.drawPath(Path().apply { moveTo(16f, 5f); lineTo(16f, 19f); moveTo(12.5f, 15.5f); lineTo(16f, 19f); lineTo(19.5f, 15.5f) }, p)
            }
            else -> {
                c.drawCircle(12f, 12f, 8.5f, p)
                p.style = Paint.Style.FILL
                c.drawPath(Path().apply { moveTo(12f, 6f); lineTo(14.5f, 12.5f); lineTo(12f, 18f); lineTo(9.5f, 12.5f); close() }, p)
            }
        }
        c.restore()
    }
}

/**
 * The day ring from the logo, live: the horizon across the middle, the day above and the night below.
 * The lit arc runs from sunrise to the sun's position now; the five prayers sit where they fall,
 * gold once passed. The lower half carries the next prayer and a countdown to it.
 */
class DayDial(context: Context, private val p: Palette, private val ctx: Context) : View(context) {
    data class Mark(val name: String, val at: Long)
    var sunrise = 0L; var sunset = 0L; var prevSunset = 0L; var nextSunrise = 0L
    var marks: List<Mark> = emptyList()
    var nextName = ""; var nextAt = 0L
    /** false: another day. The ring shows that day's daylight and times, with no sun or countdown. */
    var live = true
    /** Another day: the next morning's sunrise, for the length of the night. */
    var nightEnd = 0L
    private val glass = Prefs(ctx).theme == THEME_GLASS
    private val d = resources.displayMetrics.density
    private val fs = resources.configuration.fontScale
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ticker = object : Runnable { override fun run() { invalidate(); postDelayed(this, 1000) } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (live) post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

    /** Sunrise at 180°, sunset at 0°, the night continuing below from 0° to -180°. */
    private fun angle(t: Long): Double = when {
        t in sunrise..sunset -> 180.0 - (t - sunrise).toDouble() / (sunset - sunrise) * 180.0
        t > sunset -> -((t - sunset).toDouble() / max(1L, nextSunrise - sunset) * 180.0)
        else -> 180.0 + (sunrise - t).toDouble() / max(1L, sunrise - prevSunset) * 180.0
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        // room above the ring for the label at the top (Dhuhr)
        val r = min(w * 0.27f, (h - 60 * d) / 2f)
        val cx = w / 2f; val cy = r + 38 * d
        fun pt(a: Double, rr: Float = r) = Pair(cx + rr * cos(Math.toRadians(a)).toFloat(), cy - rr * sin(Math.toRadians(a)).toFloat())
        // Another day: drawn as if just after sunset, so the whole daylight arc is lit
        val now = if (live) System.currentTimeMillis() else sunset + 1

        // over the wallpaper a grey ring can vanish: on Smoked Glass it is see-through white
        line.color = if (glass) 0x80FFFFFF.toInt() else if (p.light) dim(p.muted, 0.5f) else ringColour()
        line.strokeWidth = 2 * d
        c.drawLine(cx - r - 34 * d, cy, cx + r + 34 * d, cy, line)
        line.strokeWidth = 2.5f * d
        c.drawCircle(cx, cy, r, line)

        // lit arc: sunrise to the sun now (or the whole day, once the sun has set)
        val nowA = angle(now)
        val litTo = when { now < sunrise -> 180.0; now > sunset -> 0.0; else -> nowA }
        line.color = p.accent; line.strokeWidth = 5 * d
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        if (litTo < 180.0) c.drawArc(oval, 180f, (180.0 - litTo).toFloat(), false, line)

        // the five on the ring
        txt.textSize = 12 * d * fs
        for (m in marks) {
            val a = angle(m.at)
            val (x, y) = pt(a)
            val past = m.at <= now || !live
            fill.color = p.bg; c.drawCircle(x, y, 7 * d, fill)
            fill.color = if (past) p.accent else dim(p.muted, 0.75f); c.drawCircle(x, y, 5 * d, fill)
        }

        // the sun (by day) or a small marker on the night arc
        val (sx, sy) = pt(nowA)
        if (!live) {
        } else if (now in sunrise..sunset) {
            fill.color = dim(p.accent, 0.22f); c.drawCircle(sx, sy, 16 * d, fill)
            fill.color = p.accent; c.drawCircle(sx, sy, 10 * d, fill)
        } else {
            fill.color = p.bg; c.drawCircle(sx, sy, 8 * d, fill)
            fill.color = p.text; c.drawCircle(sx, sy, 5 * d, fill)
        }

        // labels last, set out beyond the sun's halo so nothing covers them
        for (m in marks) {
            val a = angle(m.at)
            val past = m.at <= now || !live
            // On the horizon (Maghrib) the label takes two lines, name over time, to stay clear of the ring
            val horizon = abs(sin(Math.toRadians(a))) < 0.2
            val label = if (horizon) m.name else m.name + " " + Fmt.time(ctx, m.at)
            val time2 = Fmt.time(ctx, m.at)
            txt.color = if (past) p.text else p.muted
            val tw = if (horizon) maxOf(txt.measureTextT(label), txt.measureTextT(time2)) else txt.measureTextT(label)
            val cosA = cos(Math.toRadians(a)); val sinA = sin(Math.toRadians(a))
            val (x, y) = pt(a)
            val (ax, ay) = pt(a, r + 20 * d)
            val half = txt.textSize * 0.35f
            var lx: Float; var ly: Float
            when {
                // On the horizon (Maghrib): outside the ring, just above the line, clear of the sun's halo
                abs(sinA) < 0.2 && cosA > 0 -> { lx = x + 16 * d; ly = y - 8 * d - txt.textSize * 1.2f }
                abs(sinA) < 0.2 && cosA < 0 -> { lx = x - 16 * d - tw; ly = y - 8 * d - txt.textSize * 1.2f }
                cosA > 0.3 -> { lx = ax; ly = ay + half }
                cosA < -0.3 -> { lx = ax - tw; ly = ay + half }
                else -> { lx = ax - tw / 2; ly = if (sinA > 0) ay + half - 2 * d else ay + half + 6 * d }
            }
            // keep clear of the sun when it sits next to a label inside the ring
            // (moved further out, never in towards the countdown)
            if (now in sunrise..sunset && abs(lx + tw / 2 - sx) < tw / 2 + 18 * d && abs(ly - half - sy) < 20 * d)
                ly = if (sinA >= 0) sy - 22 * d else sy + 30 * d
            lx = lx.coerceIn(2 * d, w - tw - 2 * d)
            c.drawTextT(label, lx, ly, txt)
            if (horizon) c.drawTextT(time2, lx, ly + txt.textSize * 1.2f, txt)
        }

        // next prayer and countdown in the lower half
        if (!live) {
            // Another day: daylight above the horizon line, the night below it
            txt.textAlign = Paint.Align.CENTER
            fun pair(label: String, mins: Long, labelY: Float, valueY: Float) {
                txt.color = p.muted; txt.textSize = 11 * d * fs; txt.letterSpacing = 0.06f; txt.isFakeBoldText = false
                c.drawTextT(label, cx, labelY, txt)
                txt.letterSpacing = 0f
                txt.color = p.text; txt.textSize = 24 * d * fs; txt.isFakeBoldText = true
                c.drawTextT("${mins / 60}h ${mins % 60}m", cx, valueY, txt)
            }
            pair("DAYLIGHT", (sunset - sunrise) / 60_000, cy - 40 * d * fs, cy - 12 * d * fs)
            pair("NIGHT", (maxOf(nightEnd, sunset) - sunset) / 60_000, cy + 22 * d * fs, cy + 50 * d * fs)
            txt.isFakeBoldText = false; txt.textAlign = Paint.Align.LEFT
        } else if (nextAt > now) {
            txt.textAlign = Paint.Align.CENTER
            txt.color = p.muted; txt.textSize = 11 * d * fs; txt.letterSpacing = 0.06f
            c.drawText(if (Tr.ar) "التالي · " + Tr.s(nextName) else "NEXT · " + nextName.uppercase(), cx, cy + 22 * d * fs, txt)
            txt.letterSpacing = 0f
            txt.color = p.text; txt.textSize = 28 * d * fs; txt.isFakeBoldText = true
            val left = (nextAt - now) / 1000
            val cd = if (left >= 3600) "%d:%02d:%02d".format(left / 3600, left / 60 % 60, left % 60) else "%d:%02d".format(left / 60, left % 60)
            c.drawTextT(cd, cx, cy + 22 * d * fs + 33 * d * fs, txt)
            txt.isFakeBoldText = false; txt.textAlign = Paint.Align.LEFT
        }
    }

    private fun ringColour(): Int {
        // a step lighter than the card, as in the icon's ring
        val c = p.card
        fun up(v: Int) = (v + (255 - v) * 0.22f).roundToInt().coerceAtMost(255)
        return Color.rgb(up(Color.red(c)), up(Color.green(c)), up(Color.blue(c)))
    }
}

/** Sunrise-to-sunset arc for the weather page, with Dhuhr and Asr on it and the sun now. */
class SunArc(context: Context, private val p: Palette, private val ctx: Context,
             private val rise: Long, private val set: Long, private val dhuhr: Long, private val asr: Long) : View(context) {
    private val d = resources.displayMetrics.density
    private val fs = resources.configuration.fontScale
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val bottomText = 20 * d * fs
        val r = min(w * 0.30f, h - bottomText - 16 * d)
        val cx = w / 2f; val cy = h - bottomText - 4 * d
        fun ang(t: Long) = 180.0 - ((t - rise).toDouble() / (set - rise)).coerceIn(0.0, 1.0) * 180.0
        fun pt(a: Double) = Pair(cx + r * cos(Math.toRadians(a)).toFloat(), cy - r * sin(Math.toRadians(a)).toFloat())
        val now = System.currentTimeMillis()
        line.color = dim(p.muted, 0.45f); line.strokeWidth = 2 * d
        c.drawLine(cx - r - 30 * d, cy, cx + r + 30 * d, cy, line)
        line.pathEffect = android.graphics.DashPathEffect(floatArrayOf(2 * d, 6 * d), 0f)
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(oval, 180f, 180f, false, line)
        line.pathEffect = null
        val nowA = ang(now)
        if (now > rise) { line.color = p.accent; line.strokeWidth = 4 * d; c.drawArc(oval, 180f, (180 - nowA).toFloat(), false, line) }
        if (now in rise..set) { val (sx, sy) = pt(nowA); fill.color = p.accent; c.drawCircle(sx, sy, 9 * d, fill) }
        txt.textSize = 12 * d * fs; txt.color = p.muted; txt.textAlign = Paint.Align.CENTER
        c.drawTextT("Sunrise " + Fmt.time(ctx, rise), cx - r, h - 4 * d, txt)
        c.drawTextT("Sunset " + Fmt.time(ctx, set), cx + r, h - 4 * d, txt)
        txt.textAlign = Paint.Align.LEFT
    }
}

/** The moon's phase for a Hijri day: lit part on the right while waxing, on the left while waning. */
class MoonView(context: Context, private val p: Palette, private val hijriDay: Int) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val r = min(width, height) / 2f - 2
        val cx = width / 2f; val cy = height / 2f
        fill.color = p.line; c.drawCircle(cx, cy, r, fill)
        val age = ((hijriDay - 1) + 0.5) / 29.53                       // 0 new, 0.5 full
        val waxing = age < 0.5
        val k = cos(age * 2 * Math.PI).toFloat()                       // terminator: 1 new, -1 full
        val path = Path()
        // the bright limb: a half circle on the lit side
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        path.arcTo(oval, -90f, if (waxing) 180f else -180f)
        // the terminator: a half ellipse back to the top
        val tw = abs(k) * r
        val tOval = RectF(cx - tw, cy - r, cx + tw, cy + r)
        // crescent: the terminator bows towards the lit limb; gibbous: away from it
        val gibbous = k < 0
        path.arcTo(tOval, 90f, if (waxing xor gibbous) -180f else 180f)
        path.close()
        fill.color = p.accent; c.drawPath(path, fill)
    }
    companion object {
        fun name(day: Int): String = when (day) {
            in 1..2 -> "New moon"; in 3..6 -> "Waxing crescent"; in 7..8 -> "First quarter"; in 9..13 -> "Waxing gibbous"
            in 14..16 -> "Full moon"; in 17..20 -> "Waning gibbous"; in 21..23 -> "Last quarter"; else -> "Waning crescent"
        }
    }
}


/**
 * The play / stop button of the Adhan voice page: a thin ring with a rounded triangle (play), or a filled
 * gold disc with a rounded square (stop), drawn the same on every phone.
 */
class PlayIcon(private val playing: Boolean, private val ink: Int, private val accent: Int, private val onAccent: Int) : android.graphics.drawable.Drawable() {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: android.graphics.Canvas) {
        val b = bounds; val s = b.width().coerceAtMost(b.height()).toFloat()
        val cx = b.exactCenterX(); val cy = b.exactCenterY(); val r = s / 2f
        if (playing) {
            p.style = android.graphics.Paint.Style.FILL; p.color = accent
            c.drawCircle(cx, cy, r, p)
            p.color = onAccent
            val q = s * 0.15f
            c.drawRoundRect(android.graphics.RectF(cx - q, cy - q, cx + q, cy + q), s * 0.04f, s * 0.04f, p)
        } else {
            p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = s * 0.045f; p.color = (ink and 0xFFFFFF) or (0x59 shl 24)
            c.drawCircle(cx, cy, r - p.strokeWidth, p)
            // a play triangle, its corners softened, set a little right of centre so it looks centred
            p.style = android.graphics.Paint.Style.FILL_AND_STROKE; p.strokeJoin = android.graphics.Paint.Join.ROUND
            p.strokeWidth = s * 0.05f; p.color = ink
            val h = s * 0.30f; val w = h * 0.9f; val x0 = cx - w * 0.4f
            val tri = android.graphics.Path().apply { moveTo(x0, cy - h / 2); lineTo(x0 + w, cy); lineTo(x0, cy + h / 2); close() }
            c.drawPath(tri, p)
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
