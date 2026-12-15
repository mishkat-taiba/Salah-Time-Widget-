package com.mishkat.salahwidget

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class WeatherNow(val temp: Double, val code: Int, val day: Boolean, val hi: Double, val lo: Double)

object Weather {
    private const val MAX_AGE = 30 * 60_000L

    fun word(c: Int): String = when {
        c == 0 -> "Clear"
        c == 1 -> "Mostly clear"
        c == 2 -> "Partly cloudy"
        c == 3 -> "Overcast"
        c <= 48 -> "Fog"
        c <= 57 -> "Drizzle"
        c <= 67 -> "Rain"
        c <= 77 -> "Snow"
        c <= 82 -> "Showers"
        c <= 86 -> "Snow showers"
        else -> "Thunderstorm"
    }

    fun saved(prefs: Prefs): WeatherNow? = runCatching {
        if (prefs.wxJson.isEmpty()) return null
        val o = JSONObject(prefs.wxJson)
        WeatherNow(o.getDouble("t"), o.getInt("c"), o.getBoolean("d"), o.getDouble("h"), o.getDouble("l"))
    }.getOrNull()

    fun stale(prefs: Prefs, now: Long) = now - prefs.wxAt > MAX_AGE

    /** Network call: run off the main thread. */
    fun fetch(prefs: Prefs) {
        val unit = if (prefs.celsius) "celsius" else "fahrenheit"
        val url = URL(
            String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=auto&temperature_unit=%s",
                prefs.lat, prefs.lng, unit)
        )
        val con = url.openConnection() as HttpURLConnection
        con.connectTimeout = 8000
        con.readTimeout = 8000
        try {
            if (con.responseCode != 200) return
            val body = con.inputStream.bufferedReader().use { it.readText() }
            val o = JSONObject(body)
            val cur = o.getJSONObject("current")
            val daily = o.getJSONObject("daily")
            val out = JSONObject()
                .put("t", cur.getDouble("temperature_2m"))
                .put("c", cur.getInt("weather_code"))
                .put("d", cur.getInt("is_day") == 1)
                .put("h", daily.getJSONArray("temperature_2m_max").getDouble(0))
                .put("l", daily.getJSONArray("temperature_2m_min").getDouble(0))
            prefs.wxJson = out.toString()
            prefs.wxAt = System.currentTimeMillis()
        } finally {
            con.disconnect()
        }
    }
}
