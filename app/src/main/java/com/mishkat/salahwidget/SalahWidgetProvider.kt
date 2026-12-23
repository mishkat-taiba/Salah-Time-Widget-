package com.mishkat.salahwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

open class SalahWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refreshAll(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        refreshAll(context)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val p = Prefs(context.applicationContext)
        for (id in ids) p.forgetWidget(id)
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(tickIntent(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED, Intent.ACTION_USER_PRESENT -> refreshAll(context)
            // the month widget's arrows (by 0: back to this month)
            ACTION_MONTH_STEP -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
                if (id != 0) {
                    val p = Prefs(context.applicationContext, id); val by = intent.getIntExtra("by", 0)
                    p.monthOffset = if (by == 0) 0 else p.monthOffset + by
                    refreshAll(context)
                }
            }
            // the month widget's Hijri | Gregorian switch
            ACTION_MONTH_VIEW -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
                if (id != 0) { Prefs(context.applicationContext, id).let { it.monthGreg = intent.getBooleanExtra("greg", false); it.monthOffset = 0 }; refreshAll(context) }
            }
        }
        // Weather: fetch in the background while Android keeps this receiver alive.
        val prefs = Prefs(context.applicationContext)
        if (Weather.stale(prefs, System.currentTimeMillis())) {
            val pending = goAsync()
            Thread {
                try {
                    fetchWeather(context.applicationContext, prefs)
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }

    companion object {
        const val ACTION_TICK = "com.mishkat.salahwidget.TICK"
        const val ACTION_MONTH_VIEW = "com.mishkat.salahwidget.MONTH_VIEW"
        const val ACTION_MONTH_STEP = "com.mishkat.salahwidget.MONTH_STEP"
        // Type scale: the clock, the temperature, then just two sizes for everything else.
        const val BODY = 15f   // the bar, and the times in the row
        const val SMALL = 13f  // date, fasting, weather lines, names in the row
        /** Names for a tight row of times. */
        val SHORT_NAMES = mapOf("fajr" to "FJR", "sunrise" to "SUN", "duha" to "DHA", "dhuhr" to "DHR", "asr" to "ASR",
            "maghrib" to "MGB", "maghribend" to "SHF", "isha" to "ISH", "midnight" to "MID", "lastthird" to "L\u2153")

        private fun tickIntent(context: Context): PendingIntent {
            val i = Intent(context, SalahWidgetProvider::class.java).setAction(ACTION_TICK)
            return PendingIntent.getBroadcast(context, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        /** Every placed widget, of every kind. */
        private fun ids(app: Context): IntArray {
            val m = AppWidgetManager.getInstance(app)
            return Kind.values().flatMap { m.getAppWidgetIds(ComponentName(app, it.cls)).toList() }.toIntArray()
        }

        /** Which widget an id belongs to. A made-up id (screenshots) says its kind in its settings. */
        fun kindOf(context: Context, id: Int): Kind {
            val cls = runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider?.className }.getOrNull()
            return Kind.values().firstOrNull { it.cls.name == cls } ?: Kind.values()[Prefs(context.applicationContext, id).qaKind.coerceIn(0, Kind.values().size - 1)]
        }
        fun placedCount(app: Context) = ids(app).size

        /** Below this strength a section counts as see-through: its ink follows the wallpaper. */
        private const val CLEAR = 30

        /**
         * The layout with this theme's text shadow: the soft dark one (as drawn) for Clear and Smoked Glass,
         * none for the solid picture themes, letterpress for Grid Notes. Widgets cannot change a shadow while running.
         */
        fun shadowLayout(context: Context, base: Int, theme: Int): Int {
            val suffix = when (theme) { THEME_CLEAR, THEME_GLASS -> return base; Motifs.PAPER -> "_lp"; else -> "_ns" }
            val name = context.resources.getResourceEntryName(base) + suffix
            return context.resources.getIdentifier(name, "layout", context.packageName).takeIf { it != 0 } ?: base
        }
        /** "Keep key info readable": below KEY_MIN the bar gets a KEY_SHADE panel. */
        private const val KEY_MIN = 15
        private const val KEY_SHADE = 18

        /** Whether the home screen wallpaper suits dark text. Android only says this for the whole wallpaper. */
        fun lightWallpaper(context: Context): Boolean = runCatching {
            if (android.os.Build.VERSION.SDK_INT < 27) return@runCatching false
            val wc = android.app.WallpaperManager.getInstance(context).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM) ?: return@runCatching false
            if (android.os.Build.VERSION.SDK_INT >= 31) (wc.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
            else Color.luminance(wc.primaryColor.toArgb()) > 0.6f
        }.getOrDefault(false)

        /** This widget as it looks now, for the live preview in its settings. */
        fun preview(context: Context, id: Int): RemoteViews {
            previewing = true
            try { return build(context.applicationContext, AppWidgetManager.getInstance(context), id, Prefs(context.applicationContext, id)) }
            finally { previewing = false }
        }
        /** True while drawing the app's preview: lists are drawn as still copies there. */
        @Volatile var previewing = false

        /** Every widget on the home screen with its width in columns, for the app's list of widgets. */
        fun allIds(app: Context): List<Pair<Int, String>> {
            val m = AppWidgetManager.getInstance(app)
            return Kind.values().flatMap { k -> m.getAppWidgetIds(ComponentName(app, k.cls)).map { it to k.title } }
        }

        /** Network call: run off the main thread. Redraws when done. */
        fun fetchWeather(app: Context, prefs: Prefs) {
            val ok = runCatching { Weather.fetch(prefs) }.isSuccess && Weather.saved(prefs) != null
            if (!ok) prefs.wxAt = System.currentTimeMillis() - 25 * 60_000L // try again in about 5 minutes
            redraw(app)
        }

        private fun redraw(app: Context) {
            val manager = AppWidgetManager.getInstance(app)
            val prefs = Prefs(app)
            // each widget is drawn with its own settings
            for (id in ids(app)) runCatching {
                val p = Prefs(app, id)
                // the duʿāʾ widget is drawn again only when something in it changes: a redraw would scroll it back to the top
                if (kindOf(app, id) == Kind.DUA) {
                    val o = manager.getAppWidgetOptions(id)
                    val key = listOf(DailyDua.today(app).dua.id, p.widgetThemeResolved, p.bgOpacity, p.look,
                        o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)).joinToString("/")
                    if (duaDrawn[id] == key) return@runCatching
                    duaDrawn[id] = key
                }
                manager.updateAppWidget(id, build(app, manager, id, p))
            }
        }
        /** What each duʿāʾ widget last showed, so it is not redrawn (and scrolled back) every minute. */
        private val duaDrawn = HashMap<Int, String>()

        /** Redraw every widget and come back at the next minute. */
        fun refreshAll(context: Context) {
            val app = context.applicationContext
            if (ids(app).isEmpty()) return
            Here.travel(app, background = true)
            redraw(app)
            val now = System.currentTimeMillis()
            // Not a wake-up alarm: it runs while the phone is in use and costs nothing while it sleeps.
            val am = app.getSystemService(AlarmManager::class.java)
            val at = (now / 60_000L + 1) * 60_000L + 300L
            // Exact, so phone makers' battery managers cannot push it back; RTC, so it never wakes a sleeping phone.
            val exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            runCatching { if (exact) am.setExact(AlarmManager.RTC, at, tickIntent(app)) else am.set(AlarmManager.RTC, at, tickIntent(app)) }
                .onFailure { am.set(AlarmManager.RTC, at, tickIntent(app)) }

            // A second, guaranteed alarm at the next moment the widget must change (an adhan, an iqama ending,
            // sunrise, midnight...). It may wake the phone briefly, a dozen or so times a day, so a countdown
            // never runs past zero into negative numbers.
            val change = nextChange(app, now)
            if (change != null) {
                val pi = PendingIntent.getBroadcast(app, 2, Intent(app, SalahWidgetProvider::class.java).setAction(ACTION_TICK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                runCatching {
                    if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, change + 500L, pi)
                    else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, change + 500L, pi)
                }
            }
        }

        /** The next time anything on the widget changes: every point of today and tomorrow, and each iqama end. */
        private fun nextChange(app: Context, now: Long): Long? {
            val prefs = Prefs(app)
            val d = PrayerCalc.today(now)
            val pts = (d..d + 1).flatMap { PrayerCalc.dayTimes(it, prefs) + PrayerCalc.nightTimes(it, prefs) + listOfNotNull(PrayerCalc.maghribEnds(it, prefs)) }
            val iqamaEnds = pts.filter { it.salah }.map { it.at + prefs.iqama(it.key) * 60_000L }
            val midnightLocal = java.time.LocalDate.ofEpochDay(d + 1).atStartOfDay(Zones.current).toInstant().toEpochMilli()
            // the 1x1 ring switches from hours and minutes to a ticking minutes-and-seconds an hour before
            val hourBefore = pts.map { it.at - 3_600_000L } + iqamaEnds.map { it - 3_600_000L }
            // the widgets change look as a forbidden time starts and ends
            val forbid = (d..d + 1).flatMap { PrayerCalc.forbidden(it, prefs) }.flatMap { listOf(it.from, it.to) }
            return (pts.map { it.at } + iqamaEnds + midnightLocal + hourBefore + forbid).filter { it > now }.minOrNull()
        }

        private fun build(context: Context, manager: AppWidgetManager, id: Int, prefs: Prefs): RemoteViews =
            when (val kind = kindOf(context, id)) {
                Kind.RING -> OtherWidgets.ring(context, manager, id, prefs)
                Kind.HIJRI -> OtherWidgets.hijri(context, id, prefs)
                Kind.MONTH -> OtherWidgets.month(context, manager, id, prefs)
                Kind.DUA -> OtherWidgets.dua(context, manager, id, prefs)
                else -> buildMain(context, manager, id, prefs, kind)
            }

        /** The 4x3, 4x2 and 4x1 widgets: the same parts, with the sections chosen for each. */
        private fun buildMain(context: Context, manager: AppWidgetManager, id: Int, prefs: Prefs, kind: Kind): RemoteViews {
            Motifs.init(context)
            val layout = shadowLayout(context, when (prefs.font) { 1 -> R.layout.widget_light; 2 -> R.layout.widget_condensed; 3 -> R.layout.widget_serif; 4 -> R.layout.widget_mono; else -> R.layout.widget }, prefs.widgetThemeResolved)
            val v = RemoteViews(context.packageName, layout)
            val now = System.currentTimeMillis()
            val s = Schedule.at(now, prefs)
            val opts = manager.getAppWidgetOptions(id)
            // Portrait width: the launcher's "min width". (Its "max width" is the landscape size.)
            val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 } ?: 360
            val hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: 400
            // Everything keeps its proportions: type follows the widget's width (designed at 380 dp).
            val fit = (wDp / 380f).coerceIn(0.55f, 1f) // only ever shrink
            val scale = prefs.textScale() * fit
            val h24 = prefs.is24(context)
            val clockFormat = if (h24) "H:mm" else "h:mm"
            v.setCharSequence(R.id.clock, "setFormat12Hour", clockFormat)
            v.setCharSequence(R.id.clock, "setFormat24Hour", clockFormat)
            val zone = Zones.current
            val density = context.resources.displayMetrics.density
            val theme = prefs.widgetThemeResolved
            val look = WidgetLook.of(theme)
            val fam = FONT_FAMILIES[prefs.font]; val fs = context.resources.configuration.fontScale
            val r = Renderer(density, scale, fam, fs, look)
            // Each section: what sits behind it is the widget's box or its own panel, whichever is stronger.
            // Under CLEAR the wallpaper shows through, so the ink follows the wallpaper instead of the theme.
            val lightWall = lightWallpaper(context)
            fun lookFor(back: Int) = if (back < CLEAR) WidgetLook.onWall(theme, lightWall) else look
            val backTop = maxOf(prefs.bgOpacity, prefs.topOpacity)
            val backStrip = maxOf(prefs.bgOpacity, prefs.stripShade)
            val readable = prefs.keepReadable
            // "Keep key info readable": a faint shade behind the bar when its section is see-through
            val barShadeEff = if (readable && maxOf(prefs.bgOpacity, prefs.barShade) < KEY_MIN) KEY_SHADE else prefs.barShade
            val backBar = maxOf(prefs.bgOpacity, barShadeEff)
            val topLook = lookFor(backTop); val stripLook = lookFor(backStrip); val barLook = lookFor(backBar)
            val rTop = Renderer(density, scale, fam, fs, topLook)
            val rStrip = Renderer(density, scale, fam, fs, stripLook)
            val rBar = Renderer(density, scale, fam, fs, barLook)
            val today = PrayerCalc.today(now)
            // Which sections show, in order: 0 clock and weather, 1 times row, 2 prayer bar
            val order: List<Int> = when (kind) {
                Kind.TWO -> listOf(prefs.twoTop, when (prefs.twoTop) { 0 -> prefs.twoBottom; 1 -> 2; else -> 1 })
                Kind.ONE -> listOf(prefs.oneShows)
                else -> if (prefs.barFirst) listOf(0, 2, 1) else listOf(0, 1, 2)
            }
            val showTop = 0 in order; val showStrip = 1 in order; val showBar = 2 in order
            val stripAfterBar = showStrip && showBar && order.indexOf(1) > order.indexOf(2)
            val fasting = showBar && prefs.showFastingOn(today)
            fun hm(ms: Long): String {
                val z = Instant.ofEpochMilli(ms).atZone(zone)
                val h = if (h24) z.hour else (z.hour % 12).let { if (it == 0) 12 else it }
                return "%d:%02d".format(h, z.minute)
            }

            // One margin all round; every section's visible edge sits on it
            val margin = 16
            // Grid Notes: the text keeps clear of the red margin line, as on a real exercise page
            val leftMargin = margin + (if (prefs.widgetThemeResolved == Motifs.PAPER) 8 else 0)
            val widthPx = ((wDp - margin - leftMargin) * density).toInt().coerceAtLeast((150 * density).toInt())
            val fastW = if (fasting) ((88 + 8) * density).toInt() else 0
            val barPx = widthPx - fastW

            // Tap anywhere: open settings
            fun tab(code: Int, t: String) = PendingIntent.getActivity(context, code,
                Intent(context, MainActivity::class.java).putExtra("tab", t).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            // Tapping the widget's empty space opens this widget's own settings
            v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 1000 + id,
                Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            v.setOnClickPendingIntent(R.id.logo, PendingIntent.getActivity(context, 3000 + id,
                Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            val clockApp = Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            v.setOnClickPendingIntent(R.id.clock, PendingIntent.getActivity(context, 10, clockApp, PendingIntent.FLAG_IMMUTABLE))
            v.setOnClickPendingIntent(R.id.date, tab(11, "calendar"))
            v.setOnClickPendingIntent(R.id.wx_box, tab(12, "weather"))
            v.setOnClickPendingIntent(R.id.strip_img, tab(13, "prayers"))
            v.setOnClickPendingIntent(R.id.strip_img_b, tab(13, "prayers"))
            v.setOnClickPendingIntent(R.id.panel, tab(14, "prepare")) // the next prayer: open "Prepare for the next prayer"
            v.setOnClickPendingIntent(R.id.fast_box, tab(15, "prayers"))
            // Panels follow the app's theme; the light Paper theme keeps dark panels so the white text stays readable
            val panelColor = barLook.panel
            // The whole widget's background: the theme's sky with a few stars, at the chosen opacity
            if (prefs.bgOpacity > 0) {
                v.setImageViewBitmap(R.id.bg_img, r.sky(wDp, hDp, prefs.bgOpacity, clockTop = showTop && order.first() == 0))
                v.setViewVisibility(R.id.bg_img, View.VISIBLE)
            } else v.setViewVisibility(R.id.bg_img, View.GONE)
            // Section 1 (clock, weather, dates): its own panel, if given any opacity
            v.setInt(R.id.top_bg, "setColorFilter", look.panel)
            // Text of the top section in its ink
            for (t in intArrayOf(R.id.clock, R.id.wx_temp)) v.setTextColor(t, topLook.ink)
            for (t in intArrayOf(R.id.date, R.id.wx_cond, R.id.wx_hl, R.id.wx_place)) v.setTextColor(t, topLook.inkSoft)
            v.setInt(R.id.logo, "setColorFilter", topLook.fill)
            v.setInt(R.id.top_bg, "setImageAlpha", (prefs.topOpacity * 255 / 100).coerceIn(0, 255))
            val tp = if (prefs.topOpacity > 0) (12 * density).toInt() else 0
            v.setViewPadding(R.id.top, tp, if (tp > 0) (8 * density).toInt() else 0, tp, if (tp > 0) (10 * density).toInt() else 0)

            // Dates
            val day = today
            val greg = Instant.ofEpochMilli(now).atZone(zone).format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))
            val hj = runCatching { PrayerCalc.hijriNow(now, prefs) }.getOrNull()
            val hijri = hj?.let { "${it.first} ${PrayerCalc.HIJRI_MONTHS[it.second]} ${it.third}" } ?: ""
            v.setTextViewTextT(R.id.date, if (hijri.isEmpty()) greg else "$greg  ·  $hijri")
            v.setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_SP, SMALL * scale)

            // Weather: four short lines (icon and temperature, condition, high and low, place)
            val w = Weather.saved(prefs)
            val wxLines: List<String>
            if (w != null) {
                v.setViewVisibility(R.id.wx_icon, View.VISIBLE)
                v.setImageViewBitmap(R.id.wx_icon, rTop.weatherIcon(w.code, w.day))
                v.setTextViewTextT(R.id.wx_temp, "${w.temp.roundToInt()}°")
                wxLines = listOf(Weather.word(w.code), (if (Tr.ar) "العظمى ${w.hi.roundToInt()}°  الصغرى ${w.lo.roundToInt()}°" else "H ${w.hi.roundToInt()}°  L ${w.lo.roundToInt()}°"), prefs.place)
                v.setViewVisibility(R.id.wx_hl, View.VISIBLE)
            } else {
                v.setViewVisibility(R.id.wx_icon, View.GONE)
                v.setTextViewTextT(R.id.wx_temp, "")
                wxLines = listOf("Weather loading", "", prefs.place)
                v.setViewVisibility(R.id.wx_hl, View.GONE)
            }
            v.setTextViewTextT(R.id.wx_cond, wxLines[0])
            v.setTextViewTextT(R.id.wx_hl, wxLines[1])
            v.setTextViewTextT(R.id.wx_place, wxLines[2])
            v.setTextViewTextSize(R.id.wx_temp, TypedValue.COMPLEX_UNIT_SP, 28f * scale)
            for (t in intArrayOf(R.id.wx_cond, R.id.wx_hl, R.id.wx_place)) v.setTextViewTextSize(t, TypedValue.COMPLEX_UNIT_SP, SMALL * scale)

            val sdPx = context.resources.displayMetrics.density * context.resources.configuration.fontScale
            // Clock: as large as the size chosen, in the room the weather leaves (a 20 dp gap between them)
            val wxW = maxOf(
                (if (w != null) 30f else 0f) + rTop.textWidthDp(if (w != null) "${w.temp.roundToInt()}°" else "", 28f * scale, true),
                wxLines.maxOf { rTop.textWidthDp(it, SMALL * scale) })
            val topPadDp = if (prefs.topOpacity > 0) 24f else 0f
            val clockRoom = r.clockFitSp(wDp - 2f * margin - topPadDp - 20 - wxW)
            val clockSp = minOf(prefs.clockSp() * fit * (if (hDp < 300 * fit) 0.85f else 1f), clockRoom)
            v.setTextViewTextSize(R.id.clock, TypedValue.COMPLEX_UNIT_SP, clockSp)
            // The temperature's digits start level with the clock's: both carry space above their digits in
            // proportion to their size, so the smaller temperature moves down by the difference.
            v.setViewPadding(R.id.wx_box, 0, (0.2f * (clockSp - 28f * scale) * sdPx).roundToInt().coerceAtLeast(0), 0, 0)
            // Large digits carry their own space: about a fifth of their size above, a little at the left.
            // Pull them in so the digits themselves sit on the margin lines.
            val clockFirst = showTop && prefs.topOpacity == 0
            if (android.os.Build.VERSION.SDK_INT >= 31)
                v.setViewLayoutMargin(R.id.clock, RemoteViews.MARGIN_START, if (prefs.topOpacity == 0) -0.05f * clockSp * fs else 0f, TypedValue.COMPLEX_UNIT_DIP)
            val vMargin = if (kind == Kind.ONE) 8 else margin
            // The clock's digits sit a fifth of their size below the top of their box; aim the digits at 20 dp from the edge
            val topPad = if (clockFirst) (20f - 0.2f * clockSp * fs).coerceAtLeast(4f) else vMargin.toFloat()
            v.setViewPadding(R.id.root, (leftMargin * density).toInt(), (topPad * density).toInt(), (margin * density).toInt(), (vMargin * density).toInt())

            // Sections and the gaps between them. Spare height is shared by the gaps that show.
            val stripTop = showStrip && !stripAfterBar
            v.setViewVisibility(R.id.top_section, if (showTop) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.strip_img, if (stripTop) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.bar_row, if (showBar) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.strip_img_b, if (stripAfterBar) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.gap1, if (showTop && stripTop) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.gap2, if (showBar && (showTop || stripTop)) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.gap3, if (stripAfterBar) View.VISIBLE else View.GONE)
            // Kiswa Gold: a gold band across the gap just below the clock section
            val bandGap = when {
                theme != Motifs.MAKKAH || prefs.bgOpacity < CLEAR || !showTop -> 0
                stripTop -> R.id.band_1
                showBar -> R.id.band_2
                else -> 0
            }
            for (b in intArrayOf(R.id.band_1, R.id.band_2)) v.setViewVisibility(b, if (b == bandGap) View.VISIBLE else View.GONE)
            if (bandGap != 0) v.setImageViewBitmap(bandGap, Motifs.band((wDp * 1.5f).toInt(), (8 * 1.5f).toInt(), 1.5f, prefs.bgOpacity / 100f))

            // With no clock anchoring the top, or with all three sections, the spare height is shared evenly above, between and below
            val single = order.size == 1
            // three sections (the 4x3) also share the spare height evenly above, between and below, so the gaps stay modest
            val spread = single || !showTop || order.size == 3
            v.setViewVisibility(R.id.gap_top, if (spread) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.gap_bot, if (spread) View.VISIBLE else View.GONE)
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                // the same base height as the gap between sections, so all three spaces come out equal
                val base = if (spread && !single) 12f else 0f
                v.setViewLayoutHeight(R.id.gap_top, base, TypedValue.COMPLEX_UNIT_DIP)
                v.setViewLayoutHeight(R.id.gap_bot, base, TypedValue.COMPLEX_UNIT_DIP)
            }

            // The row of times
            val cells = s.strip.map { p ->
                val lines = when (p.key) { "midnight" -> listOf("Midnight"); "lastthird" -> listOf("Last ⅓"); "maghribend" -> listOf("Shafaq"); else -> listOf(p.name) }
                val mark = when {
                    // the current prayer's cell, in the iqama window too: no change of colour, only the countdown is lit
                    (s.iqamaFor != null && p.key == s.iqamaFor.key && p.at == s.iqamaFor.at) ||
                        (s.iqamaFor == null && s.nextSalah != null && p.key == s.nextSalah.key) -> when {
                        backStrip < CLEAR -> if (readable) stripLook.plate else (stripLook.plate and 0x00FFFFFF) or 0x26000000 // key cell shade
                        look.light -> look.plate
                        else -> (look.plate and 0x00FFFFFF) or 0xB3000000.toInt()
                    }
                    else -> null
                }
                Renderer.Cell(lines, hm(p.at), p.salah, mark, SHORT_NAMES[p.key] ?: lines.first())
            }
            // A section with a visible box keeps its text 12 dp inside the box; a clear one puts its text on the margin.
            val shadeNow = barShadeEff
            val stripBoxed = maxOf(prefs.stripShade, stripLook.stripMin) > 0
            val barBoxed = shadeNow > 0
            // A clear times row puts its text on the margin, and lets the soft plate behind the current prayer
            // reach 7 dp past it (into the widget's own margin) so the plate is never cut on one side.
            val bleed = if (stripBoxed || android.os.Build.VERSION.SDK_INT < 31) 0 else 7
            rStrip.sidePadDp = if (stripBoxed) 12f else bleed.toFloat()
            val stripW = widthPx + (2 * bleed * density).toInt()
            if (android.os.Build.VERSION.SDK_INT >= 31) for (sid in intArrayOf(R.id.strip_img, R.id.strip_img_b)) {
                v.setViewLayoutMargin(sid, RemoteViews.MARGIN_START, -bleed.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
                v.setViewLayoutMargin(sid, RemoteViews.MARGIN_END, -bleed.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            }
            rBar.sidePadDp = if (barBoxed) 12f else 0f
            val rowPad = if (barBoxed) (12 * density).toInt() else 0
            v.setViewPadding(R.id.head_row, rowPad, 0, rowPad, 0)
            v.setViewPadding(R.id.foot_row, rowPad, 0, rowPad, 0)
            // Two boxes side by side in height: the times row and the bar match when both are boxed.
            val padPx = (8 * density).toInt()
            val panelNatural = if (s.stages != null)
                2 * padPx + r.textViewHeight(BODY) + r.stagesHeightPx()
            else
                2 * padPx + r.singleHeightPx() + r.textViewHeight(BODY)
            val stripNatural = rStrip.stripNaturalHeight(stripW, cells)
            val matched = stripBoxed && barBoxed && showStrip && showBar
            val shared = if (matched) maxOf(panelNatural, stripNatural) else 0
            // The times row sits above or below the bar, as chosen
            val stripId = if (stripAfterBar) R.id.strip_img_b else R.id.strip_img
            if (showStrip) v.setImageViewBitmap(stripId, rStrip.strip(stripW, cells, prefs.stripShade, shared))
            val extra = if (matched) shared - panelNatural else 0
            v.setViewPadding(R.id.panel, 0, padPx + extra / 2, 0, padPx + extra - extra / 2)

            // The bar
            val elapsedBase = { target: Long -> SystemClock.elapsedRealtime() + (target - now) }
            // a forbidden time now (sunrise, zenith, before sunset), if shown: a note and the stretch in red
            val forbidNow = if (prefs.showForbidden) PrayerCalc.forbidden(PrayerCalc.today(now), prefs).firstOrNull { now >= it.from && now < it.to } else null
            if (s.stages != null) {
                v.setInt(R.id.panel_bg, "setColorFilter", panelColor)
                v.setViewVisibility(R.id.head_row, View.VISIBLE)
                v.setViewVisibility(R.id.foot_row, View.GONE)
                // reads as a sentence: "Midnight in 2:02:52", the name in white, the countdown in the accent
                v.setTextViewTextT(R.id.head_next, s.stages[s.stageNext].let { if (it.key == "maghribend") "Shafaq" else it.name })
                v.setTextViewTextT(R.id.cd_label_t, "in")
                v.setChronometer(R.id.chrono_t, elapsedBase(s.stages[s.stageNext].at), null, true)
                v.setChronometerCountDown(R.id.chrono_t, true)
                v.setImageViewBitmap(R.id.bar_img, rBar.stages(barPx, now, s.stages, s.stageNext, prefs, h24, forbidNow))
                if (forbidNow != null) {
                    // the headline says so, counting down to its end, in red
                    val red = if (barLook.light) 0xFFB8432F.toInt() else 0xFFE86A5C.toInt()
                    v.setTextViewTextT(R.id.head_next, "Forbidden time")
                    v.setTextViewTextT(R.id.cd_label_t, "ends in")
                    v.setChronometer(R.id.chrono_t, elapsedBase(forbidNow.to), null, true)
                    v.setTextColor(R.id.head_next, red); v.setTextColor(R.id.cd_label_t, red); v.setTextColor(R.id.chrono_t, red)
                }
            } else {
                val iq = s.iqamaFor != null
                val from = if (iq) s.iqamaFor!! else s.from
                val to = if (iq) Point("iqama", "Iqama", s.iqamaAt, false) else s.to
                val fromLabel = if (iq) "${from.name} adhan" else from.name
                v.setInt(R.id.panel_bg, "setColorFilter", panelColor)
                v.setViewVisibility(R.id.head_row, View.GONE)
                v.setViewVisibility(R.id.foot_row, View.VISIBLE)
                v.setImageViewBitmap(R.id.bar_img, rBar.single(barPx, now, from, to, iq, prefs, fromLabel, to.name, forbidNow))
                v.setTextViewTextT(R.id.foot_from, hm(from.at))
                v.setTextViewTextT(R.id.foot_to, hm(to.at))
                v.setTextViewTextT(R.id.cd_label_b, if (iq) "iqama in" else "in")
                // In the iqama window only the countdown changes: "iqama in 11:02" in the theme's accent
                v.setTextColor(R.id.cd_label_b, if (iq) barLook.fill else barLook.inkSoft)
                v.setTextColor(R.id.chrono_b, if (iq) barLook.fill else barLook.ink)
                v.setChronometer(R.id.chrono_b, elapsedBase(to.at), null, true)
                v.setChronometerCountDown(R.id.chrono_b, true)
            }
            // In the iqama window the panel stays well shaded so the countdown reads.
            v.setInt(R.id.panel_bg, "setImageAlpha", (shadeNow * 255 / 100).coerceIn(0, 255))

            // Next fasting time, beside the bar: iftar during the day, suhoor from Maghrib until Fajr.
            if (fasting) {
                val todayPts = PrayerCalc.dayTimes(day, prefs)
                val (label, at) = when {
                    now < todayPts[0].at -> "Suhoor ends in" to todayPts[0].at
                    now < todayPts[5].at -> "Time till iftar" to todayPts[5].at
                    else -> "Suhoor ends in" to PrayerCalc.dayTimes(day + 1, prefs)[0].at
                }
                v.setViewVisibility(R.id.fast_box, View.VISIBLE)
                v.setTextViewTextT(R.id.fast_label, label)
                // Live countdown, the same format as the bar's.
                v.setChronometer(R.id.fast_time, SystemClock.elapsedRealtime() + (at - now), null, true)
                v.setChronometerCountDown(R.id.fast_time, true)
                v.setTextViewTextSize(R.id.fast_label, TypedValue.COMPLEX_UNIT_SP, SMALL * scale)
                v.setTextViewTextSize(R.id.fast_time, TypedValue.COMPLEX_UNIT_SP, BODY * scale)
                v.setInt(R.id.fast_bg, "setColorFilter", panelColor)
                v.setInt(R.id.fast_bg, "setImageAlpha", (barShadeEff * 255 / 100).coerceIn(0, 255))
            } else v.setViewVisibility(R.id.fast_box, View.GONE)
            // Panel text in the theme's ink (dark on Paper, light elsewhere)
            for (t in intArrayOf(R.id.head_next, R.id.fast_time)) v.setTextColor(t, barLook.ink)
            for (t in intArrayOf(R.id.cd_label_t, R.id.chrono_t)) v.setTextColor(t, barLook.fill)
            for (t in intArrayOf(R.id.foot_from, R.id.foot_to, R.id.fast_label)) v.setTextColor(t, barLook.inkSoft)
            if (forbidNow != null && s.stages != null) {
                val red = if (barLook.light) 0xFFB8432F.toInt() else 0xFFE86A5C.toInt()
                for (t in intArrayOf(R.id.head_next, R.id.cd_label_t, R.id.chrono_t)) v.setTextColor(t, red)
            }
            // One size for everything in the bar panel
            for (t in intArrayOf(R.id.foot_from, R.id.foot_to, R.id.head_next, R.id.cd_label_t, R.id.chrono_t, R.id.cd_label_b, R.id.chrono_b))
                v.setTextViewTextSize(t, TypedValue.COMPLEX_UNIT_SP, BODY * scale)
            return v
        }
    }
}

/** The widgets on offer. Each is its own entry in the launcher's list; they share one engine. */
enum class Kind(val cls: Class<*>, val title: String) {
    FULL(SalahWidgetProvider::class.java, "Prayer times"),
    TWO(SalahWidgetTwo::class.java, "Prayer times compact"),
    ONE(SalahWidgetOne::class.java, "Prayer times slim"),
    RING(RingWidget::class.java, "Next prayer"),
    HIJRI(HijriWidget::class.java, "Hijri date"),
    MONTH(MonthWidget::class.java, "Month"),
    DUA(DuaWidget::class.java, "Today's duʿāʾ"),
}

class SalahWidgetTwo : SalahWidgetProvider()
class SalahWidgetOne : SalahWidgetProvider()
class RingWidget : SalahWidgetProvider()
class HijriWidget : SalahWidgetProvider()
class MonthWidget : SalahWidgetProvider()
class DuaWidget : SalahWidgetProvider()
