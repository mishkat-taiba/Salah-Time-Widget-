package com.mishkat.salahwidget

import android.icu.util.IslamicCalendar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/** One point of the day. salah = one of the five, with an adhan and an iqama. */
data class Point(val key: String, val name: String, val at: Long, val salah: Boolean)

object PrayerCalc {
    private const val DAY = 86_400_000L
    private const val RAD = Math.PI / 180.0

    private fun roundUp(ms: Double): Long = (ceil(ms / 60_000.0) * 60_000.0).roundToLong()

    /** Hijri date (Umm al-Qura) of a calendar day: day, month (0-based), year. */
    fun hijri(epochDay: Long): Triple<Int, Int, Int> {
        val cal = IslamicCalendar()
        cal.calculationType = IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        cal.timeInMillis = epochDay * DAY + DAY / 2
        return Triple(cal.get(IslamicCalendar.DAY_OF_MONTH), cal.get(IslamicCalendar.MONTH), cal.get(IslamicCalendar.YEAR))
    }

    val HIJRI_MONTHS = listOf(
        "Muharram", "Safar", "Rabi' al-Awwal", "Rabi' al-Thani", "Jumada al-Ula", "Jumada al-Akhirah",
        "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhu al-Qa'dah", "Dhu al-Hijjah"
    )

    /** Fajr, Sunrise, Duha, Dhuhr, Asr, Maghrib, Isha of one calendar day. */
    fun dayTimes(epochDay: Long, prefs: Prefs): List<Point> {
        val lat = prefs.lat * RAD
        val lng = prefs.lng
        val m = prefs.method
        val d = epochDay - 10957.0 - lng / 360.0
        val g = (357.529 + 0.98560028 * d) * RAD
        val q = 280.459 + 0.98564736 * d
        val l = (q + 1.915 * sin(g) + 0.020 * sin(2 * g)) * RAD
        val e = (23.439 - 0.00000036 * d) * RAD
        val decl = asin(sin(e) * sin(l))
        val ra = atan2(cos(e) * sin(l), cos(l)) / RAD / 15.0
        var eqt = q / 15.0 - ra
        eqt -= 24.0 * Math.round(eqt / 24.0)
        val noon = 12.0 - lng / 15.0 - eqt

        fun span(angle: Double): Double {
            val c = (-sin(angle * RAD) - sin(decl) * sin(lat)) / (cos(decl) * cos(lat))
            return acos(c.coerceIn(-1.0, 1.0)) / RAD / 15.0
        }
        fun at(hours: Double): Double = epochDay * DAY + hours * 3_600_000.0
        fun adj(key: String) = prefs.adjust(key) * 60_000L

        val factor = if (prefs.hanafiAsr) 2.0 else 1.0
        val asrAngle = -atan(1.0 / (factor + tan(abs(lat - decl)))) / RAD

        val fajr = roundUp(at(noon - span(m.fajr))) + adj("fajr")
        val sunrise = roundUp(at(noon - span(0.833))) + adj("sunrise")
        val duha = sunrise + prefs.duhaMinutes * 60_000L
        val dhuhr = roundUp(at(noon)) + adj("dhuhr")
        val asr = roundUp(at(noon + span(asrAngle))) + adj("asr")
        val maghribRaw = roundUp(at(noon + span(0.833)))
        val maghrib = maghribRaw + adj("maghrib")
        val isha = if (m.ishaMinutes > 0) {
            val ramadan = runCatching { hijri(epochDay).second == 8 }.getOrDefault(false)
            maghribRaw + (if (ramadan) m.ishaMinutes + 30 else m.ishaMinutes) * 60_000L
        } else roundUp(at(noon + span(m.isha)))
        val ishaAdj = isha + adj("isha")

        val friday = LocalDate.ofEpochDay(epochDay).dayOfWeek.value == 5
        return listOf(
            Point("fajr", "Fajr", fajr, true),
            Point("sunrise", "Sunrise", sunrise, false),
            Point("duha", "Duha", duha, false),
            Point("dhuhr", if (friday) "Jumu'ah" else "Dhuhr", dhuhr, true),
            Point("asr", "Asr", asr, true),
            Point("maghrib", "Maghrib", maghrib, true),
            Point("isha", "Isha", ishaAdj, true)
        )
    }

    /** Midnight and the last third of the night that starts at this day's Maghrib. */
    fun nightTimes(epochDay: Long, prefs: Prefs): List<Point> {
        val maghrib = dayTimes(epochDay, prefs)[5].at
        val fajr = dayTimes(epochDay + 1, prefs)[0].at
        val night = (fajr - maghrib).toDouble()
        return listOf(
            Point("midnight", "Midnight", roundUp(maghrib + night / 2), false),
            Point("lastthird", "Last third", roundUp(maghrib + night * 2 / 3), false)
        )
    }

    fun today(now: Long): Long = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
}

/** What the widget shows at one moment. */
data class Snapshot(
    val strip: List<Point>,          // the nine times in the row
    val nextSalah: Point?,           // the column highlighted in the row (the current period), or none
    val iqamaFor: Point?,            // set between an adhan and its iqama
    val iqamaAt: Long,
    val from: Point,                 // single bar: last point
    val to: Point,                   // single bar: next point
    val stages: List<Point>?,        // stages style: the group of points, or null
    val stageNext: Int               // index of the next point in stages
)

object Schedule {
    fun at(now: Long, prefs: Prefs): Snapshot {
        val d = PrayerCalc.today(now)
        val days = (d - 1..d + 1).associateWith { PrayerCalc.dayTimes(it, prefs) }
        val nights = (d - 1..d).associateWith { PrayerCalc.nightTimes(it, prefs) }
        // Hidden optional points drop out of the row and the bar alike.
        fun visible(p: Point) = p.salah || prefs.shows(p.key)
        val all = (days.values.flatten() + nights.values.flatten()).filter(::visible).sortedBy { it.at }

        // Before today's Fajr the night shown is the one that began yesterday evening.
        val nightBase = if (now < days.getValue(d)[0].at) d - 1 else d
        val strip = (days.getValue(d) + nights.getValue(nightBase)).filter(::visible)

        val nextSalah = all.first { it.salah && it.at > now }

        val iqamaFor = all.lastOrNull { it.salah && it.at <= now && now < it.at + prefs.iqama(it.key) * 60_000L }
        val iqamaAt = iqamaFor?.let { it.at + prefs.iqama(it.key) * 60_000L } ?: 0L

        // Single bar: from the last salah to the next salah. The only other stops are sunrise (the end of Fajr)
        // and, if chosen, midnight (the end of Isha). Duha and the last third never interrupt it.
        val full = (days.values.flatten() + nights.values.flatten()).sortedBy { it.at }
        val anchors = full.filter { it.salah || it.key == "sunrise" || (prefs.ishaEndsMidnight && it.key == "midnight") }
        val barFrom = anchors.last { it.at <= now }
        val barTo = anchors.first { it.at > now }
        // Highlight in the row: the prayer whose time it is now. It moves only when the next period begins.
        // After sunrise (Fajr has ended) or after midnight (if Isha ends at midnight) that period is Sunrise or
        // Midnight, which is highlighted only if shown in the row; otherwise nothing is.
        val highlight: Point? = barFrom.takeIf { it.salah || prefs.shows(it.key) }
        val prev = all.last { it.at <= now } // for the stages view
        var stages: List<Point>? = null
        var stageNext = 0
        if (iqamaFor == null && prefs.timeline == 1) {
            val i = all.indexOf(prev)
            // Morning: Sunrise, Duha, Dhuhr. Night: Isha, Midnight, Last third, Fajr. Only the points shown.
            val morning = setOf("sunrise", "duha")
            val night = setOf("isha", "midnight", "lastthird")
            val group = when (prev.key) { in morning -> morning; in night -> night; else -> null }
            if (group != null) {
                var start = i
                while (start > 0 && all[start - 1].key in group) start--
                val endKey = if (group === morning) "dhuhr" else "fajr"
                val end = (start until all.size).first { all[it].key == endKey }
                if (end - start >= 2) {
                    stages = all.subList(start, end + 1)
                    stageNext = stages.indexOfFirst { it.at > now }.coerceAtLeast(1)
                }
            }
        }
        return Snapshot(strip, highlight, iqamaFor, iqamaAt, barFrom, barTo, stages, stageNext)
    }
}
