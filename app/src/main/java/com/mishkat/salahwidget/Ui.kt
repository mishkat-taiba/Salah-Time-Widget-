package com.mishkat.salahwidget

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** Times as the phone shows them: 24-hour, or 12-hour without am/pm, like the widget. */
object Fmt {
    fun time(context: android.content.Context, ms: Long): String {
        val z = java.time.Instant.ofEpochMilli(ms).atZone(Zones.current)
        val h = if (Prefs(context).is24(context)) z.hour else (z.hour + 11) % 12 + 1
        return "%d:%02d".format(h, z.minute)
    }
}

/**
 * The one design system for every screen. Nothing on a screen sets its own size or colour:
 * text sizes, row heights, control sizes, corners and margins all come from here.
 */
object Tok {
    const val HERO = 48f      // the one big number: weather and Qibla only
    const val PRIMARY = 44    // the one full-width main button of a page
    const val TITLE = 20f
    const val BODY = 15f
    const val LABEL = 13f
    const val CAPTION = 12f
    const val ROW = 52        // settings rows
    const val LIST_ROW = 44   // list and table rows
    const val BUTTON = 40     // round buttons
    const val STEP = 34       // stepper buttons
    const val RADIUS = 18f    // cards
    const val PLATE = 12f     // highlight plates
    const val PAD = 14        // inside cards
    const val EDGE = 16       // screen edges
    const val GAP = 12        // between cards
}

data class Palette(
    val bg: Int, val card: Int, val line: Int, val text: Int, val muted: Int,
    val plate: Int, val accent: Int, val ctrl: Int, val light: Boolean = false,
    /** The iqama window's colour on the widget: part of the theme. */
    val iqama: Int = 0xFF7BE3B0.toInt()
)

/** The widget's accent: the theme's, except Paper, whose widget takes the red of its exercise-book margin. */
fun widgetAccent(theme: Int): Int = if (theme == Motifs.PAPER) Motifs.PAPER_RED else palette(theme).accent

fun palette(i: Int): Palette = when (i) {
    // Night navy: the icon's colours, the default
    0 -> Palette(0xFF08101C.toInt(), 0xFF111C2C.toInt(), 0xFF1E2B40.toInt(), 0xFFECEFF4.toInt(), 0xFF8D9AB0.toInt(), 0xFF1A2740.toInt(), 0xFFF2C66D.toInt(), 0xFF17243A.toInt(), iqama = 0xFF4FB08F.toInt())
    // Madinah green: dark, in the hue of Madinah green #1A5A42 (shared with the Asma ul Husna app)
    2 -> Palette(0xFF0B231A.toInt(), 0xFF112F24.toInt(), 0xFF1D4B3A.toInt(), 0xFFEAF2EC.toInt(), 0xFF8FB0A3.toInt(), 0xFF1A5A42.toInt(), 0xFFC8B47A.toInt(), 0xFF163A2D.toInt(), iqama = 0xFF5FA0C8.toInt())
    3 -> Palette(0xFF191612.toInt(), 0xFF25201A.toInt(), 0xFF332C24.toInt(), 0xFFF3EBDD.toInt(), 0xFFA99C88.toInt(), 0xFF3B3226.toInt(), 0xFFC9A46A.toInt(), 0xFF2F2820.toInt(), iqama = 0xFF6FAE8F.toInt())
    // Grid Notes: parchment, a shade deeper than white so letterpress text shows
    4 -> Palette(0xFFEFE9DC.toInt(), 0xFFF8F4EB.toInt(), 0xFFE0D9CA.toInt(), 0xFF1D1F22.toInt(), 0xFF5C5F64.toInt(), 0xFFE6DFD0.toInt(), 0xFF2F5D50.toInt(), 0xFFE8E2D5.toInt(), true, iqama = 0xFF2F7D6A.toInt())
    // Kiswa Gold: black, with gold
    // Haram Marble: the white marble of the Haram, with a deep green accent
    8 -> Palette(0xFFF5F4F1.toInt(), 0xFFFFFFFF.toInt(), 0xFFE3E1DC.toInt(), 0xFF1D1F22.toInt(), 0xFF64676C.toInt(), 0xFFE9E7E2.toInt(), 0xFF2F6B55.toInt(), 0xFFECEAE5.toInt(), true, iqama = 0xFF2F7D6A.toInt())
    // Smoked Glass and Clear: neutral smoked grey; the screen or the wallpaper shows through
    6, 7 -> Palette(0xFF16181B.toInt(), 0xFF2A2C31.toInt(), 0xFF3A3D43.toInt(), 0xFFF2F3F5.toInt(), 0xFFA3A7AE.toInt(), 0xFF33363C.toInt(), 0xFFF2C66D.toInt(), 0xFF2E3136.toInt(), iqama = 0xFF7BC4A0.toInt())
    5 -> Palette(0xFF000000.toInt(), 0xFF141416.toInt(), 0xFF26262A.toInt(), 0xFFF2F2F2.toInt(), 0xFF9A9AA0.toInt(), 0xFF1C1C20.toInt(), 0xFFD9B25C.toInt(), 0xFF1E1E22.toInt(), iqama = 0xFF6FAE8F.toInt())
    // Damask Rose: blush, plum text, a rose accent; a spray of roses hangs from the top
    9 -> Palette(0xFFF7ECEC.toInt(), 0xFFFBF3F3.toInt(), 0xFFEDCBD2.toInt(), 0xFF2B1B23.toInt(), 0xFF7A5E68.toInt(), 0xFFEED5DA.toInt(), 0xFFA63A59.toInt(), 0xFFF0DEE2.toInt(), true, iqama = 0xFF2F7D6A.toInt())
    // Andalusian Dreams: al-Hamra, "the red one": oxblood, with saffron
    else -> Palette(0xFF2A1310.toInt(), 0xFF3A1C17.toInt(), 0xFF4A2620.toInt(), 0xFFF6E9E2.toInt(), 0xFFC9A99C.toInt(), 0xFF5A3129.toInt(), 0xFFE9B25A.toInt(), 0xFF4E2A23.toInt())
}

/** The app's ground: the theme colour, with a faint starry sky gathered in the top corner on dark themes. Fixed to the screen, so it does not scroll. */
class StarSky(private val bg: Int, private val dark: Boolean, private val density: Float, private val inset: Float) : android.graphics.drawable.Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val stars: List<FloatArray> = run {
        val rnd = java.util.Random(1448)
        List(130) {
            // distance from the corner leans small, so the stars gather there and thin out across the sky
            val t = Math.pow(rnd.nextDouble(), 1.4).toFloat()
            val ang = (rnd.nextDouble() * Math.PI / 2).toFloat()
            val reach = 480f * t + 8f
            floatArrayOf(reach * kotlin.math.cos(ang), reach * kotlin.math.sin(ang) * 0.8f,
                0.5f + rnd.nextFloat() * (if (rnd.nextFloat() < 0.12f) 1.1f else 0.55f),
                (0.55f - 0.4f * t) * (0.5f + rnd.nextFloat() * 0.5f))
        }
    }
    override fun draw(c: Canvas) {
        c.drawColor(bg)
        if (!dark) return
        val right = bounds.right.toFloat(); val top = bounds.top.toFloat()
        Motifs.northStar(c, bounds.left + bounds.width() * 0.62f, top + inset + 64f * density, density, 1f)
        for (s in stars) {
            paint.color = Color.WHITE; paint.alpha = (255 * s[3]).toInt().coerceIn(10, 160)
            c.drawCircle(right - s[0] * density, top + s[1] * density, s[2] * density, paint)
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}

/**
 * The app's ground for every theme but Night navy (which keeps StarSky): the theme colour with the same
 * picture as its widgets, drawn once at the screen's size and kept.
 */
class ThemeSky(private val bg: Int, private val theme: Int, private val density: Float, private val inset: Float) : android.graphics.drawable.Drawable() {
    private var cache: android.graphics.Bitmap? = null
    override fun draw(c: Canvas) {
        val w = bounds.width(); val h = bounds.height()
        if (w <= 0 || h <= 0) return
        val bmp = cache?.takeIf { it.width == w && it.height == h } ?: android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
            val bc = Canvas(b)
            bc.drawColor(bg)
            // a little quieter than on the widgets, as the app has more to read over it
            Motifs.draw(bc, w.toFloat(), h.toFloat(), density, theme, bg, 0.8f, false, app = true, inset = inset)
            cache = b
        }
        c.drawBitmap(bmp, bounds.left.toFloat(), bounds.top.toFloat(), null)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}

class Ui(val a: Activity) {
    init { Motifs.init(a) }
    val prefs = Prefs(a)
    val p = palette(prefs.theme)
    private val d = a.resources.displayMetrics.density
    fun px(v: Number) = (v.toFloat() * d).toInt()

    /** Dense pages (a widget's settings, meant to fit on one screen): rows of 46 instead of 52. */
    var compact = false
    private val rowMin get() = if (compact) 44 else Tok.ROW
    private val rowPad get() = if (compact) 5 else 8

    private val glass get() = prefs.theme == THEME_GLASS
    /** Android 12 and later can blur the wallpaper behind the app; elsewhere the wallpaper shows sharp under a darker veil. */
    private val frosted get() = android.os.Build.VERSION.SDK_INT >= 31 && glass &&
        (a.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager).isCrossWindowBlurEnabled

    /** Right to left in Arabic: rows, cards and pages mirror. */
    fun applyDirection() {
        a.window.decorView.layoutDirection = if (Tr.ar) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    }

    fun applyWindow() {
        val w = a.window
        applyDirection()
        w.decorView // made first: making it later would put the bars' contrast scrim back
        if (glass) {
            // Smoked Glass: the home-screen wallpaper behind the app, frosted where the phone allows it
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                w.attributes = w.attributes.apply { blurBehindRadius = (48 * d).toInt() }
            }
            w.statusBarColor = Color.TRANSPARENT
            w.navigationBarColor = Color.TRANSPARENT
            if (android.os.Build.VERSION.SDK_INT >= 29) { w.isStatusBarContrastEnforced = false; w.isNavigationBarContrastEnforced = false }
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            return
        }
        w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER or android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        // the ground runs behind the status and navigation bars; the page's root keeps its content between them (fitsSystemWindows)
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) { w.isStatusBarContrastEnforced = false; w.isNavigationBarContrastEnforced = false }
        @Suppress("DEPRECATION")
        w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            (if (p.light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
    }

    /** Height of the status bar: the ground runs behind it, and the pages start below it. */
    private val statusBar: Float get() = a.resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) a.resources.getDimension(it) else 24 * d }

    /** The screen's ground, with stars on dark themes. */
    fun sky(): android.graphics.drawable.Drawable = when {
        // a smoke veil over the wallpaper, lighter where the wallpaper is already frosted
        glass -> android.graphics.drawable.ColorDrawable(if (frosted) 0x4D000000 else 0x99000000.toInt())
        prefs.theme == Motifs.NAVY -> StarSky(p.bg, !p.light, d, statusBar)
        else -> ThemeSky(p.bg, prefs.theme, d, statusBar)
    }

    /** Cards are half see-through, so each theme's picture shows through them faintly. */
    val cardFill: Int get() = (p.card and 0xFFFFFF) or ((if (glass) 0x99 else 0x80) shl 24)

    fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r * d }
    fun oval(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    fun text(s: CharSequence, size: Float = Tok.BODY, color: Int = p.text, medium: Boolean = false, lines: Int = 1) = TextView(a).apply {
        text = Tr.t(s); textSize = size; setTextColor(color); includeFontPadding = false
        typeface = if (medium) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
        maxLines = lines; ellipsize = TextUtils.TruncateAt.END
    }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight)

    fun vertical() = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    fun horizontal() = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    fun space(w: Int = 0, h: Int = 0) = View(a).also { it.layoutParams = LinearLayout.LayoutParams(px(w), px(h)) }

    /** A scrolling page with the standard edge margins. Returns the column to fill. */
    fun scrollPage(parent: ViewGroup): LinearLayout {
        val sv = ScrollView(a).apply { isFillViewport = true }
        val col = vertical().apply { setPadding(px(Tok.EDGE), px(8), px(Tok.EDGE), px(24)) }
        sv.addView(col)
        parent.addView(sv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return col
    }

    /** Round button: arrows, gear, back. Always 40, always the same colour. */
    /**
     * Round button: back, arrows, refresh, swap and settings. Always 40, always the same colour,
     * and the symbol drawn as a line icon in the same style as the tab icons.
     */
    fun roundButton(label: String, desc: String, onClick: () -> Unit): View {
        val kind = when (label) { "\u2039" -> "back"; "\u203A" -> "next"; "\u21BB" -> "refresh"; "\u21C5" -> "swap"; "\u2699\uFE0E" -> "gear"; else -> null }
        val v: View = if (kind == null) TextView(a).apply {
            text = label; textSize = 17f; gravity = Gravity.CENTER; setTextColor(p.text); includeFontPadding = false
        } else android.widget.FrameLayout(a).apply {
            addView(TabIcon(a, kind, p.text), android.widget.FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER))
        }
        return v.apply {
            background = oval(p.ctrl); contentDescription = desc
            isClickable = true; isFocusable = true
            layoutParams = LinearLayout.LayoutParams(px(Tok.BUTTON), px(Tok.BUTTON)).apply { marginStart = px(8) }
            setOnClickListener { onClick() }
        }
    }

    fun gear(onClick: () -> Unit) = roundButton("\u2699\uFE0E", "Settings", onClick)

    /** Screen header: optional back button, title, then actions on the right. Always 56 tall. */
    /**
     * The header of the four main tabs: one height, title size and button place everywhere, then a
     * two-line subtitle of fixed height, so nothing at the top moves when switching tabs.
     */
    fun tabHeader(col: LinearLayout, title: String, logo: Boolean, line1: CharSequence, line2: CharSequence, right: CharSequence? = null, vararg actions: View) {
        val row = horizontal().apply { minimumHeight = px(56) }
        // on the light themes the mark sits on a navy disc, as on the app icon, so its gold still reads
        if (logo) row.addView(android.widget.ImageView(a).apply { setImageResource(if (p.light) R.drawable.logo_disc else R.drawable.ic_launcher_fg); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            LinearLayout.LayoutParams(px(46), px(46)).apply { marginStart = -px(if (p.light) 5 else 10); marginEnd = px(if (p.light) 5 else 0) })
        row.addView(text(title, 24f, medium = true).apply { letterSpacing = -0.01f }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.forEach { row.addView(it) }
        col.addView(row, lp())
        val fs = a.resources.configuration.fontScale
        // two lines with clear space between them; the Arabic date sits on the second line, level with the Hijri date it repeats
        val h = px(((Tok.LABEL + Tok.BODY) * 1.3f + 14f) * fs + (if (right != null) 10f else 0f))
        val sub = vertical().apply { gravity = Gravity.CENTER_VERTICAL }
        sub.addView(text(line1, Tok.LABEL, p.muted), lp())
        val second = horizontal().apply { isBaselineAligned = true; gravity = Gravity.BOTTOM }
        second.addView(text(line2, Tok.BODY), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (right != null) second.addView(text(right, 22f, p.accent).apply { textDirection = View.TEXT_DIRECTION_RTL; setPadding(px(8), 0, 0, 0) })
        sub.addView(second, lp().apply { topMargin = px(6) })
        col.addView(sub, lp(ViewGroup.LayoutParams.MATCH_PARENT, h).apply { bottomMargin = px(6) })
    }

    /** Pull the page down from the top to run onRefresh. The page follows the finger, then springs back. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun pullToRefresh(col: LinearLayout, onRefresh: () -> Unit) {
        val sv = col.parent as? ScrollView ?: return
        val spinner = android.widget.ProgressBar(a).apply {
            indeterminateTintList = ColorStateList.valueOf(p.accent); alpha = 0f; isIndeterminate = true
        }
        (sv.parent as? FrameLayout)?.addView(spinner, FrameLayout.LayoutParams(px(28), px(28), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = px(14) })
        var startY = -1f
        val trigger = px(72).toFloat()
        sv.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { startY = if (sv.scrollY == 0) e.rawY else -1f; false }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (startY < 0 && sv.scrollY == 0) startY = e.rawY
                    val pull = if (startY >= 0) ((e.rawY - startY) * 0.45f).coerceIn(0f, trigger * 1.3f) else 0f
                    if (pull > 0f) { col.translationY = pull; spinner.alpha = (pull / trigger).coerceAtMost(1f); true } else false
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    val pulled = col.translationY
                    startY = -1f
                    if (pulled >= trigger) { spinner.alpha = 1f; col.postDelayed({ onRefresh() }, 250) }
                    else spinner.animate().alpha(0f).setDuration(150).start()
                    col.animate().translationY(0f).setDuration(200).start()
                    pulled > 0f
                }
                else -> false
            }
        }
    }

    fun header(col: LinearLayout, title: String, back: (() -> Unit)?, vararg actions: View) {
        val row = horizontal().apply { minimumHeight = px(56) }
        if (back != null) row.addView(roundButton("\u2039", "Back", back).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = 0; (layoutParams as LinearLayout.LayoutParams).marginEnd = px(10) })
        row.addView(text(title, Tok.TITLE, medium = true, lines = 2), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.forEach { row.addView(it) }
        col.addView(row, lp())
    }

    /** Width a line of text needs, in px, at the person's text size. */
    fun measure(s: String, sp: Float): Float = android.graphics.Paint().apply {
        textSize = sp * a.resources.displayMetrics.density * a.resources.configuration.fontScale
    }.measureTextT(s)

    /** Room for content inside a card row. */
    val rowRoom: Int get() = a.resources.displayMetrics.widthPixels - px(2 * (Tok.EDGE + Tok.PAD))

    /** ‹ label ›: moves through days or months. Tapping the label goes back to now. */
    fun pager(col: LinearLayout, label: String, prevDesc: String, nextDesc: String, onPrev: () -> Unit, onNext: () -> Unit, onLabel: () -> Unit) {
        // one plain arrow either side of the label, close to it; each tappable over 48 dp
        val row = horizontal().apply { minimumHeight = px(Tok.ROW); gravity = Gravity.CENTER }
        fun arrow(kind: String, desc: String, onClick: () -> Unit) = android.widget.FrameLayout(a).apply {
            addView(TabIcon(a, kind, p.text), android.widget.FrameLayout.LayoutParams(px(18), px(18), Gravity.CENTER))
            contentDescription = desc; isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
        }
        row.addView(arrow("back", prevDesc, onPrev), LinearLayout.LayoutParams(px(48), px(48)))
        row.addView(text(label, Tok.BODY, p.text, medium = true, lines = 2).apply {
            gravity = Gravity.CENTER; setPadding(px(4), 0, px(4), 0); setOnClickListener { onLabel() }
        }, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(arrow("next", nextDesc, onNext), LinearLayout.LayoutParams(px(48), px(48)))
        col.addView(row, lp().apply { bottomMargin = px(4) })
    }


    fun subtitle(col: LinearLayout, s: CharSequence) {
        col.addView(text(s, Tok.LABEL, p.muted, lines = 4).apply { setPadding(0, px(2), 0, px(10)) }, lp())
    }

    fun section(col: LinearLayout, title: String) {
        col.addView(text(title, Tok.LABEL, p.accent, medium = true).apply { setPadding(px(4), px(14), 0, px(8)) }, lp())
    }

    /** A card. Rows added to it get a hairline between them. */
    fun card(col: LinearLayout, top: Int = 0): LinearLayout {
        val c = vertical().apply { background = round(cardFill, Tok.RADIUS); setPadding(px(Tok.PAD), px(2), px(Tok.PAD), px(2)) }
        col.addView(c, lp().apply { topMargin = px(top) })
        return c
    }

    fun caption(col: LinearLayout, s: CharSequence) {
        col.addView(text(s, Tok.CAPTION, p.muted, lines = 12).apply { setPadding(px(4), px(8), px(4), 0); setLineSpacing(0f, 1.2f) }, lp())
    }

    private fun addRow(card: LinearLayout, row: View) {
        if (card.childCount > 0) card.addView(View(a).apply { setBackgroundColor(p.line) }, lp(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        card.addView(row, lp())
    }

    /**
     * Label (and optional caption under it) on the left, control on the right. Always at least 52 tall.
     * info: an explanation kept behind a small (i) after the label; tapping it shows or hides the text.
     */
    private fun rowShell(label: String, caption: String?, info: String? = null): Pair<LinearLayout, LinearLayout> {
        val row = horizontal().apply { minimumHeight = px(rowMin); setPadding(0, px(rowPad), 0, px(rowPad)) }
        val left = vertical()
        if (info == null) left.addView(text(label, Tok.BODY, p.text, lines = 3), lp())
        else {
            val head = horizontal()
            head.addView(text(label, Tok.BODY, p.text, lines = 3))
            val more = text(info, Tok.CAPTION, p.muted, lines = 8).apply { setPadding(0, px(3), 0, 0); visibility = View.GONE }
            head.addView(infoDot { more.visibility = if (more.visibility == View.VISIBLE) View.GONE else View.VISIBLE })
            left.addView(head, lp())
            left.addView(more, lp())
        }
        if (caption != null) left.addView(text(caption, Tok.CAPTION, p.muted, lines = 8).apply { setPadding(0, px(3), 0, 0) }, lp())
        row.addView(left, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = px(12) })
        return row to left
    }

    /**
     * A control too wide to sit beside its label goes under it, at the right. The label then keeps the
     * full width, so it never breaks inside a word.
     */
    /** Whether the label side (with its (i)) and the control fit side by side, from their measured widths. */
    private fun fits(left: View, control: View): Boolean {
        val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        left.measure(spec, spec); control.measure(spec, spec)
        return left.measuredWidth + px(12) + control.measuredWidth <= rowRoom
    }

    private fun place(row: LinearLayout, left: LinearLayout, label: String, control: View, controlPx: Float, extra: Float = 0f) {
        if (fits(left, control)) { row.addView(control); return }
        row.removeView(left)
        val stack = vertical()
        stack.addView(left, lp())
        val holder = horizontal().apply { gravity = Gravity.END }
        holder.addView(control)
        stack.addView(holder, lp().apply { topMargin = px(8) })
        row.addView(stack, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    /** Opens something: a value and a chevron on the right. */
    fun navRow(card: LinearLayout, label: String, value: String = "", caption: String? = null, chevron: Boolean = true, onClick: () -> Unit): View {
        val (row, left) = rowShell(label, caption)
        if (value.isNotEmpty()) {
            if (measure(label, Tok.BODY) + measure(value, Tok.BODY) + px(40) <= rowRoom) row.addView(text(value, Tok.BODY, p.muted))
            else left.addView(text(value, Tok.BODY, p.muted, lines = 3).apply { setPadding(0, px(3), 0, 0) }, 1, lp())
        }
        // in Arabic the arrow points the way the page reads
        if (chevron) { row.addView(text(if (Tr.ar) "\u2039" else "\u203A", 20f, p.muted).apply { setPadding(px(10), 0, 0, px(2)) }); row.setOnClickListener { onClick() } }
        addRow(card, row); return row
    }

    /** On or off: always a switch on the right. */
    fun switchRow(card: LinearLayout, label: String, on: Boolean, caption: String? = null, enabled: Boolean = true, info: String? = null, onChange: (Boolean) -> Unit): Switch {
        val (row, _) = rowShell(label, caption, info)
        val sw = Switch(a).apply {
            isChecked = on; isEnabled = enabled
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            thumbTintList = ColorStateList(states, intArrayOf(p.accent, p.muted))
            trackTintList = ColorStateList(states, intArrayOf(muted(p.accent, 0.45f), p.ctrl))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        row.addView(sw)
        row.alpha = if (enabled) 1f else 0.45f
        row.setOnClickListener { if (sw.isEnabled) sw.toggle() }
        addRow(card, row); return sw
    }

    /** The small (i) after a label: a 28 dp tap target around a 16 dp ring. */
    fun infoDot(onTap: () -> Unit): View = text("i", 11f, p.muted, medium = true).apply {
        gravity = Gravity.CENTER
        background = android.graphics.drawable.InsetDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(px(1.2f), p.muted) }, px(6))
        layoutParams = LinearLayout.LayoutParams(px(28), px(28)).apply { marginStart = px(2) }
        contentDescription = "More about this"
        setOnClickListener { onTap() }
    }

    /**
     * A drop-down: the chosen value in a box with a chevron; tapping opens a list under it.
     * swatches: an optional colour dot for each option (themes).
     */
    fun dropRow(card: LinearLayout, label: String, options: List<String>, selected: Int, shown: String = options[selected],
                swatches: List<Int>? = null, onPick: (Int) -> Unit): View {
        val (row, left) = rowShell(label, null)
        val box = horizontal().apply {
            background = round(p.bg, 11f); setPadding(px(14), 0, px(10), 0); minimumHeight = px(Tok.STEP)
        }
        box.addView(text(shown, Tok.LABEL, p.text))
        box.addView(chevron(), LinearLayout.LayoutParams(px(18), px(18)).apply { marginStart = px(8) })
        box.setOnClickListener { showDrop(box, options, selected, swatches, onPick) }
        place(row, left, label, box, measure(shown, Tok.LABEL) + px(50))
        addRow(card, row); return row
    }

    private fun chevron() = object : View(a) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = p.muted; strokeWidth = px(1.8f).toFloat(); style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val path = android.graphics.Path().apply { moveTo(w * 0.22f, h * 0.38f); lineTo(w * 0.5f, h * 0.66f); lineTo(w * 0.78f, h * 0.38f) }
            c.drawPath(path, paint)
        }
    }

    private fun showDrop(anchor: View, options: List<String>, selected: Int, swatches: List<Int>?, onPick: (Int) -> Unit) {
        val list = vertical().apply {
            background = GradientDrawable().apply { cornerRadius = px(16).toFloat(); setColor(Tone.mix(p.card, Color.WHITE, 0.04f)); setStroke(px(1), p.line) }
            setPadding(px(6), px(6), px(6), px(6)); elevation = px(8).toFloat()
        }
        var popup: android.widget.PopupWindow? = null
        options.forEachIndexed { i, o ->
            val r = horizontal().apply { minimumHeight = px(Tok.ROW - 4); setPadding(px(12), 0, px(12), 0) }
            if (i == selected) r.background = round(p.plate, 10f)
            swatches?.getOrNull(i)?.let { c ->
                r.addView(View(a).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c); setStroke(px(1), p.line) } },
                    LinearLayout.LayoutParams(px(18), px(18)).apply { marginEnd = px(12) })
            }
            r.addView(text(o, Tok.BODY, p.text), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(text(if (i == selected) "\u2713" else "", 17f, p.accent).apply { minWidth = px(22); gravity = Gravity.END })
            r.setOnClickListener { popup?.dismiss(); if (i != selected) onPick(i) }
            list.addView(r, lp())
        }
        val widest = options.maxOf { measure(it, Tok.BODY) } + px(if (swatches != null) 30 else 0) + px(70)
        val w = maxOf(anchor.width, widest.toInt()).coerceAtMost(rowRoom)
        popup = android.widget.PopupWindow(list, w, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            elevation = px(8).toFloat(); setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)); isOutsideTouchable = true
        }
        popup.showAsDropDown(anchor, anchor.width - w, px(6))
    }

    /**
     * A title (with optional info) and a set of on/off chips that wrap onto more lines when they don't fit.
     * allowed(i): whether chip i may be turned on now (a limit reached greys the rest).
     */
    fun chipsRow(card: LinearLayout, title: String, names: List<String>, on: List<Boolean>, allowed: (Int) -> Boolean, onToggle: (Int, Boolean) -> Unit): View {
        val CHIP = 13.5f
        val box = vertical().apply { setPadding(0, px(8), 0, px(8)) }
        box.addView(text(title, Tok.BODY, p.text, lines = 2), lp())
        var line = horizontal(); var used = 0f
        val room = rowRoom.toFloat()
        box.addView(line, lp().apply { topMargin = px(8) })
        names.forEachIndexed { i, n ->
            val w = measure(n, CHIP) + px(18)
            if (used > 0 && used + w > room) { line = horizontal(); used = 0f; box.addView(line, lp().apply { topMargin = px(8) }) }
            val canTurnOn = on[i] || allowed(i)
            val chip = text(n, CHIP, if (on[i]) p.text else p.muted).apply {
                gravity = Gravity.CENTER; setPadding(px(9), 0, px(9), 0); minHeight = px(Tok.STEP)
                background = GradientDrawable().apply { cornerRadius = px(17).toFloat(); if (on[i]) { setColor(p.plate); setStroke(px(1), p.accent) } else setStroke(px(1), p.line) }
                alpha = if (canTurnOn) 1f else 0.4f
                contentDescription = n + if (on[i]) ", on" else ", off"
                setOnClickListener { if (canTurnOn) onToggle(i, !on[i]) }
            }
            line.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(Tok.STEP)).apply { if (used > 0) marginStart = px(6) })
            used += w + px(6)
        }
        addRow(card, box); return box
    }

    /** Two segmented controls in one row, each after its own label (Clock S M L, Text S M L). */
    fun pairSegRow(card: LinearLayout, l1: String, o1: List<String>, s1: Int, l2: String, o2: List<String>, s2: Int, onPick: (Int, Int) -> Unit): View {
        val row = horizontal().apply { minimumHeight = px(rowMin); setPadding(0, px(rowPad), 0, px(rowPad)) }
        fun half(label: String, opts: List<String>, sel: Int, which: Int): LinearLayout {
            val h = horizontal()
            h.addView(text(label, Tok.BODY, p.text), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = px(8) })
            val seg = horizontal().apply { background = round(p.bg, 11f); setPadding(px(3), px(3), px(3), px(3)) }
            opts.forEachIndexed { i, o ->
                seg.addView(text(o, Tok.LABEL, p.muted).apply {
                    gravity = Gravity.CENTER; minHeight = px(Tok.STEP - 6); setPadding(px(10), 0, px(10), 0)
                    setOnClickListener { onPick(which, i); paintSeg(seg, i) }
                }, lp(ViewGroup.LayoutParams.WRAP_CONTENT, px(Tok.STEP - 6)))
            }
            paintSeg(seg, sel)
            h.addView(seg)
            return h
        }
        row.addView(half(l1, o1, s1, 0), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = px(16) })
        row.addView(half(l2, o2, s2, 1), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addRow(card, row); return row
    }

    private fun labelPx(label: String) = measure(label, Tok.BODY)

    /** Two or three choices: a segmented control, always 34 tall. */
    fun segRow(card: LinearLayout, label: String, options: List<String>, selected: Int, caption: String? = null, info: String? = null, onPick: (Int) -> Unit): View {
        val (row, left) = rowShell(label, caption, info)
        // The (i) after the label counts too. If label and control don't fit side by side, the segments
        // first tighten; if that is still not enough, the control goes under the label. Nothing is cut.
        val dot = if (info != null) px(30).toFloat() else 0f
        fun segPx(pad: Int) = options.sumOf { (measure(it, Tok.LABEL) + px(2 * pad)).toDouble() }.toFloat() + px(6)
        val segPad = 12
        val seg = horizontal().apply { background = round(p.bg, 11f); setPadding(px(3), px(3), px(3), px(3)) }
        val views = options.mapIndexed { i, o ->
            text(o, Tok.LABEL, p.muted).apply {
                gravity = Gravity.CENTER; minHeight = px(Tok.STEP - 6); setPadding(px(segPad), 0, px(segPad), 0)
                setOnClickListener { onPick(i); paintSeg(seg, i) }
            }
        }
        views.forEach { seg.addView(it, lp(ViewGroup.LayoutParams.WRAP_CONTENT, px(Tok.STEP - 6))) }
        paintSeg(seg, selected)
        // measured: if it doesn't fit as it is, tighten the segments before moving them under the label
        if (!fits(left, seg)) for (i in 0 until seg.childCount) seg.getChildAt(i).setPadding(px(8), 0, px(8), 0)
        place(row, left, label, seg, segPx(segPad), dot)
        addRow(card, row); return row
    }

    /** A full-width segmented switch with equal segments, on its own (no label beside it). */
    fun segBar(col: LinearLayout, options: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val seg = horizontal().apply { background = round(p.card, 13f); setPadding(px(3), px(3), px(3), px(3)) }
        options.forEachIndexed { i, o ->
            seg.addView(text(o, Tok.LABEL, p.muted).apply {
                gravity = Gravity.CENTER; maxLines = 1; minHeight = px(Tok.STEP - 6); setPadding(px(4), 0, px(4), 0)
                setOnClickListener { paintSeg(seg, i); onPick(i) }
            }, lp(0, px(Tok.STEP - 6), 1f))
        }
        paintSeg(seg, selected)
        col.addView(seg, lp().apply { bottomMargin = px(Tok.GAP) })
        return seg
    }

    private fun paintSeg(seg: LinearLayout, sel: Int) {
        for (i in 0 until seg.childCount) {
            val t = seg.getChildAt(i) as TextView
            t.background = if (i == sel) round(p.plate, 9f) else null
            t.setTextColor(if (i == sel) p.text else p.muted)
        }
    }

    /** Numbers: − value +, buttons always 34. */
    fun stepRow(card: LinearLayout, label: String, start: Int, min: Int, max: Int, unit: String, caption: String? = null,
                step: Int = 1, signed: Boolean = false, zero: String? = null, onSet: (Int) -> Unit): View {
        val (row, left) = rowShell(label, caption)
        var v = start
        val shown = text("", Tok.BODY, p.text).apply { gravity = Gravity.CENTER; minWidth = maxOf(px(66), measure("-30 min", Tok.BODY).toInt() + px(8)) }
        fun show() { shown.text = if (v == 0 && zero != null) zero else (if (signed && v > 0) "+" else "") + v + unit }
        fun btn(s: String, delta: Int) = TextView(a).apply {
            text = s; textSize = 17f; gravity = Gravity.CENTER; setTextColor(p.text); includeFontPadding = false
            background = oval(p.ctrl)
            setOnClickListener { v = (v + delta).coerceIn(min, max); onSet(v); show() }
        }
        show()
        val ctl = horizontal()
        ctl.addView(btn("\u2212", -step), LinearLayout.LayoutParams(px(Tok.STEP), px(Tok.STEP)))
        ctl.addView(shown)
        ctl.addView(btn("+", step), LinearLayout.LayoutParams(px(Tok.STEP), px(Tok.STEP)))
        place(row, left, label, ctl, px(2 * Tok.STEP).toFloat() + maxOf(px(66).toFloat(), measure("-30 min", Tok.BODY)))
        addRow(card, row); return row
    }

    /** 0 to 100 % in steps of 1: label and value on one line, slider under it. */
    fun sliderRow(card: LinearLayout, label: String, start: Int, onSet: (Int) -> Unit): View {
        val box = vertical().apply { setPadding(0, px(10), 0, px(6)) }
        val head = horizontal()
        head.addView(text(label), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val shown = text("$start%", Tok.BODY, p.muted)
        head.addView(shown)
        box.addView(head, lp())
        box.addView(SeekBar(a).apply {
            max = 100; progress = start
            progressTintList = ColorStateList.valueOf(p.accent); thumbTintList = ColorStateList.valueOf(p.accent)
            progressBackgroundTintList = ColorStateList.valueOf(p.ctrl)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, v: Int, fromUser: Boolean) { shown.text = "$v%"; onSet(v) }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }, lp().apply { topMargin = px(6) })
        addRow(card, box); return box
    }

    /** Colours: a dot on the right that opens the wheel. */
    fun colorRow(card: LinearLayout, label: String, color: Int, onPick: (Int) -> Unit): View {
        val (row, _) = rowShell(label, null)
        val dot = View(a).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setStroke(px(1), p.line) } }
        row.addView(dot, LinearLayout.LayoutParams(px(28), px(28)))
        row.setOnClickListener {
            ColorPicker.show(a, label, color) { c -> onPick(c); (dot.background as GradientDrawable).setColor(c) }
        }
        addRow(card, row); return row
    }

    /** A list row with a tick on the chosen item (used on choice pages instead of drop-downs). */
    fun choiceRow(card: LinearLayout, label: String, chosen: Boolean, caption: String? = null, value: String = "", onClick: () -> Unit): View {
        val (row, _) = rowShell(label, caption)
        if (value.isNotEmpty()) row.addView(text(value, Tok.BODY, p.muted).apply { fontFeatureSettings = "tnum"; setPadding(0, 0, px(10), 0) })
        row.addView(text(if (chosen) "\u2713" else "", 17f, p.accent).apply { minWidth = px(20); gravity = Gravity.END })
        row.setOnClickListener { onClick() }
        addRow(card, row); return row
    }

    /** A plain list row: name on the left, values on the right in fixed-width columns. 44 tall. */
    fun valuesRow(card: LinearLayout, name: String, values: List<String>, colWidth: Int, dim: Boolean, plate: Boolean): View {
        val row = horizontal().apply { minimumHeight = px(Tok.LIST_ROW); setPadding(px(10), 0, px(10), 0) }
        if (plate) row.background = round(p.plate, Tok.PLATE)
        val c = if (dim) p.muted else p.text
        row.addView(text(name, Tok.BODY, c), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        values.forEachIndexed { i, v ->
            row.addView(text(v, Tok.BODY, if (i > 0) p.muted else c).apply { gravity = Gravity.END; fontFeatureSettings = "tnum" }, lp(px(colWidth), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        card.addView(row, lp().apply { if (card.childCount > 0) topMargin = px(0) })
        return row
    }

    fun accentLink(col: LinearLayout, label: String, onClick: () -> Unit) {
        val row = horizontal().apply { minimumHeight = px(Tok.ROW); setPadding(px(4), 0, px(4), 0); setOnClickListener { onClick() } }
        row.addView(text(label, Tok.BODY, p.accent), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(text("\u203A", 20f, p.accent))
        col.addView(row, lp())
    }

    /**
     * A table row: first cell at [first] dp wide, the others sharing the rest equally, right-aligned.
     * [size] is BODY for Today and LABEL for the month. Never wraps.
     */
    fun tableRow(card: LinearLayout, cells: List<String>, first: Int, size: Float, plate: Boolean = false,
                 header: Boolean = false, dimFrom: Int = 99, dim: Boolean = false, col: Int = 0, pad: Int = 10, cols: List<Int>? = null,
                 centre: Boolean = false): LinearLayout {
        val row = horizontal().apply { minimumHeight = px(if (header) 32 else Tok.LIST_ROW); setPadding(px(pad), 0, px(pad), 0) }
        if (plate) row.background = round(p.plate, Tok.PLATE)
        cells.forEachIndexed { i, v ->
            val c = when { header -> p.muted; dim || i >= dimFrom -> p.muted; else -> p.text }
            val t = text(v, if (header) Tok.CAPTION else size, c).apply {
                fontFeatureSettings = "tnum"
                gravity = if (i == 0) Gravity.START else if (centre) Gravity.CENTER_HORIZONTAL else Gravity.END
            }
            when {
                i == 0 && first == 0 -> row.addView(t, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                i == 0 -> row.addView(t, lp(px(first), ViewGroup.LayoutParams.WRAP_CONTENT))
                cols != null -> row.addView(t, lp(px(cols[i - 1]), ViewGroup.LayoutParams.WRAP_CONTENT))
                col > 0 -> row.addView(t, lp(px(col), ViewGroup.LayoutParams.WRAP_CONTENT))
                else -> row.addView(t, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        card.addView(row, lp())
        return row
    }

    /** Width in dp a table column needs for its widest entry. */
    fun colDp(samples: List<String>, size: Float, gap: Int = 14): Int =
        (samples.maxOf { measure(it, size) } / a.resources.displayMetrics.density).toInt() + gap

    /** A divider label inside a table (Hijri month changes). */
    fun tableLabel(card: LinearLayout, s: String) {
        card.addView(text(s, Tok.CAPTION, p.accent, medium = true).apply { setPadding(px(10), px(10), px(10), px(4)) }, lp())
    }

    /** A text button the same height as the round buttons. */
    fun pill(label: String, onClick: () -> Unit) = TextView(a).apply {
        text = label; textSize = Tok.LABEL; gravity = Gravity.CENTER; setTextColor(p.text); includeFontPadding = false
        background = round(p.ctrl, 20f); setPadding(px(14), 0, px(14), 0)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(Tok.BUTTON)).apply { marginStart = px(8) }
        setOnClickListener { onClick() }
    }

    /** The page's main action: full width, accent. */
    fun primary(col: LinearLayout, label: String, onClick: () -> Unit) {
        val b = text(label, Tok.BODY, if (p.light) Color.WHITE else p.bg, medium = true).apply {
            gravity = Gravity.CENTER; background = round(p.accent, 22f); setOnClickListener { onClick() }
        }
        col.addView(b, lp(ViewGroup.LayoutParams.MATCH_PARENT, px(Tok.PRIMARY)).apply { topMargin = px(20) })
    }

    fun muted(c: Int, alpha: Float) = Color.argb((Color.alpha(c) * alpha).toInt(), Color.red(c), Color.green(c), Color.blue(c))
}
