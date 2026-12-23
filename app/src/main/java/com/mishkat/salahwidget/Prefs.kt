package com.mishkat.salahwidget

import android.content.Context
import android.content.SharedPreferences

/** Calculation methods: Fajr angle, and Isha as an angle or as minutes after Maghrib. */
enum class Method(val label: String, val fajr: Double, val isha: Double, val ishaMinutes: Int) {
    UMM_AL_QURA("Umm al-Qura (Makkah)", 18.5, 0.0, 90),
    MWL("Muslim World League", 18.0, 17.0, 0),
    ISNA("ISNA (North America)", 15.0, 15.0, 0),
    EGYPT("Egyptian General Authority", 19.5, 17.5, 0),
    KARACHI("Karachi (Univ. of Islamic Sciences)", 18.0, 18.0, 0),
    GULF("Gulf Region", 19.5, 0.0, 90),
    KUWAIT("Kuwait", 18.0, 17.5, 0),
    QATAR("Qatar", 18.0, 0.0, 90),
    DUBAI("Dubai", 18.2, 18.2, 0),
    TURKEY("Turkey (Diyanet)", 18.0, 17.0, 0)
}

data class City(val name: String, val lat: Double, val lng: Double, val region: String = "", val zone: String = "")

/**
 * The time zone of the chosen place. Empty means the phone's own zone (phone location, travel mode,
 * or a place in the same zone). Every date and time in the app goes through this.
 */
object Zones {
    @Volatile var id: String = ""
    val current: java.time.ZoneId
        get() = runCatching { if (id.isEmpty()) null else java.time.ZoneId.of(id) }.getOrNull() ?: java.time.ZoneId.systemDefault()
}

val CITIES = listOf(
    City("Madinah", 24.4672, 39.6111),
    City("Makkah", 21.4225, 39.8262),
    City("Jeddah", 21.5433, 39.1728),
    City("Riyadh", 24.7136, 46.6753),
    City("Dammam", 26.4207, 50.0888),
    City("Dubai", 25.2048, 55.2708),
    City("Hyderabad", 17.3850, 78.4867),
    City("London", 51.5074, -0.1278)
)

/** The five salahs that have an adhan and an iqama. */
val SALAH_KEYS = listOf("fajr", "dhuhr", "asr", "maghrib", "isha")
val SALAH_NAMES = mapOf("fajr" to "Fajr", "dhuhr" to "Dhuhr", "asr" to "Asr", "maghrib" to "Maghrib", "isha" to "Isha")
val DEFAULT_IQAMA = mapOf("fajr" to 25, "dhuhr" to 15, "asr" to 15, "maghrib" to 10, "isha" to 15)

const val DEFAULT_NEXT_COLOR = 0xFFF6DF94.toInt()
const val DEFAULT_IQAMA_COLOR = 0xFF7BE3B0.toInt()

/** Fonts built into Android, so nothing is downloaded. */
val FONT_NAMES = listOf("Default", "Light", "Condensed", "Serif", "Monospace")
val FONT_FAMILIES = listOf("sans-serif", "sans-serif-light", "sans-serif-condensed", "serif", "monospace")

/** Isha choices beyond the authorities: by twilight. */
const val ISHA_RED = "RED"
const val ISHA_WHITE = "WHITE"
const val RED_TWILIGHT_ANGLE = 15.0
const val WHITE_TWILIGHT_ANGLE = 18.0

/** Themes by stored number; the number never changes, so a choice survives a rename. */
val THEME_NAMES = listOf("Starry Skies", "Andalusian Dreams", "Madinah Green", "Hira Nights", "Grid Notes", "Kiswa Gold", "Smoked Glass", "Clear", "Haram Marble", "Damask Rose")
const val THEME_GLASS = 6
const val THEME_CLEAR = 7
/** The themes in the order they are offered: alphabetical. */
val THEME_ORDER: List<Int> = THEME_NAMES.indices.sortedBy { THEME_NAMES[it] }
/** The app can take any theme but Clear and Smoked Glass: those see through to the wallpaper, so they are for widgets only. */
val APP_THEME_ORDER: List<Int> = THEME_ORDER.filter { it != THEME_CLEAR && it != THEME_GLASS }
val MODEL_NAMES = listOf("Open-Meteo Auto", "ECMWF (European)", "GFS (US)", "ICON (German)")
val MODEL_KEYS = listOf("best_match", "ecmwf_ifs025", "gfs_seamless", "icon_seamless")

/** The extra (non-salah) times, in the order they appear in the day. */
val EXTRA_KEYS = listOf("sunrise", "duha", "maghribend", "midnight", "lastthird")
/** Every extra time may be shown; short names are used when the row is tight. */
const val MAX_EXTRAS = 5

/** Adhan recordings. Only the first works for now; the rest are placeholders until recordings are added. */
val ADHAN_VOICES = listOf("Phone alarm sound", "Makkah", "Madinah", "Al-Aqsa")
/** Where each recorded voice comes from, shown under its name. */
val ADHAN_PLACES = listOf("", "Masjid al-Haram", "Masjid an-Nabawi", "Al-Aqsa Mosque, Naji Qazzaz")
/** The recordings bundled in the app (res/raw), by voice. The same recording plays at every prayer, Fajr included. */
val ADHAN_RAW = listOf("", "adhan_makkah", "adhan_madinah", "adhan_aqsa")

class Prefs(context: Context, private val widgetId: Int = 0) {
    private val p: SharedPreferences = context.getSharedPreferences("salah", Context.MODE_PRIVATE)
    init { Tr.attach(context) }

    /** The app's language: 0 English, 1 Arabic, -1 the phone's. */
    var lang: Int
        get() = p.getInt("lang", -1)
        set(v) = p.edit().putInt("lang", v).apply()

    /**
     * Widget settings belong to each widget. With a widget id, a setting is read from that widget's own key
     * when it has one, else from the shared value (so a new widget starts like the others), and is always
     * written to the widget's own key.
     */
    private fun rk(k: String) = if (widgetId != 0 && p.contains("w${widgetId}_$k")) "w${widgetId}_$k" else k
    private fun wk(k: String) = if (widgetId != 0) "w${widgetId}_$k" else k

    /** -1: the widget follows the app's theme; otherwise a theme index of its own. */
    var widgetTheme: Int
        get() = p.getInt(rk("wtheme"), -1)
        set(v) = p.edit().putInt(wk("wtheme"), v).apply()
    val widgetThemeResolved: Int get() = widgetTheme.takeIf { it in THEME_NAMES.indices } ?: theme

    /** Removes a deleted widget's own settings. */
    fun forgetWidget(id: Int) { val e = p.edit(); p.all.keys.filter { it.startsWith("w${id}_") }.forEach { e.remove(it) }; e.apply() }

    init { Zones.id = p.getString("zone", "") ?: "" }

    /** IANA zone of the place, or empty for the phone's zone. */
    var zoneId: String
        get() = p.getString("zone", "") ?: ""
        set(v) { p.edit().putString("zone", v).apply(); Zones.id = v }

    /** Sets the place in one go, remembering it in the recent list. */
    fun setPlace(c: City) {
        place = c.name; lat = c.lat; lng = c.lng; wxAt = 0L
        zoneId = if (c.zone.isEmpty() || c.zone == java.time.ZoneId.systemDefault().id) "" else c.zone
        val list = (listOf(c) + recent().filter { it.name != c.name || it.region != c.region }).take(6)
        val a = org.json.JSONArray()
        for (r in list) a.put(org.json.JSONObject().put("n", r.name).put("r", r.region).put("la", r.lat).put("lo", r.lng).put("z", r.zone))
        p.edit().putString("recent", a.toString()).apply()
    }

    /** Places chosen before, newest first. */
    fun recent(): List<City> = runCatching {
        val a = org.json.JSONArray(p.getString("recent", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); City(o.getString("n"), o.getDouble("la"), o.getDouble("lo"), o.optString("r"), o.optString("z")) }
    }.getOrDefault(emptyList())

    /** The phone's own position: the phone's time zone. */
    fun setHere(la: Double, lo: Double, name: String = "My location") {
        place = name; lat = la; lng = lo; wxAt = 0L; zoneId = ""
    }

    var travelCheckedAt: Long
        get() = p.getLong("travel_at", 0L)
        set(v) = p.edit().putLong("travel_at", v).apply()

    /** Earlier versions kept one method for Fajr and Isha together. */
    private val legacyMethod: Method
        get() = runCatching { Method.valueOf(p.getString("method", Method.UMM_AL_QURA.name)!!) }.getOrDefault(Method.UMM_AL_QURA)

    var fajrAuth: Method
        get() = p.getString("fajr_auth", null)?.let { runCatching { Method.valueOf(it) }.getOrNull() } ?: legacyMethod
        set(v) = p.edit().putString("fajr_auth", v.name).apply()

    /** A Method name, or ISHA_RED / ISHA_WHITE. */
    var ishaAuth: String
        get() = p.getString("isha_auth", null) ?: legacyMethod.name
        set(v) {
            p.edit().putString("isha_auth", v).apply()
            if (!ishaFixed) setShows("maghribend", false)
        }

    /** Isha set at a fixed time after Maghrib (Umm al-Qura, Gulf, Qatar). */
    val ishaFixed: Boolean
        get() = runCatching { Method.valueOf(ishaAuth).ishaMinutes > 0 }.getOrDefault(false)

    fun ishaLabel(): String = when (ishaAuth) {
        ISHA_RED -> "Red twilight"
        ISHA_WHITE -> "White twilight (Hanafi)"
        else -> runCatching { Method.valueOf(ishaAuth).label }.getOrDefault(ishaAuth)
    }

    /** Ramadan Isha delay: on by default with a fixed-interval Isha, off otherwise. */
    var ramadanDelay: Boolean
        get() = if (p.contains("ramadan_delay")) p.getBoolean("ramadan_delay", false) else ishaFixed
        set(v) = p.edit().putBoolean("ramadan_delay", v).apply()
    var ramadanDelayMinutes: Int
        get() = p.getInt("ramadan_delay_min", 30)
        set(v) = p.edit().putInt("ramadan_delay_min", v.coerceIn(5, 90)).apply()

    /** With a fixed-interval Isha: Maghrib ends at the red (0) or white (1) twilight. */
    var maghribEndsWhite: Boolean
        get() = p.getBoolean("maghrib_white", false)
        set(v) = p.edit().putBoolean("maghrib_white", v).apply()

    var hijriAdjust: Int
        get() = p.getInt("hijri_adj", 0)
        set(v) = p.edit().putInt("hijri_adj", v.coerceIn(-2, 2)).apply()

    var calendarHijriFirst: Boolean
        get() = p.getBoolean("cal_hijri_first", true)
        set(v) = p.edit().putBoolean("cal_hijri_first", v).apply()

    /** Height above the surrounding land, in metres: lowers the horizon for sunrise and sunset. */
    var elevation: Int
        get() = p.getInt("elevation", 0)
        set(v) = p.edit().putInt("elevation", v.coerceIn(0, 3000)).apply()

    // ---- Notifications (all off until the person turns them on)
    var notifyOn: Boolean
        get() = p.getBoolean("n_on", false)
        set(v) = p.edit().putBoolean("n_on", v).apply()
    /** Per salah: 0 adhan sound, 1 short tone, 2 no notification. */
    fun alertMode(key: String): Int = p.getInt("n_mode_$key", 1)
    fun setAlertMode(key: String, v: Int) = p.edit().putInt("n_mode_$key", v).apply()
    /** Minutes before iqama for a reminder; 0 is off. */
    var iqamaReminder: Int
        get() = p.getInt("n_iqrem", 0)
        set(v) = p.edit().putInt("n_iqrem", v.coerceIn(0, 30)).apply()
    var silentAtIqama: Boolean
        get() = p.getBoolean("n_silent", false)
        set(v) = p.edit().putBoolean("n_silent", v).apply()
    var silentMinutes: Int
        get() = p.getInt("n_silent_min", 20)
        set(v) = p.edit().putInt("n_silent_min", v.coerceIn(5, 90)).apply()
    /** Ringer mode saved before going silent; -1 when nothing to restore. */
    var savedRinger: Int
        get() = p.getInt("n_saved_ringer", -1)
        set(v) = p.edit().putInt("n_saved_ringer", v).apply()
    var tahajjud: Boolean
        get() = p.getBoolean("n_tahajjud", false)
        set(v) = p.edit().putBoolean("n_tahajjud", v).apply()
    /** Minutes after the start of the last third. */
    var tahajjudOffset: Int
        get() = p.getInt("n_tahajjud_off", 0)
        set(v) = p.edit().putInt("n_tahajjud_off", v.coerceIn(0, 120)).apply()
    var jumuahReminder: Int
        get() = p.getInt("n_jumuah", 45)
        set(v) = p.edit().putInt("n_jumuah", v.coerceIn(0, 120)).apply()
    var kahfReminder: Boolean
        get() = p.getBoolean("n_kahf", true)
        set(v) = p.edit().putBoolean("n_kahf", v).apply()

    var travelMode: Boolean
        get() = p.getBoolean("travel", false)
        set(v) = p.edit().putBoolean("travel", v).apply()
    var setupDone: Boolean
        get() = p.getBoolean("setup_done", false) || p.contains("method") || p.contains("place")
        set(v) = p.edit().putBoolean("setup_done", v).apply()

    /** Every setting as JSON, for backup. */
    fun export(): String {
        val o = org.json.JSONObject()
        for ((k, v) in p.all) if (!k.startsWith("wx") && k != "n_saved_ringer") o.put(k, v)
        o.put("_app", "salah-widget"); o.put("_v", 1)
        return o.toString(2)
    }

    /** Restores a backup. Returns false if it is not one of ours. */
    fun importJson(json: String): Boolean {
        val o = runCatching { org.json.JSONObject(json) }.getOrNull() ?: return false
        if (o.optString("_app") != "salah-widget") return false
        val e = p.edit()
        for (k in o.keys()) {
            if (k.startsWith("_")) continue
            when (val v = o.get(k)) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Double -> e.putFloat(k, v.toFloat())
                is String -> e.putString(k, v)
            }
        }
        e.apply(); return true
    }

    /** 0 follow the phone, 1 12-hour, 2 24-hour. */
    var timeFormat: Int
        get() = p.getInt("time_fmt", 0)
        set(v) = p.edit().putInt("time_fmt", v).apply()
    fun is24(context: Context): Boolean = when (timeFormat) { 1 -> false; 2 -> true; else -> android.text.format.DateFormat.is24HourFormat(context) }

    var theme: Int
        // "theme2": Night navy became the default and the first theme, so earlier choices start fresh
        get() = p.getInt("theme2", 0).let {
            // Smoked Glass is for widgets only now. An app that had it goes to Starry Skies; widgets that followed
            // the app keep Smoked Glass as their own theme.
            if (it == THEME_GLASS) {
                p.edit().putInt("theme2", 0).apply { if (!p.contains("wtheme") || p.getInt("wtheme", -1) == -1) putInt("wtheme", THEME_GLASS) }.apply()
                return 0
            }
            if (it == THEME_CLEAR || it !in THEME_NAMES.indices) 0 else it
        }
        set(v) = p.edit().putInt("theme2", v).apply()

    var forecastModel: Int
        get() = p.getInt("model", 0).coerceIn(0, MODEL_KEYS.size - 1)
        set(v) = p.edit().putInt("model", v).apply()

    /** The extra times shown in the widget row: at most MAX_EXTRAS, in day order. */
    fun shownExtras(): List<String> = EXTRA_KEYS.filter { shows(it) && (it != "maghribend" || ishaFixed) }.take(MAX_EXTRAS)

    var hanafiAsr: Boolean
        get() = p.getBoolean("hanafi", false)
        set(v) = p.edit().putBoolean("hanafi", v).apply()

    /** Optional view: Isha's time ends at midnight. Off by default. */
    var ishaEndsMidnight: Boolean
        get() = p.getBoolean("isha_midnight", false)
        set(v) = p.edit().putBoolean("isha_midnight", v).apply()

    var duhaMinutes: Int
        get() = p.getInt("duha", 15)
        set(v) = p.edit().putInt("duha", v.coerceIn(5, 60)).apply()

    fun adjust(key: String): Int = p.getInt("adj_$key", 0)
    fun setAdjust(key: String, v: Int) = p.edit().putInt("adj_$key", v.coerceIn(-30, 30)).apply()

    fun iqama(key: String): Int = p.getInt("iq_$key", DEFAULT_IQAMA[key] ?: 15)
    fun setIqama(key: String, v: Int) = p.edit().putInt("iq_$key", v.coerceIn(0, 60)).apply()

    var place: String
        get() = p.getString("place", "Madinah")!!
        set(v) = p.edit().putString("place", v).apply()
    var lat: Double
        get() = p.getFloat("lat", 24.4672f).toDouble()
        set(v) = p.edit().putFloat("lat", v.toFloat()).apply()
    var lng: Double
        get() = p.getFloat("lng", 39.6111f).toDouble()
        set(v) = p.edit().putFloat("lng", v.toFloat()).apply()

    /** 0 single bar, 1 stages */
    var timeline: Int
        get() = p.getInt(rk("timeline"), 0)
        set(v) = p.edit().putInt(wk("timeline"), v).apply()
    /** Clock: 0 S, 1 M, 2 L, 3 XL. Earlier versions kept 0 M, 1 L, 2 XL under "clock". */
    var clockSize: Int
        // S, M, L with M as the default. Sizes moved down a step: an earlier choice keeps its look (old M is now L).
        get() = (if (p.contains(rk("clock4"))) p.getInt(rk("clock4"), 1)
            else if (p.contains(rk("clock3"))) p.getInt(rk("clock3"), 1) + 1
            else 1).coerceIn(0, 2)
        set(v) = p.edit().putInt(wk("clock4"), v.coerceIn(0, 2)).apply()
    /** Text: 0 S, 1 M, 2 L, 3 XL. Earlier versions kept 0 S, 1 M, 2 L under "text". */
    var textSize: Int
        // Small, Medium (default), Large
        get() = if (p.contains(rk("text3"))) p.getInt(rk("text3"), 1) else if (p.contains(rk("text2"))) p.getInt(rk("text2"), 1).coerceAtMost(2) else 1
        set(v) = p.edit().putInt(wk("text3"), v.coerceIn(0, 2)).apply()
    /** 0 clear, 1 tinted */
    var background: Int
        get() = p.getInt(rk("bg"), 0)
        set(v) = p.edit().putInt(wk("bg"), v).apply()
    /** Optional points: sunrise, duha, midnight, lastthird. Shown unless turned off. */
    fun shows(key: String): Boolean = p.getBoolean(rk("show_$key"), key == "sunrise" || key == "lastthird")
    fun setShows(key: String, v: Boolean) = p.edit().putBoolean(wk("show_$key"), v).apply()

    /** Fasting box: 0 Ramadan only, 1 always, 2 off. */
    var fastingMode: Int
        get() = p.getInt(rk("fasting2"), 0).coerceIn(0, 2)
        set(v) = p.edit().putInt(wk("fasting2"), v.coerceIn(0, 2)).apply()
    /** Whether the fasting box shows today. */
    fun showFastingOn(epochDay: Long): Boolean = when (fastingMode) {
        1 -> true
        0 -> runCatching { PrayerCalc.hijri(epochDay, this).second == 8 }.getOrDefault(false) // Ramadan
        else -> false
    }

    var font: Int
        get() = p.getInt(rk("font"), 0).coerceIn(0, FONT_NAMES.size - 1)
        set(v) = p.edit().putInt(wk("font"), v).apply()

    /** Shade behind the row of times and behind the bar, 0 to 100 %. Moving one makes the look Custom. */
    var stripShade: Int
        get() = if (look == LOOK_CUSTOM) p.getInt(rk("shade_strip"), 18) else LOOKS[look][2]
        set(v) { toCustom(); p.edit().putInt(wk("shade_strip"), v.coerceIn(0, 100)).apply() }
    var barShade: Int
        get() = if (look == LOOK_CUSTOM) p.getInt(rk("shade_bar"), 84) else LOOKS[look][3]
        set(v) { toCustom(); p.edit().putInt(wk("shade_bar"), v.coerceIn(0, 100)).apply() }
    var celsius: Boolean
        get() = p.getBoolean("celsius", true)
        set(v) = p.edit().putBoolean("celsius", v).apply()

    var nextColor: Int
        get() = p.getInt("col_next", DEFAULT_NEXT_COLOR)
        set(v) = p.edit().putInt("col_next", v).apply()
    var iqamaColor: Int
        // part of the theme now: each theme has its own iqama colour
        get() = palette(widgetThemeResolved).iqama
        set(v) {}

    // Weather saved from the last fetch
    var wxAt: Long
        get() = p.getLong("wx_at", 0L)
        set(v) = p.edit().putLong("wx_at", v).apply()
    var wxJson: String
        get() = p.getString("wx_json", "")!!
        set(v) = p.edit().putString("wx_json", v).apply()

    fun clockSp(): Float = when (clockSize) { 0 -> 54f; 2 -> 76f; else -> 64f }
    fun textScale(): Float = when (textSize) { 0 -> 0.78f; 2 -> 1f; else -> 0.88f }

    /**
     * The widget's look follows its theme: the picture themes are solid, Clear has no box, and Smoked Glass
     * is a see-through box, adjustable (Custom, the four sliders) from its Adjust page.
     */
    var look: Int
        get() = when (widgetThemeResolved) {
            THEME_CLEAR -> LOOK_CLEAR
            THEME_GLASS -> p.getInt(rk("look"), LOOK_GLASS).let { if (it == LOOK_CUSTOM) LOOK_CUSTOM else LOOK_GLASS }
            else -> LOOK_SOLID
        }
        set(v) = p.edit().putInt(wk("look"), v.coerceIn(0, LOOK_CUSTOM)).apply()
    /** Moving a slider: keep what shows now as the starting point, then switch to Custom. */
    private fun toCustom() {
        if (look == LOOK_CUSTOM) return
        val now = LOOKS[look]
        p.edit().putInt(wk("op_bg"), now[0]).putInt(wk("op_top"), now[1]).putInt(wk("shade_strip"), now[2]).putInt(wk("shade_bar"), now[3])
            .putInt(wk("look"), LOOK_CUSTOM).apply()
    }

    /** Widget backgrounds, 0 (see-through) to 100 (solid): the whole widget, then each section. */
    var bgOpacity: Int
        get() = if (look == LOOK_CUSTOM) p.getInt(rk("op_bg"), 85) else LOOKS[look][0]
        set(v) { toCustom(); p.edit().putInt(wk("op_bg"), v.coerceIn(0, 100)).apply() }
    var topOpacity: Int
        get() = if (look == LOOK_CUSTOM) p.getInt(rk("op_top"), 0) else LOOKS[look][1]
        set(v) { toCustom(); p.edit().putInt(wk("op_top"), v.coerceIn(0, 100)).apply() }
    /** A faint shade behind the next prayer and the bar when their sections are see-through. */
    var keepReadable: Boolean
        get() = p.getBoolean(rk("readable"), true)
        set(v) = p.edit().putBoolean(wk("readable"), v).apply()
    /** Below the clock: false = times row then bar, true = bar then times row. */
    var barFirst: Boolean
        get() = p.getBoolean(rk("bar_first"), false)
        set(v) = p.edit().putBoolean(wk("bar_first"), v).apply()

    /** After Maghrib, the bar (and the ring) count to: 0 the end of Maghrib (Shafaq), 1 Isha. */
    var afterMaghrib: Int
        get() = p.getInt(rk("after_maghrib"), 0).coerceIn(0, 1)
        set(v) = p.edit().putInt(wk("after_maghrib"), v).apply()

    /** 4x2: the two sections, top and bottom. 0 clock and weather, 1 times row, 2 prayer bar. */
    var twoTop: Int
        get() = p.getInt(rk("two_top"), 0).coerceIn(0, 2)
        set(v) = p.edit().putInt(wk("two_top"), v).apply()
    var twoBottom: Int
        get() = p.getInt(rk("two_bottom"), 2).coerceIn(1, 2)
        set(v) = p.edit().putInt(wk("two_bottom"), v).apply()
    /** 4x1: 1 times row, 2 prayer bar. */
    var oneShows: Int
        get() = p.getInt(rk("one_shows"), 2).coerceIn(1, 2)
        set(v) = p.edit().putInt(wk("one_shows"), v).apply()
    /** 1x1 ring counts to: 0 the next prayer, 1 the next time of any kind, 2 iftar or suhoor. */
    var ringTarget: Int
        get() = p.getInt(rk("ring_target2"), when (p.getInt(rk("ring_target"), 0)) { 0 -> 0; 4 -> 2; else -> 1 }).coerceIn(0, 2)
        set(v) = p.edit().putInt(wk("ring_target2"), v).apply()
    /** 1x1 Hijri date in Arabic. */
    /** The month widget's main calendar: false Hijri, true Gregorian (switched on the widget itself). */
    var monthGreg: Boolean
        get() = p.getBoolean(rk("month_greg"), false)
        set(v) = p.edit().putBoolean(wk("month_greg"), v).apply()
    /** Show the forbidden times to pray (sunrise, zenith, before sunset) in the app. */
    var showForbidden: Boolean
        get() = p.getBoolean("show_forbidden", true)
        set(v) = p.edit().putBoolean("show_forbidden", v).apply()

    /** Months away from the current one on the month widget (its arrows); 0 is this month. */
    var monthOffset: Int
        get() = p.getInt(rk("month_step"), 0)
        set(v) = p.edit().putInt(wk("month_step"), v.coerceIn(-24, 24)).apply()
    var hijriArabic: Boolean
        get() = p.getBoolean(rk("hijri_ar"), false)
        set(v) = p.edit().putBoolean(wk("hijri_ar"), v).apply()
    /** For screenshots: the kind of widget a made-up widget id stands for. */
    var qaKind: Int
        get() = p.getInt(rk("qa_kind"), 0)
        set(v) = p.edit().putInt(wk("qa_kind"), v).apply()

    /** The Hijri date turns over at Maghrib, as the Islamic day begins at sunset. */
    var hijriAtMaghrib: Boolean
        get() = p.getBoolean("hijri_maghrib", false)
        set(v) = p.edit().putBoolean("hijri_maghrib", v).apply()

    /** Per salah: minutes before the adhan for a reminder; 0 is off. */
    fun beforeAdhan(key: String): Int = p.getInt("n_before_$key", 0)
    fun setBeforeAdhan(key: String, v: Int) = p.edit().putInt("n_before_$key", v.coerceIn(0, 60)).apply()
    /** The adhan recording: 0 the phone's alarm sound (until recordings are added). */
    var adhanVoice: Int
        get() = p.getInt("adhan_voice", 0)
        set(v) = p.edit().putInt("adhan_voice", v).apply()
    /** The dua after the adhan, in the adhan notification. */
    var adhanDua: Boolean
        get() = p.getBoolean("adhan_dua", true)
        set(v) = p.edit().putBoolean("adhan_dua", v).apply()

    /** The madhhab the Sunnah tab follows: 0 Ḥanafī, 1 Shāfiʿī, 2 Mālikī, 3 Ḥanbalī. */
    var madhhab: Int
        get() = p.getInt("madhhab", MADHHAB_SHAFII).coerceIn(0, 3)
        set(v) = p.edit().putInt("madhhab", v.coerceIn(0, 3)).apply()
    /** A manual correction to the compass, set by facing a known qibla, in degrees. */
    var qiblaOffset: Float
        get() = p.getFloat("qibla_offset", 0f)
        set(v) = p.edit().putFloat("qibla_offset", v).apply()
    var qiblaCalibrated: Boolean
        get() = p.getBoolean("qibla_calibrated", false)
        set(v) = p.edit().putBoolean("qibla_calibrated", v).apply()
    /** Where the alignment was set: it applies only near there. */
    var qiblaAlignLat: Double
        get() = java.lang.Double.longBitsToDouble(p.getLong("qibla_align_lat", 0L))
        set(v) = p.edit().putLong("qibla_align_lat", java.lang.Double.doubleToRawLongBits(v)).apply()
    var qiblaAlignLng: Double
        get() = java.lang.Double.longBitsToDouble(p.getLong("qibla_align_lng", 0L))
        set(v) = p.edit().putLong("qibla_align_lng", java.lang.Double.doubleToRawLongBits(v)).apply()
    /** A short buzz when the camera view faces the Qibla. */
    var qiblaBuzz: Boolean
        get() = p.getBoolean("qibla_buzz", true)
        set(v) = p.edit().putBoolean("qibla_buzz", v).apply()
    /** The day's duʿāʾ as a notification when Ḍuḥā begins. */
    var duaNotify: Boolean
        get() = p.getBoolean("n_dua", true)
        set(v) = p.edit().putBoolean("n_dua", v).apply()
    /** The prayer day the day's duʿāʾ was chosen for, and which one. */
    var duaDay: Long
        get() = p.getLong("dua_day", Long.MIN_VALUE)
        set(v) = p.edit().putLong("dua_day", v).apply()
    var duaId: String
        get() = p.getString("dua_id", "") ?: ""
        set(v) = p.edit().putString("dua_id", v).apply()
    /** What is left of a set's cycle, so no duʿāʾ repeats until all have been shown. */
    fun duaDeck(set: String): List<String> = (p.getString("dua_deck_$set", "") ?: "").split(',').filter { it.isNotEmpty() }
    fun setDuaDeck(set: String, ids: List<String>) = p.edit().putString("dua_deck_$set", ids.joinToString(",")).apply()

    companion object Looks {
        const val LOOK_CLEAR = 0
        const val LOOK_GLASS = 1
        const val LOOK_SOLID = 2
        const val LOOK_CUSTOM = 3
        val LOOK_NAMES = listOf("Clear", "Glass", "Solid", "Custom")
        /** whole widget, clock and weather, times row, prayer bar */
        val LOOKS = listOf(intArrayOf(0, 0, 0, 0), intArrayOf(55, 0, 15, 25), intArrayOf(100, 0, 0, 0)) // Solid: the box is already behind everything, so no section boxes
    }
}
