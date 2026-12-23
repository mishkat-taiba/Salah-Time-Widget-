package com.mishkat.salahwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The 1x1 widgets (next-prayer ring, Hijri date) and the Hijri month. */
object OtherWidgets {
    /** Below this, the box is see-through enough that the ink follows the wallpaper. */
    private const val CLEAR = 30

    private class Base(val v: RemoteViews, val wDp: Int, val hDp: Int, val density: Float, val theme: WidgetLook, val ink: WidgetLook, val r: Renderer)

    private fun base(context: Context, manager: AppWidgetManager, id: Int, prefs: Prefs, layout: Int, defW: Int, defH: Int): Base {
        Motifs.init(context)
        // the same views with this theme's text shadow (none, letterpress or soft)
        val v = RemoteViews(context.packageName, SalahWidgetProvider.shadowLayout(context, layout, prefs.widgetThemeResolved))
        val opts = manager.getAppWidgetOptions(id)
        val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 } ?: defW
        val hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: defH
        val density = context.resources.displayMetrics.density
        val themeIdx = prefs.widgetThemeResolved
        val theme = WidgetLook.of(themeIdx)
        val ink = if (prefs.bgOpacity < CLEAR) WidgetLook.onWall(themeIdx, SalahWidgetProvider.lightWallpaper(context)) else theme
        val r = Renderer(density, 1f, "sans-serif", context.resources.configuration.fontScale, ink)
        if (prefs.bgOpacity > 0) {
            // a 1x1 is drawn square, centred in its cell, however tall the cell is
            val square = layout == R.layout.widget_ring || layout == R.layout.widget_hijri
            val bw = if (square) minOf(wDp, hDp) else wDp; val bh = if (square) minOf(wDp, hDp) else hDp
            v.setImageViewBitmap(R.id.bg_img, Renderer(density, 1f, "sans-serif", 1f, theme).sky(bw, bh, prefs.bgOpacity, square,
                // behind a full grid or page of text, the picture keeps low
                low = layout == R.layout.widget_month || layout == R.layout.widget_dua))
            v.setViewVisibility(R.id.bg_img, View.VISIBLE)
        } else v.setViewVisibility(R.id.bg_img, View.GONE)
        return Base(v, wDp, hDp, density, theme, ink, r)
    }

    /** A 1x1's contents sit inside the square box, centred, however tall the cell. Returns the square's side in dp. */
    private fun square(b: Base): Float {
        val side = minOf(b.wDp, b.hDp).toFloat()
        val inset = 0.1f * side
        val px = { d: Float -> (d * b.density).toInt() }
        b.v.setViewPadding(R.id.content, px((b.wDp - side) / 2 + inset), px((b.hDp - side) / 2 + inset),
            px((b.wDp - side) / 2 + inset), px((b.hDp - side) / 2 + inset))
        return side
    }

    /** Text in a 1x1 is sized from the box, not the phone's font size, so it never spills out. */
    private fun size(v: RemoteViews, id: Int, dp: Float) = v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, dp)

    private fun open(context: Context, code: Int, tab: String) = PendingIntent.getActivity(context, code,
        Intent(context, MainActivity::class.java).putExtra("tab", tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** What the ring counts down to: where it starts, where it ends, the name under it, and its colour. */
    private data class Span(val from: Long, val to: Long, val name: String, val iqama: Boolean)

    private fun span(now: Long, prefs: Prefs): Span {
        val d = PrayerCalc.today(now)
        fun pts(): List<Point> = (d - 1..d + 1).flatMap { PrayerCalc.dayTimes(it, prefs) + PrayerCalc.nightTimes(it, prefs) + listOfNotNull(PrayerCalc.maghribEnds(it, prefs)) }
            .sortedBy { it.at }
        fun lastBefore() = pts().last { it.at <= now }.at
        return when (prefs.ringTarget) {
            // the next time of any kind: a prayer, sunrise, Duha, the end of Maghrib, midnight, the last third
            1 -> pts().first { it.at > now }.let { n -> Span(lastBefore(), n.at, when (n.key) { "maghribend" -> "Shafaq"; "lastthird" -> "Last third"; else -> n.name }, false) }
            2 -> {
                val today = PrayerCalc.dayTimes(d, prefs)
                when {
                    now < today[0].at -> Span(PrayerCalc.dayTimes(d - 1, prefs)[5].at, today[0].at, "Suhoor", false)
                    now < today[5].at -> Span(today[0].at, today[5].at, "Iftar", false)
                    else -> Span(today[5].at, PrayerCalc.dayTimes(d + 1, prefs)[0].at, "Suhoor", false)
                }
            }
            else -> {
                val s = Schedule.at(now, prefs)
                if (s.iqamaFor != null) Span(s.iqamaFor.at, s.iqamaAt, "Iqama", true)
                else Span(s.from.at, s.to.at, if (s.to.key == "maghribend") "Shafaq" else s.to.name, false)
            }
        }
    }

    fun ring(context: Context, manager: AppWidgetManager, id: Int, prefs: Prefs): RemoteViews {
        val b = base(context, manager, id, prefs, R.layout.widget_ring, 76, 90)
        val v = b.v
        val side = square(b)
        val ringDp = 0.54f * side
        val now = System.currentTimeMillis()
        val sp = span(now, prefs)
        val frac = if (sp.to > sp.from) ((now - sp.from).toFloat() / (sp.to - sp.from)) else 0f
        val colour = b.ink.fill
        v.setImageViewBitmap(R.id.ring_img, b.r.ring((ringDp * b.density).toInt(), frac, colour))
        val left = (sp.to - now).coerceAtLeast(0)
        // Over an hour: hours and minutes, redrawn each minute. Under an hour: minutes and seconds, ticking.
        if (left >= 3_600_000L) {
            val mins = left / 60_000
            v.setTextViewTextT(R.id.ring_text, "%d:%02d".format(mins / 60, mins % 60))
            v.setViewVisibility(R.id.ring_text, View.VISIBLE)
            v.setViewVisibility(R.id.ring_chrono, View.GONE)
            v.setChronometer(R.id.ring_chrono, 0, null, false)
        } else {
            v.setChronometer(R.id.ring_chrono, SystemClock.elapsedRealtime() + left, null, true)
            v.setChronometerCountDown(R.id.ring_chrono, true)
            v.setViewVisibility(R.id.ring_chrono, View.VISIBLE)
            v.setViewVisibility(R.id.ring_text, View.GONE)
        }
        v.setTextViewTextT(R.id.ring_name, sp.name)
        size(v, R.id.ring_text, 0.26f * ringDp); size(v, R.id.ring_chrono, 0.23f * ringDp); size(v, R.id.ring_name, 0.16f * side)
        v.setViewPadding(R.id.ring_name, 0, (0.05f * side * b.density).toInt(), 0, 0)
        for (t in intArrayOf(R.id.ring_text, R.id.ring_chrono, R.id.ring_name)) v.setTextColor(t, b.ink.ink)
        v.setOnClickPendingIntent(R.id.root1, open(context, 4000 + id, if (prefs.ringTarget == 0) "prepare" else "prayers"))
        return v
    }

    /** Short month names, so they fit a 1x1. */
    private val SHORT = listOf("Muharram", "Safar", "Rabi' I", "Rabi' II", "Jumada I", "Jumada II",
        "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhul Qa'dah", "Dhul Hijjah")

    fun hijri(context: Context, id: Int, prefs: Prefs): RemoteViews {
        val b = base(context, AppWidgetManager.getInstance(context), id, prefs, R.layout.widget_hijri, 76, 90)
        val v = b.v
        val side = square(b)
        val h = PrayerCalc.hijriNow(System.currentTimeMillis(), prefs)
        if (prefs.hijriArabic) {
            v.setTextViewTextT(R.id.h_month, Arabic.MONTHS[h.second])
            v.setTextViewTextT(R.id.h_day, Arabic.digits(h.first))
            v.setTextViewTextT(R.id.h_year, Arabic.digits(h.third))
            // Arabic lines are much taller than Latin ones at the same size, so the three lines are set smaller to fit the box, year included
            size(v, R.id.h_month, 0.15f * side); size(v, R.id.h_day, 0.29f * side); size(v, R.id.h_year, 0.13f * side)
        } else {
            size(v, R.id.h_month, 0.15f * side); size(v, R.id.h_day, 0.40f * side); size(v, R.id.h_year, 0.15f * side)
            v.setTextViewText(R.id.h_month, if (Tr.ar) Tr.s(PrayerCalc.HIJRI_MONTHS[h.second]) else SHORT[h.second].uppercase(Locale.ENGLISH))
            v.setTextViewTextT(R.id.h_day, h.first.toString())
            v.setTextViewTextT(R.id.h_year, h.third.toString())
        }
        v.setTextColor(R.id.h_month, b.ink.fill)
        v.setTextColor(R.id.h_day, b.ink.ink)
        v.setTextColor(R.id.h_year, b.ink.inkSoft)
        v.setOnClickPendingIntent(R.id.root1, open(context, 5000 + id, "calendar"))
        return v
    }

    fun month(context: Context, manager: AppWidgetManager, id: Int, prefs: Prefs): RemoteViews {
        val b = base(context, manager, id, prefs, R.layout.widget_month, 300, 290)
        val v = b.v
        val now = System.currentTimeMillis()
        val today = PrayerCalc.today(now)
        // after Maghrib, with "New Hijri day at Maghrib" on, the Hijri day is tomorrow's
        val hNow = PrayerCalc.hijriNow(now, prefs)
        val hijriToday = if (PrayerCalc.hijri(today, prefs) == hNow) today else today + 1
        fun occasion(ed: Long) = PrayerCalc.hijri(ed, prefs).let { IslamicDates.label(it.second, it.first) != null }
        fun white(ed: Long) = PrayerCalc.hijri(ed, prefs).let { IslamicDates.whiteDay(it.second, it.first) }
        val greg = prefs.monthGreg
        // months away from this one, stepped with the arrows
        val step = prefs.monthOffset
        val fm = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
        val days: List<Long>
        val cells: List<Renderer.DayCell>
        if (greg) {
            val d0 = LocalDate.ofEpochDay(today).withDayOfMonth(1).plusMonths(step.toLong())
            val start = d0.toEpochDay()
            days = (start until start + d0.lengthOfMonth()).toList()
            cells = days.map { ed -> Renderer.DayCell(LocalDate.ofEpochDay(ed).dayOfMonth, PrayerCalc.hijri(ed, prefs).first, occasion(ed), white(ed), ed == today) }
            v.setTextViewTextT(R.id.m_title, d0.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)))
            val a = PrayerCalc.hijri(days.first(), prefs); val z = PrayerCalc.hijri(days.last(), prefs)
            v.setTextViewTextT(R.id.m_sub, if (a.second == z.second) "${PrayerCalc.HIJRI_MONTHS[z.second]} ${z.third}"
                else if (a.third == z.third) "${PrayerCalc.HIJRI_MONTHS[a.second]} – ${PrayerCalc.HIJRI_MONTHS[z.second]} ${z.third}"
                else "${PrayerCalc.HIJRI_MONTHS[a.second]} ${a.third} – ${PrayerCalc.HIJRI_MONTHS[z.second]} ${z.third}")
        } else {
            // a day well inside the chosen Hijri month, then back to its first day
            val h0 = PrayerCalc.hijri(hijriToday, prefs)
            val mid = hijriToday - (h0.first - 1) + 14 + Math.round(step * 29.5306).toLong()
            val h = PrayerCalc.hijri(mid, prefs)
            val start = mid - (h.first - 1)
            val len = if (PrayerCalc.hijri(start + 29, prefs).first == 1) 29 else 30
            days = (start until start + len).toList()
            cells = days.map { ed -> Renderer.DayCell(PrayerCalc.hijri(ed, prefs).first, LocalDate.ofEpochDay(ed).dayOfMonth, occasion(ed), white(ed), ed == hijriToday) }
            v.setTextViewTextT(R.id.m_title, "${PrayerCalc.HIJRI_MONTHS[h.second]} ${h.third}")
            val a = LocalDate.ofEpochDay(days.first()); val z = LocalDate.ofEpochDay(days.last())
            v.setTextViewTextT(R.id.m_sub, if (a.month == z.month) z.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
                else if (a.year == z.year) "${a.format(fm)} – ${z.format(fm)} ${z.year}"
                else "${a.format(fm)} ${a.year} – ${z.format(fm)} ${z.year}")
        }
        val first = LocalDate.ofEpochDay(days.first()).dayOfWeek.value % 7 // Sunday first
        v.setTextColor(R.id.m_title, b.ink.ink)
        v.setTextColor(R.id.m_sub, b.ink.inkSoft)
        // the switch: the chosen half on a soft plate in the accent colour, the other in soft ink
        val light = b.ink.light
        v.setInt(R.id.m_pill, "setBackgroundResource", if (light) R.drawable.seg_track_light else R.drawable.seg_track)
        val on = if (light) R.drawable.seg_on_light else R.drawable.seg_on_dark
        v.setInt(R.id.m_seg_h, "setBackgroundResource", if (greg) 0 else on)
        v.setInt(R.id.m_seg_g, "setBackgroundResource", if (greg) on else 0)
        v.setTextColor(R.id.m_seg_h, if (greg) b.ink.inkSoft else b.ink.fill)
        v.setTextColor(R.id.m_seg_g, if (greg) b.ink.fill else b.ink.inkSoft)
        fun pick(g: Boolean) = PendingIntent.getBroadcast(context, 7000 + id * 2 + (if (g) 1 else 0),
            Intent(context, SalahWidgetProvider::class.java).setAction(SalahWidgetProvider.ACTION_MONTH_VIEW)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("greg", g),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun stepBy(d: Int) = PendingIntent.getBroadcast(context, 7500 + id * 3 + (d + 1),
            Intent(context, SalahWidgetProvider::class.java).setAction(SalahWidgetProvider.ACTION_MONTH_STEP)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("by", d),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        v.setOnClickPendingIntent(R.id.m_prev, stepBy(-1))
        v.setOnClickPendingIntent(R.id.m_next, stepBy(1))
        v.setInt(R.id.m_prev, "setColorFilter", b.ink.ink)
        v.setInt(R.id.m_next, "setColorFilter", b.ink.ink)
        // away from this month, the title takes you back to it
        if (step != 0) v.setOnClickPendingIntent(R.id.m_title, stepBy(0))
        v.setOnClickPendingIntent(R.id.m_seg_h, pick(false))
        // on a narrow widget the switch takes less room, so the month's name stays whole
        v.setTextViewTextT(R.id.m_seg_g, if (b.wDp < 340) "Greg." else "Gregorian")
        v.setOnClickPendingIntent(R.id.m_seg_g, pick(true))
        // header: one line of 17sp with the 24dp switch, the sub line, and the gap above the grid
        // Grid Notes: the content keeps clear of the red margin line
        val extra = if (prefs.widgetThemeResolved == Motifs.PAPER) 8 else 0
        v.setViewPadding(R.id.m_root, ((16 + extra) * b.density).toInt(), (16 * b.density).toInt(), (16 * b.density).toInt(), (16 * b.density).toInt())
        val wPx = ((b.wDp - 32 - extra) * b.density).toInt().coerceAtLeast((150 * b.density).toInt())
        // The launcher reports two heights: upright, the widget is its MAX height tall; on its side, its MIN height.
        // The grid is drawn for the one in use, so its rows fill the widget instead of crowding into the top half.
        val minH = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0).takeIf { it > 0 } ?: b.hDp
        val sideways = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val hPx = (((if (sideways) minOf(b.hDp, minH) else b.hDp) - 32 - 26 - 2 - maxOf(32f, 16 * context.resources.configuration.fontScale) - 4) * b.density).toInt().coerceAtLeast((100 * b.density).toInt())
        v.setImageViewBitmap(R.id.m_grid, b.r.month(wPx, hPx, cells, first))
        v.setOnClickPendingIntent(R.id.root1, open(context, 6000 + id, "calendar"))
        v.setInt(R.id.logo, "setColorFilter", b.ink.fill)
        v.setOnClickPendingIntent(R.id.logo, PendingIntent.getActivity(context, 6500 + id,
            Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return v
    }

    /**
     * The day's duʿāʾ. On the home screen the duʿāʾ sits in a list, so a long one scrolls under the fixed
     * heading; the list's fading edge and scroll bar show there is more. The app's preview shows a still copy.
     */
    fun dua(context: Context, manager: AppWidgetManager, id: Int, prefs: Prefs): RemoteViews {
        val b = base(context, manager, id, prefs, R.layout.widget_dua, 300, 200)
        val v = b.v
        val t = DailyDua.today(context)
        v.setTextColor(R.id.d_head, b.ink.fill)
        v.setTextViewTextT(R.id.d_head, "Today's duʿāʾ")
        v.setTextViewTextT(R.id.d_tag, t.label)
        v.setTextColor(R.id.d_tag, b.ink.inkSoft)
        val openIntent = Intent(context, MainActivity::class.java).putExtra("tab", "sunnah").putExtra("sunnah", "today")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        v.setOnClickPendingIntent(R.id.d_head_row, PendingIntent.getActivity(context, 6000 + id, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val placed = !SalahWidgetProvider.previewing && runCatching { manager.getAppWidgetInfo(id) }.getOrNull() != null
        if (placed) {
            val item = SalahWidgetProvider.shadowLayout(context, R.layout.widget_dua_item, prefs.widgetThemeResolved)
            // the address changes with the duʿāʾ and the colours, so the list is made again when either changes
            val svc = Intent(context, DuaListService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra("layout", item).putExtra("ink", b.ink.ink).putExtra("soft", b.ink.inkSoft)
            svc.data = android.net.Uri.parse("mawqut://dua/$id/${t.dua.id}/$item/${b.ink.ink}/${b.ink.inkSoft}")
            v.setRemoteAdapter(R.id.d_list, svc)
            // a tap on the duʿāʾ opens it in the Sunnah tab
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            v.setPendingIntentTemplate(R.id.d_list, PendingIntent.getActivity(context, 6500 + id, openIntent, flags))
            v.setViewVisibility(R.id.d_list, View.VISIBLE)
            v.setViewVisibility(R.id.d_static, View.GONE)
        } else {
            v.setViewVisibility(R.id.d_list, View.GONE)
            v.setViewVisibility(R.id.d_static, View.VISIBLE)
            v.setTextViewTextT(R.id.s_ar, t.dua.ar); v.setTextViewTextT(R.id.s_tr, t.dua.tr)
            v.setTextViewTextT(R.id.s_en, t.dua.en); v.setTextViewTextT(R.id.s_src, t.dua.src)
            for (tv in listOf(R.id.s_ar, R.id.s_en)) v.setTextColor(tv, b.ink.ink)
            for (tv in listOf(R.id.s_tr, R.id.s_src)) v.setTextColor(tv, b.ink.inkSoft)
        }
        return v
    }
}

/** Feeds the duʿāʾ widget's list: one item, the day's duʿāʾ, in the widget's colours. */
class DuaListService : android.widget.RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): android.widget.RemoteViewsService.RemoteViewsFactory = Factory(applicationContext, intent)

    private class Factory(val context: Context, val intent: Intent) : android.widget.RemoteViewsService.RemoteViewsFactory {
        private var dua: Dua? = null
        override fun onCreate() {}
        override fun onDataSetChanged() { dua = DailyDua.today(context).dua }
        override fun onDestroy() {}
        override fun getCount() = if (dua == null) 0 else 1
        override fun getViewAt(position: Int): RemoteViews {
            val d = dua ?: DailyDua.today(context).dua
            val v = RemoteViews(context.packageName, intent.getIntExtra("layout", R.layout.widget_dua_item))
            val ink = intent.getIntExtra("ink", 0xFFFFFFFF.toInt()); val soft = intent.getIntExtra("soft", 0xB3FFFFFF.toInt())
            v.setTextViewTextT(R.id.i_ar, d.ar); v.setTextViewTextT(R.id.i_tr, d.tr)
            v.setTextViewTextT(R.id.i_en, d.en); v.setTextViewTextT(R.id.i_src, d.src)
            v.setTextColor(R.id.i_ar, ink); v.setTextColor(R.id.i_en, ink)
            v.setTextColor(R.id.i_tr, soft); v.setTextColor(R.id.i_src, soft)
            v.setOnClickFillInIntent(R.id.i_root, Intent())
            return v
        }
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = true
    }
}
