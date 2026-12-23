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
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Each theme's picture behind the widget, drawn faintly over its ground:
 * Night navy: stars. Classic: an eight-pointed-star lattice. Madinah green: palm fronds hanging from the corner.
 * Desert night: a mountain rising on the right under stars. Paper: squared exercise paper with a red margin and
 * a ten-pointed star being drawn in grey. Kiswa Gold: the rings of the mataf round the Kaaba (the gold band is drawn by the widget, in a gap).
 */
object Motifs {
    const val NAVY = 0; const val CLASSIC = 1; const val GREEN = 2; const val DESERT = 3; const val PAPER = 4; const val MAKKAH = 5; const val MARBLE = 8; const val ROSE = 9

    /** Where the marble slab comes from: set once from any context before drawing (the widget and the app both do). */
    private var res: android.content.res.Resources? = null
    private var slab: android.graphics.Bitmap? = null
    fun init(context: android.content.Context) { if (res == null) res = context.applicationContext.resources }

    /**
     * u: px per dp. fa: 0..1, the widget's opacity, so a see-through widget shows less. small: a 1x1.
     * app: behind the app's pages, where every corner has text: the paper without its star. inset: the status bar over the top.
     * clockTop: the widget opens with the clock and the weather, so the picture is placed clear of them.
     */
    fun draw(c: Canvas, w: Float, h: Float, u: Float, theme: Int, ground: Int, fa: Float, small: Boolean, clockTop: Boolean = false, app: Boolean = false, inset: Float = 0f, low: Boolean = false) {
        if (fa <= 0f) return
        when (theme) {
            NAVY -> stars(c, w, h, u, fa, small)
            CLASSIC -> lattice(c, w, h, u, ground, fa, small)
            GREEN -> palms(c, w, h, u, ground, fa, small)
            DESERT -> mountains(c, w, h, u, ground, fa, small, low, app)
            PAPER -> paper(c, w, h, u, fa, small || app, clockTop, margin = if (small) 8f else 10f)
            MAKKAH -> rings(c, w, h, u, fa, small, clockTop, app)
            MARBLE -> marble(c, w, h, fa)
            ROSE -> roses(c, w, h, u, ground, fa, small, spray = clockTop || app, top = if (app) inset else 0f)
        }
        // the North Star, in the same place on both night skies
        if (theme == NAVY || theme == DESERT) northStar(c, w * 0.62f, inset + if (small) h * 0.16f else min(h * 0.16f, 30 * u), u, fa)
    }

    /** A brighter star with a soft glow and four fine rays: Polaris. */
    fun northStar(c: Canvas, x: Float, y: Float, u: Float, fa: Float) {
        // a touch brighter than the other stars, not a feature of its own
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(x, y, 4.5f * u, intArrayOf(argb(0xFFF6DC, 0.35f * fa), argb(0xFFF6DC, 0f)), null, Shader.TileMode.CLAMP)
        }
        c.drawCircle(x, y, 4.5f * u, glow)
        val ray = stroke(0.5f * u).apply { color = argb(0xFFFAEB, 0.5f * fa) }
        c.drawLine(x - 3.2f * u, y, x + 3.2f * u, y, ray)
        c.drawLine(x, y - 4f * u, x, y + 4f * u, ray)
        c.drawCircle(x, y, 1.1f * u, fill().apply { color = argb(0xFFFFFF, 0.95f * fa) })
    }

    /** White marble: the slab picture, cropped to fill the box without stretching. */
    private fun marble(c: Canvas, w: Float, h: Float, fa: Float) {
        val b = slab ?: res?.let { android.graphics.BitmapFactory.decodeResource(it, R.drawable.marble_slab) }?.also { slab = it } ?: return
        val scale = max(w / b.width, h / b.height)
        val sw = w / scale; val sh = h / scale
        val left = (b.width - sw) / 2; val top = (b.height - sh) / 2
        c.drawBitmap(b, android.graphics.Rect(left.toInt(), top.toInt(), (left + sw).toInt(), (top + sh).toInt()), RectF(0f, 0f, w, h),
            Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (255 * fa).toInt() })
    }

    private fun argb(col: Int, a: Float): Int = (((a.coerceIn(0f, 1f) * 255).toInt()) shl 24) or (col and 0xFFFFFF)
    private fun stroke(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private fun fill() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun stars(c: Canvas, w: Float, h: Float, u: Float, fa: Float, small: Boolean) {
        val rnd = Random(1448)
        val p = fill()
        // a 1x1 gets a floor of stars spread over more of its box, not a share of a big widget's count
        val count = if (small) 40 else (90 * (w * h) / (360f * 400f * u * u)).toInt().coerceIn(50, 90)
        repeat(count) {
            val fx = 1f - rnd.nextDouble().pow(1.5).toFloat() * (if (small) 0.95f else 0.9f)
            val fy = rnd.nextDouble().pow(1.5).toFloat() * (if (small) 0.9f else 0.75f)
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
        val line = Tone.mix(ground, 0xFFE9B25A.toInt(), 0.6f)
        val p = stroke(0.9f * u)
        val cols = (w / cell).toInt() + 2; val rows = (h / cell).toInt() + 2
        val path = Path()
        for (j in 0 until rows) for (i in 0 until cols) {
            val a = fade(i, j, cols, rows, small) * 1.44f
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

    /** Damask Rose: a spray of roses hanging from the top edge between the clock and the weather, and a few fallen petals. */
    private fun roses(c: Canvas, w: Float, h: Float, u: Float, ground: Int, fa: Float, small: Boolean, spray: Boolean, top: Float) {
        val ink = 0xFFE8C0CA.toInt()
        val petal = fill().apply { color = argb(0xE8AFC0, 0.59f * fa) }
        val rnd = Random(9)
        for ((fx, fy) in listOf(0.49f to 0.29f, 0.54f to 0.38f, 0.97f to 0.48f, 0.29f to 0.69f, 0.91f to 0.68f, 0.67f to 0.92f, 0.11f to 0.94f)) {
            if (small && fx < 0.4f) continue
            val s = (3.5f + rnd.nextFloat() * 1.5f) * u
            c.save(); c.rotate(rnd.nextFloat() * 180f, fx * w, fy * h)
            c.drawOval(RectF(fx * w - s, fy * h - s * 0.62f, fx * w + s, fy * h + s * 0.62f), petal); c.restore()
        }
        // The spray needs the open space between a clock and the weather. Widgets without that (the ring, the Hijri date,
        // the month, the duʿāʾ) keep only the petals.
        if (!spray) return
        val k = if (small) 0.7f else 1f
        val x0 = if (small) w * 0.72f else max(w * 0.6f, w - 105 * u)
        c.save(); c.translate(x0, top); c.scale(k * u, k * u)
        val line = stroke(0.8f).apply { color = argb(ink, fa) }
        fun mixed(t: Float) = fill().apply { color = argb(Tone.mix(ground, ink, t), fa) }
        fun curve(vararg p: Float) = Path().apply { moveTo(p[0], p[1]); cubicTo(p[2], p[3], p[4], p[5], p[6], p[7]) }
        c.drawPath(curve(0f, 0f, -8f, 15f, -16f, 29f, -25f, 45f), line)
        c.drawPath(curve(-7f, 13f, 0f, 18f, 5f, 20f, 11f, 22f), line)
        c.drawPath(curve(-23f, 42f, -35f, 61f, -44f, 75f, -50f, 85f), line)
        fun leaf(x: Float, y: Float, a: Float, l: Float) {
            c.save(); c.translate(x, y); c.rotate(a)
            val p = Path().apply { moveTo(0f, 0f); cubicTo(l * .3f, -l * .28f, l * .75f, -l * .22f, l, 0f); cubicTo(l * .75f, l * .22f, l * .3f, l * .28f, 0f, 0f); close() }
            c.drawPath(p, mixed(0.2f)); c.drawPath(p, line); c.drawLine(l * .08f, 0f, l * .85f, 0f, line); c.restore()
        }
        leaf(-11f, 10f, 200f, 15f); leaf(-4f, 16f, -15f, 13f); leaf(-35f, 62f, 170f, 15f); leaf(-40f, 73f, 15f, 13f)
        rose(c, -26f, 46f, 23f, 8f, line, ::mixed)
        rose(c, -50f, 86f, 10f, 30f, line, ::mixed)
        // a closed bud at the tip of the side shoot
        c.save(); c.translate(14f, 23f); c.rotate(60f)
        val r = 6f
        val bud = Path().apply { moveTo(0f, r); cubicTo(-1.1f * r, .6f * r, -.8f * r, -.9f * r, 0f, -1.2f * r); cubicTo(.8f * r, -.9f * r, 1.1f * r, .6f * r, 0f, r); close() }
        c.drawPath(bud, mixed(0.3f)); c.drawPath(bud, line)
        c.drawPath(curve(-.2f * r, -1.1f * r, .4f * r, -.5f * r, .3f * r, .2f * r, -.1f * r, .6f * r), line)
        for (sx in floatArrayOf(-1f, 1f)) c.drawPath(curve(0f, .9f * r, sx * .6f * r, 1.1f * r, sx * .9f * r, .7f * r, sx * r, .3f * r), line)
        c.restore()
        c.restore()
    }

    /** A garden rose seen from above: three rings of broad scalloped petals with curled lips, and a furled bud at the heart. */
    private fun rose(c: Canvas, x: Float, y: Float, r: Float, rot: Float, line: Paint, mixed: (Float) -> Paint) {
        c.save(); c.translate(x, y); c.rotate(rot)
        fun px(rr: Float, a: Float) = rr * cos(a)
        fun py(rr: Float, a: Float) = rr * sin(a)
        for ((n, rin, rout, off, f) in listOf(Ring(5, .48f, 1f, 0f, .16f), Ring(5, .34f, .78f, 36f, .24f), Ring(4, .22f, .56f, 12f, .32f))) {
            val th = (Math.PI / n).toFloat() * 1.15f
            for (k in 0 until n) {
                val a = Math.toRadians(off.toDouble()).toFloat() + k * 2f * Math.PI.toFloat() / n
                val i0 = rin * r; val o = rout * r
                val p = Path().apply {
                    moveTo(px(i0, a - th), py(i0, a - th))
                    cubicTo(px(o * 1.02f, a - th * 1.05f), py(o * 1.02f, a - th * 1.05f), px(o * 1.12f, a - th * .35f), py(o * 1.12f, a - th * .35f), px(o, a), py(o, a))
                    cubicTo(px(o * 1.12f, a + th * .35f), py(o * 1.12f, a + th * .35f), px(o * 1.02f, a + th * 1.05f), py(o * 1.02f, a + th * 1.05f), px(i0, a + th), py(i0, a + th))
                    cubicTo(px(i0 * 1.3f, a + th * .4f), py(i0 * 1.3f, a + th * .4f), px(i0 * 1.3f, a - th * .4f), py(i0 * 1.3f, a - th * .4f), px(i0, a - th), py(i0, a - th))
                    close()
                }
                c.drawPath(p, mixed(f)); c.drawPath(p, line)
                val lip = o * .86f
                c.drawArc(RectF(-lip, -lip, lip, lip), Math.toDegrees((a - th * .45f).toDouble()).toFloat(), Math.toDegrees((th * .9f).toDouble()).toFloat(), false, line)
            }
        }
        c.drawCircle(0f, 0f, r * .24f, mixed(.42f))
        for ((rr, a0, a1) in listOf(Triple(.23f, 190f, 450f), Triple(.15f, 10f, 290f), Triple(.08f, 160f, 400f)))
            c.drawArc(RectF(-rr * r, -rr * r, rr * r, rr * r), a0, a1 - a0, false, line)
        c.restore()
    }
    private data class Ring(val n: Int, val rin: Float, val rout: Float, val off: Float, val f: Float)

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

    private fun mountains(c: Canvas, w: Float, h: Float, u: Float, ground: Int, fa: Float, small: Boolean, low: Boolean = false, app: Boolean = false) {
        val rnd = Random(7); val sp = fill()
        repeat(if (small) 28 else 45) {
            val x = rnd.nextFloat() * w; val y = rnd.nextFloat().pow(1.6f) * h * 0.45f
            sp.color = argb(0xFFF5E0, fa * (0.15f + 0.35f * rnd.nextFloat()))
            c.drawCircle(x, y, (0.5f + rnd.nextFloat() * 0.7f) * u * 0.8f, sp)
        }
        val sand = 0xFFA98C66.toInt()
        // the range's height follows the box up to a point, so on a tall app screen it stays in the lower part
        // behind a full grid or page the range keeps low; in the app, halfway, so the peak stays below the page content
        val hh = min(h, 410 * u) * (if (low) 0.42f else if (app) 0.71f else 1f)
        // Jabal al-Nur: a steep, near-symmetric cone on the right with a small notch at the summit, rising from low hills
        fun far(x: Float): Float {
            val d = abs(x - 0.74f) / 0.15f
            val cone = (1 - d).coerceAtLeast(0f).pow(1.15f) * 0.40f
            val notch = 0.035f * exp(-((x - 0.752f) / 0.012f).pow(2))
            val hills = 0.07f + 0.035f * sin(x * 9 + 1) + 0.02f * sin(x * 23)
            return 0.10f + (cone - notch).coerceAtLeast(0f) + hills
        }
        fun near(x: Float) = 0.04f + 0.06f * (0.5f + 0.5f * sin(x * 6.5f + 2)) + 0.015f * sin(x * 19)
        for ((shape, mixT) in listOf(::far to 0.14f, ::near to 0.24f)) {
            val path = Path(); path.moveTo(0f, h)
            for (i in 0..300) { val x = i / 300f; path.lineTo(x * w, h - hh * shape(x)) }
            path.lineTo(w, h); path.close()
            c.drawPath(path, fill().apply { color = argb(Tone.mix(ground, sand, mixT), fa) })
        }
    }

    val PAPER_RED: Int = 0xFFB84A3E.toInt()

    private fun paper(c: Canvas, w: Float, h: Float, u: Float, fa: Float, plain: Boolean, clockTop: Boolean, margin: Float) {
        // squared paper
        val grid = stroke(0.5f * u).apply { color = argb(0x2F5D50, 0.11f * fa); strokeCap = Paint.Cap.BUTT }
        val cell = 5 * u
        var x = 0f; while (x <= w) { c.drawLine(x, 0f, x, h, grid); x += cell }
        var y = 0f; while (y <= h) { c.drawLine(0f, y, w, y, grid); y += cell }
        // the red margin
        val m = margin * u
        c.drawLine(m, 0f, m, h, stroke(0.8f * u).apply { color = argb(PAPER_RED, 0.55f * fa); strokeCap = Paint.Cap.BUTT })
        if (plain) return
        // a ten-pointed star mid-construction, in grey pencil: the circle, the guides, the star, the compass marks
        val grey = 0x6F7277
        // with a clock and weather: in the space between them, not behind the weather's text. Light enough to read over.
        val r = if (clockTop) min(min(w * 0.09f, h * 0.2f), 34 * u) else min(min(w, h) * 0.19f, 38 * u)
        val cx = if (clockTop) w * 0.622f else w - r * 1.45f; val cy = if (clockTop) min(h * 0.3f, 52 * u) else r * 1.45f
        val thin = stroke(0.6f * u).apply { color = argb(grey, 0.07f * fa) }
        c.drawCircle(cx, cy, r, thin)
        val dashed = stroke(0.6f * u).apply { color = argb(grey, 0.07f * fa); pathEffect = DashPathEffect(floatArrayOf(1.6f * u, 1.8f * u), 0f); strokeCap = Paint.Cap.BUTT }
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
        c.drawPath(star, stroke(0.85f * u).apply { color = argb(grey, 0.13f * fa) })
        val marks = stroke(0.6f * u).apply { color = argb(grey, 0.085f * fa) }
        for (k in 0 until 10) {
            val a = -Math.PI / 2 + k * Math.PI / 5
            val px = cx + r * cos(a).toFloat(); val py = cy + r * sin(a).toFloat()
            val start = Math.toDegrees(a + Math.PI - 0.5).toFloat()
            c.drawArc(RectF(px - 3 * u, py - 3 * u, px + 3 * u, py + 3 * u), start, Math.toDegrees(1.0).toFloat(), false, marks)
        }
        c.drawCircle(cx, cy, 0.9f * u, fill().apply { color = argb(grey, 0.13f * fa) })
    }

    private const val GOLD = 0xD9B25C

    private fun rings(c: Canvas, w: Float, h: Float, u: Float, fa: Float, small: Boolean, clockTop: Boolean, app: Boolean = false) {
        // over the weather the Kaaba comes in from the top edge, three of its sides showing, and the rings go round it
        val side = (h * 0.056f).coerceIn(12 * u, 18 * u).roundToInt().toFloat() // the half that shows; the whole is twice this
        // in the app the Kaaba comes in from the top of the screen, between the title and the settings button
        // the Kaaba only where a widget's top edge cuts it; in the app it would sit in the status bar, so the rings centre on the top edge alone
        val kaaba = clockTop
        val cx = if (app) (w * 0.62f).roundToInt().toFloat() else if (clockTop) (w - 45 * u).roundToInt().toFloat() else w * 1.02f
        val cy = if (kaaba || app) 0f else -h * 0.05f
        val step = (if (small) 9 else 14) * u
        val big = max(w, h)
        val p = stroke(0.9f * u)
        var r = if (kaaba) side * 1.42f + 3 * u else step
        while (r < big * 1.3f) {
            val a = 0.42f * max(0f, 1 - r / (big * (if (small) 1.1f else 0.95f)))
            if (a > 0.01f) { p.color = argb(Tone.mix(0xFF000000.toInt(), 0xFFD4AF5A.toInt(), 0.75f), a * fa); c.drawCircle(cx, cy, r, p) }
            r += step
        }
        if (kaaba) c.drawRect(cx - side, 0f, cx + side, side, fill().apply { color = argb(GOLD, fa) })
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
