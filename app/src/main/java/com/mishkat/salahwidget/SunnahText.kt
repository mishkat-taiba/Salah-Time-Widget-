package com.mishkat.salahwidget

/**
 * The Sunnah tab's texts: what to say after the adhan, the sunnah prayers by madhhab, the dhikr after
 * salah, the duʿās before salām, Jumuʿah, and the list of general duʿās the daily duʿāʾ comes from.
 * Every entry: Arabic, transliteration, English meaning and its source.
 */
data class Dua(
    val id: String,
    val ar: String,
    val tr: String,
    val en: String,
    val src: String,
    val title: String = "",
    /** How many times, when it is counted ("3", "33 each"). */
    val count: String = "",
)

/** A sunnah prayer cell: rakʿas that are confirmed (muʾakkada) and those only recommended. "" for none. */
data class Rakaat(val confirmed: String, val extra: String)

data class SunnahRow(val key: String, val name: String, val before: Rakaat, val after: Rakaat, val note: String = "")

val MADHHABS = listOf("Ḥanafī", "Shāfiʿī", "Mālikī", "Ḥanbalī")
const val MADHHAB_HANAFI = 0
const val MADHHAB_SHAFII = 1

object SunnahText {

    // ------------------------------------------------------------ after the adhan

    val SALAWAT_IBRAHIMIYYA = Dua("salawat",
        "اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَعَلَى آلِ مُحَمَّدٍ، كَمَا صَلَّيْتَ عَلَى إِبْرَاهِيمَ وَعَلَى آلِ إِبْرَاهِيمَ، إِنَّكَ حَمِيدٌ مَجِيدٌ، اللَّهُمَّ بَارِكْ عَلَى مُحَمَّدٍ وَعَلَى آلِ مُحَمَّدٍ، كَمَا بَارَكْتَ عَلَى إِبْرَاهِيمَ وَعَلَى آلِ إِبْرَاهِيمَ، إِنَّكَ حَمِيدٌ مَجِيدٌ",
        "Allāhumma ṣalli ʿalā Muḥammadin wa ʿalā āli Muḥammad, kamā ṣallayta ʿalā Ibrāhīma wa ʿalā āli Ibrāhīm, innaka ḥamīdun majīd. Allāhumma bārik ʿalā Muḥammadin wa ʿalā āli Muḥammad, kamā bārakta ʿalā Ibrāhīma wa ʿalā āli Ibrāhīm, innaka ḥamīdun majīd.",
        "O Allah, send blessings on Muhammad and the family of Muhammad, as You sent blessings on Ibrahim and the family of Ibrahim. You are Praiseworthy, Glorious. O Allah, bless Muhammad and the family of Muhammad, as You blessed Ibrahim and the family of Ibrahim. You are Praiseworthy, Glorious.",
        "Ṣaḥīḥ al-Bukhārī 3370")

    val WASILA = Dua("wasila",
        "اللَّهُمَّ رَبَّ هَذِهِ الدَّعْوَةِ التَّامَّةِ، وَالصَّلَاةِ الْقَائِمَةِ، آتِ مُحَمَّدًا الْوَسِيلَةَ وَالْفَضِيلَةَ، وَابْعَثْهُ مَقَامًا مَحْمُودًا الَّذِي وَعَدْتَهُ",
        "Allāhumma rabba hādhihi d-daʿwati t-tāmmah, wa ṣ-ṣalāti l-qāʾimah, āti Muḥammadan al-wasīlata wa l-faḍīlah, wabʿathhu maqāman maḥmūdan alladhī waʿadtah.",
        "O Allah, Lord of this perfect call and of the prayer about to begin, grant Muhammad the Wasīla and the excellence, and raise him to the praised station You promised him.",
        "Ṣaḥīḥ al-Bukhārī 614", title = "Then the duʿāʾ al-wasīla")

    val ADHAN = listOf(
        Dua("adhan_repeat",
            "لَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ",
            "Lā ḥawla wa lā quwwata illā billāh.",
            "Repeat each phrase after the muezzin. At “ḥayya ʿala ṣ-ṣalāh” and “ḥayya ʿala l-falāḥ”, say instead: There is no power and no strength except by Allah.",
            "Ṣaḥīḥ Muslim 385", title = "Repeat after the muezzin"),
        Dua("adhan_shahada",
            "وَأَنَا أَشْهَدُ أَنْ لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، وَأَنَّ مُحَمَّدًا عَبْدُهُ وَرَسُولُهُ، رَضِيتُ بِاللَّهِ رَبًّا، وَبِمُحَمَّدٍ رَسُولًا، وَبِالْإِسْلَامِ دِينًا",
            "Wa ana ashhadu an lā ilāha illa llāhu waḥdahū lā sharīka lah, wa anna Muḥammadan ʿabduhū wa rasūluh. Raḍītu billāhi rabban, wa bi Muḥammadin rasūlan, wa bi l-islāmi dīnā.",
            "And I bear witness that there is no god but Allah alone, without partner, and that Muhammad is His servant and messenger. I am content with Allah as Lord, Muhammad as messenger, and Islam as religion.",
            "Ṣaḥīḥ Muslim 386", title = "After the two shahādas"),
        SALAWAT_IBRAHIMIYYA.copy(id = "adhan_salawat", title = "When the adhan ends, the ṣalawāt", src = "Ṣaḥīḥ Muslim 384 · wording: Ṣaḥīḥ al-Bukhārī 3370"),
        WASILA,
    )
    const val ADHAN_NOTE = "Make duʿāʾ between the adhan and the iqama: it is not turned back."
    const val ADHAN_NOTE_SRC = "Sunan Abī Dāwūd 521 · Jāmiʿ al-Tirmidhī 212"

    // ------------------------------------------------------------ sunnah prayers

    private fun r(c: String = "", e: String = "") = Rakaat(c, e)

    /** The sunnah prayers before and after each salah, by madhhab. */
    fun prayers(madhhab: Int): List<SunnahRow> = when (madhhab) {
        MADHHAB_HANAFI -> listOf(
            SunnahRow("fajr", "Fajr", r("2"), r(), "Most emphasised"),
            SunnahRow("dhuhr", "Dhuhr", r("4"), r("2", "2")),
            SunnahRow("asr", "Asr", r("", "4"), r()),
            SunnahRow("maghrib", "Maghrib", r(), r("2", "4")),
            SunnahRow("isha", "Isha", r("", "4"), r("2", "2"), "Then Witr"),
        )
        2 -> listOf(
            SunnahRow("fajr", "Fajr", r("2"), r(), "Raghība"),
            SunnahRow("dhuhr", "Dhuhr", r("", "+"), r("", "+")),
            SunnahRow("asr", "Asr", r("", "+"), r()),
            SunnahRow("maghrib", "Maghrib", r(), r("", "+")),
            SunnahRow("isha", "Isha", r(), r("", "+"), "Then Witr"),
        )
        3 -> listOf(
            SunnahRow("fajr", "Fajr", r("2"), r(), "Most emphasised"),
            SunnahRow("dhuhr", "Dhuhr", r("2"), r("2")),
            SunnahRow("asr", "Asr", r("", "4"), r()),
            SunnahRow("maghrib", "Maghrib", r("", "2"), r("2")),
            SunnahRow("isha", "Isha", r(), r("2"), "Then Witr"),
        )
        else -> listOf(
            SunnahRow("fajr", "Fajr", r("2"), r(), "Most emphasised"),
            SunnahRow("dhuhr", "Dhuhr", r("2", "2"), r("2", "2")),
            SunnahRow("asr", "Asr", r("", "4"), r()),
            SunnahRow("maghrib", "Maghrib", r("", "2"), r("2")),
            SunnahRow("isha", "Isha", r("", "2"), r("2"), "Then Witr"),
        )
    }

    /** One line: the sunnah of this prayer, for the Prepare screen and the adhan notification. */
    fun line(key: String, jumuah: Boolean, madhhab: Int): String {
        if (Tr.ar) return lineAr(key, jumuah, madhhab)
        if (jumuah) return when (madhhab) {
            MADHHAB_HANAFI -> "4 before, 4 after (then 2 more)"
            2 -> "Recommended before and after, no fixed number"
            3 -> "None confirmed before; 2 to 6 after"
            else -> "2 or 4 before, 2 or 4 after"
        }
        val row = prayers(madhhab).firstOrNull { it.key == key } ?: return ""
        fun part(r: Rakaat, w: String): String? = when {
            r.confirmed.isNotEmpty() && r.extra.isNotEmpty() -> "${r.confirmed} $w (${r.extra} more recommended)"
            r.confirmed.isNotEmpty() -> "${r.confirmed} $w"
            r.extra == "+" -> "recommended $w"
            r.extra.isNotEmpty() -> "${r.extra} $w, recommended"
            else -> null
        }
        return listOfNotNull(part(row.before, "before"), part(row.after, "after")).joinToString(", ") +
            if (key == "isha") ", then Witr" else ""
    }

    private fun lineAr(key: String, jumuah: Boolean, madhhab: Int): String {
        if (jumuah) return when (madhhab) {
            MADHHAB_HANAFI -> "4 قبلها و4 بعدها (ثم 2)"
            2 -> "مستحبة قبلها وبعدها دون عدد محدد"
            3 -> "لا شيء مؤكد قبلها؛ ومن 2 إلى 6 بعدها"
            else -> "2 أو 4 قبلها، و2 أو 4 بعدها"
        }
        val row = prayers(madhhab).firstOrNull { it.key == key } ?: return ""
        fun part(r: Rakaat, w: String): String? = when {
            r.confirmed.isNotEmpty() && r.extra.isNotEmpty() -> "${r.confirmed} $w (و${r.extra} مستحبة)"
            r.confirmed.isNotEmpty() -> "${r.confirmed} $w"
            r.extra == "+" -> "مستحبة $w"
            r.extra.isNotEmpty() -> "${r.extra} $w، مستحبة"
            else -> null
        }
        return listOfNotNull(part(row.before, "قبلها"), part(row.after, "بعدها")).joinToString("، ") +
            if (key == "isha") "، ثم الوتر" else ""
    }

    const val PRAYERS_KEY = "Gold: confirmed sunnah (muʾakkada). With +: recommended."

    /** How each school differs, one line each; the chosen school's own line is left out. */
    val DIFFERENCES = listOf(
        "4 confirmed before Dhuhr, 2 after. Witr is wājib: 3 rakʿas with one salām.",
        "2 confirmed before and 2 after Dhuhr, more recommended before each prayer. Witr is a confirmed sunnah.",
        "2 before Fajr (raghība). The others are recommended without a fixed number. Witr is 1 rakʿa after an even pair.",
        "10 confirmed rakʿas: 2 before Fajr, 2 before and 2 after Dhuhr, 2 after Maghrib, 2 after Isha. Witr is a confirmed sunnah.",
    )

    fun witr(madhhab: Int) = when (madhhab) {
        MADHHAB_HANAFI -> "Wājib. 3 rakʿas with one salām, with the qunūt before rukūʿ in the third. From after Isha until Fajr."
        2 -> "A confirmed sunnah: 1 rakʿa after an even pair (shafʿ). From after Isha until Fajr."
        else -> "A confirmed sunnah. 1 to 11 rakʿas, an odd number; 3 is the usual least. From after Isha until Fajr."
    }
    fun duha(madhhab: Int) = if (Tr.ar) "مستحبة. من 2 إلى " + (if (madhhab == MADHHAB_HANAFI) "12" else "8") +
        " ركعات، من ارتفاع الشمس قيد رمح إلى قُبيل الزوال. وأفضلها حين يشتد الحر." else "Recommended. 2 to " + (if (madhhab == MADHHAB_HANAFI) "12" else "8") +
        " rakʿas, from when the sun has risen a spear's length until shortly before its zenith. Best when the day has grown hot."
    const val DUHA_SRC = "Ṣaḥīḥ Muslim 720, 748"
    const val TAHAJJUD = "Recommended, at night after sleeping. Best in the last third of the night. Usually prayed two by two, ending with Witr."
    const val TAHAJJUD_SRC = "Ṣaḥīḥ al-Bukhārī 1145"

    // ------------------------------------------------------------ dhikr after salah

    private const val TAHLIL_AR = "لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ"
    private const val TAHLIL_TR = "Lā ilāha illa llāhu waḥdahū lā sharīka lah, lahu l-mulku wa lahu l-ḥamd, wa huwa ʿalā kulli shayʾin qadīr."
    private const val TAHLIL_EN = "There is no god but Allah alone, without partner. His is the dominion and His the praise, and He has power over all things."

    val DHIKR = listOf(
        Dua("d_istighfar", "أَسْتَغْفِرُ اللَّهَ", "Astaghfiru llāh.", "I seek Allah's forgiveness.",
            "Ṣaḥīḥ Muslim 591", title = "Seek forgiveness", count = "3"),
        Dua("d_salam", "اللَّهُمَّ أَنْتَ السَّلَامُ وَمِنْكَ السَّلَامُ، تَبَارَكْتَ يَا ذَا الْجَلَالِ وَالْإِكْرَامِ",
            "Allāhumma anta s-salāmu wa minka s-salām, tabārakta yā dha l-jalāli wa l-ikrām.",
            "O Allah, You are Peace and from You comes peace. Blessed are You, Possessor of majesty and honour.",
            "Ṣaḥīḥ Muslim 591", title = "Then", count = "1"),
        Dua("d_tahlil", "$TAHLIL_AR، اللَّهُمَّ لَا مَانِعَ لِمَا أَعْطَيْتَ، وَلَا مُعْطِيَ لِمَا مَنَعْتَ، وَلَا يَنْفَعُ ذَا الْجَدِّ مِنْكَ الْجَدُّ",
            "$TAHLIL_TR Allāhumma lā māniʿa limā aʿṭayt, wa lā muʿṭiya limā manaʿt, wa lā yanfaʿu dha l-jaddi minka l-jadd.",
            "$TAHLIL_EN O Allah, none can withhold what You give, none can give what You withhold, and the wealth of the wealthy is of no use against You.",
            "Ṣaḥīḥ al-Bukhārī 844 · Ṣaḥīḥ Muslim 593", title = "Declare His oneness", count = "1"),
        Dua("d_tasbih", "سُبْحَانَ اللَّهِ · الْحَمْدُ لِلَّهِ · اللَّهُ أَكْبَرُ",
            "Subḥāna llāh · Al-ḥamdu lillāh · Allāhu akbar",
            "Glory be to Allah, 33 times. Praise be to Allah, 33 times. Allah is the Greatest, 33 times. Then complete the hundred with: $TAHLIL_EN",
            "Ṣaḥīḥ Muslim 597", title = "Tasbīḥ", count = "33 each"),
        Dua("d_kursi",
            "اللَّهُ لَا إِلَهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ، لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ، لَهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ، مَنْ ذَا الَّذِي يَشْفَعُ عِنْدَهُ إِلَّا بِإِذْنِهِ، يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ، وَلَا يُحِيطُونَ بِشَيْءٍ مِنْ عِلْمِهِ إِلَّا بِمَا شَاءَ، وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ، وَلَا يَئُودُهُ حِفْظُهُمَا، وَهُوَ الْعَلِيُّ الْعَظِيمُ",
            "Allāhu lā ilāha illā huwa l-ḥayyu l-qayyūm, lā taʾkhudhuhū sinatun wa lā nawm, lahū mā fi s-samāwāti wa mā fi l-arḍ, man dha lladhī yashfaʿu ʿindahū illā bi idhnih, yaʿlamu mā bayna aydīhim wa mā khalfahum, wa lā yuḥīṭūna bi shayʾin min ʿilmihī illā bimā shāʾ, wasiʿa kursiyyuhu s-samāwāti wa l-arḍ, wa lā yaʾūduhū ḥifẓuhumā, wa huwa l-ʿaliyyu l-ʿaẓīm.",
            "Allah: there is no god but Him, the Ever-Living, the Sustainer of all. Neither drowsiness nor sleep overtakes Him. To Him belongs all that is in the heavens and the earth. Who could intercede with Him except by His leave? He knows what is before them and what is behind them, and they encompass nothing of His knowledge except what He wills. His Throne extends over the heavens and the earth, and guarding them does not tire Him. He is the Most High, the Most Great.",
            "Al-Baqarah 2:255 · after each prayer: al-Nasāʾī, al-Sunan al-Kubrā", title = "Āyat al-Kursī", count = "1"),
        Dua("d_ikhlas",
            "قُلْ هُوَ اللَّهُ أَحَدٌ ۝ اللَّهُ الصَّمَدُ ۝ لَمْ يَلِدْ وَلَمْ يُولَدْ ۝ وَلَمْ يَكُنْ لَهُ كُفُوًا أَحَدٌ",
            "Qul huwa llāhu aḥad. Allāhu ṣ-ṣamad. Lam yalid wa lam yūlad. Wa lam yakun lahū kufuwan aḥad.",
            "Say: He is Allah, the One. Allah, the Self-Sufficient. He does not beget, nor was He begotten. And there is none comparable to Him.",
            "Al-Ikhlāṣ 112 · Sunan Abī Dāwūd 1523", title = "Al-Ikhlāṣ", count = "1, or 3 after Fajr and Maghrib"),
        Dua("d_falaq",
            "قُلْ أَعُوذُ بِرَبِّ الْفَلَقِ ۝ مِنْ شَرِّ مَا خَلَقَ ۝ وَمِنْ شَرِّ غَاسِقٍ إِذَا وَقَبَ ۝ وَمِنْ شَرِّ النَّفَّاثَاتِ فِي الْعُقَدِ ۝ وَمِنْ شَرِّ حَاسِدٍ إِذَا حَسَدَ",
            "Qul aʿūdhu bi rabbi l-falaq. Min sharri mā khalaq. Wa min sharri ghāsiqin idhā waqab. Wa min sharri n-naffāthāti fi l-ʿuqad. Wa min sharri ḥāsidin idhā ḥasad.",
            "Say: I seek refuge in the Lord of the daybreak, from the evil of what He created, from the evil of the darkness when it settles, from the evil of those who blow on knots, and from the evil of the envier when he envies.",
            "Al-Falaq 113 · Sunan Abī Dāwūd 1523", title = "Al-Falaq", count = "1, or 3 after Fajr and Maghrib"),
        Dua("d_nas",
            "قُلْ أَعُوذُ بِرَبِّ النَّاسِ ۝ مَلِكِ النَّاسِ ۝ إِلَهِ النَّاسِ ۝ مِنْ شَرِّ الْوَسْوَاسِ الْخَنَّاسِ ۝ الَّذِي يُوَسْوِسُ فِي صُدُورِ النَّاسِ ۝ مِنَ الْجِنَّةِ وَالنَّاسِ",
            "Qul aʿūdhu bi rabbi n-nās. Maliki n-nās. Ilāhi n-nās. Min sharri l-waswāsi l-khannās. Alladhī yuwaswisu fī ṣudūri n-nās. Mina l-jinnati wa n-nās.",
            "Say: I seek refuge in the Lord of mankind, the King of mankind, the God of mankind, from the evil of the whisperer who withdraws, who whispers in the hearts of people, from among jinn and people.",
            "An-Nās 114 · Sunan Abī Dāwūd 1523", title = "An-Nās", count = "1, or 3 after Fajr and Maghrib"),
        Dua("d_ten", "لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، يُحْيِي وَيُمِيتُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ",
            "Lā ilāha illa llāhu waḥdahū lā sharīka lah, lahu l-mulku wa lahu l-ḥamd, yuḥyī wa yumīt, wa huwa ʿalā kulli shayʾin qadīr.",
            "There is no god but Allah alone, without partner. His is the dominion and His the praise. He gives life and causes death, and He has power over all things.",
            "Jāmiʿ al-Tirmidhī 3474", title = "After Fajr and Maghrib", count = "10"),
        Dua("d_ainni", "اللَّهُمَّ أَعِنِّي عَلَى ذِكْرِكَ وَشُكْرِكَ وَحُسْنِ عِبَادَتِكَ",
            "Allāhumma aʿinnī ʿalā dhikrika wa shukrika wa ḥusni ʿibādatik.",
            "O Allah, help me to remember You, to thank You, and to worship You well.",
            "Sunan Abī Dāwūd 1522", title = "Before leaving your place", count = "1"),
    )

    // ------------------------------------------------------------ before salām

    const val BEFORE_SALAM_NOTE = "After the tashahhud and the ṣalawāt, before the salām. Ḥanafī: the duʿāʾ in salah is in words from the Quran or the Sunnah."

    val BEFORE_SALAM = listOf(
        SALAWAT_IBRAHIMIYYA.copy(id = "s_salawat", title = "The ṣalawāt"),
        Dua("s_four", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ عَذَابِ جَهَنَّمَ، وَمِنْ عَذَابِ الْقَبْرِ، وَمِنْ فِتْنَةِ الْمَحْيَا وَالْمَمَاتِ، وَمِنْ شَرِّ فِتْنَةِ الْمَسِيحِ الدَّجَّالِ",
            "Allāhumma innī aʿūdhu bika min ʿadhābi jahannam, wa min ʿadhābi l-qabr, wa min fitnati l-maḥyā wa l-mamāt, wa min sharri fitnati l-masīḥi d-dajjāl.",
            "O Allah, I seek refuge in You from the punishment of Hell, the punishment of the grave, the trials of life and death, and the evil of the trial of the False Messiah.",
            "Ṣaḥīḥ Muslim 588", title = "Refuge from four things"),
        Dua("s_abubakr", "اللَّهُمَّ إِنِّي ظَلَمْتُ نَفْسِي ظُلْمًا كَثِيرًا، وَلَا يَغْفِرُ الذُّنُوبَ إِلَّا أَنْتَ، فَاغْفِرْ لِي مَغْفِرَةً مِنْ عِنْدِكَ، وَارْحَمْنِي، إِنَّكَ أَنْتَ الْغَفُورُ الرَّحِيمُ",
            "Allāhumma innī ẓalamtu nafsī ẓulman kathīrā, wa lā yaghfiru dh-dhunūba illā ant, faghfir lī maghfiratan min ʿindik, warḥamnī, innaka anta l-ghafūru r-raḥīm.",
            "O Allah, I have wronged myself greatly, and none forgives sins but You. So forgive me with forgiveness from You, and have mercy on me. You are the Forgiving, the Merciful.",
            "Ṣaḥīḥ al-Bukhārī 834 · Ṣaḥīḥ Muslim 2705", title = "Taught to Abū Bakr"),
        Dua("s_qaddamtu", "اللَّهُمَّ اغْفِرْ لِي مَا قَدَّمْتُ وَمَا أَخَّرْتُ، وَمَا أَسْرَرْتُ وَمَا أَعْلَنْتُ، وَمَا أَسْرَفْتُ، وَمَا أَنْتَ أَعْلَمُ بِهِ مِنِّي، أَنْتَ الْمُقَدِّمُ وَأَنْتَ الْمُؤَخِّرُ، لَا إِلَهَ إِلَّا أَنْتَ",
            "Allāhumma ghfir lī mā qaddamtu wa mā akhkhart, wa mā asrartu wa mā aʿlant, wa mā asraft, wa mā anta aʿlamu bihī minnī, anta l-muqaddimu wa anta l-muʾakhkhir, lā ilāha illā ant.",
            "O Allah, forgive me what I have done before and after, in secret and in public, what I have overdone, and what You know better than I. You bring forward and You put back. There is no god but You.",
            "Ṣaḥīḥ Muslim 771", title = "The Prophet's last words before salām ﷺ"),
        Dua("s_maghram", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْمَأْثَمِ وَالْمَغْرَمِ",
            "Allāhumma innī aʿūdhu bika mina l-maʾthami wa l-maghram.",
            "O Allah, I seek refuge in You from sin and from debt.",
            "Ṣaḥīḥ al-Bukhārī 832", title = "From sin and debt"),
        Dua("s_atina", "رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ",
            "Rabbanā ātinā fi d-dunyā ḥasanatan wa fi l-ākhirati ḥasanatan wa qinā ʿadhāba n-nār.",
            "Our Lord, give us good in this world and good in the Hereafter, and protect us from the punishment of the Fire.",
            "Al-Baqarah 2:201", title = "From the Quran"),
    )

    // ------------------------------------------------------------ Jumuʿah

    /** Title, what to do, and its source. */
    val JUMUAH = listOf(
        Triple("Ghusl", "Bathe before going to Jumuʿah.", "Ṣaḥīḥ al-Bukhārī 877"),
        Triple("Clean clothes, siwāk and perfume", "Wear your best clean clothes, use the siwāk, and put on perfume.", "Ṣaḥīḥ al-Bukhārī 880"),
        Triple("Go early", "Go early to the masjid. The earlier you go, the greater the reward.", "Ṣaḥīḥ al-Bukhārī 881"),
        Triple("Listen in silence", "Listen to the khuṭba without speaking.", "Ṣaḥīḥ al-Bukhārī 934"),
        Triple("Sūrat al-Kahf", "Read Sūrat al-Kahf during Friday: a light for you between the two Fridays.", "al-Ḥākim · al-Bayhaqī"),
        Triple("Abundant ṣalawāt", "Send abundant ṣalawāt on the Prophet ﷺ on Friday.", "Sunan Abī Dāwūd 1047"),
        Triple("The hour of answer", "There is an hour on Friday in which every duʿāʾ is answered. Many scholars hold it is the last hour before Maghrib.", "Ṣaḥīḥ al-Bukhārī 935 · Sunan Abī Dāwūd 1048"),
    )

    // ------------------------------------------------------------ the daily duʿāʾ

    private fun q(id: String, ar: String, tr: String, en: String, src: String) = Dua(id, ar, tr, en, src)

    /** General duʿās: none tied to an action (eating, travel, entering, breaking the fast). */
    val GENERAL = listOf(
        q("g01", "رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ",
            "Rabbanā ātinā fi d-dunyā ḥasanatan wa fi l-ākhirati ḥasanatan wa qinā ʿadhāba n-nār.",
            "Our Lord, give us good in this world and good in the Hereafter, and protect us from the punishment of the Fire.",
            "Al-Baqarah 2:201"),
        q("g02", "رَبَّنَا لَا تُؤَاخِذْنَا إِنْ نَسِينَا أَوْ أَخْطَأْنَا، رَبَّنَا وَلَا تَحْمِلْ عَلَيْنَا إِصْرًا كَمَا حَمَلْتَهُ عَلَى الَّذِينَ مِنْ قَبْلِنَا، رَبَّنَا وَلَا تُحَمِّلْنَا مَا لَا طَاقَةَ لَنَا بِهِ، وَاعْفُ عَنَّا وَاغْفِرْ لَنَا وَارْحَمْنَا، أَنْتَ مَوْلَانَا فَانْصُرْنَا عَلَى الْقَوْمِ الْكَافِرِينَ",
            "Rabbanā lā tuʾākhidhnā in nasīnā aw akhṭaʾnā. Rabbanā wa lā taḥmil ʿalaynā iṣran kamā ḥamaltahū ʿala lladhīna min qablinā. Rabbanā wa lā tuḥammilnā mā lā ṭāqata lanā bih. Waʿfu ʿannā waghfir lanā warḥamnā. Anta mawlānā fanṣurnā ʿala l-qawmi l-kāfirīn.",
            "Our Lord, do not take us to task if we forget or make a mistake. Our Lord, do not lay on us a burden like the one You laid on those before us. Our Lord, do not burden us with more than we can bear. Pardon us, forgive us and have mercy on us. You are our Protector, so help us against those who deny the truth.",
            "Al-Baqarah 2:286"),
        q("g03", "رَبَّنَا لَا تُزِغْ قُلُوبَنَا بَعْدَ إِذْ هَدَيْتَنَا وَهَبْ لَنَا مِنْ لَدُنْكَ رَحْمَةً، إِنَّكَ أَنْتَ الْوَهَّابُ",
            "Rabbanā lā tuzigh qulūbanā baʿda idh hadaytanā wa hab lanā min ladunka raḥmah, innaka anta l-Wahhāb.",
            "Our Lord, do not let our hearts swerve after You have guided us, and grant us mercy from Yourself. You are the Giver.",
            "Āl ʿImrān 3:8"),
        q("g04", "رَبَّنَا إِنَّنَا آمَنَّا فَاغْفِرْ لَنَا ذُنُوبَنَا وَقِنَا عَذَابَ النَّارِ",
            "Rabbanā innanā āmannā faghfir lanā dhunūbanā wa qinā ʿadhāba n-nār.",
            "Our Lord, we have believed, so forgive us our sins and protect us from the punishment of the Fire.",
            "Āl ʿImrān 3:16"),
        q("g05", "رَبَّنَا اغْفِرْ لَنَا ذُنُوبَنَا وَإِسْرَافَنَا فِي أَمْرِنَا وَثَبِّتْ أَقْدَامَنَا وَانْصُرْنَا عَلَى الْقَوْمِ الْكَافِرِينَ",
            "Rabbana ghfir lanā dhunūbanā wa isrāfanā fī amrinā wa thabbit aqdāmanā wanṣurnā ʿala l-qawmi l-kāfirīn.",
            "Our Lord, forgive us our sins and our excesses in our affairs, make our feet firm, and help us against those who deny the truth.",
            "Āl ʿImrān 3:147"),
        q("g06", "رَبَّنَا فَاغْفِرْ لَنَا ذُنُوبَنَا وَكَفِّرْ عَنَّا سَيِّئَاتِنَا وَتَوَفَّنَا مَعَ الْأَبْرَارِ",
            "Rabbanā faghfir lanā dhunūbanā wa kaffir ʿannā sayyiʾātinā wa tawaffanā maʿa l-abrār.",
            "Our Lord, forgive us our sins, wipe away our misdeeds, and take us at death with the righteous.",
            "Āl ʿImrān 3:193"),
        q("g07", "رَبَّنَا وَآتِنَا مَا وَعَدْتَنَا عَلَى رُسُلِكَ وَلَا تُخْزِنَا يَوْمَ الْقِيَامَةِ، إِنَّكَ لَا تُخْلِفُ الْمِيعَادَ",
            "Rabbanā wa ātinā mā waʿadtanā ʿalā rusulika wa lā tukhzinā yawma l-qiyāmah, innaka lā tukhlifu l-mīʿād.",
            "Our Lord, give us what You promised us through Your messengers, and do not disgrace us on the Day of Resurrection. You never break Your promise.",
            "Āl ʿImrān 3:194"),
        q("g08", "رَبَّنَا ظَلَمْنَا أَنْفُسَنَا وَإِنْ لَمْ تَغْفِرْ لَنَا وَتَرْحَمْنَا لَنَكُونَنَّ مِنَ الْخَاسِرِينَ",
            "Rabbanā ẓalamnā anfusanā wa in lam taghfir lanā wa tarḥamnā lanakūnanna mina l-khāsirīn.",
            "Our Lord, we have wronged ourselves. If You do not forgive us and have mercy on us, we will surely be among the losers.",
            "Al-Aʿrāf 7:23"),
        q("g09", "رَبَّنَا أَفْرِغْ عَلَيْنَا صَبْرًا وَتَوَفَّنَا مُسْلِمِينَ",
            "Rabbanā afrigh ʿalaynā ṣabran wa tawaffanā muslimīn.",
            "Our Lord, pour patience upon us, and take us at death as Muslims.",
            "Al-Aʿrāf 7:126"),
        q("g10", "رَبَّنَا لَا تَجْعَلْنَا فِتْنَةً لِلْقَوْمِ الظَّالِمِينَ، وَنَجِّنَا بِرَحْمَتِكَ مِنَ الْقَوْمِ الْكَافِرِينَ",
            "Rabbanā lā tajʿalnā fitnatan li l-qawmi ẓ-ẓālimīn, wa najjinā bi raḥmatika mina l-qawmi l-kāfirīn.",
            "Our Lord, do not make us a trial for the wrongdoing people, and save us by Your mercy from those who deny the truth.",
            "Yūnus 10:85–86"),
        q("g11", "رَبِّ اجْعَلْنِي مُقِيمَ الصَّلَاةِ وَمِنْ ذُرِّيَّتِي، رَبَّنَا وَتَقَبَّلْ دُعَاءِ",
            "Rabbi jʿalnī muqīma ṣ-ṣalāti wa min dhurriyyatī, rabbanā wa taqabbal duʿāʾ.",
            "My Lord, make me one who keeps up the prayer, and my descendants too. Our Lord, accept my prayer.",
            "Ibrāhīm 14:40"),
        q("g12", "رَبَّنَا اغْفِرْ لِي وَلِوَالِدَيَّ وَلِلْمُؤْمِنِينَ يَوْمَ يَقُومُ الْحِسَابُ",
            "Rabbana ghfir lī wa li wālidayya wa li l-muʾminīna yawma yaqūmu l-ḥisāb.",
            "Our Lord, forgive me, my parents and the believers on the Day the reckoning takes place.",
            "Ibrāhīm 14:41"),
        q("g13", "رَبِّ ارْحَمْهُمَا كَمَا رَبَّيَانِي صَغِيرًا",
            "Rabbi rḥamhumā kamā rabbayānī ṣaghīrā.",
            "My Lord, have mercy on my parents, as they raised me when I was small.",
            "Al-Isrāʾ 17:24"),
        q("g14", "رَبِّ أَدْخِلْنِي مُدْخَلَ صِدْقٍ وَأَخْرِجْنِي مُخْرَجَ صِدْقٍ وَاجْعَلْ لِي مِنْ لَدُنْكَ سُلْطَانًا نَصِيرًا",
            "Rabbi adkhilnī mudkhala ṣidqin wa akhrijnī mukhraja ṣidqin wajʿal lī min ladunka sulṭānan naṣīrā.",
            "My Lord, let me enter in truth and leave in truth, and grant me from Yourself a supporting authority.",
            "Al-Isrāʾ 17:80"),
        q("g15", "رَبَّنَا آتِنَا مِنْ لَدُنْكَ رَحْمَةً وَهَيِّئْ لَنَا مِنْ أَمْرِنَا رَشَدًا",
            "Rabbanā ātinā min ladunka raḥmatan wa hayyiʾ lanā min amrinā rashadā.",
            "Our Lord, grant us mercy from Yourself, and set our affair on the right course.",
            "Al-Kahf 18:10"),
        q("g16", "رَبِّ اشْرَحْ لِي صَدْرِي، وَيَسِّرْ لِي أَمْرِي، وَاحْلُلْ عُقْدَةً مِنْ لِسَانِي، يَفْقَهُوا قَوْلِي",
            "Rabbi shraḥ lī ṣadrī, wa yassir lī amrī, waḥlul ʿuqdatan min lisānī, yafqahū qawlī.",
            "My Lord, open my heart for me, make my task easy for me, and loosen the knot from my tongue so that they understand what I say.",
            "Ṭā Hā 20:25–28"),
        q("g17", "رَبِّ زِدْنِي عِلْمًا", "Rabbi zidnī ʿilmā.", "My Lord, increase me in knowledge.", "Ṭā Hā 20:114"),
        q("g18", "لَا إِلَهَ إِلَّا أَنْتَ سُبْحَانَكَ إِنِّي كُنْتُ مِنَ الظَّالِمِينَ",
            "Lā ilāha illā anta subḥānaka innī kuntu mina ẓ-ẓālimīn.",
            "There is no god but You. Glory be to You. I have been among the wrongdoers.",
            "Al-Anbiyāʾ 21:87"),
        q("g19", "رَبِّ أَعُوذُ بِكَ مِنْ هَمَزَاتِ الشَّيَاطِينِ، وَأَعُوذُ بِكَ رَبِّ أَنْ يَحْضُرُونِ",
            "Rabbi aʿūdhu bika min hamazāti sh-shayāṭīn, wa aʿūdhu bika rabbi an yaḥḍurūn.",
            "My Lord, I seek refuge in You from the promptings of the devils, and I seek refuge in You, my Lord, from their coming near me.",
            "Al-Muʾminūn 23:97–98"),
        q("g20", "رَبَّنَا آمَنَّا فَاغْفِرْ لَنَا وَارْحَمْنَا وَأَنْتَ خَيْرُ الرَّاحِمِينَ",
            "Rabbanā āmannā faghfir lanā warḥamnā wa anta khayru r-rāḥimīn.",
            "Our Lord, we have believed, so forgive us and have mercy on us. You are the best of those who show mercy.",
            "Al-Muʾminūn 23:109"),
        q("g21", "رَبِّ اغْفِرْ وَارْحَمْ وَأَنْتَ خَيْرُ الرَّاحِمِينَ",
            "Rabbi ghfir warḥam wa anta khayru r-rāḥimīn.",
            "My Lord, forgive and have mercy. You are the best of those who show mercy.",
            "Al-Muʾminūn 23:118"),
        q("g22", "رَبَّنَا اصْرِفْ عَنَّا عَذَابَ جَهَنَّمَ، إِنَّ عَذَابَهَا كَانَ غَرَامًا، إِنَّهَا سَاءَتْ مُسْتَقَرًّا وَمُقَامًا",
            "Rabbana ṣrif ʿannā ʿadhāba jahannam, inna ʿadhābahā kāna gharāmā, innahā sāʾat mustaqarran wa muqāmā.",
            "Our Lord, turn away from us the punishment of Hell. Its punishment is unrelenting. It is a wretched place to settle and to stay.",
            "Al-Furqān 25:65–66"),
        q("g23", "رَبَّنَا هَبْ لَنَا مِنْ أَزْوَاجِنَا وَذُرِّيَّاتِنَا قُرَّةَ أَعْيُنٍ وَاجْعَلْنَا لِلْمُتَّقِينَ إِمَامًا",
            "Rabbanā hab lanā min azwājinā wa dhurriyyātinā qurrata aʿyunin wajʿalnā li l-muttaqīna imāmā.",
            "Our Lord, grant us in our spouses and children the joy of our eyes, and make us leaders for those mindful of You.",
            "Al-Furqān 25:74"),
        q("g24", "رَبِّ هَبْ لِي حُكْمًا وَأَلْحِقْنِي بِالصَّالِحِينَ، وَاجْعَلْ لِي لِسَانَ صِدْقٍ فِي الْآخِرِينَ، وَاجْعَلْنِي مِنْ وَرَثَةِ جَنَّةِ النَّعِيمِ",
            "Rabbi hab lī ḥukman wa alḥiqnī bi ṣ-ṣāliḥīn, wajʿal lī lisāna ṣidqin fi l-ākhirīn, wajʿalnī min warathati jannati n-naʿīm.",
            "My Lord, grant me wisdom and join me with the righteous. Give me an honourable mention among later generations, and make me one of those who inherit the Garden of Bliss.",
            "Ash-Shuʿarāʾ 26:83–85"),
        q("g25", "رَبِّ أَوْزِعْنِي أَنْ أَشْكُرَ نِعْمَتَكَ الَّتِي أَنْعَمْتَ عَلَيَّ وَعَلَى وَالِدَيَّ وَأَنْ أَعْمَلَ صَالِحًا تَرْضَاهُ وَأَدْخِلْنِي بِرَحْمَتِكَ فِي عِبَادِكَ الصَّالِحِينَ",
            "Rabbi awziʿnī an ashkura niʿmataka llatī anʿamta ʿalayya wa ʿalā wālidayya wa an aʿmala ṣāliḥan tarḍāh, wa adkhilnī bi raḥmatika fī ʿibādika ṣ-ṣāliḥīn.",
            "My Lord, inspire me to be grateful for the favour You have shown me and my parents, and to do good that pleases You. Admit me by Your mercy among Your righteous servants.",
            "An-Naml 27:19"),
        q("g26", "رَبِّ إِنِّي لِمَا أَنْزَلْتَ إِلَيَّ مِنْ خَيْرٍ فَقِيرٌ",
            "Rabbi innī limā anzalta ilayya min khayrin faqīr.",
            "My Lord, I am in need of whatever good You send down to me.",
            "Al-Qaṣaṣ 28:24"),
        q("g27", "رَبَّنَا اغْفِرْ لَنَا وَلِإِخْوَانِنَا الَّذِينَ سَبَقُونَا بِالْإِيمَانِ وَلَا تَجْعَلْ فِي قُلُوبِنَا غِلًّا لِلَّذِينَ آمَنُوا، رَبَّنَا إِنَّكَ رَءُوفٌ رَحِيمٌ",
            "Rabbana ghfir lanā wa li ikhwāninā lladhīna sabaqūnā bi l-īmān, wa lā tajʿal fī qulūbinā ghillan li lladhīna āmanū, rabbanā innaka raʾūfun raḥīm.",
            "Our Lord, forgive us and our brothers who came before us in faith, and leave no rancour in our hearts towards those who believe. Our Lord, You are Kind and Merciful.",
            "Al-Ḥashr 59:10"),
        q("g28", "رَبَّنَا عَلَيْكَ تَوَكَّلْنَا وَإِلَيْكَ أَنَبْنَا وَإِلَيْكَ الْمَصِيرُ",
            "Rabbanā ʿalayka tawakkalnā wa ilayka anabnā wa ilayka l-maṣīr.",
            "Our Lord, in You we put our trust, to You we turn, and to You is the final return.",
            "Al-Mumtaḥanah 60:4"),
        q("g29", "رَبَّنَا أَتْمِمْ لَنَا نُورَنَا وَاغْفِرْ لَنَا، إِنَّكَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ",
            "Rabbanā atmim lanā nūranā waghfir lanā, innaka ʿalā kulli shayʾin qadīr.",
            "Our Lord, perfect our light for us and forgive us. You have power over all things.",
            "At-Taḥrīm 66:8"),
        q("g30", "رَبِّ اغْفِرْ لِي وَلِوَالِدَيَّ وَلِمَنْ دَخَلَ بَيْتِيَ مُؤْمِنًا وَلِلْمُؤْمِنِينَ وَالْمُؤْمِنَاتِ",
            "Rabbi ghfir lī wa li wālidayya wa li man dakhala baytiya muʾminan wa li l-muʾminīna wa l-muʾmināt.",
            "My Lord, forgive me, my parents, whoever enters my house as a believer, and the believing men and women.",
            "Nūḥ 71:28"),
        q("g31", "رَبَّنَا تَقَبَّلْ مِنَّا، إِنَّكَ أَنْتَ السَّمِيعُ الْعَلِيمُ",
            "Rabbanā taqabbal minnā, innaka anta s-samīʿu l-ʿalīm.",
            "Our Lord, accept this from us. You are the All-Hearing, the All-Knowing.",
            "Al-Baqarah 2:127"),
        q("g32", "فَاطِرَ السَّمَاوَاتِ وَالْأَرْضِ أَنْتَ وَلِيِّي فِي الدُّنْيَا وَالْآخِرَةِ، تَوَفَّنِي مُسْلِمًا وَأَلْحِقْنِي بِالصَّالِحِينَ",
            "Fāṭira s-samāwāti wa l-arḍ, anta waliyyī fi d-dunyā wa l-ākhirah, tawaffanī musliman wa alḥiqnī bi ṣ-ṣāliḥīn.",
            "Originator of the heavens and the earth, You are my Protector in this world and the next. Take me at death as a Muslim and join me with the righteous.",
            "Yūsuf 12:101"),
        q("g33", "رَبَّنَا مَا خَلَقْتَ هَذَا بَاطِلًا سُبْحَانَكَ فَقِنَا عَذَابَ النَّارِ",
            "Rabbanā mā khalaqta hādhā bāṭilan, subḥānaka fa qinā ʿadhāba n-nār.",
            "Our Lord, You did not create all this without purpose. Glory be to You. Protect us from the punishment of the Fire.",
            "Āl ʿImrān 3:191"),
        q("g34", "حَسْبِيَ اللَّهُ لَا إِلَهَ إِلَّا هُوَ، عَلَيْهِ تَوَكَّلْتُ وَهُوَ رَبُّ الْعَرْشِ الْعَظِيمِ",
            "Ḥasbiya llāhu lā ilāha illā huwa, ʿalayhi tawakkaltu wa huwa rabbu l-ʿarshi l-ʿaẓīm.",
            "Allah is enough for me. There is no god but Him. In Him I put my trust, and He is the Lord of the mighty Throne.",
            "At-Tawbah 9:129"),

        q("p01", "اللَّهُمَّ إِنِّي أَسْأَلُكَ الْهُدَى وَالتُّقَى وَالْعَفَافَ وَالْغِنَى",
            "Allāhumma innī asʾaluka l-hudā wa t-tuqā wa l-ʿafāfa wa l-ghinā.",
            "O Allah, I ask You for guidance, mindfulness of You, chastity, and freedom from need.",
            "Ṣaḥīḥ Muslim 2721"),
        q("p02", "يَا مُقَلِّبَ الْقُلُوبِ ثَبِّتْ قَلْبِي عَلَى دِينِكَ",
            "Yā muqalliba l-qulūbi thabbit qalbī ʿalā dīnik.",
            "O Turner of hearts, keep my heart firm on Your religion.",
            "Jāmiʿ al-Tirmidhī 2140"),
        q("p03", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْهَمِّ وَالْحَزَنِ، وَالْعَجْزِ وَالْكَسَلِ، وَالْبُخْلِ وَالْجُبْنِ، وَضَلَعِ الدَّيْنِ وَغَلَبَةِ الرِّجَالِ",
            "Allāhumma innī aʿūdhu bika mina l-hammi wa l-ḥazan, wa l-ʿajzi wa l-kasal, wa l-bukhli wa l-jubn, wa ḍalaʿi d-dayni wa ghalabati r-rijāl.",
            "O Allah, I seek refuge in You from worry and grief, from helplessness and laziness, from miserliness and cowardice, from the burden of debt and from being overpowered by others.",
            "Ṣaḥīḥ al-Bukhārī 6369"),
        q("p04", "اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالْآخِرَةِ",
            "Allāhumma innī asʾaluka l-ʿafwa wa l-ʿāfiyata fi d-dunyā wa l-ākhirah.",
            "O Allah, I ask You for pardon and well-being in this world and the Hereafter.",
            "Sunan Ibn Mājah 3871"),
        q("p05", "اللَّهُمَّ أَصْلِحْ لِي دِينِيَ الَّذِي هُوَ عِصْمَةُ أَمْرِي، وَأَصْلِحْ لِي دُنْيَايَ الَّتِي فِيهَا مَعَاشِي، وَأَصْلِحْ لِي آخِرَتِي الَّتِي فِيهَا مَعَادِي، وَاجْعَلِ الْحَيَاةَ زِيَادَةً لِي فِي كُلِّ خَيْرٍ، وَاجْعَلِ الْمَوْتَ رَاحَةً لِي مِنْ كُلِّ شَرٍّ",
            "Allāhumma aṣliḥ lī dīniya lladhī huwa ʿiṣmatu amrī, wa aṣliḥ lī dunyāya llatī fīhā maʿāshī, wa aṣliḥ lī ākhiratī llatī fīhā maʿādī, wajʿali l-ḥayāta ziyādatan lī fī kulli khayr, wajʿali l-mawta rāḥatan lī min kulli sharr.",
            "O Allah, set right my religion, which is the safeguard of my affairs. Set right my worldly life, in which I live. Set right my Hereafter, to which I return. Make life an increase for me in every good, and make death a rest for me from every evil.",
            "Ṣaḥīḥ Muslim 2720"),
        q("p06", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ زَوَالِ نِعْمَتِكَ، وَتَحَوُّلِ عَافِيَتِكَ، وَفُجَاءَةِ نِقْمَتِكَ، وَجَمِيعِ سَخَطِكَ",
            "Allāhumma innī aʿūdhu bika min zawāli niʿmatik, wa taḥawwuli ʿāfiyatik, wa fujāʾati niqmatik, wa jamīʿi sakhaṭik.",
            "O Allah, I seek refuge in You from the loss of Your blessings, the change of the well-being You gave, Your sudden punishment, and all of Your displeasure.",
            "Ṣaḥīḥ Muslim 2739"),
        q("p07", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ عِلْمٍ لَا يَنْفَعُ، وَمِنْ قَلْبٍ لَا يَخْشَعُ، وَمِنْ نَفْسٍ لَا تَشْبَعُ، وَمِنْ دَعْوَةٍ لَا يُسْتَجَابُ لَهَا",
            "Allāhumma innī aʿūdhu bika min ʿilmin lā yanfaʿ, wa min qalbin lā yakhshaʿ, wa min nafsin lā tashbaʿ, wa min daʿwatin lā yustajābu lahā.",
            "O Allah, I seek refuge in You from knowledge that does not benefit, a heart that is not humble, a soul that is never satisfied, and a prayer that is not answered.",
            "Ṣaḥīḥ Muslim 2722"),
        q("p08", "اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلَّا أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ لَكَ بِذَنْبِي فَاغْفِرْ لِي، فَإِنَّهُ لَا يَغْفِرُ الذُّنُوبَ إِلَّا أَنْتَ",
            "Allāhumma anta rabbī lā ilāha illā ant, khalaqtanī wa ana ʿabduk, wa ana ʿalā ʿahdika wa waʿdika ma staṭaʿt, aʿūdhu bika min sharri mā ṣanaʿt, abūʾu laka bi niʿmatika ʿalayya, wa abūʾu laka bi dhanbī faghfir lī, fa innahū lā yaghfiru dh-dhunūba illā ant.",
            "O Allah, You are my Lord. There is no god but You. You created me and I am Your servant. I keep to Your covenant and promise as far as I can. I seek refuge in You from the evil of what I have done. I acknowledge Your favour upon me, and I acknowledge my sin, so forgive me. No one forgives sins but You.",
            "Ṣaḥīḥ al-Bukhārī 6306 · Sayyid al-Istighfār"),
        q("p09", "اللَّهُمَّ اغْفِرْ لِي ذَنْبِي كُلَّهُ، دِقَّهُ وَجِلَّهُ، وَأَوَّلَهُ وَآخِرَهُ، وَعَلَانِيَتَهُ وَسِرَّهُ",
            "Allāhumma ghfir lī dhanbī kullah, diqqahū wa jillah, wa awwalahū wa ākhirah, wa ʿalāniyatahū wa sirrah.",
            "O Allah, forgive me all my sins, small and great, first and last, open and hidden.",
            "Ṣaḥīḥ Muslim 483"),
        q("p10", "اللَّهُمَّ رَحْمَتَكَ أَرْجُو فَلَا تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ، وَأَصْلِحْ لِي شَأْنِي كُلَّهُ، لَا إِلَهَ إِلَّا أَنْتَ",
            "Allāhumma raḥmataka arjū fa lā takilnī ilā nafsī ṭarfata ʿayn, wa aṣliḥ lī shaʾnī kullah, lā ilāha illā ant.",
            "O Allah, it is Your mercy I hope for. Do not leave me to myself for the blink of an eye, and set right all my affairs. There is no god but You.",
            "Sunan Abī Dāwūd 5090"),
        q("p11", "يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغِيثُ، أَصْلِحْ لِي شَأْنِي كُلَّهُ، وَلَا تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ",
            "Yā Ḥayyu yā Qayyūmu bi raḥmatika astaghīth, aṣliḥ lī shaʾnī kullah, wa lā takilnī ilā nafsī ṭarfata ʿayn.",
            "O Ever-Living, O Sustainer of all, by Your mercy I seek help. Set right all my affairs, and do not leave me to myself for the blink of an eye.",
            "al-Nasāʾī, al-Sunan al-Kubrā · al-Ḥākim"),
        q("p12", "اللَّهُمَّ آتِ نَفْسِي تَقْوَاهَا، وَزَكِّهَا أَنْتَ خَيْرُ مَنْ زَكَّاهَا، أَنْتَ وَلِيُّهَا وَمَوْلَاهَا",
            "Allāhumma āti nafsī taqwāhā, wa zakkihā anta khayru man zakkāhā, anta waliyyuhā wa mawlāhā.",
            "O Allah, give my soul its mindfulness of You and purify it. You are the best to purify it. You are its Guardian and Master.",
            "Ṣaḥīḥ Muslim 2722"),
        q("p13", "اللَّهُمَّ إِنِّي أَسْأَلُكَ حُبَّكَ، وَحُبَّ مَنْ يُحِبُّكَ، وَالْعَمَلَ الَّذِي يُبَلِّغُنِي حُبَّكَ",
            "Allāhumma innī asʾaluka ḥubbak, wa ḥubba man yuḥibbuk, wa l-ʿamala lladhī yuballighunī ḥubbak.",
            "O Allah, I ask You for Your love, the love of those who love You, and the deeds that will bring me to Your love.",
            "Jāmiʿ al-Tirmidhī 3490"),
        q("p14", "اللَّهُمَّ إِنِّي أَسْأَلُكَ الْجَنَّةَ وَأَعُوذُ بِكَ مِنَ النَّارِ",
            "Allāhumma innī asʾaluka l-jannata wa aʿūdhu bika mina n-nār.",
            "O Allah, I ask You for Paradise and seek refuge in You from the Fire.",
            "Sunan Abī Dāwūd 792"),
        q("p15", "اللَّهُمَّ اهْدِنِي وَسَدِّدْنِي",
            "Allāhumma hdinī wa saddidnī.",
            "O Allah, guide me and keep me on the right course.",
            "Ṣaḥīḥ Muslim 2725"),
        q("p16", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ شَرِّ مَا عَمِلْتُ، وَمِنْ شَرِّ مَا لَمْ أَعْمَلْ",
            "Allāhumma innī aʿūdhu bika min sharri mā ʿamiltu wa min sharri mā lam aʿmal.",
            "O Allah, I seek refuge in You from the evil of what I have done and the evil of what I have not done.",
            "Ṣaḥīḥ Muslim 2716"),
        q("p17", "اللَّهُمَّ مُصَرِّفَ الْقُلُوبِ صَرِّفْ قُلُوبَنَا عَلَى طَاعَتِكَ",
            "Allāhumma muṣarrifa l-qulūbi ṣarrif qulūbanā ʿalā ṭāʿatik.",
            "O Allah, Director of hearts, direct our hearts to Your obedience.",
            "Ṣaḥīḥ Muslim 2654"),
        q("p18", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ مُنْكَرَاتِ الْأَخْلَاقِ وَالْأَعْمَالِ وَالْأَهْوَاءِ",
            "Allāhumma innī aʿūdhu bika min munkarāti l-akhlāqi wa l-aʿmāli wa l-ahwāʾ.",
            "O Allah, I seek refuge in You from bad character, bad deeds and bad desires.",
            "Jāmiʿ al-Tirmidhī 3591"),
        q("p19", "اللَّهُمَّ اكْفِنِي بِحَلَالِكَ عَنْ حَرَامِكَ، وَأَغْنِنِي بِفَضْلِكَ عَمَّنْ سِوَاكَ",
            "Allāhumma kfinī bi ḥalālika ʿan ḥarāmik, wa aghninī bi faḍlika ʿamman siwāk.",
            "O Allah, let what You have made lawful suffice me against what You have forbidden, and by Your grace make me free of need of anyone but You.",
            "Jāmiʿ al-Tirmidhī 3563"),
        q("p20", "اللَّهُمَّ انْفَعْنِي بِمَا عَلَّمْتَنِي، وَعَلِّمْنِي مَا يَنْفَعُنِي، وَزِدْنِي عِلْمًا",
            "Allāhumma nfaʿnī bimā ʿallamtanī, wa ʿallimnī mā yanfaʿunī, wa zidnī ʿilmā.",
            "O Allah, benefit me by what You have taught me, teach me what will benefit me, and increase me in knowledge.",
            "Jāmiʿ al-Tirmidhī 3599 · Sunan Ibn Mājah 251"),
        q("p21", "اللَّهُمَّ إِنِّي أَسْأَلُكَ مِنَ الْخَيْرِ كُلِّهِ، عَاجِلِهِ وَآجِلِهِ، مَا عَلِمْتُ مِنْهُ وَمَا لَمْ أَعْلَمْ، وَأَعُوذُ بِكَ مِنَ الشَّرِّ كُلِّهِ، عَاجِلِهِ وَآجِلِهِ، مَا عَلِمْتُ مِنْهُ وَمَا لَمْ أَعْلَمْ",
            "Allāhumma innī asʾaluka mina l-khayri kullihī, ʿājilihī wa ājilih, mā ʿalimtu minhu wa mā lam aʿlam, wa aʿūdhu bika mina sh-sharri kullihī, ʿājilihī wa ājilih, mā ʿalimtu minhu wa mā lam aʿlam.",
            "O Allah, I ask You for all good, sooner and later, what I know of it and what I do not know. I seek refuge in You from all evil, sooner and later, what I know of it and what I do not know.",
            "Sunan Ibn Mājah 3846"),
        q("p22", "رَبِّ أَعِنِّي وَلَا تُعِنْ عَلَيَّ، وَانْصُرْنِي وَلَا تَنْصُرْ عَلَيَّ، وَامْكُرْ لِي وَلَا تَمْكُرْ عَلَيَّ، وَاهْدِنِي وَيَسِّرِ الْهُدَى لِي",
            "Rabbi aʿinnī wa lā tuʿin ʿalayy, wanṣurnī wa lā tanṣur ʿalayy, wamkur lī wa lā tamkur ʿalayy, wahdinī wa yassiri l-hudā lī.",
            "My Lord, help me and do not help others against me. Support me and do not support others against me. Plan for me and not against me. Guide me, and make guidance easy for me.",
            "Jāmiʿ al-Tirmidhī 3551"),
        q("p23", "اللَّهُمَّ إِنِّي أَعُوذُ بِرِضَاكَ مِنْ سَخَطِكَ، وَبِمُعَافَاتِكَ مِنْ عُقُوبَتِكَ، وَأَعُوذُ بِكَ مِنْكَ، لَا أُحْصِي ثَنَاءً عَلَيْكَ، أَنْتَ كَمَا أَثْنَيْتَ عَلَى نَفْسِكَ",
            "Allāhumma innī aʿūdhu bi riḍāka min sakhaṭik, wa bi muʿāfātika min ʿuqūbatik, wa aʿūdhu bika mink, lā uḥṣī thanāʾan ʿalayk, anta kamā athnayta ʿalā nafsik.",
            "O Allah, I seek refuge in Your pleasure from Your displeasure, in Your forgiveness from Your punishment, and in You from You. I cannot count Your praises. You are as You have praised Yourself.",
            "Ṣaḥīḥ Muslim 486"),
        q("p24", "رَبِّ اغْفِرْ لِي وَتُبْ عَلَيَّ إِنَّكَ أَنْتَ التَّوَّابُ الرَّحِيمُ",
            "Rabbi ghfir lī wa tub ʿalayya innaka anta t-tawwābu r-raḥīm.",
            "My Lord, forgive me and accept my repentance. You are the Accepter of repentance, the Merciful.",
            "Sunan Abī Dāwūd 1516"),
        q("p25", "اللَّهُمَّ أَحْسِنْ عَاقِبَتَنَا فِي الْأُمُورِ كُلِّهَا، وَأَجِرْنَا مِنْ خِزْيِ الدُّنْيَا وَعَذَابِ الْآخِرَةِ",
            "Allāhumma aḥsin ʿāqibatanā fi l-umūri kullihā, wa ajirnā min khizyi d-dunyā wa ʿadhābi l-ākhirah.",
            "O Allah, make the outcome of all our affairs good, and save us from disgrace in this world and punishment in the next.",
            "Musnad Aḥmad"),
        q("p26", "اللَّهُمَّ لَكَ أَسْلَمْتُ، وَبِكَ آمَنْتُ، وَعَلَيْكَ تَوَكَّلْتُ، وَإِلَيْكَ أَنَبْتُ، وَبِكَ خَاصَمْتُ، اللَّهُمَّ إِنِّي أَعُوذُ بِعِزَّتِكَ، لَا إِلَهَ إِلَّا أَنْتَ، أَنْ تُضِلَّنِي",
            "Allāhumma laka aslamt, wa bika āmant, wa ʿalayka tawakkalt, wa ilayka anabt, wa bika khāṣamt. Allāhumma innī aʿūdhu bi ʿizzatik, lā ilāha illā ant, an tuḍillanī.",
            "O Allah, to You I submit, in You I believe, in You I trust, to You I turn, and by You I argue. O Allah, I seek refuge in Your might, there is no god but You, from Your letting me go astray.",
            "Ṣaḥīḥ Muslim 2717"),
        q("p27", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْبَرَصِ وَالْجُنُونِ وَالْجُذَامِ وَمِنْ سَيِّئِ الْأَسْقَامِ",
            "Allāhumma innī aʿūdhu bika mina l-baraṣi wa l-junūni wa l-judhāmi wa min sayyiʾi l-asqām.",
            "O Allah, I seek refuge in You from leprosy, madness, disfiguring disease and all bad illnesses.",
            "Sunan Abī Dāwūd 1554"),
        q("p28", "اللَّهُمَّ اغْفِرْ لِي وَارْحَمْنِي وَاهْدِنِي وَعَافِنِي وَارْزُقْنِي",
            "Allāhumma ghfir lī warḥamnī wahdinī wa ʿāfinī warzuqnī.",
            "O Allah, forgive me, have mercy on me, guide me, give me well-being and provide for me.",
            "Ṣaḥīḥ Muslim 2697"),
        q("p29", "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ جَهْدِ الْبَلَاءِ، وَدَرَكِ الشَّقَاءِ، وَسُوءِ الْقَضَاءِ، وَشَمَاتَةِ الْأَعْدَاءِ",
            "Allāhumma innī aʿūdhu bika min jahdi l-balāʾ, wa daraki sh-shaqāʾ, wa sūʾi l-qaḍāʾ, wa shamātati l-aʿdāʾ.",
            "O Allah, I seek refuge in You from hard trial, from being overtaken by misery, from a bad decree, and from the gloating of enemies.",
            "Ṣaḥīḥ al-Bukhārī 6347"),
        q("p30", "اللَّهُمَّ إِنِّي أَسْأَلُكَ الثَّبَاتَ فِي الْأَمْرِ، وَالْعَزِيمَةَ عَلَى الرُّشْدِ",
            "Allāhumma innī asʾaluka th-thabāta fi l-amr, wa l-ʿazīmata ʿala r-rushd.",
            "O Allah, I ask You for firmness in every matter and resolve to do what is right.",
            "Jāmiʿ al-Tirmidhī 3407 · Sunan al-Nasāʾī 1304"),
    )

    /** Duʿās with a known link to a day: shown on that day in place of the general list. */
    val FRIDAY = listOf(
        Dua("f1", "اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَى نَبِيِّنَا مُحَمَّدٍ",
            "Allāhumma ṣalli wa sallim ʿalā nabiyyinā Muḥammad.",
            "O Allah, send blessings and peace upon our Prophet Muhammad.",
            "Abundant ṣalawāt on Friday · Sunan Abī Dāwūd 1047"),
        SALAWAT_IBRAHIMIYYA.copy(id = "f2", src = "Abundant ṣalawāt on Friday · wording: Ṣaḥīḥ al-Bukhārī 3370"),
    )
    val LAST_TEN = listOf(
        Dua("r1", "اللَّهُمَّ إِنَّكَ عَفُوٌّ تُحِبُّ الْعَفْوَ فَاعْفُ عَنِّي",
            "Allāhumma innaka ʿafuwwun tuḥibbu l-ʿafwa faʿfu ʿannī.",
            "O Allah, You are Pardoning and love to pardon, so pardon me.",
            "Taught for Laylat al-Qadr · Jāmiʿ al-Tirmidhī 3513"),
    )
    val ARAFAH = listOf(
        Dua("a1", TAHLIL_AR, TAHLIL_TR, TAHLIL_EN, "The best duʿāʾ is that of the Day of ʿArafah · Jāmiʿ al-Tirmidhī 3585"),
    )
    /** The takbīr of the first days of Dhul-Ḥijja, the days of Tashrīq and the Eids. Shāfiʿī and Mālikī open with it three times. */
    fun takbir(madhhab: Int): List<Dua> {
        val three = madhhab == MADHHAB_SHAFII || madhhab == 2
        return listOf(Dua("t1",
            (if (three) "اللَّهُ أَكْبَرُ اللَّهُ أَكْبَرُ اللَّهُ أَكْبَرُ" else "اللَّهُ أَكْبَرُ اللَّهُ أَكْبَرُ") + "، لَا إِلَهَ إِلَّا اللَّهُ، وَاللَّهُ أَكْبَرُ اللَّهُ أَكْبَرُ، وَلِلَّهِ الْحَمْدُ",
            (if (three) "Allāhu akbar, Allāhu akbar, Allāhu akbar" else "Allāhu akbar, Allāhu akbar") + ", lā ilāha illa llāh, wa llāhu akbar, Allāhu akbar, wa lillāhi l-ḥamd.",
            "Allah is the Greatest" + (if (three) ", Allah is the Greatest, Allah is the Greatest" else ", Allah is the Greatest") + ". There is no god but Allah. Allah is the Greatest, Allah is the Greatest, and to Allah belongs all praise.",
            "The takbīr of these days · from Ibn Masʿūd, Muṣannaf Ibn Abī Shaybah"))
    }

    /** Every duʿāʾ the daily one can be, by its id. */
    fun byId(id: String, madhhab: Int): Dua? =
        (GENERAL + FRIDAY + LAST_TEN + ARAFAH + takbir(madhhab)).firstOrNull { it.id == id }

    /** The longest daily duʿāʾ, for the notification test. */
    fun longest(): Dua = GENERAL.maxBy { it.ar.length + it.en.length }
}
