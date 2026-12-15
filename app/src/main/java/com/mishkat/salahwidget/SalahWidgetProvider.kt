package com.mishkat.salahwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateFormat
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class SalahWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refreshAll(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        refreshAll(context)
    }

    override fun onDisabled(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(tickIntent(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED, Intent.ACTION_USER_PRESENT -> refreshAll(context)
        }
    }

    companion object {
        const val ACTION_TICK = "com.mishkat.salahwidget.TICK"
        private val CELLS = intArrayOf(R.id.c0, R.id.c1, R.id.c2, R.id.c3, R.id.c4, R.id.c5, R.id.c6, R.id.c7, R.id.c8)

        private fun tickIntent(context: Context): PendingIntent {
            val i = Intent(context, SalahWidgetProvider::class.java).setAction(ACTION_TICK)
            return PendingIntent.getBroadcast(context, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        /** Redraw every widget, fetch weather when it is old, and come back at the next minute. */
        fun refreshAll(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, SalahWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val prefs = Prefs(app)
            for (id in ids) runCatching { manager.updateAppWidget(id, build(app, manager, id, prefs)) }

            val now = System.currentTimeMillis()
            val am = app.getSystemService(AlarmManager::class.java)
            // Not a wake-up alarm: it runs when the phone is in use, and costs nothing while it sleeps.
            am.set(AlarmManager.RTC, (now / 60_000L + 1) * 60_000L + 300L, tickIntent(app))

            if (Weather.stale(prefs, now)) {
                prefs.wxAt = now - 25 * 60_000L // try again in about 5 minutes if this one fails
                Thread {
                    runCatching { Weather.fetch(prefs) }
                    for (id in ids) runCatching { manager.updateAppWidget(id, build(app, manager, id, prefs)) }
                }.start()
            }
        }

        private fun cellText(p: Point, display: String, time: String, color: Int?, scale: Float): CharSequence {
            val sb = SpannableStringBuilder()
            val nameStart = sb.length
            sb.append(display)
            val nameEnd = sb.length
            sb.append("\n")
            val timeStart = sb.length
            sb.append(time)
            val timeEnd = sb.length
            if (p.salah) {
                // Salahs: full size, name underlined
                sb.setSpan(RelativeSizeSpan(0.82f), nameStart, nameEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(UnderlineSpan(), nameStart, nameEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(RelativeSizeSpan(1.07f), timeStart, timeEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                // Other points: smaller and lighter
                sb.setSpan(RelativeSizeSpan(0.72f), nameStart, nameEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(RelativeSizeSpan(0.9f), timeStart, timeEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(0xC0FFFFFF.toInt()), nameStart, timeEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (color != null) sb.setSpan(ForegroundColorSpan(color), nameStart, timeEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return sb
        }

        private fun build(context: Context, manager: AppWidgetManager, id: Int, prefs: Prefs): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget)
            val now = System.currentTimeMillis()
            val s = Schedule.at(now, prefs)
            val scale = prefs.textScale()
            val h24 = DateFormat.is24HourFormat(context)
            val zone = ZoneId.systemDefault()
            fun hm(ms: Long): String {
                val z = Instant.ofEpochMilli(ms).atZone(zone)
                val h = if (h24) z.hour else (z.hour % 12).let { if (it == 0) 12 else it }
                return "%d:%02d".format(h, z.minute)
            }

            // Tap anywhere: open settings
            val open = PendingIntent.getActivity(context, 0, Intent(context, SettingsActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.root, open)
            v.setInt(R.id.root, "setBackgroundResource", if (prefs.background == 1) R.drawable.bg_tint else 0)

            // Clock and dates
            v.setTextViewTextSize(R.id.clock, TypedValue.COMPLEX_UNIT_SP, prefs.clockSp())
            val day = PrayerCalc.today(now)
            val greg = Instant.ofEpochMilli(now).atZone(zone).format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH))
            val hj = runCatching { PrayerCalc.hijri(day) }.getOrNull()
            val hijri = hj?.let { "${it.first} ${PrayerCalc.HIJRI_MONTHS[it.second]} ${it.third}" } ?: ""
            v.setTextViewText(R.id.date, if (hijri.isEmpty()) greg else "$greg  ·  $hijri")
            v.setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_SP, 15f * scale)

            // Weather
            val w = Weather.saved(prefs)
            val density = context.resources.displayMetrics.density
            val r = Renderer(density, scale)
            if (w != null) {
                v.setViewVisibility(R.id.wx_icon, View.VISIBLE)
                v.setImageViewBitmap(R.id.wx_icon, r.weatherIcon(w.code, w.day))
                v.setTextViewText(R.id.wx_temp, "${w.temp.roundToInt()}°")
                v.setTextViewText(R.id.wx_cond, Weather.word(w.code))
                v.setTextViewText(R.id.wx_hl, "H ${w.hi.roundToInt()}°  L ${w.lo.roundToInt()}°")
            } else {
                v.setViewVisibility(R.id.wx_icon, View.GONE)
                v.setTextViewText(R.id.wx_temp, "")
                v.setTextViewText(R.id.wx_cond, "Weather loading")
                v.setTextViewText(R.id.wx_hl, "")
            }
            v.setTextViewText(R.id.wx_place, prefs.place)
            v.setTextViewTextSize(R.id.wx_temp, TypedValue.COMPLEX_UNIT_SP, 34f * scale)
            for (t in intArrayOf(R.id.wx_cond, R.id.wx_hl, R.id.wx_place)) v.setTextViewTextSize(t, TypedValue.COMPLEX_UNIT_SP, 13.5f * scale)

            // The row of times
            s.strip.forEachIndexed { i, p ->
                if (i >= CELLS.size) return@forEachIndexed
                val display = when (p.key) { "midnight" -> "Mid-\nnight"; "lastthird" -> "Last\nthird"; else -> p.name }
                val color = when {
                    s.iqamaFor != null && p.key == s.iqamaFor.key && p.at == s.iqamaFor.at -> prefs.iqamaColor
                    s.iqamaFor == null && p.key == s.nextSalah.key && p.at == s.nextSalah.at -> prefs.nextColor
                    else -> null
                }
                v.setTextViewText(CELLS[i], cellText(p, display, hm(p.at), color, scale))
                v.setTextViewTextSize(CELLS[i], TypedValue.COMPLEX_UNIT_SP, 14f * scale)
            }

            // The bar, drawn to the widget's width
            val opts = manager.getAppWidgetOptions(id)
            val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360).takeIf { it > 0 } ?: 360
            val widthPx = ((wDp - 24) * density).toInt().coerceAtLeast((200 * density).toInt())
            val elapsedBase = { target: Long -> SystemClock.elapsedRealtime() + (target - now) }

            if (s.stages != null) {
                v.setImageViewBitmap(R.id.bar_img, r.stages(widthPx, now, s.stages, s.stageNext, prefs, h24))
                v.setViewVisibility(R.id.cd_bottom, View.GONE)
                v.setViewVisibility(R.id.cd_top, View.VISIBLE)
                v.setTextViewText(R.id.cd_label_t, "in")
                v.setChronometer(R.id.chrono_t, elapsedBase(s.stages[s.stageNext].at), null, true)
                v.setChronometerCountDown(R.id.chrono_t, true)
            } else {
                val iq = s.iqamaFor != null
                val from = if (iq) s.iqamaFor!! else s.from
                val to = if (iq) Point("iqama", "Iqama", s.iqamaAt, false) else s.to
                val fromLabel = if (iq) "${from.name} adhan" else from.name
                v.setImageViewBitmap(R.id.bar_img, r.single(widthPx, now, from, to, iq, prefs, h24, fromLabel, to.name))
                v.setViewVisibility(R.id.cd_top, View.GONE)
                v.setViewVisibility(R.id.cd_bottom, View.VISIBLE)
                v.setTextViewText(R.id.cd_label_b, if (iq) "iqama in" else "in")
                v.setTextColor(R.id.cd_label_b, if (iq) prefs.iqamaColor else 0xFFD9DADE.toInt())
                v.setTextColor(R.id.chrono_b, if (iq) prefs.iqamaColor else 0xFFFFFFFF.toInt())
                v.setChronometer(R.id.chrono_b, elapsedBase(to.at), null, true)
                v.setChronometerCountDown(R.id.chrono_b, true)
            }
            return v
        }
    }
}
