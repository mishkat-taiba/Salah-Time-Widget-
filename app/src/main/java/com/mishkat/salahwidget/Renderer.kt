package com.mishkat.salahwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface

/** Colour helpers: keep any colour the user picks readable. */
object Tone {
    private fun ch(c: Int, shift: Int) = (c shr shift) and 0xFF
    fun mix(a: Int, b: Int, t: Float): Int {
        fun m(sh: Int) = (ch(a, sh) * (1 - t) + ch(b, sh) * t).toInt().coerceIn(0, 255)
        return Color.rgb(m(16), m(8), m(0))
    }
    /** Relative luminance, 0 (black) to 1 (white). */
    fun lum(c: Int): Double {
        fun l(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
        return 0.2126 * l(ch(c, 16)) + 0.7152 * l(ch(c, 8)) + 0.0722 * l(ch(c, 0))
    }
    fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    /** A deep version of the colour that white text always reads on. */
    fun deep(c: Int): Int { var d = mix(c, 0xFF1E1F23.toInt(), 0.35f); var guard = 0; while (contrast(Color.WHITE, d) < 7.0 && guard++ < 20) d = mix(d, Color.BLACK, 0.12f); return d }
    /** The colour itself if it stands out on this ground, else white. */
    fun onGround(c: Int, ground: Int): Int = if (contrast(c, ground) >= 3.0) c else Color.WHITE
}

/**
 * The widget's colours, taken from one of the app's themes so the widget and the app match.
 * Dark themes keep light text with a soft shadow; Paper uses dark text on light panels.
 */
data class WidgetLook(
    val panel: Int, val tint: Int, val ink: Int, val inkSoft: Int, val inkDim: Int,
    val fill: Int, val track: Int, val plate: Int, val light: Boolean,
    /** Soft halo behind drawn text and marks (0: none). */
    val shadow: Int = if (light) 0 else 0x66000000,
    /** Least strength of the times row's ground (light themes need one). */
    val stripMin: Int = 0,
    /** Thin outline round the bar's track, so it shows with no panel behind it (0: none). */
    val outline: Int = 0,
    /** Which theme's picture goes behind the widget (Motifs); -1: none. */
    val motif: Int = -1,
    /** Letterpress: the shadow is a crisp light line just below the text, not a soft dark blur. */
    val press: Boolean = false
) {
    companion object {
        fun of(theme: Int): WidgetLook {
            val p = palette(theme)
            fun mix(a: Int, b: Int, t: Float) = Tone.mix(a, b, t)
            // Text shadows: none on the solid picture themes, letterpress on Grid Notes, soft on Smoked Glass
            return if (p.light) WidgetLook(p.card, p.bg, p.text, p.muted, p.muted, widgetAccent(theme),
                // Grid Notes: a deeper track and plate, so both show on the cream
                if (theme == Motifs.PAPER) 0xFFCDC4B1.toInt() else p.line, if (theme == Motifs.PAPER) 0xFFDDD4C1.toInt() else p.plate, true,
                shadow = if (theme == Motifs.PAPER) 0xF2FFFFFF.toInt() else 0, motif = theme, press = theme == Motifs.PAPER)
            else WidgetLook(p.card, p.bg, Color.WHITE, mix(p.text, p.muted, 0.35f), p.muted, widgetAccent(theme), mix(p.card, Color.WHITE, 0.22f), p.plate, false,
                shadow = if (theme == THEME_GLASS || theme == THEME_CLEAR) 0x66000000 else 0, motif = theme)
        }

        /**
         * For a section that is (nearly) see-through: the ink follows the wallpaper, with a halo
         * behind it, and the theme only gives the accent. lightWall: the wallpaper suits dark text.
         */
        fun onWall(theme: Int, lightWall: Boolean): WidgetLook {
            val p = palette(theme)
            return if (lightWall) WidgetLook(
                panel = 0xFFFFFFFF.toInt(), tint = 0xFFFFFFFF.toInt(),
                ink = 0xFF15181D.toInt(), inkSoft = 0xFF30353D.toInt(), inkDim = 0xFF4A505A.toInt(),
                fill = Tone.deep(widgetAccent(theme)), track = 0x2E000000, plate = 0x73FFFFFF, light = true,
                shadow = 0x8CFFFFFF.toInt(), stripMin = 0, outline = 0x66000000)
            else WidgetLook(
                panel = 0xFF000000.toInt(), tint = 0xFF000000.toInt(),
                ink = Color.WHITE, inkSoft = 0xFFE6E8EC.toInt(), inkDim = 0xFFC9CDD4.toInt(),
                fill = widgetAccent(theme), track = 0x40FFFFFF, plate = 0x4D000000, light = false,
                shadow = 0x99000000.toInt(), stripMin = 0, outline = 0x80FFFFFF.toInt())
        }
    }
}

/** Draws the parts that views cannot lay out well: the row of times, the bars, the weather icon. */
class Renderer(private val density: Float, private val scale: Float, family: String = "sans-serif", private val fontScale: Float = 1f,
               private val look: WidgetLook = WidgetLook.of(1)) {
    private val regular: Typeface = Typeface.create(family, Typeface.NORMAL)
    private val bold: Typeface = Typeface.create(family, Typeface.BOLD)
    private fun dp(v: Float) = v * density

    /** The text shadow for this look: a crisp light line for letterpress, a soft dark blur otherwise, or none. */
    private fun shade(p: Paint) {
        if (look.shadow == 0) return
        if (look.press) p.setShadowLayer(dp(0.4f), 0f, dp(0.7f), look.shadow) else p.setShadowLayer(dp(2.5f), 0f, dp(1f), look.shadow)
    }
    // Same as Android's "sp": follows the phone's font-size setting, so drawn text matches live text.
    private fun sp(v: Float) = v * density * fontScale * scale

    private val trackColor = look.track
    private val grey = look.inkSoft
    private val dim = look.inkDim
    private val ink = look.ink

    private fun text(size: Float, color: Int, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(size); this.color = color
        typeface = if (bold) this@Renderer.bold else regular
        shade(this)
    }

    private fun fmt(ms: Long, h24: Boolean): String {
        val z = java.time.Instant.ofEpochMilli(ms).atZone(Zones.current)
        val h = if (h24) z.hour else (z.hour % 12).let { if (it == 0) 12 else it }
        return "%d:%02d".format(h, z.minute)
    }

    private fun share(now: Long, a: Long, b: Long) = if (b <= a) 1f else ((now - a).toFloat() / (b - a)).coerceIn(0f, 1f)

    private fun roundBar(c: Canvas, l: Float, t: Float, r: Float, h: Float, frac: Float, fill: Int, track: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = track
        c.drawRoundRect(RectF(l, t, r, t + h), h / 2, h / 2, p)
        if (look.outline != 0) {
            val o = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1f); color = look.outline }
            val e = dp(0.5f)
            c.drawRoundRect(RectF(l + e, t + e, r - e, t + h - e), h / 2, h / 2, o)
        }
        if (frac > 0f) {
            p.color = fill
            val w = ((r - l) * frac).coerceAtLeast(h)
            c.drawRoundRect(RectF(l, t, l + w, t + h), h / 2, h / 2, p)
        }
    }

    /** One column of the row of times. mark: a soft plate behind it (next salah, or the iqama window), or null. */
    data class Cell(val lines: List<String>, val time: String, val salah: Boolean, val mark: Int?, val short: String = lines.first())

    /**
     * Inner side margin of a section: 12 dp when it has a visible box (its text sits inside the box),
     * 0 when it is clear (its text sits on the widget's margin line).
     */
    var sidePadDp = 12f
    val sidePad get() = dp(sidePadDp)

    private fun stripPaint(size: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = regular
        textAlign = Paint.Align.CENTER
        shade(this)
    }

    private class StripLayout(val rows: List<List<Cell>>, val k: Float, val ka: Float, val kt: Float, val natural: Float)

    private val nameSal get() = sp(13f)
    private val nameAux get() = sp(13f) // one size for every name
    private val timeSz get() = sp(15f)
    private val cap = 0.72f
    private val nameToTime get() = dp(11f)
    private val timeToLine get() = dp(10f)
    private val lineW get() = dp(2.2f)
    private val padV get() = dp(10f)
    private val rowGap get() = dp(8f)

    private fun colWidth(c: Cell, k: Float, ka: Float, kt: Float): Float {
        val n = c.lines.maxOf { stripPaint(if (c.salah) nameSal * k else nameAux * ka).measureTextT(it) }
        return maxOf(n, stripPaint(timeSz * kt).measureTextT(c.time))
    }

    /**
     * Rows and type size. Names never break or wrap. If the row is too wide, everything shrinks together,
     * to 90% at most; past that the last extra time is dropped, and so on. Only a row of the five prayers
     * alone shrinks further.
     */
    private fun layoutStrip(widthPx: Int, cells: List<Cell>): StripLayout {
        val inner = widthPx - 2 * sidePad
        // at least 8 dp between columns; tighter than that, short names read better than full ones touching
        val minGap = dp(8f)
        fun total(row: List<Cell>, k: Float) = row.sumOf { colWidth(it, k, k, k).toDouble() }.toFloat() + minGap * (row.size - 1)
        // 1: full names, shrinking to 90%. 2: short names (FJR, DHR...), again to 90%. 3: drop the last extra, retry.
        var row = cells
        while (true) {
            var k = 1f
            while (k > 0.9f && total(row, k) > inner) k = maxOf(0.9f, k * 0.98f)
            if (total(row, k) <= inner) return result(row, k)
            val short = row.map { it.copy(lines = listOf(it.short)) }
            k = 1f
            while (k > 0.9f && total(short, k) > inner) k = maxOf(0.9f, k * 0.98f)
            if (total(short, k) <= inner) return result(short, k)
            val drop = row.indexOfLast { !it.salah }
            if (drop < 0) {
                while (k > 0.5f && total(short, k) > inner) k *= 0.98f
                return result(short, k)
            }
            row = row.toMutableList().also { it.removeAt(drop) }
        }
    }

    private fun result(row: List<Cell>, k: Float): StripLayout {
        val natural = padV + nameSal * k * cap + nameToTime + timeSz * k * cap + timeToLine + lineW / 2 + padV
        return StripLayout(listOf(row), k, k, k, natural)
    }

    fun stripNaturalHeight(widthPx: Int, cells: List<Cell>): Int = layoutStrip(widthPx, cells).natural.toInt()

    /**
     * The row of times. Columns are spread edge to edge inside the same side margin as the bar,
     * so the first name starts where the bar's text starts. Taller targets add equal space above and below.
     */
    fun strip(widthPx: Int, cells: List<Cell>, shade: Int, targetH: Int = 0): Bitmap {
        val L = layoutStrip(widthPx, cells)
        val h = maxOf(L.natural.toInt(), targetH)
        val extra = (h - L.natural) / 2f
        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        // The row's ground: the theme's background colour at the chosen strength (light themes need it stronger)
        val strength = maxOf(shade, look.stripMin)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(strength * 255 / 100, Color.red(look.tint), Color.green(look.tint), Color.blue(look.tint)) }
        if (strength > 0) cv.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), h.toFloat()), dp(16f), dp(16f), bg)
        val nSize = nameSal * L.k
        val tSize = timeSz * L.kt
        val lineH = nSize * 1.2f
        val inner = widthPx - 2 * sidePad
        var top = extra
        // in Arabic the row of times reads right to left, Fajr on the right
        for (rowIn in L.rows) {
            val row = if (Tr.ar) rowIn.reversed() else rowIn
            val content = lineH * (row.maxOf { it.lines.size } - 1) + nSize * cap + nameToTime + tSize * cap + timeToLine + lineW / 2
            val firstNameBase = top + padV + nSize * cap + lineH * (row.maxOf { it.lines.size } - 1)
            val timeBase = firstNameBase + nameToTime + tSize * cap
            val uy = timeBase + timeToLine
            val widths = row.map { colWidth(it, L.k, L.ka, L.kt) }
            val gap = if (row.size > 1) (inner - widths.sum()) / (row.size - 1) else 0f
            var x = sidePad + if (row.size == 1) (inner - widths[0]) / 2 else 0f
            row.forEachIndexed { i, c ->
                val w = widths[i]
                val cx = x + w / 2
                if (c.mark != null) {
                    val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.mark ?: 0 }
                    val m = padV * 0.6f
                    val pl = maxOf(0f, cx - w / 2 - dp(7f)); val pr = minOf(widthPx.toFloat(), cx + w / 2 + dp(7f))
                    cv.drawRoundRect(RectF(pl, top + padV - m, pr, top + padV + content + m), dp(10f), dp(10f), plate)
                }
                val col = if (c.salah) ink else (ink and 0x00FFFFFF) or 0xC8000000.toInt()
                val np = stripPaint(if (c.salah) nameSal * L.k else nameAux * L.ka).apply { color = col }
                val tp = stripPaint(tSize).apply { color = col }
                cv.drawTextT(c.time, cx, timeBase, tp)
                if (c.salah) {
                    val half = tp.measureTextT(c.time) * 0.28f
                    val ul = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; strokeWidth = lineW; strokeCap = Paint.Cap.ROUND; shade(this) }
                    cv.drawLine(cx - half, uy, cx + half, uy, ul)
                }
                var y = timeBase - tSize * cap - nameToTime
                for (line in c.lines.reversed()) {
                    cv.drawTextT(line, cx, y, np)
                    y -= lineH
                }
                x += w + gap
            }
            top += padV + content + padV + rowGap
        }
        return bmp
    }

    /**
     * The widget's background: the theme's ground as one rounded box, with a scatter of faint stars
     * gathered in the top corner (dark themes only). Drawn at low resolution and stretched, so it stays small.
     */
    fun sky(wDp: Int, hDp: Int, opacity: Int, small: Boolean = false, clockTop: Boolean = false, low: Boolean = false): Bitmap {
        // finer where the Kaaba is drawn, so its edges stay sharp
        val k = if (clockTop && look.motif == Motifs.MAKKAH) 2.5f else 1.5f
        val w = (wDp * k).toInt().coerceAtLeast(10); val h = (hDp * k).toInt().coerceAtLeast(10)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val a = opacity * 255 / 100
        val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(a, Color.red(look.tint), Color.green(look.tint), Color.blue(look.tint)) }
        val radius = 24f * k
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, ground)
        // the theme's picture stays inside the box, its rounded corners included
        c.clipPath(android.graphics.Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, android.graphics.Path.Direction.CW) })
        Motifs.draw(c, w.toFloat(), h.toFloat(), k, look.motif, look.tint, opacity / 100f, small, clockTop, low = low)
        return bmp
    }

    /** Largest clock size (sp) whose widest time, such as "12:59", fits in this many dp. */
    /** Width in dp of a line of live text at this size (sp, before the widget's scale). */
    fun textWidthDp(s: String, sizeSp: Float, isBold: Boolean = false): Float {
        val p = Paint().apply { textSize = sizeSp * density * fontScale; typeface = if (isBold) bold else regular }
        return p.measureTextT(s) / density
    }

    fun clockFitSp(roomDp: Float): Float {
        val p = Paint().apply { textSize = 100f * density * fontScale; typeface = bold; letterSpacing = -0.03f }
        val wDp = p.measureTextT("12:59") / density
        return 100f * roomDp / wDp * 0.97f
    }

    /** Height a TextView of this size takes, font padding included. */
    fun textViewHeight(sizeSp: Float): Int {
        val p = Paint().apply { textSize = sp(sizeSp); typeface = regular }
        val fm = p.fontMetricsInt
        return fm.bottom - fm.top
    }

    /** Single bar: the two names and the bar. Times and countdown are views under it. */
    fun singleHeightPx(): Int { val name = text(15f, ink, false); return (-name.ascent() + name.descent() + dp(8f) + dp(10f) + dp(8f)).toInt() }

    fun stagesHeightPx(): Int {
        val n = text(15f, ink, false); val sm = text(15f, grey, false)
        return (dp(8f) - n.ascent() + n.descent() + dp(6f) + dp(10f) + dp(8f) - sm.ascent() + sm.descent()).toInt()
    }

    fun single(widthPx: Int, now: Long, from: Point, to: Point, iqama: Boolean, prefs: Prefs, fromLabel: String, toLabel: String,
               forbidden: PrayerCalc.Forbidden? = null): Bitmap {
        val pad = sidePad
        val name = text(15f, ink, false)
        val h = singleHeightPx()
        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val top = -name.ascent()
        c.drawTextT(fromLabel, pad, top, name)
        c.drawTextT(toLabel, widthPx - pad - name.measureTextT(toLabel), top, name)
        // during a forbidden time: a note in red between the two names, if it fits
        if (forbidden != null) {
            val note = text(14f, forbidRed, false)
            val t = "Forbidden time"; val w = note.measureTextT(t)
            val free = widthPx - 2 * pad - name.measureTextT(fromLabel) - name.measureTextT(toLabel)
            if (w + dp(16f) <= free) c.drawTextT(t, (widthPx - w) / 2f, top, note)
        }
        val barTop = top + name.descent() + dp(8f)
        val fill = look.fill
        val track = trackColor
        roundBar(c, pad, barTop, widthPx - pad, dp(10f), share(now, from.at, to.at), fill, track)
        if (forbidden != null) redStretch(c, pad, barTop, widthPx - pad, dp(10f), from.at, to.at, forbidden)
        return bmp
    }

    /** The red of a forbidden time: softer on dark themes, deeper on light ones. */
    private val forbidRed: Int get() = if (look.light) 0xFFB8432F.toInt() else 0xFFE86A5C.toInt()

    /** The part of a bar (spanning [from, to]) that falls in the forbidden time, drawn in red. */
    private fun redStretch(c: Canvas, l: Float, t: Float, r: Float, h: Float, from: Long, to: Long, f: PrayerCalc.Forbidden) {
        if (to <= from) return
        val a = maxOf(from, f.from); val b = minOf(to, f.to)
        if (b <= a) return
        fun x(ms: Long) = l + (r - l) * ((ms - from).toFloat() / (to - from))
        val x0 = x(a); val x1 = maxOf(x(b), x0 + h)
        c.drawRoundRect(RectF(x0, t, minOf(x1, r), t + h), h / 2, h / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = forbidRed })
    }

    /** Stages: names over even sections, times under them. "Next" and the countdown are views above it. */
    fun stages(widthPx: Int, now: Long, pts: List<Point>, nextIdx: Int, prefs: Prefs, h24: Boolean, forbidden: PrayerCalc.Forbidden? = null): Bitmap {
        val pad = sidePad
        val inner = widthPx - 2 * pad
        val nameDone = text(15f, ink, false)
        val nameNext = text(15f, ink, false)
        val nameLater = text(15f, dim, false)
        val small = text(15f, grey, false)
        val h = stagesHeightPx()
        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val seg = pts.size - 1
        fun xAt(i: Int) = pad + inner * i / seg
        fun place(p: Paint, s: String, i: Int, yy: Float) {
            val w = p.measureTextT(s)
            val x = when (i) { 0 -> pad; seg -> widthPx - pad - w; else -> xAt(i) - w / 2 }
            c.drawTextT(s, x, yy, p)
        }
        val ny = dp(8f) - nameDone.ascent()
        // prayers in full ink, and the time being counted down to; the other times between them faded
        pts.forEachIndexed { i, p -> place(if (p.salah) nameDone else if (i == nextIdx) nameNext else nameLater, p.name, i, ny) }
        val barTop = ny + nameDone.descent() + dp(6f)
        val gap = dp(5f)
        for (i in 0 until seg) {
            val l = xAt(i) + if (i == 0) 0f else gap / 2
            val r = xAt(i + 1) - if (i == seg - 1) 0f else gap / 2
            roundBar(c, l, barTop, r, dp(10f), share(now, pts[i].at, pts[i + 1].at), look.fill, trackColor)
            if (forbidden != null) redStretch(c, l, barTop, r, dp(10f), pts[i].at, pts[i + 1].at, forbidden)
        }
        val ty = barTop + dp(10f) + dp(8f) - small.ascent()
        pts.forEachIndexed { i, p -> place(small, fmt(p.at, h24), i, ty) }
        return bmp
    }

    /** The 1x1 ring: a track and the share of the period gone, with round ends. */
    fun ring(sizePx: Int, frac: Float, colour: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val sw = dp(4f)
        val r = RectF(sw / 2 + dp(1f), sw / 2 + dp(1f), sizePx - sw / 2 - dp(1f), sizePx - sw / 2 - dp(1f))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND }
        shade(p)
        p.color = if (look.light) 0x33000000 else 0x4DFFFFFF
        c.drawOval(r, p)
        p.color = colour
        if (frac > 0.005f) c.drawArc(r, -90f, 360f * frac.coerceIn(0f, 1f), false, p)
        return bmp
    }

    /**
     * A Hijri month as a grid: week-day letters, then each day with its Hijri number large and the
     * Gregorian date small under it. Today has a ring, marked days are gold, the White Days underlined.
     */
    /** One day in the month grid: its big number, the other calendar's small number, and its marks. */
    data class DayCell(val big: Int, val small: Int, val occasion: Boolean, val whiteDay: Boolean, val today: Boolean)

    /**
     * The month grid, Sunday first. Occasions in the accent colour; the White Days carry a thin line
     * under the number; today has a ring. Drawn at the size it is shown, so it is never squeezed.
     */
    fun month(widthPx: Int, heightPx: Int, cells: List<DayCell>, firstWeekday: Int): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rows = (firstWeekday + cells.size + 6) / 7
        val head = dp(18f)
        val cw = widthPx / 7f
        val rh = (heightPx - head) / rows
        val big = text(minOf(15f, rh / dp(1f) * 0.42f / (fontScale * scale)).coerceAtLeast(9f), ink, false).apply { textAlign = Paint.Align.CENTER }
        val small = text(minOf(10f, rh / dp(1f) * 0.28f / (fontScale * scale)).coerceAtLeast(7f), dim, false).apply { textAlign = Paint.Align.CENTER }
        val wk = text(10f, dim, false).apply { textAlign = Paint.Align.CENTER }
        Tr.weekLetters().forEachIndexed { i, l -> c.drawTextT(l, cw * i + cw / 2, head - dp(6f), wk) }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.5f); color = look.fill }
        val under = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.fill; strokeWidth = dp(1.3f); strokeCap = Paint.Cap.ROUND }
        cells.forEachIndexed { i, d ->
            val slot = firstWeekday + i
            val cx = cw * (slot % 7) + cw / 2
            val top = head + rh * (slot / 7)
            val bigY = top + rh * 0.5f
            big.color = if (d.occasion) look.fill else ink
            c.drawTextT(d.big.toString(), cx, bigY, big)
            val smallY = bigY + small.textSize * 1.25f
            c.drawTextT(d.small.toString(), cx, smallY, small)
            // the White Days: a thin line under the pair of numbers
            if (d.whiteDay) { val uy = smallY + dp(3.5f); c.drawLine(cx - dp(6f), uy, cx + dp(6f), uy, under) }
            if (d.today) {
                val rw = minOf(cw, rh) * 0.46f
                c.drawRoundRect(RectF(cx - rw, top + rh * 0.08f, cx + rw, top + rh * 0.95f), dp(8f), dp(8f), ring)
            }
        }
        return bmp
    }

    /** Weather icon: clear (sun or moon), partly, cloud, fog, rain, snow, storm. */
    fun weatherIcon(code: Int, day: Boolean): Bitmap {
        val s = dp(32f).toInt()
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val u = s / 20f
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (look.light) 0xFFD9981E.toInt() else Color.rgb(255, 210, 90) }
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (look.light) 0xFF8A6A1F.toInt() else Color.rgb(244, 236, 208) }
        // on a light ground pale marks would vanish: deeper colours, and on a light wallpaper a soft edge too
        val onLight = look.light
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (onLight) 0xFF9AA3B0.toInt() else Color.WHITE }
        if (onLight && look.shadow != 0 && !look.press) for (pp in listOf(sun, moon, cloud)) pp.setShadowLayer(u * 0.8f, 0f, u * 0.3f, 0x59000000)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (look.light) 0xFF4585BA.toInt() else Color.rgb(170, 215, 255); strokeWidth = 1.6f * u; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
        fun cloudAt(dy: Float) {
            val path = Path()
            path.addCircle(7f * u, 12f * u + dy, 3.6f * u, Path.Direction.CW)
            path.addCircle(11f * u, 10f * u + dy, 4.6f * u, Path.Direction.CW)
            path.addCircle(14.6f * u, 12.6f * u + dy, 3f * u, Path.Direction.CW)
            path.addRect(7f * u, 12f * u + dy, 14.6f * u, 15.6f * u + dy, Path.Direction.CW)
            c.drawPath(path, cloud)
        }
        fun sunOrMoon(cx: Float, cy: Float, r: Float) {
            if (day) {
                c.drawCircle(cx, cy, r, sun)
                val ray = Paint(sun).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * u; strokeCap = Paint.Cap.ROUND }
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    c.drawLine(cx + (r + 1.4f * u) * Math.cos(a).toFloat(), cy + (r + 1.4f * u) * Math.sin(a).toFloat(),
                        cx + (r + 3f * u) * Math.cos(a).toFloat(), cy + (r + 3f * u) * Math.sin(a).toFloat(), ray)
                }
            } else {
                val p = Path()
                p.addCircle(cx, cy, r + u, Path.Direction.CW)
                val cut = Path()
                cut.addCircle(cx + r * 0.7f, cy - r * 0.5f, r, Path.Direction.CW)
                p.op(cut, Path.Op.DIFFERENCE)
                c.drawPath(p, moon)
            }
        }
        when {
            code <= 1 -> sunOrMoon(10f * u, 10f * u, 4.6f * u)
            code == 2 -> { sunOrMoon(13f * u, 7f * u, 3.4f * u); cloudAt(1.5f * u) }
            code == 3 -> cloudAt(0f)
            code <= 48 -> { cloudAt(-2f * u); c.drawLine(4f * u, 17f * u, 16f * u, 17f * u, line); c.drawLine(6f * u, 19f * u, 14f * u, 19f * u, line) }
            code in 71..77 || code == 85 || code == 86 -> { cloudAt(-3f * u); for (x in listOf(6f, 10f, 14f)) c.drawCircle(x * u, 17.5f * u, 1.1f * u, cloud) }
            code >= 95 -> { cloudAt(-3f * u); val b = Path(); b.moveTo(10.8f * u, 13f * u); b.lineTo(7.6f * u, 16.6f * u); b.lineTo(9.8f * u, 16.6f * u); b.lineTo(9f * u, 19.4f * u); b.lineTo(12.6f * u, 15.6f * u); b.lineTo(10.2f * u, 15.6f * u); b.close(); c.drawPath(b, sun) }
            else -> { cloudAt(-3f * u); for (x in listOf(6.4f, 10.4f, 14.4f)) c.drawLine(x * u, 15f * u, (x - 1f) * u, 18.4f * u, line) }
        }
        return bmp
    }
}
