package com.mishkat.salahwidget

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import org.json.JSONObject
import java.util.Locale

/**
 * Finding any town or city in the world by typing its name.
 * Search uses Open-Meteo's free place search (GeoNames data): name, region, country, position and time zone.
 */
object PlaceSearch {
    fun search(query: String): List<City>? {
        val body = Weather.get("https://geocoding-api.open-meteo.com/v1/search?count=12&language=en&format=json&name=" + Uri.encode(query.trim()))
            ?: return null
        return runCatching {
            val a = JSONObject(body).optJSONArray("results") ?: return emptyList()
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                val region = listOf(o.optString("admin1"), o.optString("country")).filter { s -> s.isNotBlank() }.distinct().joinToString(", ")
                City(o.getString("name"), o.getDouble("latitude"), o.getDouble("longitude"), region, o.optString("timezone"))
            }
        }.getOrNull()
    }
}

/**
 * The place picker used in first-run setup and in Settings: a search field, then results as you type,
 * then recent places. [onPicked] runs after the place is saved.
 */
class PlacePicker(private val a: Activity, private val ui: Ui, private val onPicked: () -> Unit, private val onHere: () -> Unit) {
    private val prefs = ui.prefs
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var asked = 0
    private lateinit var results: LinearLayout
    private lateinit var status: android.widget.TextView

    fun build(col: LinearLayout) {
        val field = EditText(a).apply {
            hint = "Search for a city or town"
            textSize = Tok.BODY
            setTextColor(ui.p.text); setHintTextColor(ui.p.muted)
            background = ui.round(ui.p.card, Tok.RADIUS)
            setPadding(ui.px(Tok.PAD + 2), 0, ui.px(Tok.PAD), 0)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { queue(s?.toString() ?: "") }
            })
        }
        col.addView(field, ui.lp(android.view.ViewGroup.LayoutParams.MATCH_PARENT, ui.px(Tok.ROW)))
        status = ui.text("", Tok.CAPTION, ui.p.muted, lines = 2).apply { setPadding(ui.px(4), ui.px(8), ui.px(4), 0); visibility = android.view.View.GONE }
        col.addView(status, ui.lp())
        results = ui.vertical()
        col.addView(results, ui.lp().apply { topMargin = ui.px(Tok.GAP) })

        val here = ui.card(col, Tok.GAP)
        ui.navRow(here, "Use phone location", if (prefs.zoneId.isEmpty() && prefs.place !in prefs.recent().map { it.name }) "\u2713" else "") { onHere() }
        val recent = prefs.recent().ifEmpty { CITIES.take(3).map { City(it.name, it.lat, it.lng, "Saudi Arabia", "Asia/Riyadh") } }
        ui.section(col, if (prefs.recent().isEmpty()) "Suggested" else "Recent")
        val r = ui.card(col)
        for (c in recent) ui.choiceRow(r, c.name, c.name == prefs.place && c.lat.toFloat() == prefs.lat.toFloat(), c.region.ifEmpty { null }) { pick(c) }
    }

    private fun pick(c: City) {
        prefs.setPlace(c)
        Alerts.schedule(a.applicationContext)
        SalahWidgetProvider.refreshAll(a)
        onPicked()
    }

    private fun queue(q: String) {
        pending?.let { handler.removeCallbacks(it) }
        if (q.trim().length < 2) { results.removeAllViews(); status.visibility = android.view.View.GONE; return }
        val run = Runnable { run(q) }
        pending = run
        handler.postDelayed(run, 350)
    }

    private fun run(q: String) {
        val ticket = ++asked
        Thread {
            val found = PlaceSearch.search(q)
            a.runOnUiThread {
                if (ticket != asked || a.isFinishing) return@runOnUiThread
                results.removeAllViews()
                when {
                    found == null -> show("Couldn't search. Check the connection.")
                    found.isEmpty() -> show("No place called \u201C${q.trim()}\u201D")
                    else -> {
                        status.visibility = android.view.View.GONE
                        val card = ui.card(results)
                        for (c in found) ui.navRow(card, c.name, caption = c.region.ifEmpty { null }) { pick(c) }
                    }
                }
            }
        }.start()
    }

    private fun show(s: String) { status.text = s; status.visibility = android.view.View.VISIBLE }
}

/** Phone location: last known position, the city name for it, and travel mode. */
object Here {
    fun granted(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun always(c: Context) = granted(c) && (Build.VERSION.SDK_INT < 29 ||
        c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED)

    fun last(c: Context): Location? {
        if (!granted(c)) return null
        val lm = c.getSystemService(LocationManager::class.java)
        return runCatching {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        }.getOrNull()
    }

    /** Saves the position, then names it (off the main thread) and redraws. */
    fun use(c: Context, loc: Location, done: (() -> Unit)? = null) {
        val app = c.applicationContext
        Prefs(app).setHere(loc.latitude, loc.longitude)
        Thread {
            @Suppress("DEPRECATION")
            val name = runCatching {
                Geocoder(app, Locale.ENGLISH).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
            }.getOrNull()
            if (name != null) Prefs(app).place = name
            Handler(Looper.getMainLooper()).post {
                SalahWidgetProvider.refreshAll(app); Alerts.schedule(app); done?.invoke()
            }
        }.start()
    }

    /**
     * Travel mode: if the phone is more than 25 km from the saved place, move there.
     * From the widget (no app open) this needs "Allow all the time". At most every 30 minutes.
     */
    fun travel(c: Context, background: Boolean, done: (() -> Unit)? = null): Boolean {
        val prefs = Prefs(c)
        if (!prefs.travelMode) return false
        if (background && !always(c)) return false
        val now = System.currentTimeMillis()
        if (background && now - prefs.travelCheckedAt < 30 * 60_000L) return false
        prefs.travelCheckedAt = now
        val loc = last(c) ?: return false
        val d = FloatArray(1)
        Location.distanceBetween(prefs.lat, prefs.lng, loc.latitude, loc.longitude, d)
        if (d[0] < 25_000) return false
        use(c, loc, done)
        return true
    }
}
