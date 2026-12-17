package com.mishkat.salahwidget

/**
 * Short pages on the marked dates of the Hijri year, from the Quran, the major hadith collections and
 * the practice of the Sunni schools. Kept brief and factual. To be read over by a scholar before release.
 */
data class Occasion(val key: String, val title: String, val arabic: String, val whenText: String,
                    val what: String, val practice: String, val note: String?, val sources: String)

object Occasions {
    val ALL = listOf(
        Occasion("newyear", "Islamic New Year", "رأس السنة الهجرية", "1 Muharram",
            "The first day of Muharram, the first month of the Hijri calendar. The calendar counts its years from the Hijrah, the Prophet's migration ﷺ from Makkah to Madinah. It was adopted in the caliphate of Umar ibn al-Khattab, may Allah be pleased with him. Muharram is one of the four sacred months.",
            "No act of worship is set for the day itself. Fasting in Muharram is recommended: the Prophet ﷺ called it the best fasting after Ramadan.",
            null,
            "Quran 9:36. Sahih Muslim, on fasting in Muharram."),
        Occasion("ashura", "Ashura", "عاشوراء", "10 Muharram",
            "The day Allah saved Musa, peace be upon him, and the Children of Israel from Pharaoh. The Prophet ﷺ fasted it and encouraged others to fast it. It is also the day on which al-Husayn, the Prophet's grandson, was martyred at Karbala in 61 AH.",
            "Fasting the day. The Prophet ﷺ said it expiates the sins of the year before. He meant to fast the 9th as well, so fasting the 9th and the 10th together is recommended.",
            null,
            "Sahih al-Bukhari and Sahih Muslim, on fasting Ashura. Sahih Muslim, on its reward and on the 9th."),
        Occasion("isra", "Isra and Mi'raj", "الإسراء والمعراج", "27 Rajab",
            "The Night Journey (al-Isra) of the Prophet ﷺ from al-Masjid al-Haram in Makkah to al-Masjid al-Aqsa in Jerusalem, where he led the prophets in prayer, and his ascension (al-Mi'raj) through the heavens. On this journey the five daily prayers were made obligatory.",
            "Many Muslims mark the night by recalling the story, with remembrance, salawat and extra prayer. No particular prayer or fast is set for the date in the hadith.",
            "27 Rajab is the date most widely held and marked. The historians also give other dates.",
            "Quran 17:1 and 53:1–18. Sahih al-Bukhari and Sahih Muslim, the hadith of the Mi'raj."),
        Occasion("baraah", "Laylat al-Bara'ah", "ليلة البراءة", "The night before 15 Sha'ban",
            "The night of the middle of Sha'ban. Hadith relate that Allah looks to His creation on this night and forgives them all, except one who associates partners with Him or holds rancour against another.",
            "The Sunni schools encourage spending the night in prayer, Quran, supplication and seeking forgiveness, each person on their own, and fasting the 15th. Fasting much of Sha'ban is a sunnah of the Prophet ﷺ.",
            "The night begins at Maghrib on the 14th.",
            "Sunan Ibn Majah and Sahih Ibn Hibban, on the night; judged sound by many scholars through its several chains. Sahih al-Bukhari and Sahih Muslim, on fasting in Sha'ban."),
        Occasion("ramadan", "Ramadan begins", "بداية رمضان", "1 Ramadan",
            "The month of fasting, in which the Quran was first revealed. Fasting it is one of the five pillars of Islam.",
            "Fasting from Fajr to Maghrib. Tarawih prayer at night, reciting the Quran, charity, and guarding the tongue.",
            "The month begins with the sighting of the new moon, so the first day may differ by a day from this calendar.",
            "Quran 2:183–185. Sahih al-Bukhari and Sahih Muslim."),
        Occasion("oddnights", "Odd nights of the last ten", "ليالي الوتر من العشر الأواخر", "21, 23, 25, 27 and 29 Ramadan",
            "Laylat al-Qadr, the Night of Decree, is better than a thousand months. The Prophet ﷺ told us to seek it in the odd nights of the last ten of Ramadan.",
            "Night prayer, the Quran and supplication. The Prophet ﷺ taught Aisha, may Allah be pleased with her, to say: Allahumma innaka 'afuwwun tuhibbul-'afwa fa'fu 'anni. I'tikaf in the mosque in the last ten is a sunnah.",
            "Each night comes before its date: the 21st night begins at Maghrib on the 20th.",
            "Quran 97. Sahih al-Bukhari, on seeking the night. Sunan al-Tirmidhi, the supplication."),
        Occasion("eidfitr", "Eid al-Fitr", "عيد الفطر", "1 Shawwal",
            "The festival that ends Ramadan.",
            "Zakat al-Fitr is paid before the Eid prayer. The Eid prayer in the morning, with takbir on the way. Fasting on the day of Eid is not permitted. Fasting six days of Shawwal afterwards is recommended.",
            "Like Ramadan, Shawwal begins with the sighting of the new moon.",
            "Sahih al-Bukhari and Sahih Muslim, on Zakat al-Fitr and the days of Eid. Sahih Muslim, on six days of Shawwal."),
        Occasion("dhulhijjah", "First ten days of Dhu al-Hijjah", "العشر الأوائل من ذي الحجة", "1–10 Dhu al-Hijjah",
            "The best days of the year for good deeds, by the word of the Prophet ﷺ.",
            "Much remembrance: takbir, tahlil and tahmid. Fasting the first nine days, above all the Day of Arafah. Whoever will offer a sacrifice does not cut their hair or nails from the 1st until they have sacrificed.",
            null,
            "Quran 89:1–2. Sahih al-Bukhari, on the ten days. Sahih Muslim, on the one offering a sacrifice."),
        Occasion("arafah", "Day of Arafah", "يوم عرفة", "9 Dhu al-Hijjah",
            "The day the pilgrims stand at Arafah, the heart of the Hajj.",
            "For those not on Hajj, fasting it expiates the sins of the year before and the year after. The best supplication is the supplication of the Day of Arafah. The takbir after each prayer begins from Fajr today and continues to Asr on the 13th.",
            null,
            "Sahih Muslim, on fasting Arafah. Sunan al-Tirmidhi, on its supplication."),
        Occasion("eidadha", "Eid al-Adha", "عيد الأضحى", "10 Dhu al-Hijjah",
            "The festival of the sacrifice, recalling the sacrifice of Ibrahim, peace be upon him.",
            "The Eid prayer in the morning, then the sacrifice (udhiyah), which may be offered after the prayer and through the days of Tashreeq. Fasting on Eid and on the days of Tashreeq, the 11th to the 13th, is not permitted.",
            null,
            "Quran 37:102–107 and 22:36–37. Sahih al-Bukhari and Sahih Muslim, on the sacrifice. Sahih Muslim, on the days of Tashreeq."),
        Occasion("whitedays", "White days", "الأيام البيض", "13, 14 and 15 of each month",
            "The three days of each Hijri month when the moon is full.",
            "Fasting them is a sunnah. The Prophet ﷺ said that fasting three days of every month is like fasting the whole year. 13 Dhu al-Hijjah is a day of Tashreeq, so it is not fasted.",
            null,
            "Sahih al-Bukhari and Sahih Muslim, on three days each month. Sunan al-Nasa'i and Sunan al-Tirmidhi, on the white days."),
    )

    fun of(key: String) = ALL.firstOrNull { it.key == key }

    /** The page for a marked Hijri date (month 0-based), if it has one. */
    fun keyFor(month: Int, day: Int): String? = when {
        month == 0 && day == 1 -> "newyear"
        month == 0 && day == 10 -> "ashura"
        month == 6 && day == 27 -> "isra"
        month == 7 && day == 15 -> "baraah"
        month == 8 && day == 1 -> "ramadan"
        month == 8 && day in listOf(21, 23, 25, 27, 29) -> "oddnights"
        month == 9 && day == 1 -> "eidfitr"
        month == 11 && day in 1..8 -> "dhulhijjah"
        month == 11 && day == 9 -> "arafah"
        month == 11 && day == 10 -> "eidadha"
        IslamicDates.whiteDay(month, day) -> "whitedays"
        else -> null
    }

    /** The key for a line of the month's key under the grid ("27 · Isra and Mi'raj"). */
    fun keyForLine(line: String): String? = ALL.firstOrNull { o ->
        val name = line.substringAfter("· ").substringBefore(" (")
        name.startsWith(o.title.substringBefore(" (")) || (o.key == "oddnights" && name.startsWith("Odd night")) ||
            (o.key == "dhulhijjah" && name.startsWith("First ten")) || (o.key == "whitedays" && name.startsWith("White days"))
    }?.key
}
