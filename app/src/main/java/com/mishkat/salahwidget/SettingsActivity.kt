package com.mishkat.salahwidget

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var list: LinearLayout
    private var d = 1f

    private val bgColor = Color.rgb(22, 24, 28)
    private val cardColor = Color.rgb(34, 37, 43)
    private val accent = 0xFFF6DF94.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        d = resources.displayMetrics.density
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::list.isInitialized) render()
    }

    override fun onPause() {
        super.onPause()
        SalahWidgetProvider.refreshAll(this)
        val app = applicationContext
        if (Weather.stale(prefs, System.currentTimeMillis())) Thread { SalahWidgetProvider.fetchWeather(app, Prefs(app)) }.start()
    }

    private fun px(v: Int) = (v * d).toInt()

    private fun render() {
        val scroll = ScrollView(this).apply { setBackgroundColor(bgColor) }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(12), px(16), px(12), px(32)) }
        scroll.addView(list)
        setContentView(scroll)

        list.addView(TextView(this).apply {
            text = "Salah Widget"; textSize = 26f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(px(6), px(8), px(6), px(4))
        })
        list.addView(TextView(this).apply {
            text = "Add the widget from your home screen: long-press an empty space, tap Widgets, find Salah Widget. It comes in 3, 4 and 5 columns wide. Changes here apply when you leave this screen."
            textSize = 13f; setTextColor(Color.rgb(156, 161, 169)); setPadding(px(6), 0, px(6), px(8))
        })

        // Location
        card("Location") { c ->
            c.addView(row("City", prefs.place) {
                val names = CITIES.map { it.name }.toTypedArray()
                AlertDialog.Builder(this).setTitle("City").setItems(names) { _, i ->
                    val city = CITIES[i]
                    prefs.place = city.name; prefs.lat = city.lat; prefs.lng = city.lng; prefs.wxAt = 0L
                    render()
                }.show()
            })
            c.addView(row("Use phone location", "") { usePhoneLocation() })
            c.addView(choice("Temperature", listOf("°C", "°F"), if (prefs.celsius) 0 else 1) { prefs.celsius = it == 0; prefs.wxAt = 0L })
        }

        // Calculation
        card("Calculation") { c ->
            c.addView(row("Method", prefs.method.label) {
                val m = Method.values()
                AlertDialog.Builder(this).setTitle("Calculation method").setItems(m.map { it.label }.toTypedArray()) { _, i ->
                    prefs.method = m[i]; render()
                }.show()
            })
            c.addView(choice("Asr", listOf("Standard", "Hanafi"), if (prefs.hanafiAsr) 1 else 0) { prefs.hanafiAsr = it == 1 }
                .also { addNote(it, "Standard: Shafi'i, Maliki, Hanbali") })
            c.addView(stepper("Duha after sunrise", prefs.duhaMinutes, 5, 60, " min") { prefs.duhaMinutes = it })
            c.addView(android.widget.CheckBox(this).apply {
                text = "Isha ends at midnight (optional view)\nThe bar runs Isha to Midnight, then Midnight to Fajr"
                textSize = 15f; setTextColor(Color.rgb(236, 238, 241)); isChecked = prefs.ishaEndsMidnight
                setPadding(px(6), px(8), 0, px(8))
                setOnCheckedChangeListener { _, on -> prefs.ishaEndsMidnight = on }
            })
        }

        // Fine-tune each time
        card("Adjust times (minutes)") { c ->
            for ((k, n) in listOf("fajr" to "Fajr", "sunrise" to "Sunrise", "dhuhr" to "Dhuhr", "asr" to "Asr", "maghrib" to "Maghrib", "isha" to "Isha")) {
                c.addView(stepper(n, prefs.adjust(k), -30, 30, " min", signed = true) { prefs.setAdjust(k, it) })
            }
        }

        // Iqama
        card("Iqama after adhan") { c ->
            for (k in SALAH_KEYS) c.addView(stepper(SALAH_NAMES.getValue(k), prefs.iqama(k), 0, 60, " min") { prefs.setIqama(k, it) })
        }

        // Which extra times to show
        card("Show in the times row") { c ->
            for ((k, n) in listOf("sunrise" to "Sunrise", "duha" to "Duha", "midnight" to "Midnight (½ night)", "lastthird" to "Last third of the night")) {
                c.addView(android.widget.CheckBox(this).apply {
                    text = n; textSize = 15f; setTextColor(Color.rgb(236, 238, 241)); isChecked = prefs.shows(k)
                    setPadding(px(6), px(8), 0, px(8))
                    setOnCheckedChangeListener { _, on -> prefs.setShows(k, on) }
                })
            }
        }

        card("Fasting") { c ->
            c.addView(android.widget.CheckBox(this).apply {
                text = "Show the next suhoor or iftar time beside the bar"; textSize = 15f; setTextColor(Color.rgb(236, 238, 241)); isChecked = prefs.showFasting
                setPadding(px(6), px(8), 0, px(8))
                setOnCheckedChangeListener { _, on -> prefs.showFasting = on }
            })
        }

        // Widget look
        card("Widget") { c ->
            c.addView(choice("Timeline", listOf("Single bar", "Stages"), prefs.timeline) { prefs.timeline = it })
            c.addView(row("Font", FONT_NAMES[prefs.font]) {
                AlertDialog.Builder(this).setTitle("Font").setItems(FONT_NAMES.toTypedArray()) { _, i -> prefs.font = i; render() }.show()
            })
            c.addView(choice("Clock size", listOf("S", "M", "L", "XL"), prefs.clockSize) { prefs.clockSize = it })
            c.addView(choice("Text size", listOf("S", "M", "L", "XL"), prefs.textSize) { prefs.textSize = it })
            c.addView(choice("Background", listOf("Clear", "Tinted"), prefs.background) { prefs.background = it })
            c.addView(slider("Times row shade", prefs.stripShade) { prefs.stripShade = it })
            c.addView(slider("Bar shade", prefs.barShade) { prefs.barShade = it })
            c.addView(colorRow("Iqama colour", prefs.iqamaColor) { prefs.iqamaColor = it })
        }

        // Battery: let the widget update on time
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            list.addView(Button(this).apply {
                text = "Keep the widget on time (battery setting)"
                setOnClickListener {
                    runCatching {
                        startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName")))
                    }
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(12) })
        }

        list.addView(Button(this).apply {
            text = "Refresh widget now"
            setOnClickListener {
                SalahWidgetProvider.refreshAll(this@SettingsActivity)
                val app = applicationContext
                Thread { SalahWidgetProvider.fetchWeather(app, Prefs(app)) }.start()
                Toast.makeText(this@SettingsActivity, "Updating", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(12) })

        val count = SalahWidgetProvider.placedCount(applicationContext)
        list.addView(TextView(this).apply {
            text = if (count == 0) "No widget placed yet." else "Widgets placed: $count"
            textSize = 12f; setTextColor(Color.rgb(156, 161, 169)); gravity = Gravity.CENTER; setPadding(0, px(12), 0, 0)
        })
    }

    private fun card(title: String, fill: (LinearLayout) -> Unit) {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(cardColor); cornerRadius = 16 * d }
            setPadding(px(16), px(10), px(16), px(10))
        }
        c.addView(TextView(this).apply { text = title; textSize = 13f; setTextColor(accent); setTypeface(typeface, Typeface.BOLD); setPadding(0, px(4), 0, px(4)) })
        fill(c)
        list.addView(c, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(10) })
    }

    private fun line(label: String): Pair<LinearLayout, TextView> {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(10), 0, px(10)) }
        val l = TextView(this).apply { text = label; textSize = 15f; setTextColor(Color.rgb(236, 238, 241)) }
        r.addView(l, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return r to l
    }

    private fun addNote(rowView: View, note: String) {
        val r = rowView as LinearLayout
        val label = r.getChildAt(0) as TextView
        label.text = "${label.text}\n$note"
        label.textSize = 15f
    }

    private fun row(label: String, value: String, onClick: () -> Unit): View {
        val (r, _) = line(label)
        r.addView(TextView(this).apply { text = if (value.isEmpty()) "›" else "$value  ›"; textSize = 15f; setTextColor(Color.rgb(201, 204, 210)) })
        r.setOnClickListener { onClick() }
        return r
    }

    private fun choice(label: String, options: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val (r, _) = line(label)
        val group = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(bgColor); cornerRadius = 10 * d }
            setPadding(px(3), px(3), px(3), px(3))
        }
        val views = mutableListOf<TextView>()
        fun paint(sel: Int) = views.forEachIndexed { i, t ->
            t.background = if (i == sel) GradientDrawable().apply { setColor(Color.rgb(58, 63, 71)); cornerRadius = 8 * d } else null
            t.setTextColor(if (i == sel) Color.WHITE else Color.rgb(156, 161, 169))
        }
        options.forEachIndexed { i, o ->
            val t = TextView(this).apply {
                text = o; textSize = 13f; setPadding(px(10), px(6), px(10), px(6))
                setOnClickListener { onPick(i); paint(i) }
            }
            views.add(t); group.addView(t)
        }
        paint(selected)
        r.addView(group)
        return r
    }

    private fun stepper(label: String, start: Int, min: Int, max: Int, unit: String, signed: Boolean = false, step: Int = 1, onSet: (Int) -> Unit): View {
        val (r, _) = line(label)
        var value = start
        val shown = TextView(this).apply { textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; minWidth = px(64) }
        fun show() { shown.text = (if (signed && value > 0) "+" else "") + value + unit }
        fun btn(sym: String, delta: Int) = TextView(this).apply {
            text = sym; textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.rgb(48, 52, 59)) }
            setOnClickListener { value = (value + delta).coerceIn(min, max); onSet(value); show() }
        }
        show()
        r.addView(btn("−", -step), LinearLayout.LayoutParams(px(36), px(36)))
        r.addView(shown)
        r.addView(btn("+", step), LinearLayout.LayoutParams(px(36), px(36)))
        return r
    }

    /** 0 to 100 % in steps of 1, with the value shown beside it. */
    private fun slider(label: String, start: Int, onSet: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, px(8), 0, px(4)) }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(TextView(this).apply { text = label; textSize = 15f; setTextColor(Color.rgb(236, 238, 241)) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val shown = TextView(this).apply { text = "$start%"; textSize = 15f; setTextColor(Color.WHITE) }
        head.addView(shown)
        box.addView(head)
        box.addView(android.widget.SeekBar(this).apply {
            max = 100; progress = start
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar, v: Int, fromUser: Boolean) { shown.text = "$v%"; onSet(v) }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar) {}
            })
        })
        return box
    }

    private fun colorRow(label: String, start: Int, onPick: (Int) -> Unit): View {
        val (r, _) = line(label)
        val dot = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(start); setStroke(px(1), Color.GRAY) } }
        r.addView(dot, LinearLayout.LayoutParams(px(30), px(30)))
        r.setOnClickListener {
            ColorPicker.show(this, label, Prefs(this).let { if (label.startsWith("Iqama")) it.iqamaColor else it.nextColor }) { c ->
                onPick(c)
                (dot.background as GradientDrawable).setColor(c)
            }
        }
        return r
    }

    private fun usePhoneLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 7)
            return
        }
        val lm = getSystemService(LocationManager::class.java)
        val loc = runCatching {
            lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
        }.getOrNull()
        if (loc == null) {
            Toast.makeText(this, "No location yet. Open Maps once, then try again.", Toast.LENGTH_LONG).show()
            return
        }
        prefs.lat = loc.latitude; prefs.lng = loc.longitude; prefs.place = "My location"; prefs.wxAt = 0L
        render()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) usePhoneLocation()
    }
}
