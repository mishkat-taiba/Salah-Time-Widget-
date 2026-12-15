package com.mishkat.salahwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface

/** Draws the parts that views cannot lay out well: the row of times, the bars, the weather icon. */
class Renderer(private val density: Float, private val scale: Float, family: String = "sans-serif") {
    private val regular: Typeface = Typeface.create(family, Typeface.NORMAL)
    private val bold: Typeface = Typeface.create(family, Typeface.BOLD)
    private fun dp(v: Float) = v * density
    private fun sp(v: Float) = v * density * scale

    private val trackColor = Color.rgb(85, 86, 92)
    private val grey = Color.rgb(217, 218, 222)
    private val dim = Color.rgb(169, 171, 177)

    private fun text(size: Float, color: Int, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(size); this.color = color
        typeface = if (bold) this@Renderer.bold else regular
    }

    private fun fmt(ms: Long, h24: Boolean): String {
        val z = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
        val h = if (h24) z.hour else (z.hour % 12).let { if (it == 0) 12 else it }
        return "%d:%02d".format(h, z.minute)
    }

    private fun share(now: Long, a: Long, b: Long) = if (b <= a) 1f else ((now - a).toFloat() / (b - a)).coerceIn(0f, 1f)

    private fun roundBar(c: Canvas, l: Float, t: Float, r: Float, h: Float, frac: Float, fill: Int, track: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = track
        c.drawRoundRect(RectF(l, t, r, t + h), h / 2, h / 2, p)
        if (frac > 0f) {
            p.color = fill
            val w = ((r - l) * frac).coerceAtLeast(h)
            c.drawRoundRect(RectF(l, t, l + w, t + h), h / 2, h / 2, p)
        }
    }

    /** One column of the row of times. mark: a soft plate behind it (next salah, or the iqama window), or null. */
    data class Cell(val lines: List<String>, val time: String, val salah: Boolean, val mark: Int?)

    /** The times. One row when they fit, else two rows (5 and 4). Type shrinks together until every column fits. */
    fun strip(widthPx: Int, cells: List<Cell>, shade: Int): Bitmap {
        val padX = dp(3f)
        val oneRow = (widthPx - 2 * padX) / cells.size >= dp(36f) * scale.coerceAtMost(1f)
        val rows = if (oneRow) listOf(cells) else listOf(cells.take(5), cells.drop(5))
        val perRow = rows.maxOf { it.size }
        val colW = (widthPx - 2 * padX) / perRow
        val fit = colW * 0.84f // leaves a clear gap between columns
        fun paint(size: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = regular
            textAlign = Paint.Align.CENTER
            setShadowLayer(dp(2.5f), 0f, dp(1f), 0x66000000)
        }
        val nameSal = sp(13.5f); val nameAux = sp(12f)
        val timeSal = sp(15f); val timeAux = sp(15f)
        // Salah names, other names and times each shrink on their own, so a long label such as
        // "Last ⅓" can get smaller without changing the size of the salah names.
        var k = 1f      // salah names
        var ka = 1f     // other names
        var kt = 1f     // times
        for (c in cells) {
            val wn = c.lines.maxOf { paint(if (c.salah) nameSal else nameAux).measureText(it) }
            val wt = paint(if (c.salah) timeSal else timeAux).measureText(c.time)
            if (c.salah) { if (wn * k > fit) k = fit / wn } else { if (wn * ka > fit) ka = fit / wn }
            if (wt * kt > fit) kt = fit / wt
        }
        ka = minOf(ka, k * nameSal / nameAux) // other names never larger than salah names
        // Vertical rhythm, measured from the visible tops and bottoms of the letters,
        // so the space above the names equals the space below the underline.
        val cap = 0.72f
        val nSize = nameSal * k
        val tSize = timeSal * kt
        val lineH = nSize * 1.2f
        val padV = dp(10f)           // equal top and bottom space inside the row
        val nameToTime = dp(8f)
        val timeToLine = dp(10f)     // underline sits well below the digits
        val lineW = dp(2.2f)
        fun content(row: List<Cell>) = lineH * (row.maxOf { it.lines.size } - 1) + nSize * cap + nameToTime + tSize * cap + timeToLine + lineW / 2
        val rowGap = dp(8f)
        val h = (rows.sumOf { (padV + content(it) + padV).toDouble() }.toFloat() + rowGap * (rows.size - 1)).toInt()
        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(shade * 255 / 100, 0, 0, 0) }
        if (shade > 0) cv.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), h.toFloat()), dp(16f), dp(16f), bg)
        var top = 0f
        for (row in rows) {
            val inner = content(row)
            val firstNameBase = top + padV + nSize * cap
            val extra = lineH * (row.maxOf { it.lines.size } - 1)
            val timeBase = firstNameBase + extra + nameToTime + tSize * cap
            val uy = timeBase + timeToLine
            // Centre a shorter row under a longer one.
            val offset = padX + (perRow - row.size) * colW / 2
            row.forEachIndexed { i, c ->
                val cx = offset + colW * i + colW / 2
                // Next salah: a darker plate behind the whole column, with the same space above and below.
                if (c.mark != null) {
                    val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.mark ?: 0 }
                    val m = padV * 0.6f
                    cv.drawRoundRect(RectF(cx - colW / 2 + dp(1.5f), top + padV - m, cx + colW / 2 - dp(1.5f), top + padV + inner + m), dp(10f), dp(10f), plate)
                }
                val col = if (c.salah) Color.WHITE else 0xC8FFFFFF.toInt()
                val np = paint(if (c.salah) nameSal * k else nameAux * ka).apply { color = col }
                val tp = paint((if (c.salah) timeSal else timeAux) * kt).apply { color = col }
                cv.drawText(c.time, cx, timeBase, tp)
                if (c.salah) {
                    val half = tp.measureText(c.time) * 0.28f
                    val ul = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; strokeWidth = lineW; strokeCap = Paint.Cap.ROUND; setShadowLayer(dp(2f), 0f, dp(1f), 0x55000000) }
                    cv.drawLine(cx - half, uy, cx + half, uy, ul)
                }
                // Names: last line just above the time.
                var y = timeBase - tSize * cap - nameToTime
                for (line in c.lines.reversed()) {
                    cv.drawText(line, cx, y, np)
                    y -= lineH
                }
            }
            top += padV + inner + padV + rowGap
        }
        return bmp
    }

    /** Single bar: the two names and the bar. Times and countdown are views under it. */
    fun single(widthPx: Int, now: Long, from: Point, to: Point, iqama: Boolean, prefs: Prefs, fromLabel: String, toLabel: String): Bitmap {
        val pad = dp(16f)
        val name = text(15f, Color.WHITE, true)
        val h = (-name.ascent() + name.descent() + dp(8f) + dp(10f) + dp(8f)).toInt()
        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val top = -name.ascent()
        c.drawText(fromLabel, pad, top, name)
        c.drawText(toLabel, widthPx - pad - name.measureText(toLabel), top, name)
        val barTop = top + name.descent() + dp(8f)
        val fill = if (iqama) prefs.iqamaColor else Color.WHITE
        val track = if (iqama) Color.rgb(47, 107, 83) else trackColor
        roundBar(c, pad, barTop, widthPx - pad, dp(10f), share(now, from.at, to.at), fill, track)
        return bmp
    }

    /** Stages: names over even sections, times under them. "Next" and the countdown are views above it. */
    fun stages(widthPx: Int, now: Long, pts: List<Point>, nextIdx: Int, prefs: Prefs, h24: Boolean): Bitmap {
        val pad = dp(16f)
        val inner = widthPx - 2 * pad
        val nameDone = text(14f, Color.WHITE, true)
        val nameNext = text(14f, prefs.nextColor, true)
        val nameLater = text(14f, dim, true)
        val small = text(13f, grey, false)
        val h = (dp(8f) - nameDone.ascent() + nameDone.descent() + dp(6f) + dp(10f) + dp(8f) - small.ascent() + small.descent()).toInt()
        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val seg = pts.size - 1
        fun xAt(i: Int) = pad + inner * i / seg
        fun place(p: Paint, s: String, i: Int, yy: Float) {
            val w = p.measureText(s)
            val x = when (i) { 0 -> pad; seg -> widthPx - pad - w; else -> xAt(i) - w / 2 }
            c.drawText(s, x, yy, p)
        }
        val ny = dp(8f) - nameDone.ascent()
        pts.forEachIndexed { i, p -> place(if (i < nextIdx) nameDone else if (i == nextIdx) nameNext else nameLater, p.name, i, ny) }
        val barTop = ny + nameDone.descent() + dp(6f)
        val gap = dp(5f)
        for (i in 0 until seg) {
            val l = xAt(i) + if (i == 0) 0f else gap / 2
            val r = xAt(i + 1) - if (i == seg - 1) 0f else gap / 2
            roundBar(c, l, barTop, r, dp(10f), share(now, pts[i].at, pts[i + 1].at), Color.WHITE, trackColor)
        }
        val ty = barTop + dp(10f) + dp(8f) - small.ascent()
        pts.forEachIndexed { i, p -> place(small, fmt(p.at, h24), i, ty) }
        return bmp
    }

    /** Weather icon: clear (sun or moon), partly, cloud, fog, rain, snow, storm. */
    fun weatherIcon(code: Int, day: Boolean): Bitmap {
        val s = dp(32f).toInt()
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val u = s / 20f
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 210, 90) }
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(244, 236, 208) }
        val cloud = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(170, 215, 255); strokeWidth = 1.6f * u; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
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
