package com.mishkat.salahwidget

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Each theme's picture behind the widget, drawn faintly over its ground:
 * Night navy: stars. Classic: an eight-pointed-star lattice. Madinah green: palm fronds hanging from the corner.
 * Desert night: a mountain rising on the right under stars. Paper: squared exercise paper with a red margin and
 * a ten-pointed star being drawn in grey. Makkah: the rings of the mataf (the gold band is drawn by the widget, in a gap).
 */
object Motifs {
    const val NAVY = 0; const val CLASSIC = 1; const val GREEN = 2; const val DESERT = 3; const val PAPER = 4; const val MAKKAH = 5

    /** u: px per dp. fa: 0..1, the widget's opacity, so a see-through widget shows less. small: a 1x1. */
    fun draw(c: Canvas, w: Float, h: Float, u: Float, theme: Int, ground: Int, fa: Float, small: Boolean) {
        if (fa <= 0f) return
        when (theme) {
            NAVY -> stars(c, w, h, u, fa, small)
            CLASSIC -> lattice(c, w, h, u, ground, fa, small)
            GREEN -> palms(c, w, h, u, ground, fa, small)
            DESERT -> mountains(c, w, h, u, ground, fa, small)
            PAPER -> paper(c, w, h, u, fa, small)
            MAKKAH -> rings(c, w, h, u, fa, small)
        }
    }

    private fun argb(col: Int, a: Float): Int = (((a.coerceIn(0f, 1f) * 255).toInt()) shl 24) or (col and 0xFFFFFF)
    private fun stroke(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private fun fill() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun stars(c: Canvas, w: Float, h: Float, u: Float, fa: Float, small: Boolean) {
        val rnd = Random(1448)
        val p = fill()
        // a 1x1 gets a floor of stars spread over more of its box, not a share of a big widget's count
        val count = if (small) 26 else (46 * (w * h) / (360f * 400f * u * u)).toInt().coerceIn(26, 46)
        repeat(count) {
            val fx = 1f - rnd.nextDouble().pow(1.8).toFloat() * (if (small) 0.95f else 0.75f)
            val fy = rnd.nextDouble().pow(1.8).toFloat() * (if (small) 0.85f else 0.6f)
            val near = (fx - 0.25f).coerceAtLeast(0f) * (1f - fy)
            val size = (0.6f + rnd.nextFloat() * (if (rnd.nextInt(9) == 0) 1.6f else 0.8f)) * u * 0.7f
            p.color = argb(0xFFFAEB, fa * (0.25f + 0.6f * near * rnd.nextFloat()))
            c.drawCircle(fx * w, fy * h, size, p)
        }
    }

    /** Fades out from the top-right corner. */
    private fun fade(i: Int, j: Int, cols: Int, rows: Int, small: Boolean): Float {
        val d = hypot(i.toFloat() / cols * (if (small) 1f else 1.6f), j.toFloat() / rows * 1.4f)
        return 0.32f * max(0f, 1f - d * (if (small) 1.3f else 1f))
    }

    private fun lattice(c: Canvas, w: Float, h: Float, u: Float, ground: Int, fa: Float, small: Boolean) {
        val cell = (if (small) 22 else 34) * u
        val line = Tone.mix(ground, 0xFFF6DF94.toInt(), 0.5f)
        val p = stroke(0.8f * u)
        val cols = (w / cell).toInt() + 2; val rows = (h / cell).toInt() + 2
        val path = Path()
        for (j in 0 until rows) for (i in 0 until cols) {
            val a = fade(i, j, cols, rows, small)
            if (a <= 0.01f) continue
            p.color = argb(line, a * fa)
            val cx = w - i * cell; val cy = j * cell; val r = cell * 0.42f
            for (rot in floatArrayOf(0f, (Math.PI / 4).toFloat())) {
                path.reset()
                for (k in 0 until 4) {
                    val ang = rot + k * (Math.PI / 2).toFloat() + (Math.PI / 4).toFloat()
                    if (k == 0) path.moveTo(cx + r * cos(ang), cy + r * sin(ang)) else path.lineTo(cx + r * cos(ang), cy + r * sin(ang))
                }
                path.close(); c.drawPath(path, p)
            }
            c.drawLine(cx + r * 0.75f, cy, cx + cell - r * 0.75f, cy, p)
            c.drawLine(cx, cy + r * 0.75f, cx, cy + cell - r * 0.75f, p)
        }
    }

    /** A date-palm frond: a curved stem with narrow tapered leaflets in a V along it. */
    private fun frond(c: Canvas, x0: Float, y0: Float, angDeg: Float, length: Float, bend: Float, col: Int, u: Float) {
        val n = 60
        val xs = FloatArray(n + 1); val ys = FloatArray(n + 1); val angs = FloatArray(n + 1)
        var x = x0; var y = y0
        val ang = Math.toRadians(angDeg.toDouble()).toFloat()
        for (i in 0..n) {
            val t = i.toFloat() / n; val a = ang + bend * t * t
            xs[i] = x; ys[i] = y; angs[i] = a
            x += cos(a) * length / n; y += sin(a) * length / n
        }
        val sp = stroke(1.4f * u).apply { color = col }
        val stem = Path().apply { moveTo(xs[0], ys[0]); for (i in 1..n) lineTo(xs[i], ys[i]) }
        c.drawPath(stem, sp)
        val fp = fill().apply { color = col }
        val sgn = if (bend >= 0) 1f else -1f
        val leaf = Path()
        var i = 6
        while (i < n) {
            val t = i.toFloat() / n
            val ll = length * 0.30f * (1 - 0.75f * t); val wid = (2.6f - 1.6f * t) * u
            for (s in intArrayOf(-1, 1)) {
                val la = angs[i] + s * Math.toRadians(42.0).toFloat() + sgn * Math.toRadians(10.0).toFloat()
                val ex = xs[i] + cos(la) * ll; val ey = ys[i] + sin(la) * ll
                val nx = -sin(la) * wid / 2; val ny = cos(la) * wid / 2
                val mx = xs[i] + cos(la) * ll * 0.35f; val my = ys[i] + sin(la) * ll * 0.35f
                leaf.reset(); leaf.moveTo(xs[i], ys[i]); leaf.lineTo(mx + nx, my + ny); leaf.lineTo(ex, ey); leaf.lineTo(mx - nx, my - ny); leaf.close()
                c.drawPath(leaf, fp)
            }
            i += 3
        }
    }

    private fun palms(c: Canvas, w: Float, h: Float, u: Float, ground: Int, fa: Float, small: Boolean) {
        val green = 0xFF6FB08A.toInt()
        val leaf = argb(Tone.mix(ground, green, 0.30f), fa); val leaf2 = argb(Tone.mix(ground, green, 0.18f), fa)
        // two long fronds from the corner, the top one hanging well into the widget, and a short one down the right side
        if (small) {
            frond(c, w * 1.04f, h * 0.04f, 178f, w * 0.99f, -0.9f, leaf, u)
            frond(c, w * 1.06f, -h * 0.02f, 150f, w * 0.74f, -0.6f, leaf2, u)
            frond(c, w * 1.03f, h * 0.02f, 122f, w * 0.40f, -0.4f, leaf2, u)
        } else {
            val l = min(h, 200 * u) * 1.28f
            frond(c, w + 8 * u, 8 * u, 178f, l * 0.92f, -1.0f, leaf, u)
            frond(c, w + 6 * u, -6 * u, 150f, l * 0.7f, -0.7f, leaf2, u)
            frond(c, w + 12 * u, -14 * u, 205f, l * 0.75f, -1.1f, leaf2, u)
            frond(c, w + 4 * u, 0f, 122f, l * 0.38f, -0.45f, leaf2, u)
        }
    }

    private fun mountains(c: Canvas, w: Float, h: Float, u: Float, ground: Int, fa: Float, small: Boolean) {
        val rnd = Random(7); val sp = fill()
        repeat(if (small) 14 else 22) {
            val x = rnd.nextFloat() * w; val y = rnd.nextFloat().pow(1.6f) * h * 0.45f
            sp.color = argb(0xFFF5E0, fa * (0.15f + 0.35f * rnd.nextFloat()))
            c.drawCircle(x, y, (0.5f + rnd.nextFloat() * 0.7f) * u * 0.8f, sp)
        }
        val sand = 0xFFA98C66.toInt()
        // the range's height follows the box up to a point, so on a tall app screen it stays in the lower part
        val hh = min(h, 410 * u)
        // the far range has a clear summit on the right; a softer ridge lies in front
        data class Layer(val seed: Long, val base: Float, val amp: Float, val peakAt: Float, val peakH: Float, val col: Int)
        for (l in listOf(Layer(3, 0.86f, 0.16f, 0.78f, if (small) 0.24f else 0.258f, Tone.mix(ground, sand, 0.14f)),
                         Layer(11, 0.96f, 0.10f, 0.30f, 0.06f, Tone.mix(ground, sand, 0.24f)))) {
            val r2 = Random(l.seed)
            val waves = listOf(2.2f to 0.5f, 4.7f to 0.25f, 9.5f to 0.1f).map { (f, a) -> Triple(f * (0.8f + 0.4f * r2.nextFloat()), r2.nextFloat() * 6.28f, a) }
            val path = Path(); path.moveTo(0f, h)
            for (i in 0..200) {
                val x = i / 200f
                val ridge = waves.sumOf { (f, p, a) -> (a * (1 - abs(sin(f * x * 3.14f + p)))).toDouble() }.toFloat()
                val main = l.peakH * exp(-abs((x - l.peakAt) / 0.16f).pow(1.3f))
                path.lineTo(x * w, h - hh * ((1 - l.base) + l.amp * ridge + main))
            }
            path.lineTo(w, h); path.close()
            c.drawPath(path, fill().apply { color = argb(l.col, fa) })
        }
    }

    val PAPER_RED: Int = 0xFFB84A3E.toInt()

    private fun paper(c: Canvas, w: Float, h: Float, u: Float, fa: Float, small: Boolean) {
        // squared paper
        val grid = stroke(0.5f * u).apply { color = argb(0x2F5D50, 0.11f * fa); strokeCap = Paint.Cap.BUTT }
        val cell = 5 * u
        var x = 0f; while (x <= w) { c.drawLine(x, 0f, x, h, grid); x += cell }
        var y = 0f; while (y <= h) { c.drawLine(0f, y, w, y, grid); y += cell }
        // the red margin
        val m = (if (small) 8 else 10) * u
        c.drawLine(m, 0f, m, h, stroke(0.8f * u).apply { color = argb(PAPER_RED, 0.55f * fa); strokeCap = Paint.Cap.BUTT })
        if (small) return
        // a ten-pointed star mid-construction, in grey pencil: the circle, the guides, the star, the compass marks
        val grey = 0x6F7277
        val r = min(min(w, h) * 0.19f, 38 * u); val cx = w - r * 1.45f; val cy = r * 1.45f
        val thin = stroke(0.6f * u).apply { color = argb(grey, 0.11f * fa) }
        c.drawCircle(cx, cy, r, thin)
        val dashed = stroke(0.6f * u).apply { color = argb(grey, 0.11f * fa); pathEffect = DashPathEffect(floatArrayOf(1.6f * u, 1.8f * u), 0f); strokeCap = Paint.Cap.BUTT }
        for (k in 0 until 5) {
            val a = (-Math.PI / 2 + k * Math.PI / 5).toFloat()
            c.drawLine(cx - r * 1.2f * cos(a), cy - r * 1.2f * sin(a), cx + r * 1.2f * cos(a), cy + r * 1.2f * sin(a), dashed)
        }
        val star = Path()
        for (k in 0..10) {
            val a = (-Math.PI / 2 + k * 3 * 2 * Math.PI / 10).toFloat()
            if (k == 0) star.moveTo(cx + r * cos(a), cy + r * sin(a)) else star.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
        star.close()
        c.drawPath(star, stroke(0.85f * u).apply { color = argb(grey, 0.22f * fa) })
        val marks = stroke(0.6f * u).apply { color = argb(grey, 0.14f * fa) }
        for (k in 0 until 10) {
            val a = -Math.PI / 2 + k * Math.PI / 5
            val px = cx + r * cos(a).toFloat(); val py = cy + r * sin(a).toFloat()
            val start = Math.toDegrees(a + Math.PI - 0.5).toFloat()
            c.drawArc(RectF(px - 3 * u, py - 3 * u, px + 3 * u, py + 3 * u), start, Math.toDegrees(1.0).toFloat(), false, marks)
        }
        c.drawCircle(cx, cy, 0.9f * u, fill().apply { color = argb(grey, 0.22f * fa) })
    }

    private const val GOLD = 0xD9B25C

    private fun rings(c: Canvas, w: Float, h: Float, u: Float, fa: Float, small: Boolean) {
        val cx = w * 1.02f; val cy = -h * 0.05f
        val step = (if (small) 9 else 14) * u
        val big = max(w, h)
        val p = stroke(0.9f * u)
        var r = step
        while (r < big * 1.3f) {
            val a = 0.42f * max(0f, 1 - r / (big * (if (small) 1.1f else 0.95f)))
            if (a > 0.01f) { p.color = argb(Tone.mix(0xFF000000.toInt(), 0xFFD4AF5A.toInt(), 0.75f), a * fa); c.drawCircle(cx, cy, r, p) }
            r += step
        }
    }

    /** Makkah's gold band: two fine gold rules with a soft gold sheen between them, fading out at both ends. */
    fun band(wPx: Int, hPx: Int, u: Float, fa: Float): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(wPx.coerceAtLeast(1), hPx.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); val w = wPx.toFloat(); val h = hPx.toFloat()
        fun grad(stops: FloatArray, alphas: FloatArray) = LinearGradient(0f, 0f, w, 0f, alphas.map { argb(GOLD, it * fa) }.toIntArray(), stops, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, fill().apply { shader = grad(floatArrayOf(0f, 0.2f, 0.8f, 1f), floatArrayOf(0f, 0.3f, 0.3f, 0f)) })
        val line = stroke(0.8f * u).apply { shader = grad(floatArrayOf(0f, 0.15f, 0.85f, 1f), floatArrayOf(0f, 0.85f, 0.85f, 0f)); strokeCap = Paint.Cap.BUTT }
        c.drawLine(0f, 0.4f * u, w, 0.4f * u, line); c.drawLine(0f, h - 0.4f * u, w, h - 0.4f * u, line)
        return bmp
    }
}
