package com.mishkat.salahwidget

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Islamic dates marked on the calendar. Month is 0-based. */
object IslamicDates {
    fun label(month: Int, day: Int): String? = when {
        month == 0 && day == 1 -> "Islamic New Year"
        month == 0 && day == 10 -> "Ashura"
        month == 6 && day == 27 -> "Isra and Mi'raj"
        month == 7 && day == 15 -> "Laylat al-Bara'ah"
        month == 8 && day == 1 -> "Ramadan begins"
        month == 8 && day in listOf(21, 23, 25, 27, 29) -> "Odd night of the last ten (evening before)"
        month == 9 && day == 1 -> "Eid al-Fitr"
        month == 11 && day in 1..8 -> "First ten days of Dhu al-Hijjah"
        month == 11 && day == 9 -> "Day of Arafah"
        month == 11 && day == 10 -> "Eid al-Adha"
        else -> null
    }

    /** The dates the Coming up list counts down to. */
    fun upcoming(month: Int, day: Int): String? = when {
        month == 0 && day == 1 -> "Islamic New Year"
        month == 0 && day == 10 -> "Ashura"
        month == 6 && day == 27 -> "Isra and Mi'raj"
        month == 7 && day == 15 -> "Laylat al-Bara'ah"
        month == 8 && day == 1 -> "Ramadan begins"
        month == 9 && day == 1 -> "Eid al-Fitr"
        month == 11 && day == 9 -> "Day of Arafah"
        month == 11 && day == 10 -> "Eid al-Adha"
        else -> null
    }

    /** 13, 14 and 15 of each month; not 13 Dhu al-Hijjah, a day of Tashreeq. */
    fun whiteDay(month: Int, day: Int) = day in 13..15 && !(month == 11 && day == 13)

    /** Short lines for a month's key, under its grid. */
    fun legend(month: Int): List<String> = when (month) {
        0 -> listOf("1 · Islamic New Year", "10 · Ashura")
        6 -> listOf("27 · Isra and Mi'raj")
        7 -> listOf("15 · Laylat al-Bara'ah")
        8 -> listOf("1 · Ramadan begins", "21, 23, 25, 27, 29 · Odd nights (the evening before)")
        9 -> listOf("1 · Eid al-Fitr")
        11 -> listOf("1–10 · First ten days", "9 · Day of Arafah", "10 · Eid al-Adha")
        else -> emptyList()
    } + "13–15 · White days (underlined)"
}

/** A month's timetable as an A4 PDF page. */
object Timetable {
    fun pdf(context: Context, prefs: Prefs, year: Int, month: Int, out: OutputStream) {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); color = Color.BLACK }
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = Color.DKGRAY }
        val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); color = Color.DKGRAY }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9.5f; color = Color.BLACK }
        val shade = Paint().apply { color = Color.rgb(242, 240, 233) }
        val line = Paint().apply { color = Color.rgb(220, 216, 206); strokeWidth = 0.6f }

        val first = LocalDate.of(year, month, 1)
        c.drawTextT("Prayer times · " + first.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)) + " · " + prefs.place, 40f, 52f, title)
        val method = "Fajr: ${prefs.fajrAuth.label} · Asr: ${if (prefs.hanafiAsr) "Hanafi" else "Standard"} · Isha: ${prefs.ishaLabel()}"
        c.drawTextT(method, 40f, 70f, sub)

        val cols = listOf("Date", "Hijri", "Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha")
        val x = listOf(40f, 110f, 250f, 300f, 350f, 400f, 450f, 505f)
        var y = 100f
        cols.forEachIndexed { i, s -> c.drawTextT(s, x[i], y, head) }
        y += 8f
        c.drawLine(40f, y, 555f, y, line)
        val today = LocalDate.now(Zones.current)
        for (d in 1..first.lengthOfMonth()) {
            val date = first.withDayOfMonth(d)
            val ed = date.toEpochDay()
            val t = PrayerCalc.dayTimes(ed, prefs)
            val h = PrayerCalc.hijri(ed, prefs)
            if (date == today || date.dayOfWeek.value == 5) c.drawRect(40f, y, 555f, y + 22f, shade)
            y += 15f
            val cells = listOf(
                date.format(DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)),
                "${h.first} ${PrayerCalc.HIJRI_MONTHS[h.second]}",
                Fmt.time(context, t[0].at), Fmt.time(context, t[1].at), Fmt.time(context, t[3].at),
                Fmt.time(context, t[4].at), Fmt.time(context, t[5].at), Fmt.time(context, t[6].at)
            )
            cells.forEachIndexed { i, s -> c.drawTextT(s, x[i], y, body) }
            y += 7f
            c.drawLine(40f, y, 555f, y, line)
        }
        c.drawTextT("Calculated on the phone. Fridays shaded.", 40f, 815f, sub)
        doc.finishPage(page)
        doc.writeTo(out)
        doc.close()
    }
}
