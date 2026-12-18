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
import kotlin.math.sqrt
import kotlin.math.tan

/** One point of the day. salah = one of the five, with an adhan and an iqama. */
data class Point(val key: String, val name: String, val at: Long, val salah: Boolean)

object PrayerCalc {
    private const val DAY = 86_400_000L
    private const val RAD = Math.PI / 180.0

    private fun roundUp(ms: Double): Long = (ceil(ms / 60_000.0) * 60_000.0).roundToLong()

    /** Hijri date (Umm al-Qura) with the user's Hijri adjustment: day, month (0-based), year. */
    fun hijri(epochDay: Long, prefs: Prefs): Triple<Int, Int, Int> = hijri(epochDay + prefs.hijriAdjust)

    /** The Hijri date now: from Maghrib it is already the next day's date, if set so. */
    fun hijriNow(now: Long, prefs: Prefs): Triple<Int, Int, Int> {
        val d = today(now)
        val after = prefs.hijriAtMaghrib && now >= dayTimes(d, prefs)[5].at
        return hijri(if (after) d + 1 else d, prefs)
    }

    /** Hijri date (Umm al-Qura) of a calendar day, unadjusted: day, month (0-based), year. */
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

    /**
     * Sun position by the NOAA / Meeus formulas (good to about 0.01 degree):
     * declination in radians and the equation of time in hours, at a moment given as
     * a day count since 1970 plus a fraction of the UTC day.
     */
    private fun sun(day: Double): Pair<Double, Double> {
        val t = (day + 2440587.5 - 2451545.0) / 36525.0
        val l0 = (280.46646 + t * (36000.76983 + t * 0.0003032)) % 360.0
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val mr = m * RAD
        val c = sin(mr) * (1.914602 - t * (0.004817 + 0.000014 * t)) + sin(2 * mr) * (0.019993 - 0.000101 * t) + sin(3 * mr) * 0.000289
        val omega = (125.04 - 1934.136 * t) * RAD
        val lambda = (l0 + c - 0.00569 - 0.00478 * sin(omega)) * RAD
        val eps0 = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60.0) / 60.0
        val eps = (eps0 + 0.00256 * cos(omega)) * RAD
        val decl = asin(sin(eps) * sin(lambda))
        val y = tan(eps / 2).let { it * it }
        val l0r = l0 * RAD
        val eqMin = 4.0 / RAD * (y * sin(2 * l0r) - 2 * e * sin(mr) + 4 * e * y * sin(mr) * cos(2 * l0r) -
            0.5 * y * y * sin(4 * l0r) - 1.25 * e * e * sin(2 * mr))
        return decl to eqMin / 60.0
    }

    /** Solar noon of a calendar day, in UTC hours. */
    private fun noonHours(epochDay: Long, lng: Double): Double {
        var h = 12.0 - lng / 15.0
        repeat(2) { h = 12.0 - lng / 15.0 - sun(epochDay + h / 24.0).second }
        return h
    }

    /**
     * When the sun is [angle] degrees below the horizon (negative: above), before (-1) or after (+1) noon,
     * in UTC hours. The sun's position is worked out again at the moment found, three times over.
     * [angleOf] lets an angle depend on the declination (Asr). Null if the sun never gets there.
     */
    private fun event(epochDay: Long, lat: Double, lng: Double, side: Int, angleOf: (Double) -> Double): Double? {
        var h = 12.0 - lng / 15.0 + side * 6.0
        repeat(3) {
            val (decl, eqt) = sun(epochDay + h / 24.0)
            val angle = angleOf(decl)
            val c = (-sin(angle * RAD) - sin(decl) * sin(lat)) / (cos(decl) * cos(lat))
            if (c < -1.0 || c > 1.0) return null
            h = 12.0 - lng / 15.0 - eqt + side * acos(c) / RAD / 15.0
        }
        return h
    }

    /** Sunrise and sunset depression: refraction and the sun's radius, plus the dip of the horizon from height. */
    private fun horizon(prefs: Prefs): Double = 0.833 + 0.0347 * sqrt(prefs.elevation.toDouble().coerceAtLeast(0.0))

    /** Fajr, Sunrise, Duha, Dhuhr, Asr, Maghrib, Isha of one calendar day. */
    fun dayTimes(epochDay: Long, prefs: Prefs): List<Point> {
        val lat = prefs.lat * RAD
        val lng = prefs.lng
        val base = epochDay * DAY
        fun ms(h: Double): Double = base + h * 3_600_000.0
        fun adj(key: String) = prefs.adjust(key) * 60_000L
        val noon = noonHours(epochDay, lng)
        val hz = horizon(prefs)
        // High latitudes: if twilight never ends, fall back to a seventh of the night
        val sunriseH = event(epochDay, lat, lng, -1) { hz } ?: (noon - 6.0)
        val sunsetH = event(epochDay, lat, lng, 1) { hz } ?: (noon + 6.0)
        val nightH = 24.0 - (sunsetH - sunriseH)
        fun twilight(angle: Double, side: Int): Double =
            event(epochDay, lat, lng, side) { angle } ?: (if (side < 0) sunriseH - nightH / 7 else sunsetH + nightH / 7)

        val factor = if (prefs.hanafiAsr) 2.0 else 1.0
        val asrH = event(epochDay, lat, lng, 1) { decl -> -atan(1.0 / (factor + tan(abs(lat - decl)))) / RAD } ?: (noon + 3.0)

        val fajr = roundUp(ms(twilight(prefs.fajrAuth.fajr, -1))) + adj("fajr")
        val sunrise = roundUp(ms(sunriseH)) + adj("sunrise")
        val duha = sunrise + prefs.duhaMinutes * 60_000L
        val dhuhr = roundUp(ms(noon)) + adj("dhuhr")
        val asr = roundUp(ms(asrH)) + adj("asr")
        val maghribRaw = roundUp(ms(sunsetH))
        val maghrib = maghribRaw + adj("maghrib")
        val ishaMethod = runCatching { Method.valueOf(prefs.ishaAuth) }.getOrNull()
        val ishaBase = when {
            prefs.ishaAuth == ISHA_RED -> roundUp(ms(twilight(RED_TWILIGHT_ANGLE, 1)))
            prefs.ishaAuth == ISHA_WHITE -> roundUp(ms(twilight(WHITE_TWILIGHT_ANGLE, 1)))
            ishaMethod != null && ishaMethod.ishaMinutes > 0 -> maghribRaw + ishaMethod.ishaMinutes * 60_000L
            ishaMethod != null -> roundUp(ms(twilight(ishaMethod.isha, 1)))
            else -> roundUp(ms(twilight(17.0, 1)))
        }
        val ramadan = runCatching { hijri(epochDay, prefs).second == 8 }.getOrDefault(false)
        val isha = ishaBase + (if (ramadan && prefs.ramadanDelay) prefs.ramadanDelayMinutes * 60_000L else 0L) + adj("isha")

        val friday = LocalDate.ofEpochDay(epochDay).dayOfWeek.value == 5
        return listOf(
            Point("fajr", "Fajr", fajr, true),
            Point("sunrise", "Sunrise", sunrise, false),
            Point("duha", "Duha", duha, false),
            Point("dhuhr", if (friday) "Jumu'ah" else "Dhuhr", dhuhr, true),
            Point("asr", "Asr", asr, true),
            Point("maghrib", "Maghrib", maghrib, true),
            Point("isha", "Isha", isha, true)
        )
    }

    /** A time when prayer is forbidden: at sunrise, at the zenith, and before sunset. */
    data class Forbidden(val name: String, val from: Long, val to: Long)

    /**
     * The three forbidden times of a day: from sunrise until Duha (the sun a spear's length up), the five minutes
     * before solar noon (the zenith), and the fifteen minutes before sunset. Taken before any fine-tuning.
     */
    fun forbidden(epochDay: Long, prefs: Prefs): List<Forbidden> {
        val lat = prefs.lat * RAD; val lng = prefs.lng
        val base = epochDay * DAY
        fun ms(h: Double): Double = base + h * 3_600_000.0
        val noon = noonHours(epochDay, lng)
        val hz = horizon(prefs)
        val sunrise = roundUp(ms(event(epochDay, lat, lng, -1) { hz } ?: (noon - 6.0)))
        val sunset = roundUp(ms(event(epochDay, lat, lng, 1) { hz } ?: (noon + 6.0)))
        val zenith = roundUp(ms(noon))
        return listOf(
            Forbidden("Sunrise", sunrise, sunrise + prefs.duhaMinutes * 60_000L),
            Forbidden("Zenith", zenith - 5 * 60_000L, zenith),
            Forbidden("Before sunset", sunset - 15 * 60_000L, sunset)
        )
    }

    /** Today's Fajr under one authority, before fine-tuning, for the choice list. */
    fun fajrWith(epochDay: Long, prefs: Prefs, m: Method): Long? =
        event(epochDay, prefs.lat * RAD, prefs.lng, -1) { m.fajr }?.let { roundUp(epochDay * DAY + it * 3_600_000.0) }

    /** Today's Isha for a choice (a Method name, ISHA_RED or ISHA_WHITE), before Ramadan delay and fine-tuning. */
    fun ishaWith(epochDay: Long, prefs: Prefs, choice: String): Long? {
        val m = runCatching { Method.valueOf(choice) }.getOrNull()
        if (m != null && m.ishaMinutes > 0) {
            val sunset = event(epochDay, prefs.lat * RAD, prefs.lng, 1) { horizon(prefs) } ?: return null
            return roundUp(epochDay * DAY + sunset * 3_600_000.0) + m.ishaMinutes * 60_000L
        }
        val angle = when (choice) { ISHA_RED -> RED_TWILIGHT_ANGLE; ISHA_WHITE -> WHITE_TWILIGHT_ANGLE; else -> m?.isha ?: 17.0 }
        return event(epochDay, prefs.lat * RAD, prefs.lng, 1) { angle }?.let { roundUp(epochDay * DAY + it * 3_600_000.0) }
    }

    /** When Maghrib's time ends, shown only with a fixed-interval Isha (otherwise it is Isha itself). */
    fun maghribEnds(epochDay: Long, prefs: Prefs): Point? {
        if (!prefs.ishaFixed) return null
        val angle = if (prefs.maghribEndsWhite) WHITE_TWILIGHT_ANGLE else RED_TWILIGHT_ANGLE
        val h = event(epochDay, prefs.lat * RAD, prefs.lng, 1) { angle } ?: return null
        return Point("maghribend", "Maghrib ends", roundUp(epochDay * DAY + h * 3_600_000.0), false)
    }

    /** Every time of one day, in order: the seven, Maghrib ends if any, then that evening's night points. */
    fun allOfDay(epochDay: Long, prefs: Prefs): List<Point> =
        (dayTimes(epochDay, prefs) + listOfNotNull(maghribEnds(epochDay, prefs)) + nightTimes(epochDay, prefs)).sortedBy { it.at }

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

    fun today(now: Long): Long = Instant.ofEpochMilli(now).atZone(Zones.current).toLocalDate().toEpochDay()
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
        val nights = (d - 1..d).associateWith { PrayerCalc.nightTimes(it, prefs) + listOfNotNull(PrayerCalc.maghribEnds(it, prefs)) }
        // Hidden optional points drop out of the row and the bar alike.
        val extras = prefs.shownExtras()
        fun visible(p: Point) = p.salah || p.key in extras
        val all = (days.values.flatten() + nights.values.flatten()).filter(::visible).sortedBy { it.at }

        // Before today's Fajr the night shown is the one that began yesterday evening.
        val nightBase = if (now < days.getValue(d)[0].at) d - 1 else d
        val strip = (days.getValue(d) + nights.getValue(nightBase)).filter(::visible).sortedBy {
            // order by place in the day, with the night points after Isha
            when (it.key) { "maghribend" -> 5.5; "midnight" -> 7.0; "lastthird" -> 8.0; else -> listOf("fajr", "sunrise", "duha", "dhuhr", "asr", "maghrib", "isha").indexOf(it.key).toDouble() }
        }

        val nextSalah = all.first { it.salah && it.at > now }

        val iqamaFor = all.lastOrNull { it.salah && it.at <= now && now < it.at + prefs.iqama(it.key) * 60_000L }
        val iqamaAt = iqamaFor?.let { it.at + prefs.iqama(it.key) * 60_000L } ?: 0L

        // Single bar: from the last salah to the next salah. The only other stops are sunrise (the end of Fajr)
        // and, if chosen, midnight (the end of Isha). Duha and the last third never interrupt it.
        val full = (days.values.flatten() + nights.values.flatten()).sortedBy { it.at }
        // After Maghrib: to the end of its time (Shafaq), or straight to Isha, as chosen
        val anchors = full.filter { it.salah || it.key == "sunrise" || (it.key == "maghribend" && prefs.afterMaghrib == 0) || (prefs.ishaEndsMidnight && it.key == "midnight") }
        val barFrom = anchors.last { it.at <= now }
        val barTo = anchors.first { it.at > now }
        // Highlight in the row: the prayer whose time it is now. It moves only when the next period begins.
        // After sunrise (Fajr has ended) or after midnight (if Isha ends at midnight) that period is Sunrise or
        // Midnight, which is highlighted only if shown in the row; otherwise nothing is.
        val highlight: Point? = barFrom.takeIf { it.salah || it.key in extras }
        val prev = all.last { it.at <= now } // for the stages view
        var stages: List<Point>? = null
        var stageNext = 0
        if (iqamaFor == null && prefs.timeline == 1) {
            // Between the last prayer and the next, every point in between splits the bar: sunrise and Duha
            // after Fajr, Shafaq after Maghrib (if Maghrib runs to its end), midnight and the last third after Isha.
            // every point inside the period, whatever the row shows
            fun between(p: Point) = p.key in setOf("sunrise", "duha", "midnight", "lastthird") || (p.key == "maghribend" && prefs.afterMaghrib == 0)
            val start = full.lastOrNull { it.salah && it.at <= now }
            val end = full.firstOrNull { it.salah && it.at > now }
            if (start != null && end != null) {
                val inside = full.filter { it.at > start.at && it.at < end.at && between(it) }.distinctBy { it.key }
                if (inside.isNotEmpty()) {
                    stages = listOf(start) + inside + end
                    stageNext = stages.indexOfFirst { it.at > now }.coerceAtLeast(1)
                }
            }
        }
        return Snapshot(strip, highlight, iqamaFor, iqamaAt, barFrom, barTo, stages, stageNext)
    }
}
