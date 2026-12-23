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
import android.widget.TextView
import android.widget.Toast
import android.graphics.Color
import com.mishkat.salahwidget.Prefs.Looks.LOOK_CUSTOM
import com.mishkat.salahwidget.Prefs.Looks.LOOK_GLASS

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
    /** The Smoked Glass sliders, shown under Adjust. */
    private var adjustOpen = false

    /** Whether this screen was made for Smoked Glass: the window type is fixed when it is made. */
    private var madeGlass = false

    override fun onCreate(savedInstanceState: Bundle?) {
        madeGlass = Prefs(this).theme == THEME_GLASS
        if (madeGlass) setTheme(R.style.GlassApp)
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        // screenshots: a made-up widget id, standing for the kind of widget given
        intent.getIntExtra("qa_kind", -1).takeIf { it >= 0 && widgetId != 0 }?.let { Prefs(this, widgetId).qaKind = it }
        intent.getIntExtra("qa_wtheme", -1).takeIf { it >= 0 && widgetId != 0 }?.let { Prefs(this, widgetId).widgetTheme = it }
        if (widgetId != 0) {
            // Opened from a widget (when added, or from its own settings): the widget is kept whatever happens here
            setResult(RESULT_OK, Intent().putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            stack.add("widget")
        } else intent.getStringArrayListExtra("stack")?.let { stack.addAll(it) } ?: stack.add(intent.getStringExtra("page") ?: "home")
        render()
    }

    override fun onPause() {
        super.onPause()
        stopPreview()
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

    private var scrollView: android.widget.ScrollView? = null
    private var scrollPage: String? = null

    /** A recording being heard on the Adhan voice page: which voice, and its player. */
    private var player: android.media.MediaPlayer? = null
    private var playing = -1
    private fun stopPreview() { player?.runCatching { stop(); release() }; player = null; playing = -1 }
    private fun preview(i: Int) {
        stopPreview()
        val uri = Alerts.rawUri(this, ADHAN_RAW[i]) ?: return
        player = runCatching {
            android.media.MediaPlayer().apply {
                setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(this@SettingsActivity, uri)
                setOnCompletionListener { stopPreview(); if (stack.last() == "voice") render() }
                prepare(); start()
            }
        }.getOrNull()
        if (player != null) playing = i
    }

    private fun render() {
        if (isFinishing) return
        // switching to or from Smoked Glass needs a new window, so a new screen takes this one's place (see MainActivity)
        if ((Prefs(this).theme == THEME_GLASS) != madeGlass) {
            startActivity(Intent(this, javaClass).putStringArrayListExtra("stack", stack).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
            return
        }
        // leaving the Adhan voice page stops any recording being heard
        if (stack.last() != "voice") stopPreview()
        // Redrawing the same page keeps its scroll position, so nothing jumps
        val keep = if (scrollPage == stack.last()) scrollView?.scrollY ?: 0 else 0
        ui = Ui(this); prefs = ui.prefs
        ui.applyWindow()
        val root = FrameLayout(this).apply { background = ui.sky(); fitsSystemWindows = true }
        setContentView(root)
        val col = ui.scrollPage(root)
        scrollView = col.parent as? android.widget.ScrollView
        // A widget's own settings end with a Done button, always in view: every change is already applied
        if (widgetId != 0 && stack.last() == "widget") {
            val p = palette(prefs.theme)
            val inkOn = if (Tone.contrast(p.accent, Color.BLACK) >= Tone.contrast(p.accent, Color.WHITE)) 0xFF111111.toInt() else Color.WHITE
            val done = TextView(this).apply {
                text = Tr.s("Done"); textSize = 16f; gravity = android.view.Gravity.CENTER; setTextColor(inkOn); includeFontPadding = false
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                background = ui.round(p.accent, 26f); isClickable = true; isFocusable = true
                setOnClickListener { finish() }
            }
            root.addView(done, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(52), android.view.Gravity.BOTTOM).apply {
                leftMargin = ui.px(Tok.EDGE); rightMargin = ui.px(Tok.EDGE); bottomMargin = ui.px(16)
            })
            col.setPadding(col.paddingLeft, col.paddingTop, col.paddingRight, ui.px(24 + 52 + 16))
        }
        scrollPage = stack.last()
        if (keep > 0) scrollView?.post { scrollView?.scrollTo(0, keep) }
        when (stack.last()) {
            "location" -> location(col)
            "city" -> city(col)
            "prayer" -> prayer(col)
            "quick" -> quick(col)
            "madhhab" -> madhhab(col)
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
            "credits" -> credits(col)
            "notify" -> notifications(col)
            "voice" -> voice(col)
            "each" -> each(col)
            "upcoming" -> upcomingList(col)
            "silent" -> silent(col)
            "backup" -> backup(col)
            else -> if (stack.last().startsWith("each:")) eachPrayer(col, stack.last().substringAfter(':')) else home(col)
        }
    }

    private fun backAction(): () -> Unit = { back() }

    /** In the order of setting up: where and how times are worked out, how you are told, how it looks, then the app. */
    private fun home(col: LinearLayout) {
        ui.header(col, "Settings", backAction())
        ui.section(col, "Prayer")
        val c = ui.card(col)
        ui.navRow(c, "Location", prefs.place) { open("location") }
        ui.navRow(c, "Prayer times", prefs.fajrAuth.label.substringBefore(" (")) { open("prayer") }
        ui.navRow(c, "Iqama", caption = SALAH_KEYS.joinToString(" · ") { prefs.iqama(it).toString() } + " min after adhan") { open("iqama") }
        ui.section(col, "Alerts")
        val c1 = ui.card(col)
        ui.navRow(c1, "Notifications", if (prefs.notifyOn) "On" else "Off") { open("notify") }
        ui.navRow(c1, "Silent at iqama", if (prefs.silentAtIqama) "On" else "Off") { open("silent") }
        ui.section(col, "Display")
        val c2 = ui.card(col)
        ui.navRow(c2, "Appearance", THEME_NAMES[prefs.theme]) { open("appearance") }
        ui.navRow(c2, "Calendar", if (prefs.hijriAdjust == 0) "" else "%+d days".format(prefs.hijriAdjust)) { open("calendar") }
        ui.navRow(c2, "Weather", MODEL_NAMES[prefs.forecastModel]) { open("weather") }
        ui.section(col, "App")
        val c3 = ui.card(col)
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            ui.navRow(c3, "Keep the widget on time", caption = "Lets the widget update every minute") {
                runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            }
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
            else -> Unit // already Always: nothing to ask, and no trip to Android's app page
        }
    }

    private fun prayer(col: LinearLayout) {
        ui.header(col, "Prayer times", backAction())
        val c = ui.card(col)
        ui.navRow(c, "Quick setup", caption = "Asr, the Shafaq and Isha for your madhhab, and its sunnah") { open("quick") }
        ui.section(col, "Times")
        val c2 = ui.card(col)
        ui.navRow(c2, "Fajr begins", prefs.fajrAuth.label.substringBefore(" (")) { open("fajr") }
        ui.segRow(c2, "Asr", listOf("Standard", "Hanafi"), if (prefs.hanafiAsr) 1 else 0, "Standard: Shafi'i, Maliki, Hanbali") { prefs.hanafiAsr = it == 1 }
        // in the order they come in the evening: the Shafaq (when Isha begins), then the Isha adhan
        if (prefs.ishaFixed) {
            ui.segRow(c2, "Shafaq", listOf("Red", "White"), if (prefs.maghribEndsWhite) 1 else 0, "Maghrib ends; Isha begins. White: Hanafi") { prefs.maghribEndsWhite = it == 1 }
        }
        ui.navRow(c2, "Isha adhan", prefs.ishaLabel().substringBefore(" (")) { open("isha") }
        ui.section(col, "Ramadan and night")
        val c3 = ui.card(col)
        ui.switchRow(c3, "Ramadan Isha delay", prefs.ramadanDelay, "Adds time to Isha throughout Ramadan") { prefs.ramadanDelay = it; render() }
        if (prefs.ramadanDelay) ui.stepRow(c3, "Delay", prefs.ramadanDelayMinutes, 5, 90, " min", step = 5) { prefs.ramadanDelayMinutes = it }
        ui.switchRow(c3, "Isha ends at midnight", prefs.ishaEndsMidnight, "The bar runs Isha to Midnight, then to Fajr") { prefs.ishaEndsMidnight = it }
        ui.section(col, "Adjustments")
        val c4 = ui.card(col)
        ui.stepRow(c4, "Duha after sunrise", prefs.duhaMinutes, 5, 60, " min") { prefs.duhaMinutes = it }
        ui.navRow(c4, "Fine-tune times", caption = "Move any time by a few minutes") { open("finetune") }
        val c5 = ui.card(col, Tok.GAP)
        ui.switchRow(c5, "Show forbidden times", prefs.showForbidden,
            info = "The times when prayer is forbidden: from sunrise until the sun is a spear's length up (Duha), the five minutes before the sun's zenith, and the fifteen minutes before sunset. The Today screen shows a notice during them and lists them under the day's times.") { prefs.showForbidden = it }
    }

    /** The madhhab: Asr and the Shafaq follow it, and so do the sunnah prayers in the Sunnah tab. Isha's own method stays. */
    private fun madhhab(col: LinearLayout) {
        ui.header(col, "Madhhab", backAction())
        val c = ui.card(col)
        MADHHABS.forEachIndexed { i, name ->
            ui.choiceRow(c, name, prefs.madhhab == i, if (i == MADHHAB_HANAFI) "Asr at twice the shadow · white Shafaq" else "Asr at equal shadow · red Shafaq") {
                prefs.madhhab = i
                prefs.hanafiAsr = i == MADHHAB_HANAFI
                prefs.maghribEndsWhite = i == MADHHAB_HANAFI
                // an Isha set by the twilight follows the madhhab; an official or calculated method stays as chosen
                if (prefs.ishaAuth == ISHA_RED || prefs.ishaAuth == ISHA_WHITE) prefs.ishaAuth = if (i == MADHHAB_HANAFI) ISHA_WHITE else ISHA_RED
                back()
            }
        }
        ui.caption(col, "The Sunnah tab lists the sunnah prayers of this school, and how the others differ. Fajr and Isha's method are not changed here.")
    }

    private fun quick(col: LinearLayout) {
        ui.header(col, "Quick setup", backAction())
        val c = ui.card(col)
        MADHHABS.forEachIndexed { i, name ->
            val hanafi = i == MADHHAB_HANAFI
            ui.choiceRow(c, name, false, (if (hanafi) "Asr at twice the shadow · white twilight" else "Asr at equal shadow · red twilight") + " · Sunnah tab $name") {
                prefs.madhhab = i; prefs.hanafiAsr = hanafi; prefs.maghribEndsWhite = hanafi
                prefs.ishaAuth = if (hanafi) ISHA_WHITE else ISHA_RED; prefs.ramadanDelay = false
                back()
            }
        }
        ui.caption(col, "Sets Asr, the Shafaq, Isha at the twilight and the Sunnah tab. Fajr, and Umm al-Qura's official times, are chosen on the Prayer times page.")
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
        ui.caption(col, "All agree that Fajr begins at true dawn, when light spreads sideways along the horizon. Authorities in different countries estimate differently when that light first becomes visible, so their times differ. The surest way is to watch the dawn on a clear horizon: once the light spreads sideways along it, Fajr has begun.")
    }

    private fun isha(col: LinearLayout) {
        ui.header(col, "Isha adhan", backAction())
        ui.subtitle(col, "When the adhan for Isha is called. Isha itself begins at the Shafaq. Times are for today in ${prefs.place}, before any Ramadan delay.")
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
        val kind = SalahWidgetProvider.kindOf(this, widgetId)
        previewKind = kind
        ui.compact = true
        ui.header(col, kind.title, backAction())

        // Live preview of this widget, shrunk to fit, over a neutral ground so the see-through parts show
        val holder = android.widget.LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL }
        val frame = android.widget.FrameLayout(this).apply { background = ui.round(0xFF3A4150.toInt(), 20f); clipToOutline = true }
        val (pw, ph) = previewBox(kind)
        holder.addView(frame, android.widget.LinearLayout.LayoutParams(pw, ph))
        col.addView(holder, ui.lp().apply { bottomMargin = ui.px(4) })
        previewFrame = frame
        // drawn at once, so the page never shows an empty preview while it is redrawn
        drawPreview()

        val main = kind == Kind.FULL || kind == Kind.TWO || kind == Kind.ONE
        // Which sections this widget shows
        val showsTop = when (kind) { Kind.FULL -> true; Kind.TWO -> prefs.twoTop == 0; else -> false }
        val showsTimes = when (kind) { Kind.FULL -> true; Kind.TWO -> prefs.twoTop == 1 || (prefs.twoTop == 0 && prefs.twoBottom == 1) || prefs.twoTop == 2; Kind.ONE -> prefs.oneShows == 1; else -> false }
        val showsBar = when (kind) { Kind.FULL -> true; Kind.TWO -> prefs.twoTop != 0 || prefs.twoBottom == 2; Kind.ONE -> prefs.oneShows == 2; else -> false }

        // Appearance
        val c1 = ui.card(col)
        // Theme: the picture themes are solid; Smoked Glass is a see-through box; Clear has none
        val themeOpts = listOf("Same as app · " + THEME_NAMES[this.prefs.theme]) + THEME_ORDER.map { THEME_NAMES[it] }
        val swatches = listOf(palette(this.prefs.theme).bg) + THEME_ORDER.map { palette(it).bg }
        val chosen = if (prefs.widgetTheme in THEME_NAMES.indices) THEME_ORDER.indexOf(prefs.widgetTheme) + 1 else 0
        ui.dropRow(c1, "Theme", themeOpts, chosen, swatches = swatches) { prefs.widgetTheme = if (it == 0) -1 else THEME_ORDER[it - 1]; adjustOpen = false; render() }
        val wt = prefs.widgetThemeResolved
        if (main && wt == THEME_GLASS) {
            // Adjust: how see-through the whole widget and each section is
            ui.navRow(c1, "Adjust", if (prefs.look == LOOK_CUSTOM) "Custom" else "As set") { adjustOpen = !adjustOpen; render() }
            if (adjustOpen) {
                ui.sliderRow(c1, "Whole widget", prefs.bgOpacity) { prefs.bgOpacity = it; refreshPreview() }
                if (showsTop) ui.sliderRow(c1, "Clock and weather", prefs.topOpacity) { prefs.topOpacity = it; refreshPreview() }
                if (showsTimes) ui.sliderRow(c1, "Times row", prefs.stripShade) { prefs.stripShade = it; refreshPreview() }
                if (showsBar) ui.sliderRow(c1, "Prayer bar", prefs.barShade) { prefs.barShade = it; refreshPreview() }
                if (prefs.look == LOOK_CUSTOM) ui.navRow(c1, "Reset to Smoked Glass") { prefs.look = LOOK_GLASS; render() }
            }
        }
        if (main && wt == THEME_CLEAR)
            ui.switchRow(c1, "Keep key info readable", prefs.keepReadable, info = "A faint shade behind the next prayer and the bar when they sit on the wallpaper, so they read on a busy picture.") { prefs.keepReadable = it; refreshPreview() }

        // What it shows
        // the Hijri month has only one thing to show: no card for it
        val c2 = if (kind == Kind.MONTH || kind == Kind.DUA) LinearLayout(this) else ui.card(col, 8)
        val sections = listOf("Clock and weather", "Times row", "Prayer bar")
        when (kind) {
            Kind.FULL -> ui.segRow(c2, "Under the clock", listOf("Times", "Bar"), if (prefs.barFirst) 1 else 0, info = "Which comes first below the clock: the row of times, or the prayer bar.") { prefs.barFirst = it == 1; refreshPreview() }
            Kind.TWO -> {
                ui.dropRow(c2, "Top", sections, prefs.twoTop) { prefs.twoTop = it; if (it != 0) prefs.twoBottom = if (it == 1) 2 else 1; render() }
                val bottomOpts = if (prefs.twoTop == 0) listOf(1, 2) else listOf(if (prefs.twoTop == 1) 2 else 1)
                if (bottomOpts.size > 1) ui.dropRow(c2, "Bottom", bottomOpts.map { sections[it] }, bottomOpts.indexOf(prefs.twoBottom).coerceAtLeast(0)) { prefs.twoBottom = bottomOpts[it]; render() }
                else ui.navRow(c2, "Bottom", sections[bottomOpts[0]]) {}
            }
            Kind.ONE -> ui.dropRow(c2, "Shows", sections.drop(1), prefs.oneShows - 1) { prefs.oneShows = it + 1; render() }
            Kind.RING -> ui.segRow(c2, "Counts to", listOf("Prayer", "Next event", "Fast"), prefs.ringTarget,
                info = "Prayer: the next of the five prayers. The ring fills from the last prayer (in the morning, from sunrise, when Fajr's time ends). Next event: whichever comes next, a prayer or sunrise, Duha, the end of Maghrib, midnight or the last third. The ring fills from the last event, so it starts again after each one. Fast: iftar by day, the end of suhoor by night.") { prefs.ringTarget = it; render() }
            Kind.HIJRI -> ui.segRow(c2, "Script", listOf("English", "Arabic"), if (prefs.hijriArabic) 1 else 0) { prefs.hijriArabic = it == 1; refreshPreview() }
            Kind.MONTH, Kind.DUA -> {}
        }
        if (showsBar) {
            ui.segRow(c2, "Bar", listOf("Single", "Stages"), prefs.timeline, info = "Single: from this prayer to the next. Stages: the bar split at sunrise and Duha by day, and at midnight and the last third by night.") { prefs.timeline = it; refreshPreview() }
            ui.segRow(c2, "Fasting box", listOf("Ramadan", "Always", "Off"), prefs.fastingMode, info = "A small box beside the bar: time till iftar by day, and until suhoor ends by night.") { prefs.fastingMode = it; refreshPreview() }
        }
        if ((showsBar || (kind == Kind.RING && prefs.ringTarget == 0)) && prefs.ishaFixed)
            ui.segRow(c2, "After Maghrib", listOf("Shafaq", "Isha"), prefs.afterMaghrib, info = "Whether the countdown after Maghrib runs to the end of Maghrib's time (Shafaq), or straight to Isha.") { prefs.afterMaghrib = it; refreshPreview() }

        // Size, font and the extra times
        if (main) {
            val c3 = ui.card(col, 8)
            // Arabic size words do not fit two to a row: one row each
            if (showsTop && Tr.ar) {
                ui.segRow(c3, "Clock", sizeNames(), prefs.clockSize) { prefs.clockSize = it; refreshPreview() }
                ui.segRow(c3, "Text", sizeNames(), prefs.textSize) { prefs.textSize = it; refreshPreview() }
            } else if (showsTop) ui.pairSegRow(c3, "Clock", sizeNames(), prefs.clockSize, "Text", sizeNames(), prefs.textSize) { which, v ->
                if (which == 0) prefs.clockSize = v else prefs.textSize = v; refreshPreview()
            } else ui.segRow(c3, "Text", sizeNames(), prefs.textSize) { prefs.textSize = it; refreshPreview() }
            ui.dropRow(c3, "Font", FONT_NAMES, prefs.font) { prefs.font = it; render() }
            if (showsTimes) {
                val names = mapOf("sunrise" to "Sunrise", "duha" to "Duha", "maghribend" to "Shafaq", "midnight" to "Midnight", "lastthird" to "Last \u2153")
                val keys = EXTRA_KEYS.filter { it != "maghribend" || prefs.ishaFixed }
                ui.chipsRow(c3, "Extra times in the row", keys.map { names.getValue(it) }, keys.map { prefs.shows(it) },
                    allowed = { true }) { i, v -> prefs.setShows(keys[i], v); render() }
            }
        }
    }

    private var previewKind = Kind.FULL
    private val PREVIEW_SCALE = 0.54f
    private var previewFrame: android.widget.FrameLayout? = null
    private val previewHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val previewRun = Runnable { drawPreview() }

    /** Redraws the preview shortly after the last change, so sliders stay smooth. */
    private fun refreshPreview() { previewHandler.removeCallbacks(previewRun); previewHandler.postDelayed(previewRun, 120) }

    /** Real widget size on a phone (dp) for each kind: height is fixed on the home screen, so here too. */
    private fun widgetDp(kind: Kind): Pair<Int, Int> {
        val w = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt() - 2 * Tok.EDGE - 20
        return when (kind) {
            Kind.RING, Kind.HIJRI -> 76 to 90
            Kind.TWO, Kind.DUA -> w to 210
            Kind.ONE -> w to 96
            else -> w to 300
        }
    }
    private fun previewScale(kind: Kind) = if (kind == Kind.RING || kind == Kind.HIJRI) 1.2f else PREVIEW_SCALE

    /** The preview frame's size in px: fixed for each kind, so the page never moves when a setting changes. */
    private fun previewBox(kind: Kind): Pair<Int, Int> {
        val (w, h) = widgetDp(kind); val k = previewScale(kind); val pad = ui.px(10)
        return (ui.px(w) * k).toInt() + 2 * pad to (ui.px(h) * k).toInt() + 2 * pad
    }

    private fun drawPreview() {
        val frame = previewFrame ?: return
        val rv = runCatching { SalahWidgetProvider.preview(this, widgetId) }.getOrNull() ?: return
        val view = runCatching { rv.apply(this, frame) }.getOrNull() ?: return
        val (wDp, hDp) = widgetDp(previewKind)
        val full = ui.px(wDp); val h = ui.px(hDp)
        val scale = previewScale(previewKind)
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(full, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
        val pad = ui.px(10)
        frame.removeAllViews()
        view.pivotX = 0f; view.pivotY = 0f; view.scaleX = scale; view.scaleY = scale
        frame.addView(view, android.widget.FrameLayout.LayoutParams(full, h).apply { leftMargin = pad; topMargin = pad })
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
        ui.switchRow(c, "New Hijri day at Maghrib", prefs.hijriAtMaghrib, "The Islamic day begins at sunset, so the date on Today and the widgets moves on at Maghrib") { prefs.hijriAtMaghrib = it }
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
        val notes = listOf("Uses the highest-resolution model for your location at each point of the forecast. Recommended.",
            "The European Centre's global model", "The US National Weather Service's global model", "The German Weather Service's model")
        MODEL_NAMES.forEachIndexed { i, n -> ui.choiceRow(c, n, prefs.forecastModel == i, notes[i]) { prefs.forecastModel = i; prefs.wxAt = 0L; back() } }
    }

    private fun appearance(col: LinearLayout) {
        ui.header(col, "Appearance", backAction())
        // each language named in itself, so it can be found whichever one is showing
        val lc = ui.card(col)
        ui.segRow(lc, "Language", Tr.LANGS, if (Tr.ar) 1 else 0) { v ->
            if ((v == 1) != Tr.ar) {
                prefs.lang = v
                SalahWidgetProvider.refreshAll(this)
                Alerts.schedule(applicationContext)
                render()
            }
        }
        ui.section(col, "Theme")
        val c = ui.card(col)
        APP_THEME_ORDER.forEach { i -> ui.choiceRow(c, THEME_NAMES[i], prefs.theme == i) { prefs.theme = i; render() } }
        ui.section(col, "Time")
        val t = ui.card(col)
        ui.segRow(t, "Clock", listOf("Phone", "12-hour", "24-hour"), prefs.timeFormat, "For the app and the widget") { prefs.timeFormat = it }
    }

    private fun about(col: LinearLayout) {
        ui.header(col, "About", backAction())
        val v = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrDefault("") ?: ""
        // the dedication
        val d = ui.card(col)
        fun line(t: String, size: Float, color: Int, medium: Boolean = false, top: Int = 0) =
            d.addView(ui.text(t, size, color, medium, lines = 3).apply { gravity = android.view.Gravity.CENTER; setPadding(0, ui.px(top), 0, 0) }, ui.lp())
        line("\u0635\u062F\u0642\u0629 \u062C\u0627\u0631\u064A\u0629", 22f, ui.p.accent, top = 16)
        line("Sadaqa j\u0101riya for", Tok.CAPTION, ui.p.muted, top = 8)
        line("Mohamed Hameduddin", 19f, ui.p.text, medium = true, top = 2)
        line("\u0645\u062D\u0645\u062F \u062D\u0627\u0645\u062F \u0627\u0644\u062F\u064A\u0646", 19f, ui.p.text, top = 2)
        line("Please remember him in your du\u02BF\u0101\u02BE.", Tok.BODY, ui.p.muted, top = 10)
        line("Free to use. No ads, no purchases, no account.", Tok.CAPTION, ui.p.muted, top = 6)
        d.addView(android.view.View(this), ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(14)))

        ui.section(col, "Help us improve")
        val h = ui.card(col)
        ui.navRow(h, "Send feedback") {
            runCatching { startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$FEEDBACK_EMAIL")).putExtra(Intent.EXTRA_SUBJECT, "Mawqut feedback ($v)")) }
                .onFailure { Toast.makeText(this, FEEDBACK_EMAIL, Toast.LENGTH_LONG).show() }
        }
        ui.navRow(h, "Share Mawqut") {
            runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Mawqut: prayer times, Hijri calendar, Qibla and sunnah, free with no ads. $STORE_LINK"), "Share Mawqut")) }
        }
        ui.caption(col, "Please tell us what works, what does not, and any mistake you find in the times, dates or texts. We take all feedback into account, and we appreciate your support in helping make Mawqut better.")

        ui.section(col, "About the app")
        val c = ui.card(col)
        ui.navRow(c, "Version", v, chevron = false) {}
        ui.navRow(c, "Privacy policy") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_LINK))) } }
        ui.navRow(c, "Sources and credits") { open("credits") }
        ui.caption(col, "Prayer times and the Hijri calendar are calculated on the phone. Weather comes from Open-Meteo.")
    }

    private fun credits(col: LinearLayout) {
        ui.header(col, "Sources and credits", backAction())
        fun block(title: String, body: String) { ui.section(col, title); ui.caption(col, body) }
        block("Prayer times", "Calculated on the phone, by the methods of Umm al-Qura, the Muslim World League, ISNA, the Egyptian General Authority, the University of Islamic Sciences in Karachi, the Gulf Region, Kuwait, Qatar, Dubai and Turkey's Diyanet.")
        block("Hijri calendar", "The Umm al-Qura calendar, calculated on the phone, with your own adjustment of a day either way.")
        block("Weather and places", "Weather data by Open-Meteo.com (CC BY 4.0). Place search by Open-Meteo, using GeoNames (CC BY 4.0).")
        block("Nearby mosques", "\u00A9 OpenStreetMap contributors, via the Overpass API (ODbL).")
        block("Sunnah texts", "Qur'anic verses and hadith with their references, shown on each page.")
        block("Published by", "Mishkat Taiba. Feedback: $FEEDBACK_EMAIL")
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
        // One choice for all five. Different choices per prayer live under "Each prayer" below.
        val modes = SALAH_KEYS.map { prefs.alertMode(it) }.distinct()
        ui.segRow(a, "Sound", listOf("Adhan", "Tone", "Off"), if (modes.size == 1) modes[0] else -1,
            if (modes.size == 1) null else "Set differently for some prayers") { m -> SALAH_KEYS.forEach { prefs.setAlertMode(it, m) }; render() }
        // the voice matters only where a prayer sounds the adhan: otherwise the row stays in place, dimmed and inert, so nothing moves
        val voiceRow = ui.navRow(a, "Adhan voice", ADHAN_VOICES[prefs.adhanVoice.coerceIn(0, ADHAN_VOICES.size - 1)]) { open("voice") }
        if (0 !in modes) { voiceRow.alpha = 0.38f; voiceRow.isEnabled = false; voiceRow.isClickable = false }
        ui.section(col, "Reminders")
        val r = ui.card(col)
        ui.stepRow(r, "Before iqama", prefs.iqamaReminder, 0, 30, " min", step = 5, zero = "Off") { prefs.iqamaReminder = it }
        ui.stepRow(r, "Before Jumu'ah", prefs.jumuahReminder, 0, 120, " min", step = 15, zero = "Off") { prefs.jumuahReminder = it }
        ui.switchRow(r, "Daily duʿāʾ at Ḍuḥā", prefs.duaNotify, "When Ḍuḥā begins: the day's duʿāʾ") { prefs.duaNotify = it; render() }
        ui.switchRow(r, "Surah al-Kahf on Friday", prefs.kahfReminder, if (prefs.duaNotify) "A line in Friday's Ḍuḥā notification" else "A reminder at Duha time") { prefs.kahfReminder = it }
        if (prefs.duaNotify) ui.navRow(r, "Try the duʿāʾ notification", caption = "Sends the longest duʿāʾ now, to see it whole") {
            if (android.os.Build.VERSION.SDK_INT >= 33 && !Alerts.canNotify(this)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 8)
            else Alerts.postDua(this, SunnahText.longest(), "Today's duʿāʾ")
        }
        ui.section(col, "Night")
        val n = ui.card(col)
        ui.switchRow(n, "Tahajjud", prefs.tahajjud, "At the start of the last third of the night") { prefs.tahajjud = it; render() }
        if (prefs.tahajjud) ui.stepRow(n, "Later by", prefs.tahajjudOffset, 0, 120, " min", step = 10, zero = "On time") { prefs.tahajjudOffset = it }
        val more = ui.card(col, Tok.GAP)
        ui.navRow(more, "Each prayer", caption = "What sounds when, and changes prayer by prayer") { open("each") }
    }

    /** The adhan recording: the phone's alarm sound, or the adhan of Makkah, Madinah or Al-Aqsa. */
    private fun voice(col: LinearLayout) {
        ui.header(col, "Adhan voice", backAction())
        val c = ui.card(col)
        ADHAN_VOICES.forEachIndexed { i, name ->
            val ready = i == 0 || Alerts.rawUri(this, ADHAN_RAW[i]) != null
            // tapping a recorded voice chooses it and plays it; its button plays or stops it
            val row = ui.choiceRow(c, name, prefs.adhanVoice == i, if (!ready) "Not in this build" else ADHAN_PLACES[i].ifEmpty { null }) {
                if (ready) { prefs.adhanVoice = i; if (i > 0 && playing != i) preview(i); render() }
            }
            if (!ready) row.alpha = 0.5f
            if (i > 0 && ready && row is LinearLayout) {
                val on = playing == i
                val dark = Tone.contrast(ui.p.accent, Color.BLACK) >= Tone.contrast(ui.p.accent, Color.WHITE)
                val btn = android.view.View(this).apply {
                    background = PlayIcon(on, ui.p.text, ui.p.accent, if (dark) 0xFF111111.toInt() else Color.WHITE)
                    contentDescription = if (on) "Stop $name" else "Play $name"; isClickable = true
                    setOnClickListener { if (playing == i) stopPreview() else preview(i); render() }
                }
                row.addView(btn, row.childCount - 1, LinearLayout.LayoutParams(ui.px(36), ui.px(36)).apply { marginEnd = ui.px(12) })
            }
        }
        val d = ui.card(col, Tok.GAP)
        ui.switchRow(d, "Dua after the adhan", prefs.adhanDua, "Shown in the adhan notification") { prefs.adhanDua = it }
        ui.caption(col, "Tap a voice to choose it and hear it; its button plays or stops it. The recording plays in full at each adhan. For now the same adhan plays at Fajr, without the Fajr words.")
    }

    /** Per prayer: what will sound and when, then changes prayer by prayer, then the other reminders due. */
    private fun each(col: LinearLayout) {
        ui.header(col, "Each prayer", backAction())
        val now = System.currentTimeMillis()
        val due = Alerts.upcoming(this, now).filter { it.at > now }
        val c = ui.card(col)
        for (k in SALAH_KEYS) {
            val mode = listOf("Adhan", "Tone", "Off")[prefs.alertMode(k).coerceIn(0, 2)]
            val before = prefs.beforeAdhan(k)
            val next = (PrayerCalc.today(now)..PrayerCalc.today(now) + 1).flatMap { PrayerCalc.dayTimes(it, prefs) }.firstOrNull { it.key == k && it.at > now }
            val whenText = next?.let { (if (PrayerCalc.today(it.at) == PrayerCalc.today(now)) "" else "tomorrow ") + Fmt.time(this, it.at) } ?: ""
            ui.navRow(c, SALAH_NAMES.getValue(k), caption = listOf(whenText, mode + if (before > 0) ", reminder $before min before" else "").filter { it.isNotEmpty() }.joinToString(" · ")) { open("each:$k") }
        }
        // Everything else due in the next day
        val others = due.filter { it.kind != "adhan" && it.kind != "before" && it.title.isNotEmpty() && it.at < now + 30 * 3_600_000L }
        if (others.isNotEmpty()) {
            ui.section(col, "Other reminders")
            val o = ui.card(col)
            for (a in others) ui.tableRow(o, listOf(Fmt.time(this, a.at), a.title), 0, Tok.BODY)
        }
        val ph = ui.card(col, Tok.GAP)
        ui.navRow(ph, "Phone notification settings", caption = "Vibration, Do Not Disturb, lock screen, and the phone tone used for each type of notification") {
            Alerts.channels(this)
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    private fun eachPrayer(col: LinearLayout, k: String) {
        ui.header(col, SALAH_NAMES.getValue(k), backAction())
        val c = ui.card(col)
        ui.segRow(c, "At the adhan", listOf("Adhan", "Tone", "Off"), prefs.alertMode(k)) { prefs.setAlertMode(k, it) }
        ui.stepRow(c, "Reminder before", prefs.beforeAdhan(k), 0, 60, " min", step = 5, zero = "Off") { prefs.setBeforeAdhan(k, it) }
        ui.caption(col, "Iqama times are under Settings, Iqama. Small changes to the time itself are under Prayer times.")
    }

    /** What will sound or appear, and when. */
    private fun upcomingList(col: LinearLayout) {
        ui.header(col, "Coming up", backAction())
        val now = System.currentTimeMillis()
        val list = Alerts.upcoming(this, now).filter { it.at > now && it.at < now + 30 * 3_600_000L && it.title.isNotEmpty() }
        if (list.isEmpty()) { ui.caption(col, "Nothing in the next day."); return }
        val c = ui.card(col)
        for (a in list) {
            val kind = when (a.kind) { "adhan" -> listOf("Adhan", "Tone", "")[prefs.alertMode(a.key).coerceIn(0, 2)]; else -> "Reminder" }
            ui.tableRow(c, listOf(Fmt.time(this, a.at), a.title, kind), 0, Tok.BODY)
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
        Here.fresh(this) { loc ->
            if (loc == null) { Toast.makeText(this, "Couldn't find your location. Check that location is on.", Toast.LENGTH_LONG).show(); return@fresh }
            prefs.travelMode = true // the phone's location keeps following the phone
            Here.use(this, loc) { render() }
            back()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (requestCode == 7 && ok) usePhoneLocation()
        if (requestCode == 5 && ok && android.os.Build.VERSION.SDK_INT >= 30) askAlways()
        render()
    }
}

const val FEEDBACK_EMAIL = "mishkat.taiba@gmail.com"
const val PRIVACY_LINK = "https://mishkat-taiba.github.io/mawqut/privacy/"
const val STORE_LINK = "https://play.google.com/store/apps/details?id=com.mishkat.mawqut"

/** Small, medium, large: letters in English, short words in Arabic. */
fun sizeNames(): List<String> = if (Tr.ar) listOf("صغير", "وسط", "كبير") else listOf("S", "M", "L")
