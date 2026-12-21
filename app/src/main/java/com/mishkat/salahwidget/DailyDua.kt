package com.mishkat.salahwidget

import android.content.Context

/**
 * The day's duʿāʾ. The day runs from Fajr to Fajr. A day with a known duʿāʾ (Jumuʿah, the last ten
 * nights of Ramadan, ʿArafah, the days of takbīr) takes it from that set; every other day takes the next
 * general duʿāʾ. Each set keeps its own cycle: none repeats until all of that set have been shown.
 * The choice is saved, so the widget, the notification and the Sunnah tab always show the same one.
 */
object DailyDua {
    data class Today(val dua: Dua, val label: String)

    /** The prayer day: before Fajr it is still yesterday's. */
    fun prayerDay(now: Long, prefs: Prefs): Long {
        val ed = PrayerCalc.today(now)
        val fajr = PrayerCalc.dayTimes(ed, prefs).firstOrNull()?.at ?: return ed
        return if (now < fajr) ed - 1 else ed
    }

    /** Which set the day belongs to, and the label shown with it. Follows the Hijri date, manual shift included. */
    private fun setOf(ed: Long, prefs: Prefs): Pair<String, String> {
        val (d, m, _) = PrayerCalc.hijri(ed, prefs)
        val friday = java.time.LocalDate.ofEpochDay(ed).dayOfWeek.value == 5
        return when {
            m == 11 && d == 9 -> "arafah" to "Day of ʿArafah"
            m == 8 && d >= 21 -> "lastten" to "Last ten nights"
            m == 11 && d in 1..13 -> "takbir" to (if (d == 10) "ʿEid al-Aḍḥā" else if (d > 10) "Days of Tashrīq" else "Dhul-Ḥijja")
            m == 9 && d == 1 -> "takbir" to "ʿEid al-Fiṭr"
            friday -> "friday" to "Jumuʿah"
            else -> "general" to ""
        }
    }

    private fun members(set: String, madhhab: Int): List<Dua> = when (set) {
        "arafah" -> SunnahText.ARAFAH
        "lastten" -> SunnahText.LAST_TEN
        "takbir" -> SunnahText.takbir(madhhab)
        "friday" -> SunnahText.FRIDAY
        else -> SunnahText.GENERAL
    }

    @Synchronized
    fun today(context: Context, now: Long = System.currentTimeMillis()): Today {
        val prefs = Prefs(context.applicationContext)
        val ed = prayerDay(now, prefs)
        val (set, label) = setOf(ed, prefs)
        val all = members(set, prefs.madhhab)
        if (prefs.duaDay == ed) SunnahText.byId(prefs.duaId, prefs.madhhab)?.takeIf { d -> all.any { it.id == d.id } }?.let { return Today(it, label) }
        var deck = prefs.duaDeck(set).filter { id -> all.any { it.id == id } }
        if (deck.isEmpty()) {
            // a new cycle, shuffled, and never starting with the one just shown
            deck = all.map { it.id }.shuffled()
            if (deck.size > 1 && deck.first() == prefs.duaId) deck = deck.drop(1) + deck.first()
        }
        val id = deck.first()
        prefs.setDuaDeck(set, deck.drop(1))
        prefs.duaDay = ed; prefs.duaId = id
        return Today(all.first { it.id == id }, label)
    }
}
