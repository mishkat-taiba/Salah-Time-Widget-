package com.mishkat.salahwidget

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import com.mishkat.salahwidget.Prefs.Looks.LOOK_CUSTOM
import com.mishkat.salahwidget.Prefs.Looks.LOOK_NAMES

/**
 * Settings as a short main list, each item opening its own page.
 * Order follows how people set things up: where you are, how times are worked out,
 * what happens at those times, then how it all looks.
 */
open class SettingsActivity : Activity() {
    private lateinit var ui: Ui
    private lateinit var prefs: Prefs
    private val stack = ArrayList<String>()
    /** Set when these settings belong to one widget on the home screen. */
    private var widgetId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        if (widgetId != 0) {
            // Opened from a widget (when added, or from its own settings): the widget is kept whatever happens here
            setResult(RESULT_OK, Intent().putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            stack.add("widget")
        } else stack.add(intent.getStringExtra("page") ?: "home")
        render()
    }

    override fun onPause() {
        super.onPause()
        SalahWidgetProvider.refreshAll(this)
        Alerts.schedule(applicationContext)
        val app = applicationContext
        if (Weather.stale(Prefs(app), System.currentTimeMillis())) Thread { SalahWidgetProvider.fetchWeather(app, Prefs(app)) }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.size > 1) { stack.removeAt(stack.size - 1); render() } else super.onBackPressed()
    }

    private fun open(page: String) { stack.add(page); render() }
    @Suppress("DEPRECATION")
    private fun back() { onBackPressed() }

    private fun render() {
        ui = Ui(this); prefs = ui.prefs
        ui.applyWindow()
        val root = FrameLayout(this).apply { background = ui.sky() }
        setContentView(root)
        val col = ui.scrollPage(root)
        when (stack.last()) {
            "location" -> location(col)
            "city" -> city(col)
            "prayer" -> prayer(col)
            "quick" -> quick(col)
            "fajr" -> fajr(col)
            "isha" -> isha(col)
            "finetune" -> fineTune(col)
            "iqama" -> iqama(col)
            "widget" -> widget(col)
            "font" -> font(col)
            "calendar" -> calendar(col)
            "weather" -> weather(col)
            "model" -> model(col)
            "appearance" -> appearance(col)
            "about" -> about(col)
            "notify" -> notifications(col)
            "silent" -> silent(col)
            "backup" -> backup(col)
            else -> home(col)
        }
    }

    private fun backAction(): () -> Unit = { back() }

    private fun home(col: LinearLayout) {
        ui.header(col, "Settings", backAction())
        val c = ui.card(col)
        ui.navRow(c, "Location", prefs.place) { open("location") }
        ui.navRow(c, "Prayer times", prefs.fajrAuth.label.substringBefore(" (")) { open("prayer") }
        ui.navRow(c, "Iqama", caption = SALAH_KEYS.joinToString(" · ") { prefs.iqama(it).toString() } + " min after adhan") { open("iqama") }
        ui.navRow(c, "Notifications", if (prefs.notifyOn) "On" else "Off") { open("notify") }
        ui.navRow(c, "Silent at iqama", if (prefs.silentAtIqama) "On" else "Off") { open("silent") }
        val c2 = ui.card(col, Tok.GAP)
        ui.navRow(c2, "Widgets") { open("widget") }
        ui.navRow(c2, "Calendar", if (prefs.hijriAdjust == 0) "" else "%+d days".format(prefs.hijriAdjust)) { open("calendar") }
        ui.navRow(c2, "Weather", MODEL_NAMES[prefs.forecastModel]) { open("weather") }
        ui.navRow(c2, "Appearance", THEME_NAMES[prefs.theme]) { open("appearance") }
        val c3 = ui.card(col, Tok.GAP)
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            ui.navRow(c3, "Keep the widget on time", caption = "Lets the widget update every minute") {
                runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            }
        }
        ui.navRow(c3, "Refresh widget now") {
            SalahWidgetProvider.refreshAll(this)
            val app = applicationContext
            Thread { SalahWidgetProvider.fetchWeather(app, Prefs(app)) }.start()
            Toast.makeText(this, "Updating", Toast.LENGTH_SHORT).show()
        }
        ui.navRow(c3, "Backup and timetable") { open("backup") }
        ui.navRow(c3, "About") { open("about") }
    }

    private fun location(col: LinearLayout) {
        ui.header(col, "Location", backAction())
        val c = ui.card(col)
        ui.navRow(c, "Place", prefs.place) { open("city") }
        val access = when { Here.always(this) -> "Always"; Here.granted(this) -> "While using"; else -> "Off" }
        ui.navRow(c, "Location access", access, "Travel mode from the widget needs Always") { askAlways() }
        ui.switchRow(c, "Travel mode", prefs.travelMode, "Moves to where you are when you are more than 25 km away") {
            prefs.travelMode = it; if (it) askAlways()
        }
        ui.stepRow(c, "Elevation", prefs.elevation, 0, 3000, " m", "Height above the land around you. Moves sunrise and Maghrib slightly. Usually 0", step = 50, zero = "0 m") { prefs.elevation = it }
        if (prefs.zoneId.isNotEmpty()) ui.caption(col, "Times are shown in ${prefs.place}'s local time (${prefs.zoneId}).")
    }

    private fun city(col: LinearLayout) {
        ui.header(col, "Place", backAction())
        PlacePicker(this, ui, { back() }, { usePhoneLocation() }).build(col)
    }

    /** See MainActivity.askAlways: Android only offers "Allow all the time" on a second request. */
    private fun askAlways() {
        when {
            !Here.granted(this) -> requestPermissions(
                if (android.os.Build.VERSION.SDK_INT == 29) arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 5)
            !Here.always(this) -> requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 4)
            else -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private fun prayer(col: LinearLayout) {
        ui.header(col, "Prayer times", backAction())
        val c = ui.card(col)
        ui.navRow(c, "Quick setup by madhhab", caption = "Sets Asr, Isha and Maghrib in one step") { open("quick") }
        ui.section(col, "Times")
        val c2 = ui.card(col)
        ui.navRow(c2, "Fajr begins", prefs.fajrAuth.label.substringBefore(" (")) { open("fajr") }
        ui.segRow(c2, "Asr", listOf("Standard", "Hanafi"), if (prefs.hanafiAsr) 1 else 0, "Standard: Shafi'i, Maliki, Hanbali") { prefs.hanafiAsr = it == 1 }
        ui.navRow(c2, "Isha begins", prefs.ishaLabel().substringBefore(" (")) { open("isha") }
        if (prefs.ishaFixed) {
            ui.segRow(c2, "Maghrib ends at", listOf("Red", "White"), if (prefs.maghribEndsWhite) 1 else 0, "Twilight that ends Maghrib. White: Hanafi") { prefs.maghribEndsWhite = it == 1 }
        }
        ui.section(col, "Ramadan and night")
        val c3 = ui.card(col)
        ui.switchRow(c3, "Ramadan Isha delay", prefs.ramadanDelay, "Adds time to Isha throughout Ramadan") { prefs.ramadanDelay = it; render() }
        if (prefs.ramadanDelay) ui.stepRow(c3, "Delay", prefs.ramadanDelayMinutes, 5, 90, " min", step = 5) { prefs.ramadanDelayMinutes = it }
        ui.switchRow(c3, "Isha ends at midnight", prefs.ishaEndsMidnight, "The bar runs Isha to Midnight, then to Fajr") { prefs.ishaEndsMidnight = it }
        ui.section(col, "Adjustments")
        val c4 = ui.card(col)
        ui.stepRow(c4, "Duha after sunrise", prefs.duhaMinutes, 5, 60, " min") { prefs.duhaMinutes = it }
        ui.navRow(c4, "Fine-tune times", caption = "Move any time by a few minutes") { open("finetune") }
    }

    private fun quick(col: LinearLayout) {
        ui.header(col, "Quick setup", backAction())
        val c = ui.card(col)
        ui.choiceRow(c, "Umm al-Qura (official)", false, "Asr Standard · Isha 90 min after Maghrib · Ramadan delay on") {
            prefs.hanafiAsr = false; prefs.ishaAuth = Method.UMM_AL_QURA.name; prefs.maghribEndsWhite = false; prefs.ramadanDelay = true; back()
        }
        ui.choiceRow(c, "Hanafi", false, "Asr at twice the shadow · Isha at the white twilight") {
            prefs.hanafiAsr = true; prefs.ishaAuth = ISHA_WHITE; prefs.maghribEndsWhite = true; prefs.ramadanDelay = false; back()
        }
        ui.choiceRow(c, "Shafi'i, Maliki, Hanbali", false, "Asr at equal shadow · Isha at the red twilight") {
            prefs.hanafiAsr = false; prefs.ishaAuth = ISHA_RED; prefs.maghribEndsWhite = false; prefs.ramadanDelay = false; back()
        }
        ui.caption(col, "Fajr is not changed by these. Choose it on the Prayer times page.")
    }

    private fun fajr(col: LinearLayout) {
        ui.header(col, "Fajr begins", backAction())
        ui.subtitle(col, "When true dawn starts. Times are for today in ${prefs.place}.")
        val today = PrayerCalc.today(System.currentTimeMillis())
        val c = ui.card(col)
        for (m in Method.values().sortedBy { PrayerCalc.fajrWith(today, prefs, it) ?: 0L }) {
            val t = PrayerCalc.fajrWith(today, prefs, m)?.let { Fmt.time(this, it) } ?: ""
            ui.choiceRow(c, m.label, prefs.fajrAuth == m, value = t) { prefs.fajrAuth = m; back() }
        }
        ui.caption(col, "Fajr ends at sunrise. Earlier times come from authorities that take dawn to begin when the sun is further below the horizon.")
    }

    private fun isha(col: LinearLayout) {
        ui.header(col, "Isha begins", backAction())
        ui.subtitle(col, "Times are for today in ${prefs.place}, before any Ramadan delay.")
        val today = PrayerCalc.today(System.currentTimeMillis())
        fun at(choice: String) = PrayerCalc.ishaWith(today, prefs, choice)?.let { Fmt.time(this, it) } ?: ""
        ui.section(col, "By twilight")
        val c = ui.card(col)
        ui.choiceRow(c, "Red twilight", prefs.ishaAuth == ISHA_RED, "Shafi'i, Maliki, Hanbali", at(ISHA_RED)) { prefs.ishaAuth = ISHA_RED; back() }
        ui.choiceRow(c, "White twilight (Hanafi)", prefs.ishaAuth == ISHA_WHITE, "Imam Abu Hanifa", at(ISHA_WHITE)) { prefs.ishaAuth = ISHA_WHITE; back() }
        ui.section(col, "By authority")
        val c2 = ui.card(col)
        for (m in Method.values()) {
            val note = if (m.ishaMinutes > 0) "${m.ishaMinutes} min after Maghrib. Maghrib's own time ends earlier" else null
            ui.choiceRow(c2, m.label, prefs.ishaAuth == m.name, note, at(m.name)) { prefs.ishaAuth = m.name; back() }
        }
    }

    private fun fineTune(col: LinearLayout) {
        ui.header(col, "Fine-tune times", backAction())
        val c = ui.card(col)
        for ((k, n) in listOf("fajr" to "Fajr", "sunrise" to "Sunrise", "dhuhr" to "Dhuhr", "asr" to "Asr", "maghrib" to "Maghrib", "isha" to "Isha")) {
            ui.stepRow(c, n, prefs.adjust(k), -30, 30, " min", signed = true) { prefs.setAdjust(k, it) }
        }
    }

    private fun iqama(col: LinearLayout) {
        ui.header(col, "Iqama", backAction())
        val c = ui.card(col)
        for (k in SALAH_KEYS) ui.stepRow(c, SALAH_NAMES.getValue(k), prefs.iqama(k), 0, 60, " min") { prefs.setIqama(k, it) }
        ui.caption(col, "Minutes after the adhan.")
    }

    private fun widget(col: LinearLayout) {
        if (widgetId == 0) { widgetList(col); return }
        val prefs = Prefs(this, widgetId)
        ui.header(col, "This widget", backAction())

        // Live preview of this widget, over a neutral ground so the see-through parts show
        val frame = android.widget.FrameLayout(this).apply { background = ui.round(0xFF3A4150.toInt(), 22f); setPadding(ui.px(10), ui.px(10), ui.px(10), ui.px(10)) }
        col.addView(frame, ui.lp().apply { bottomMargin = ui.px(6) })
        previewFrame = frame
        refreshPreview()
        ui.caption(col, "These settings are for this widget only.")

        ui.section(col, "Theme")
        val th = ui.card(col)
        ui.choiceRow(th, "Same as the app", prefs.widgetTheme < 0, THEME_NAMES[this.prefs.theme]) { prefs.widgetTheme = -1; render() }
        THEME_NAMES.forEachIndexed { i, n -> ui.choiceRow(th, n, prefs.widgetTheme == i) { prefs.widgetTheme = i; render() } }
        ui.caption(col, "The theme sets every colour on the widget, the iqama colour included.")

        ui.section(col, "Background")
        val bg = ui.card(col)
        ui.segRow(bg, "Look", LOOK_NAMES, prefs.look) { prefs.look = it; render() }
        if (prefs.look == LOOK_CUSTOM) {
            ui.sliderRow(bg, "Whole widget", prefs.bgOpacity) { prefs.bgOpacity = it; refreshPreview() }
            ui.sliderRow(bg, "Clock and weather", prefs.topOpacity) { prefs.topOpacity = it; refreshPreview() }
            ui.sliderRow(bg, "Times row", prefs.stripShade) { prefs.stripShade = it; refreshPreview() }
            ui.sliderRow(bg, "Prayer bar", prefs.barShade) { prefs.barShade = it; refreshPreview() }
        }
        ui.switchRow(bg, "Keep key info readable", prefs.keepReadable, "A faint shade behind the next prayer and the bar when they sit on the wallpaper") { prefs.keepReadable = it; refreshPreview() }
        ui.caption(col, when (prefs.look) {
            0 -> "Sits on your wallpaper. The text turns light or dark to suit it."
            1 -> "A see-through box, with the theme's colour and stars."
            2 -> "A solid box in the theme's colour."
            else -> "0% is fully see-through, 100% is solid. Moving a slider switches to Custom."
        })

        ui.section(col, "Layout")
        val c2 = ui.card(col)
        ui.segRow(c2, "Under the clock", listOf("Times row first", "Bar first"), if (prefs.barFirst) 1 else 0) { prefs.barFirst = it == 1; refreshPreview() }
        ui.segRow(c2, "Bar", listOf("Single", "Stages"), prefs.timeline, "Stages: split at sunrise and Duha by day, and at midnight and the last third by night") { prefs.timeline = it; refreshPreview() }
        ui.segRow(c2, "Fasting box", listOf("Ramadan", "Always", "Off"), prefs.fastingMode, "Time till iftar, or until suhoor ends") { prefs.fastingMode = it; refreshPreview() }

        ui.section(col, "Size")
        val c3 = ui.card(col)
        ui.segRow(c3, "Clock", listOf("S", "M", "L"), prefs.clockSize) { prefs.clockSize = it; refreshPreview() }
        ui.segRow(c3, "Text", listOf("S", "M", "L"), prefs.textSize) { prefs.textSize = it; refreshPreview() }
        ui.navRow(c3, "Font", FONT_NAMES[prefs.font]) { open("font") }

        ui.section(col, "Extra times in the row")
        val c = ui.card(col)
        val names = mapOf("sunrise" to "Sunrise", "duha" to "Duha", "maghribend" to "Maghrib ends (Shafaq)", "midnight" to "Midnight", "lastthird" to "Last third")
        val keys = EXTRA_KEYS.filter { it != "maghribend" || prefs.ishaFixed }
        val chosen = keys.count { prefs.shows(it) }
        for (k in keys) {
            val on = prefs.shows(k)
            ui.switchRow(c, names.getValue(k), on, enabled = on || chosen < MAX_EXTRAS) { v -> prefs.setShows(k, v); render() }
        }
        ui.caption(col, "Up to $MAX_EXTRAS extra times fit in the widget. Today and the month view show every time.")
    }

    private var previewFrame: android.widget.FrameLayout? = null
    private val previewHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val previewRun = Runnable { drawPreview() }

    /** Redraws the preview shortly after the last change, so sliders stay smooth. */
    private fun refreshPreview() { previewHandler.removeCallbacks(previewRun); previewHandler.postDelayed(previewRun, 120) }

    private fun drawPreview() {
        val frame = previewFrame ?: return
        val rv = runCatching { SalahWidgetProvider.preview(this, widgetId) }.getOrNull() ?: return
        val view = runCatching { rv.apply(this, frame) }.getOrNull() ?: return
        frame.removeAllViews()
        frame.addView(view, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // a cover so taps on the preview don't open the app's screens
        frame.addView(android.view.View(this).apply { isClickable = true }, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** From the app: every widget on the home screen, each opening its own settings. */
    private fun widgetList(col: LinearLayout) {
        ui.header(col, "Widgets", backAction())
        val ids = SalahWidgetProvider.allIds(this)
        if (ids.isEmpty()) {
            ui.caption(col, "No Mawqut widgets on your home screen yet. Long-press the home screen, choose Widgets, then Mawqut.")
            return
        }
        val c = ui.card(col)
        ids.forEachIndexed { i, (id, size) ->
            val wp = Prefs(this, id)
            ui.navRow(c, "Widget ${i + 1}", size, THEME_NAMES[wp.widgetThemeResolved]) {
                startActivity(Intent(this, SettingsActivity::class.java).putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            }
        }
        ui.caption(col, "Each widget has its own settings. You can also long-press a widget on the home screen and open its settings from there.")
    }

    private fun font(col: LinearLayout) {
        val prefs = Prefs(this, widgetId)
        ui.header(col, "Font", backAction())
        val c = ui.card(col)
        FONT_NAMES.forEachIndexed { i, n -> ui.choiceRow(c, n, prefs.font == i) { prefs.font = i; back() } }
    }

    private fun calendar(col: LinearLayout) {
        ui.header(col, "Calendar", backAction())
        val c = ui.card(col)
        ui.stepRow(c, "Hijri adjustment", prefs.hijriAdjust, -2, 2, " d", "Applies to the widget, calendar, timetable and Ramadan", signed = true) { prefs.hijriAdjust = it }
        ui.segRow(c, "Main date", listOf("Hijri", "Gregorian"), if (prefs.calendarHijriFirst) 0 else 1, "Also switchable with \u21C5 on the calendar") { prefs.calendarHijriFirst = it == 0 }
    }

    private fun weather(col: LinearLayout) {
        ui.header(col, "Weather", backAction())
        val c = ui.card(col)
        ui.navRow(c, "Forecast source", MODEL_NAMES[prefs.forecastModel]) { open("model") }
        ui.segRow(c, "Temperature", listOf("\u00B0C", "\u00B0F"), if (prefs.celsius) 0 else 1) { prefs.celsius = it == 0; prefs.wxAt = 0L }
    }

    private fun model(col: LinearLayout) {
        ui.header(col, "Forecast source", backAction())
        val c = ui.card(col)
        val notes = listOf("Open-Meteo's own blend of the best models for your area", "European Centre (ECMWF)", "US National Weather Service (NOAA)", "German Weather Service (DWD)")
        MODEL_NAMES.forEachIndexed { i, n -> ui.choiceRow(c, n, prefs.forecastModel == i, notes[i]) { prefs.forecastModel = i; prefs.wxAt = 0L; back() } }
    }

    private fun appearance(col: LinearLayout) {
        ui.header(col, "Appearance", backAction())
        ui.section(col, "Theme")
        val c = ui.card(col)
        THEME_NAMES.forEachIndexed { i, n -> ui.choiceRow(c, n, prefs.theme == i) { prefs.theme = i; render() } }
        ui.section(col, "Time")
        val t = ui.card(col)
        ui.segRow(t, "Clock", listOf("Phone", "12-hour", "24-hour"), prefs.timeFormat, "For the app and the widget") { prefs.timeFormat = it }
    }

    private fun about(col: LinearLayout) {
        ui.header(col, "About", backAction())
        val c = ui.card(col)
        val v = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrDefault("")
        ui.navRow(c, "Version", v ?: "") {}
        ui.caption(col, "Prayer times and the Hijri calendar are calculated on the phone. Weather comes from Open-Meteo. The red and white twilight settings use provisional values until checked against a scholarly reference.")
    }

    private fun notifications(col: LinearLayout) {
        ui.header(col, "Notifications", backAction())
        val c = ui.card(col)
        ui.switchRow(c, "Notifications", prefs.notifyOn) { v ->
            prefs.notifyOn = v
            if (v && android.os.Build.VERSION.SDK_INT >= 33 && !Alerts.canNotify(this)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 8)
            render()
        }
        if (!prefs.notifyOn) { ui.caption(col, "Off. Nothing will sound or appear."); return }
        ui.section(col, "At each adhan")
        val a = ui.card(col)
        for (k in SALAH_KEYS) ui.segRow(a, SALAH_NAMES.getValue(k), listOf("Adhan", "Tone", "Off"), prefs.alertMode(k)) { prefs.setAlertMode(k, it) }
        ui.caption(col, "Adhan uses your phone's alarm sound for now, until a recorded adhan is added.")
        ui.section(col, "Reminders")
        val r = ui.card(col)
        ui.stepRow(r, "Before iqama", prefs.iqamaReminder, 0, 30, " min", step = 5, zero = "Off") { prefs.iqamaReminder = it }
        ui.stepRow(r, "Before Jumu'ah", prefs.jumuahReminder, 0, 120, " min", step = 15, zero = "Off") { prefs.jumuahReminder = it }
        ui.switchRow(r, "Surah al-Kahf on Friday", prefs.kahfReminder, "A reminder at Duha time") { prefs.kahfReminder = it }
        ui.section(col, "Night")
        val n = ui.card(col)
        ui.switchRow(n, "Tahajjud", prefs.tahajjud, "At the start of the last third of the night") { prefs.tahajjud = it; render() }
        if (prefs.tahajjud) ui.stepRow(n, "Later by", prefs.tahajjudOffset, 0, 120, " min", step = 10, zero = "On time") { prefs.tahajjudOffset = it }
        val sys = ui.card(col, Tok.GAP)
        ui.navRow(sys, "Sounds and channels", caption = "Change each sound in the phone's own settings") {
            Alerts.channels(this)
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    private fun silent(col: LinearLayout) {
        ui.header(col, "Silent at iqama", backAction())
        val c = ui.card(col)
        ui.switchRow(c, "Silent at iqama", prefs.silentAtIqama, "The phone goes silent at each iqama, then back to how it was") { prefs.silentAtIqama = it; render() }
        if (!prefs.silentAtIqama) return
        ui.stepRow(c, "For", prefs.silentMinutes, 5, 90, " min", step = 5) { prefs.silentMinutes = it }
        if (!Alerts.canSilence(this)) {
            val p = ui.card(col, Tok.GAP)
            ui.navRow(p, "Allow full silence", caption = "Without Do Not Disturb access the phone switches to vibrate instead") {
                runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
            }
        }
    }

    private fun backup(col: LinearLayout) {
        ui.header(col, "Backup", backAction())
        val c = ui.card(col)
        ui.navRow(c, "Save settings to a file", caption = "Every setting, to restore later or share with a friend") {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "Salah settings.json"), 21)
        }
        ui.navRow(c, "Restore settings from a file") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 22)
        }
        val t = ui.card(col, Tok.GAP)
        ui.navRow(t, "This month's timetable as PDF") {
            val m = java.time.YearMonth.now(Zones.current)
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf")
                .putExtra(Intent.EXTRA_TITLE, "Prayer times ${m.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)} ${m.year}.pdf"), 23)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        val msg = when (requestCode) {
            21 -> if (runCatching { contentResolver.openOutputStream(uri)!!.use { it.write(prefs.export().toByteArray()) } }.isSuccess) "Settings saved" else "Couldn't save"
            22 -> {
                val text = runCatching { contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
                if (text != null && prefs.importJson(text)) { render(); "Settings restored" } else "That file isn't a settings backup"
            }
            23 -> {
                val m = java.time.YearMonth.now(Zones.current)
                if (runCatching { contentResolver.openOutputStream(uri)!!.use { Timetable.pdf(this, prefs, m.year, m.monthValue, it) } }.isSuccess) "Timetable saved" else "Couldn't save"
            }
            else -> return
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun usePhoneLocation() {
        if (!Here.granted(this)) { requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 7); return }
        val loc = Here.last(this)
        if (loc == null) { Toast.makeText(this, "No location yet. Open Maps once, then try again.", Toast.LENGTH_LONG).show(); return }
        Here.use(this, loc) { render() }
        back()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (requestCode == 7 && ok) usePhoneLocation()
        if (requestCode == 5 && ok && android.os.Build.VERSION.SDK_INT >= 30) askAlways()
        render()
    }
}
