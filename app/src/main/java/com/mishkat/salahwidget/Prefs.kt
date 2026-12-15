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

data class City(val name: String, val lat: Double, val lng: Double)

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

class Prefs(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("salah", Context.MODE_PRIVATE)

    var method: Method
        get() = runCatching { Method.valueOf(p.getString("method", Method.UMM_AL_QURA.name)!!) }.getOrDefault(Method.UMM_AL_QURA)
        set(v) = p.edit().putString("method", v.name).apply()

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
        get() = p.getInt("timeline", 0)
        set(v) = p.edit().putInt("timeline", v).apply()
    /** Clock: 0 S, 1 M, 2 L, 3 XL. Earlier versions kept 0 M, 1 L, 2 XL under "clock". */
    var clockSize: Int
        get() = if (p.contains("clock2")) p.getInt("clock2", 1) else when (p.getInt("clock", 1)) { 2 -> 1; else -> 0 }
        set(v) = p.edit().putInt("clock2", v).apply()
    /** Text: 0 S, 1 M, 2 L, 3 XL. Earlier versions kept 0 S, 1 M, 2 L under "text". */
    var textSize: Int
        get() = if (p.contains("text2")) p.getInt("text2", 2) else p.getInt("text", 1) + 1
        set(v) = p.edit().putInt("text2", v).apply()
    /** 0 clear, 1 tinted */
    var background: Int
        get() = p.getInt("bg", 0)
        set(v) = p.edit().putInt("bg", v).apply()
    /** Optional points: sunrise, duha, midnight, lastthird. Shown unless turned off. */
    fun shows(key: String): Boolean = p.getBoolean("show_$key", true)
    fun setShows(key: String, v: Boolean) = p.edit().putBoolean("show_$key", v).apply()

    var showFasting: Boolean
        get() = p.getBoolean("fasting", true)
        set(v) = p.edit().putBoolean("fasting", v).apply()

    var font: Int
        get() = p.getInt("font", 0).coerceIn(0, FONT_NAMES.size - 1)
        set(v) = p.edit().putInt("font", v).apply()

    /** Shade behind the row of times and behind the bar, 0 to 100 % */
    var stripShade: Int
        get() = p.getInt("shade_strip", 18)
        set(v) = p.edit().putInt("shade_strip", v.coerceIn(0, 100)).apply()
    var barShade: Int
        get() = p.getInt("shade_bar", 84)
        set(v) = p.edit().putInt("shade_bar", v.coerceIn(0, 100)).apply()
    var celsius: Boolean
        get() = p.getBoolean("celsius", true)
        set(v) = p.edit().putBoolean("celsius", v).apply()

    var nextColor: Int
        get() = p.getInt("col_next", DEFAULT_NEXT_COLOR)
        set(v) = p.edit().putInt("col_next", v).apply()
    var iqamaColor: Int
        get() = p.getInt("col_iqama", DEFAULT_IQAMA_COLOR)
        set(v) = p.edit().putInt("col_iqama", v).apply()

    // Weather saved from the last fetch
    var wxAt: Long
        get() = p.getLong("wx_at", 0L)
        set(v) = p.edit().putLong("wx_at", v).apply()
    var wxJson: String
        get() = p.getString("wx_json", "")!!
        set(v) = p.edit().putString("wx_json", v).apply()

    fun clockSp(): Float = when (clockSize) { 0 -> 64f; 2 -> 88f; 3 -> 100f; else -> 76f }
    fun textScale(): Float = when (textSize) { 0 -> 0.78f; 1 -> 0.88f; 3 -> 1.15f; else -> 1f }
}
