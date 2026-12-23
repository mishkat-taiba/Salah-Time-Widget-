package com.mishkat.salahwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.RemoteViews
import java.util.Locale

/**
 * The app's language. English is written in the code; Arabic comes from [ArText]: whole strings first,
 * then a few patterns (a name followed by a time), then words and phrases inside longer text.
 * Numbers and clock times stay in Western digits.
 */
object Tr {
    @Volatile private var app: Context? = null

    fun attach(ctx: Context) { if (app == null) app = ctx.applicationContext }

    /** 0 English, 1 Arabic, -1 the phone's language. */
    fun choice(ctx: Context): Int = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt("lang", -1)

    val ar: Boolean get() {
        val c = app ?: return false
        return when (choice(c)) { 1 -> true; 0 -> false; else -> Locale.getDefault().language == "ar" }
    }

    fun t(s: CharSequence?): CharSequence = when {
        s == null -> ""
        !ar || s !is String -> s
        else -> s(s)
    }

    fun s(x: String): String {
        if (!ar || x.isEmpty()) return x
        return tr(x)
    }

    private val TIME = Regex("""^(.+?) (in|ends in) ([0-9].*)$""")
    private val EDGE = Regex("""^([\s·:,.\-–]*)(.*?)([\s·:,.\-–]*)$""", RegexOption.DOT_MATCHES_ALL)

    private fun tr(x: String): String {
        ArText.EXACT[x]?.let { return it }
        // keep spaces and punctuation at either end
        val m = EDGE.matchEntire(x)
        if (m != null && (m.groupValues[1].isNotEmpty() || m.groupValues[3].isNotEmpty()) && m.groupValues[2].isNotEmpty()) {
            ArText.EXACT[m.groupValues[2]]?.let { return m.groupValues[1] + it + m.groupValues[3] }
        }
        if (x.contains('\n')) return x.split('\n').joinToString("\n") { tr(it) }
        if (x.contains(" · ")) return x.split(" · ").joinToString(" · ") { tr(it) }
        TIME.matchEntire(x)?.let { g ->
            val word = if (g.groupValues[2] == "in") "بعد" else "ينتهي بعد"
            return tr(g.groupValues[1]) + " " + word + " " + g.groupValues[3]
        }
        return fragments(x)
    }

    private fun fragments(x: String): String {
        var out = x
        for ((en, a) in ArText.FRAGMENTS) {
            if (!out.contains(en)) continue
            out = Regex("(?<![A-Za-z])" + Regex.escape(en) + "(?![A-Za-z])").replace(out, Regex.escapeReplacement(a))
        }
        return out
    }

    /** The week's initials, Sunday first. */
    fun weekLetters(): List<String> =
        if (ar) listOf("ح", "ن", "ث", "ر", "خ", "ج", "س") else listOf("S", "M", "T", "W", "T", "F", "S")

    /** The two names of the language switch, each in its own language. */
    val LANGS = listOf("English\u200E", "العربية\u200F")
}

const val PREFS_NAME = "salah"

/** Canvas text that follows the app's language. */
fun Canvas.drawTextT(s: String, x: Float, y: Float, p: Paint) = drawText(Tr.s(s), x, y, p)
fun Paint.measureTextT(s: String): Float = measureText(Tr.s(s))
fun RemoteViews.setTextViewTextT(id: Int, s: CharSequence?) = setTextViewText(id, Tr.t(s))
