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
        // Type scale: the clock, the temperature, then just two sizes for everything else.
        const val BODY = 15f   // the bar, and the times in the row
        const val SMALL = 13f  // date, fasting, weather lines, names in the row

        private fun tickIntent(context: Context): PendingIntent {
            val i = Intent(context, SalahWidgetProvider::class.java).setAction(ACTION_TICK)
            return PendingIntent.getBroadcast(context, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        /** Every placed widget, of all three sizes. */
        private fun ids(app: Context): IntArray {
            val m = AppWidgetManager.getInstance(app)
            return listOf(SalahWidgetProvider::class.java, SalahWidget3::class.java, SalahWidget5::class.java)
                .flatMap { m.getAppWidgetIds(ComponentName(app, it)).toList() }.toIntArray()
        }
        fun placedCount(app: Context) = ids(app).size

        /** Below this strength a section counts as see-through: its ink follows the wallpaper. */
        private const val CLEAR = 30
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
        fun preview(context: Context, id: Int): RemoteViews =
            build(context.applicationContext, AppWidgetManager.getInstance(context), id, Prefs(context.applicationContext, id))

        /** Every widget on the home screen with its width in columns, for the app's list of widgets. */
        fun allIds(app: Context): List<Pair<Int, String>> {
            val m = AppWidgetManager.getInstance(app)
            return listOf(SalahWidget3::class.java to "3 columns", SalahWidgetProvider::class.java to "4 columns", SalahWidget5::class.java to "5 columns")
                .flatMap { (cls, size) -> m.getAppWidgetIds(ComponentName(app, cls)).map { it to size } }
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
            for (id in ids(app)) runCatching { manager.updateAppWidget(id, build(app, manager, id, Prefs(app, id))) }
        }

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
            return (pts.map { it.at } + iqamaEnds + midnightLocal).filter { it > now }.minOrNull()
        }

        private fun build(context: Context, manager: AppWidgetManager, id: Int, prefs: Prefs): RemoteViews {
            val layout = when (prefs.font) { 1 -> R.layout.widget_light; 2 -> R.layout.widget_condensed; 3 -> R.layout.widget_serif; 4 -> R.layout.widget_mono; else -> R.layout.widget }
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
            val fasting = prefs.showFastingOn(today)
            fun hm(ms: Long): String {
                val z = Instant.ofEpochMilli(ms).atZone(zone)
                val h = if (h24) z.hour else (z.hour % 12).let { if (it == 0) 12 else it }
                return "%d:%02d".format(h, z.minute)
            }

            val widthPx = ((wDp - 24) * density).toInt().coerceAtLeast((180 * density).toInt())
            val fastW = if (fasting) ((88 + 8) * density).toInt() else 0
            val barPx = widthPx - fastW

            // Tap anywhere: open settings
            fun tab(code: Int, t: String) = PendingIntent.getActivity(context, code,
                Intent(context, MainActivity::class.java).putExtra("tab", t).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            // Tapping the widget's empty space opens this widget's own settings
            v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 1000 + id,
                Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            v.setOnClickPendingIntent(R.id.logo, PendingIntent.getActivity(context, 3000 + id,
                Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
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
                v.setImageViewBitmap(R.id.bg_img, r.sky(wDp, hDp, prefs.bgOpacity))
                v.setViewVisibility(R.id.bg_img, View.VISIBLE)
                val pad = (12 * density).toInt()
                v.setViewPadding(R.id.root, pad, pad, pad, pad)
            } else {
                v.setViewVisibility(R.id.bg_img, View.GONE)
                v.setViewPadding(R.id.root, (12 * density).toInt(), (4 * density).toInt(), (12 * density).toInt(), (4 * density).toInt())
            }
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
            val hj = runCatching { PrayerCalc.hijri(day, prefs) }.getOrNull()
            val hijri = hj?.let { "${it.first} ${PrayerCalc.HIJRI_MONTHS[it.second]} ${it.third}" } ?: ""
            v.setTextViewText(R.id.date, if (hijri.isEmpty()) greg else "$greg  ·  $hijri")
            v.setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_SP, SMALL * scale)

            // Weather: four short lines (icon and temperature, condition, high and low, place)
            val w = Weather.saved(prefs)
            val wxLines: List<String>
            if (w != null) {
                v.setViewVisibility(R.id.wx_icon, View.VISIBLE)
                v.setImageViewBitmap(R.id.wx_icon, rTop.weatherIcon(w.code, w.day))
                v.setTextViewText(R.id.wx_temp, "${w.temp.roundToInt()}°")
                wxLines = listOf(Weather.word(w.code), "H ${w.hi.roundToInt()}°  L ${w.lo.roundToInt()}°", prefs.place)
                v.setViewVisibility(R.id.wx_hl, View.VISIBLE)
            } else {
                v.setViewVisibility(R.id.wx_icon, View.GONE)
                v.setTextViewText(R.id.wx_temp, "")
                wxLines = listOf("Weather loading", "", prefs.place)
                v.setViewVisibility(R.id.wx_hl, View.GONE)
            }
            v.setTextViewText(R.id.wx_cond, wxLines[0])
            v.setTextViewText(R.id.wx_hl, wxLines[1])
            v.setTextViewText(R.id.wx_place, wxLines[2])
            v.setTextViewTextSize(R.id.wx_temp, TypedValue.COMPLEX_UNIT_SP, 28f * scale)
            for (t in intArrayOf(R.id.wx_cond, R.id.wx_hl, R.id.wx_place)) v.setTextViewTextSize(t, TypedValue.COMPLEX_UNIT_SP, SMALL * scale)
            v.setViewPadding(R.id.wx_box, 0, 0, 0, 0)

            // Clock: as large as the size chosen, in the room the weather leaves (a 20 dp gap between them)
            val wxW = maxOf(
                (if (w != null) 30f else 0f) + rTop.textWidthDp(if (w != null) "${w.temp.roundToInt()}°" else "", 28f * scale, true),
                wxLines.maxOf { rTop.textWidthDp(it, SMALL * scale) })
            val topPadDp = if (prefs.topOpacity > 0) 24f else 0f
            val clockRoom = r.clockFitSp(wDp - 24 - topPadDp - 20 - wxW)
            val clockSp = minOf(prefs.clockSp() * fit * (if (hDp < 300 * fit) 0.85f else 1f), clockRoom)
            v.setTextViewTextSize(R.id.clock, TypedValue.COMPLEX_UNIT_SP, clockSp)

            // The row of times
            val cells = s.strip.map { p ->
                val lines = when (p.key) { "midnight" -> listOf("Midnight"); "lastthird" -> listOf("Last ⅓"); "maghribend" -> listOf("Shafaq"); else -> listOf(p.name) }
                val mark = when {
                    s.iqamaFor != null && p.key == s.iqamaFor.key && p.at == s.iqamaFor.at -> (Tone.deep(prefs.iqamaColor) and 0x00FFFFFF) or 0xD9000000.toInt()
                    s.iqamaFor == null && s.nextSalah != null && p.key == s.nextSalah.key -> when {
                        backStrip < CLEAR -> if (readable) stripLook.plate else (stripLook.plate and 0x00FFFFFF) or 0x26000000 // key cell shade
                        look.light -> look.plate
                        else -> (look.plate and 0x00FFFFFF) or 0xB3000000.toInt()
                    }
                    else -> null
                }
                Renderer.Cell(lines, hm(p.at), p.salah, mark)
            }
            // Sections 2 and 3 share one height: the taller of the two sets it.
            val padPx = (8 * density).toInt()
            val panelNatural = if (s.stages != null)
                2 * padPx + r.textViewHeight(BODY) + r.stagesHeightPx()
            else
                2 * padPx + r.singleHeightPx() + r.textViewHeight(BODY)
            val stripNatural = rStrip.stripNaturalHeight(widthPx, cells)
            val shared = maxOf(panelNatural, stripNatural)
            // The times row sits above or below the bar, as chosen
            val stripId = if (prefs.barFirst) R.id.strip_img_b else R.id.strip_img
            v.setViewVisibility(R.id.strip_img, if (prefs.barFirst) View.GONE else View.VISIBLE)
            v.setViewVisibility(R.id.strip_img_b, if (prefs.barFirst) View.VISIBLE else View.GONE)
            v.setImageViewBitmap(stripId, rStrip.strip(widthPx, cells, prefs.stripShade, shared))
            val extra = shared - panelNatural
            v.setViewPadding(R.id.panel, 0, padPx + extra / 2, 0, padPx + extra - extra / 2)

            // The bar
            val elapsedBase = { target: Long -> SystemClock.elapsedRealtime() + (target - now) }
            if (s.stages != null) {
                v.setInt(R.id.panel_bg, "setColorFilter", panelColor)
                v.setViewVisibility(R.id.head_row, View.VISIBLE)
                v.setViewVisibility(R.id.foot_row, View.GONE)
                v.setTextViewText(R.id.head_next, "Next: ${s.stages[s.stageNext].name}")
                v.setTextViewText(R.id.cd_label_t, "in")
                v.setChronometer(R.id.chrono_t, elapsedBase(s.stages[s.stageNext].at), null, true)
                v.setChronometerCountDown(R.id.chrono_t, true)
                v.setImageViewBitmap(R.id.bar_img, rBar.stages(barPx, now, s.stages, s.stageNext, prefs, h24))
            } else {
                val iq = s.iqamaFor != null
                val from = if (iq) s.iqamaFor!! else s.from
                val to = if (iq) Point("iqama", "Iqama", s.iqamaAt, false) else s.to
                val fromLabel = if (iq) "${from.name} adhan" else from.name
                v.setInt(R.id.panel_bg, "setColorFilter", if (iq) Tone.deep(prefs.iqamaColor) else panelColor)
                v.setViewVisibility(R.id.head_row, View.GONE)
                v.setViewVisibility(R.id.foot_row, View.VISIBLE)
                v.setImageViewBitmap(R.id.bar_img, rBar.single(barPx, now, from, to, iq, prefs, fromLabel, to.name))
                v.setTextViewText(R.id.foot_from, hm(from.at))
                v.setTextViewText(R.id.foot_to, hm(to.at))
                v.setTextViewText(R.id.cd_label_b, if (iq) "iqama in" else "in")
                v.setTextColor(R.id.cd_label_b, if (iq) 0xFFD9DADE.toInt() else barLook.inkSoft)
                v.setTextColor(R.id.chrono_b, if (iq) 0xFFFFFFFF.toInt() else barLook.ink)
                v.setChronometer(R.id.chrono_b, elapsedBase(to.at), null, true)
                v.setChronometerCountDown(R.id.chrono_b, true)
            }
            // In the iqama window the panel stays well shaded so the countdown reads.
            val shade = if (s.iqamaFor != null) maxOf(barShadeEff, 70) else barShadeEff
            v.setInt(R.id.panel_bg, "setImageAlpha", (shade * 255 / 100).coerceIn(0, 255))

            // Next fasting time, beside the bar: iftar during the day, suhoor from Maghrib until Fajr.
            if (fasting) {
                val todayPts = PrayerCalc.dayTimes(day, prefs)
                val (label, at) = when {
                    now < todayPts[0].at -> "Suhoor ends in" to todayPts[0].at
                    now < todayPts[5].at -> "Time till iftar" to todayPts[5].at
                    else -> "Suhoor ends in" to PrayerCalc.dayTimes(day + 1, prefs)[0].at
                }
                v.setViewVisibility(R.id.fast_box, View.VISIBLE)
                v.setTextViewText(R.id.fast_label, label)
                // Live countdown, the same format as the bar's.
                v.setChronometer(R.id.fast_time, SystemClock.elapsedRealtime() + (at - now), null, true)
                v.setChronometerCountDown(R.id.fast_time, true)
                v.setTextViewTextSize(R.id.fast_label, TypedValue.COMPLEX_UNIT_SP, SMALL * scale)
                v.setTextViewTextSize(R.id.fast_time, TypedValue.COMPLEX_UNIT_SP, BODY * scale)
                v.setInt(R.id.fast_bg, "setColorFilter", panelColor)
                v.setInt(R.id.fast_bg, "setImageAlpha", (barShadeEff * 255 / 100).coerceIn(0, 255))
            } else v.setViewVisibility(R.id.fast_box, View.GONE)
            // Panel text in the theme's ink (dark on Paper, light elsewhere)
            for (t in intArrayOf(R.id.head_next, R.id.chrono_t, R.id.fast_time)) v.setTextColor(t, barLook.ink)
            for (t in intArrayOf(R.id.cd_label_t, R.id.foot_from, R.id.foot_to, R.id.fast_label)) v.setTextColor(t, barLook.inkSoft)
            if (s.iqamaFor != null) for (t in intArrayOf(R.id.foot_from, R.id.foot_to)) v.setTextColor(t, 0xFFD9DADE.toInt())
            // One size for everything in the bar panel
            for (t in intArrayOf(R.id.foot_from, R.id.foot_to, R.id.head_next, R.id.cd_label_t, R.id.chrono_t, R.id.cd_label_b, R.id.chrono_b))
                v.setTextViewTextSize(t, TypedValue.COMPLEX_UNIT_SP, BODY * scale)
            return v
        }
    }
}

/** The same widget, offered at 3 and 5 columns wide. The 4-wide one is SalahWidgetProvider. */
class SalahWidget3 : SalahWidgetProvider()
class SalahWidget5 : SalahWidgetProvider()
