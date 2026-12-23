package com.mishkat.salahwidget

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * The app: Prayers (Today, the month, Prepare), Calendar, Weather and Qibla, with Settings behind the gear.
 * Every screen is built from [Ui], so sizes, colours and controls match everywhere.
 */
class MainActivity : Activity(), SensorEventListener {
    private lateinit var ui: Ui
    private lateinit var prefs: Prefs
    private var tab = "prayers"
    /** Where Back goes from an occasion page: the year's list, or the calendar. */
    private var subBack: String? = null
    private var sub: String? = null          // month, prepare, compare
    private var day = 0L                     // the day Today shows
    private var month: YearMonth = YearMonth.now(Zones.current)
    private var calOffset = 0
    private var setupStep = 0                // 0 = done
    private var qibla: QiblaView? = null
    private var mosques: List<Triple<String, Double, Double>>? = null
    private var mosquesFrom: Location? = null
    private var mosquesFailed = false
    private var mosquesLoading = false

    private val en = Locale.ENGLISH
    private val zone get() = Zones.current

    /** Whether this screen was made for Smoked Glass: the window type is fixed when it is made. */
    private var madeGlass = false

    override fun onCreate(savedInstanceState: Bundle?) {
        madeGlass = Prefs(this).theme == THEME_GLASS
        if (madeGlass) setTheme(R.style.GlassApp)
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        day = PrayerCalc.today(System.currentTimeMillis())
        if (!prefs.setupDone) setupStep = 1
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
        render()
    }

    private fun handle(i: Intent?) {
        // Hooks for the automated screenshot run (tools/screens/shoot.sh)
        if (i != null && i.hasExtra("qa")) {
            val pf = Prefs(this)
            i.getIntExtra("qa_theme", -1).takeIf { it >= 0 }?.let { pf.theme = it }
            i.getIntExtra("qa_lang", -2).takeIf { it >= -1 }?.let { pf.lang = it }
            when (val st = i.getIntExtra("qa_setup", 0)) { 0 -> { pf.setupDone = true; setupStep = 0 } else -> setupStep = st }
            sub = i.getStringExtra("qa_sub")
            i.getStringExtra("qa_settings")?.let { startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", it)) }
            i.removeExtra("qa")
        }
        when (val t = i?.getStringExtra("tab")) {
            null -> {}
            "prepare" -> { tab = "prayers"; sub = "prepare" }
            "sunnah" -> { tab = "sunnah"; sub = i?.getStringExtra("sunnah") ?: i?.getStringExtra("qa_sub"); i?.removeExtra("sunnah") }
            else -> { tab = t; if (intent?.hasExtra("qa_sub") != true) sub = null }
        }
        i?.removeExtra("tab")
        i?.getStringExtra("keep_sub")?.let { sub = it; i.removeExtra("keep_sub") }
    }

    // The app handles screen changes itself (so the page isn't restarted). Folding or unfolding a phone changes the width,
    // so redraw the page for it: one month when narrow, two when wide.
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
        Alerts.schedule(applicationContext)
        if (setupStep == 0 && Prefs(this).travelMode) travelCheck()
    }

    override fun onPause() {
        super.onPause()
        stopCompass()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            setupStep > 1 -> { setupStep--; render() }
            sub != null -> { sub = subBack; subBack = null; render() }
            tab != "prayers" -> { tab = "prayers"; render() }
            else -> super.onBackPressed()
        }
    }

    // ---------------------------------------------------------------- frame

    private fun render() {
        if (isFinishing) return
        // Switching to or from Smoked Glass needs a new window. recreate() keeps the old one, which is solid: nothing
        // clears it behind the see-through page, and old frames pile up. So a new screen takes this one's place.
        if ((Prefs(this).theme == THEME_GLASS) != madeGlass) {
            startActivity(Intent(this, MainActivity::class.java).putExtra("tab", tab).putExtra("keep_sub", sub)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
            return
        }
        ui = Ui(this); prefs = ui.prefs
        ui.applyWindow()
        stopCompass()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = ui.sky(); fitsSystemWindows = true }
        val content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        if (setupStep > 0) { setup(content); return }
        root.addView(View(this).apply { setBackgroundColor(ui.p.line) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        root.addView(tabBar())
        when (tab) {
            "calendar" -> when {
                sub?.startsWith("occasion:") == true -> occasionPage(content, sub!!.substringAfter(':'))
                sub == "year" -> yearPage(content)
                else -> calendar(content)
            }
            "weather" -> if (sub == "compare") compare(content) else weather(content)
            "qibla" -> qiblaPage(content)
            "sunnah" -> sunnahTab(content)
            else -> when (sub) {
                "month" -> monthView(content)
                "prepare" -> prepare(content)
                else -> today(content)
            }
        }
    }

    private fun tabBar(): View {
        val bar = ui.horizontal().apply { setPadding(ui.px(8), ui.px(6), ui.px(8), ui.px(8)) }
        for ((key, label) in listOf("prayers" to "Prayers", "sunnah" to "Sunnah", "calendar" to "Calendar", "weather" to "Weather", "qibla" to "Qibla")) {
            val on = tab == key
            val colour = if (on) ui.p.accent else ui.p.muted
            val item = ui.vertical().apply {
                gravity = Gravity.CENTER; minimumHeight = ui.px(52); contentDescription = label
                isClickable = true; isFocusable = true
                setOnClickListener { tab = key; sub = null; if (key == "prayers") day = PrayerCalc.today(System.currentTimeMillis()); render() }
            }
            item.addView(TabIcon(this, key, colour), LinearLayout.LayoutParams(ui.px(24), ui.px(24)))
            item.addView(ui.text(label, Tok.CAPTION, colour, medium = on).apply {
                gravity = Gravity.CENTER; ellipsize = null; setPadding(0, ui.px(3), 0, 0)
                setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(18)))
            bar.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return bar
    }

    private fun gear() = ui.gear { startActivity(Intent(this, SettingsActivity::class.java)) }

    /** Swipe sideways: next or previous day on Today, month on Calendar and on the month's timetable. */
    private val swipe by lazy {
        android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null || setupStep > 0) return false
                val dx = e2.x - e1.x; val dy = e2.y - e1.y
                if (abs(dx) < ui.px(80) || abs(dx) < 2 * abs(dy) || abs(vx) < ui.px(300)) return false
                val step = if (dx < 0) 1 else -1
                when {
                    tab == "prayers" && sub == null -> { day += step; render() }
                    tab == "prayers" && sub == "month" -> { month = month.plusMonths(step.toLong()); render() }
                    tab == "calendar" && sub == null -> { calOffset += step; render() }
                    else -> return false
                }
                return true
            }
        })
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (swipe.onTouchEvent(ev)) {
            // the swipe was used: let the views under the finger know the touch is over
            super.dispatchTouchEvent(android.view.MotionEvent.obtain(ev).apply { action = android.view.MotionEvent.ACTION_CANCEL })
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun hijriText(ed: Long): String {
        val h = PrayerCalc.hijri(ed, prefs)
        return "${h.first} ${PrayerCalc.HIJRI_MONTHS[h.second]} ${h.third}"
    }

    // ---------------------------------------------------------------- Sunnah

    private fun sunnahTab(content: FrameLayout) {
        val col = ui.scrollPage(content)
        val back = { sub = null; render() }
        val m = prefs.madhhab
        when (sub) {
            "today" -> {
                ui.header(col, "Today's duʿāʾ", back)
                val t = DailyDua.today(this)
                duaCard(col, t.dua, null, t.label.ifEmpty { null })
                ui.caption(col, "A new duʿāʾ each day at Fajr. On Jumuʿah, the last ten nights of Ramadan, ʿArafah and the days of takbīr, one for that day.")
            }
            "adhan" -> {
                ui.header(col, "After the adhan", back)
                SunnahText.ADHAN.forEachIndexed { i, d -> duaCard(col, d, d.title, null, if (i == 0) 0 else Tok.GAP) }
                ui.caption(col, SunnahText.ADHAN_NOTE + "\n" + SunnahText.ADHAN_NOTE_SRC)
            }
            "prayers" -> {
                ui.header(col, "Sunnah prayers", back)
                // the madhhab is chosen here: it sets this table, Witr and Ḍuḥā, the adhan alert's sunnah line and the Eid takbīr
                ui.segBar(col, MADHHABS, m) { if (it != prefs.madhhab) { prefs.madhhab = it; render() } }
                prayerTable(col, m)
                ui.caption(col, SunnahText.PRAYERS_KEY)
                ui.section(col, "Other schools")
                val o = ui.card(col)
                MADHHABS.indices.filter { it != m }.forEach { i ->
                    o.addView(ui.vertical().apply {
                        setPadding(0, ui.px(10), 0, ui.px(10))
                        addView(ui.text(MADHHABS[i], Tok.BODY, medium = true))
                        addView(ui.text(SunnahText.DIFFERENCES[i], Tok.LABEL, ui.p.muted, lines = 6).apply { setPadding(0, ui.px(4), 0, 0); setLineSpacing(0f, 1.2f) })
                    }, ui.lp())
                }
            }
            "night" -> {
                ui.header(col, "Witr, Ḍuḥā and Tahajjud", back)
                infoCard(col, "Witr", SunnahText.witr(m), MADHHABS[m], 0)
                infoCard(col, "Ḍuḥā", SunnahText.duha(m), SunnahText.DUHA_SRC, Tok.GAP)
                infoCard(col, "Tahajjud", SunnahText.TAHAJJUD, SunnahText.TAHAJJUD_SRC, Tok.GAP)
            }
            "dhikr" -> {
                ui.header(col, "Dhikr after salah", back)
                SunnahText.DHIKR.forEachIndexed { i, d -> duaCard(col, d, d.title, d.count.ifEmpty { null }, if (i == 0) 0 else Tok.GAP) }
            }
            "salam" -> {
                ui.header(col, "Duʿās before salām", back)
                ui.subtitle(col, SunnahText.BEFORE_SALAM_NOTE)
                SunnahText.BEFORE_SALAM.forEachIndexed { i, d -> duaCard(col, d, d.title, null, if (i == 0) 0 else Tok.GAP) }
            }
            "jumuah" -> {
                ui.header(col, "Jumuʿah", back)
                SunnahText.JUMUAH.forEachIndexed { i, (t, body, src) -> infoCard(col, t, body, src, if (i == 0) 0 else Tok.GAP) }
                infoCard(col, "Sunnah prayers", SunnahText.line("dhuhr", true, m).replaceFirstChar { it.uppercase() } + ".", MADHHABS[m], Tok.GAP)
            }
            "all" -> {
                ui.header(col, "All duʿās", back)
                ui.subtitle(col, "The daily duʿāʾ comes from this list, with none repeated until all have been shown.")
                ui.section(col, "Every day")
                SunnahText.GENERAL.forEachIndexed { i, d -> duaCard(col, d, null, null, if (i == 0) 0 else Tok.GAP) }
                ui.section(col, "Jumuʿah")
                SunnahText.FRIDAY.forEachIndexed { i, d -> duaCard(col, d, null, null, if (i == 0) 0 else Tok.GAP) }
                ui.section(col, "Last ten nights of Ramadan")
                SunnahText.LAST_TEN.forEach { duaCard(col, it, null, null) }
                ui.section(col, "Day of ʿArafah")
                SunnahText.ARAFAH.forEach { duaCard(col, it, null, null) }
                ui.section(col, "Dhul-Ḥijja and the Eids")
                SunnahText.takbir(m).forEach { duaCard(col, it, null, null) }
            }
            else -> {
                val now = System.currentTimeMillis()
                val ed = PrayerCalc.today(now)
                val h = PrayerCalc.hijriNow(now, prefs)
                ui.tabHeader(col, "Sunnah", false, java.time.LocalDate.ofEpochDay(ed).format(DateTimeFormatter.ofPattern("EEEE d MMMM", en)),
                    "${h.first} ${PrayerCalc.HIJRI_MONTHS[h.second]} ${h.third}", Arabic.hijri(h), gear())
                val t = DailyDua.today(this)
                duaCard(col, t.dua, "Today's duʿāʾ", t.label.ifEmpty { null }, 0, headAccent = true)
                ui.section(col, "Around the prayer")
                val a = ui.card(col)
                ui.navRow(a, "After the adhan", caption = "What to say, and the duʿāʾ al-wasīla") { sub = "adhan"; render() }
                ui.navRow(a, "Sunnah prayers", caption = "Before and after each prayer · ${MADHHABS[m]}") { sub = "prayers"; render() }
                ui.navRow(a, "Dhikr after salah", caption = "Istighfār, tasbīḥ, Āyat al-Kursī") { sub = "dhikr"; render() }
                ui.navRow(a, "Duʿās before salām", caption = "After the tashahhud and ṣalawāt") { sub = "salam"; render() }
                ui.section(col, "More")
                val b = ui.card(col)
                ui.navRow(b, "Witr, Ḍuḥā and Tahajjud", caption = "When to pray them, and how many") { sub = "night"; render() }
                ui.navRow(b, "Jumuʿah", caption = "Ghusl, going early, al-Kahf, ṣalawāt") { sub = "jumuah"; render() }
                ui.navRow(b, "All duʿās", caption = "The daily list, by day and season") { sub = "all"; render() }
            }
        }
    }

    /** One duʿāʾ: an optional heading and count, the Arabic (larger, right to left), transliteration, meaning and source. */
    private fun duaCard(col: LinearLayout, d: Dua, head: String?, right: String?, top: Int = Tok.GAP, headAccent: Boolean = false) {
        val c = ui.card(col, top)
        c.setPadding(ui.px(Tok.PAD + 2), ui.px(14), ui.px(Tok.PAD + 2), ui.px(14))
        if (head != null || right != null) {
            val row = ui.horizontal()
            row.addView(ui.text(head ?: "", if (headAccent) Tok.LABEL else Tok.BODY, if (headAccent) ui.p.accent else ui.p.text, medium = true, lines = 3),
                ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (right != null) row.addView(ui.text(right, Tok.LABEL, if (headAccent) ui.p.muted else ui.p.accent, medium = !headAccent, lines = 2).apply {
                gravity = Gravity.END; setPadding(ui.px(10), 0, 0, 0); maxWidth = ui.px(170) })
            c.addView(row, ui.lp().apply { bottomMargin = ui.px(10) })
        }
        if (d.ar.isNotEmpty()) c.addView(arabic(d.ar), ui.lp().apply { bottomMargin = ui.px(10) })
        // in Arabic the duʿāʾ speaks for itself: no transliteration or English meaning
        if (!Tr.ar && d.tr.isNotEmpty()) c.addView(long(d.tr, Tok.LABEL, ui.p.muted), ui.lp().apply { bottomMargin = ui.px(8) })
        if (!Tr.ar) c.addView(long(d.en, Tok.BODY, ui.p.text), ui.lp().apply { bottomMargin = ui.px(8) })
        c.addView(long(d.src, Tok.CAPTION, ui.p.muted), ui.lp())
    }

    /** A titled note with its source, no Arabic. */
    private fun infoCard(col: LinearLayout, title: String, body: String, src: String, top: Int) {
        val c = ui.card(col, top)
        c.setPadding(ui.px(Tok.PAD + 2), ui.px(14), ui.px(Tok.PAD + 2), ui.px(14))
        c.addView(ui.text(title, Tok.BODY, medium = true, lines = 2), ui.lp().apply { bottomMargin = ui.px(6) })
        c.addView(long(body, Tok.BODY, ui.p.text), ui.lp().apply { bottomMargin = ui.px(6) })
        c.addView(long(src, Tok.CAPTION, ui.p.muted), ui.lp())
    }

    private fun long(s: String, size: Float, color: Int) = ui.text(s, size, color, lines = 60).apply { ellipsize = null; setLineSpacing(0f, 1.25f) }

    private fun arabic(s: String) = ui.text(s, 24f, ui.p.text, lines = 80).apply {
        ellipsize = null; textDirection = View.TEXT_DIRECTION_RTL; textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        setLineSpacing(0f, 1.4f); includeFontPadding = true
    }

    /** The sunnah prayers as a table: the prayer, then rakʿas before and after. Confirmed in gold, recommended with a +. */
    private fun prayerTable(col: LinearLayout, m: Int) {
        val c = ui.card(col)
        val cw = ui.px(96)
        val head = ui.horizontal().apply { minimumHeight = ui.px(36) }
        head.addView(View(this), ui.lp(0, 1, 1f))
        head.addView(ui.text("Before", Tok.LABEL, ui.p.muted, medium = true), ui.lp(cw, ViewGroup.LayoutParams.WRAP_CONTENT))
        head.addView(ui.text("After", Tok.LABEL, ui.p.muted, medium = true), ui.lp(cw, ViewGroup.LayoutParams.WRAP_CONTENT))
        c.addView(head, ui.lp())
        fun cell(r: Rakaat): View {
            val box = ui.horizontal()
            if (r.confirmed.isEmpty() && r.extra.isEmpty()) box.addView(ui.text("–", Tok.BODY, ui.p.muted))
            if (r.confirmed.isNotEmpty()) box.addView(ui.text(r.confirmed, 17f, ui.p.accent, medium = true).apply { setPadding(0, 0, ui.px(10), 0) })
            if (r.extra.isNotEmpty()) box.addView(ui.text(if (r.extra == "+") "+" else "+ ${r.extra}", Tok.BODY, ui.p.muted))
            return box
        }
        for (row in SunnahText.prayers(m)) {
            c.addView(View(this).apply { setBackgroundColor(ui.p.line) }, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 1))
            val r = ui.horizontal().apply { minimumHeight = ui.px(Tok.ROW); setPadding(0, ui.px(8), 0, ui.px(8)) }
            val name = ui.vertical()
            name.addView(ui.text(row.name, Tok.BODY))
            if (row.note.isNotEmpty()) name.addView(ui.text(row.note, Tok.CAPTION, ui.p.muted, lines = 2).apply { setPadding(0, ui.px(2), 0, 0) })
            r.addView(name, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(cell(row.before), ui.lp(cw, ViewGroup.LayoutParams.WRAP_CONTENT))
            r.addView(cell(row.after), ui.lp(cw, ViewGroup.LayoutParams.WRAP_CONTENT))
            c.addView(r, ui.lp())
        }
    }

    // ---------------------------------------------------------------- Today

    private fun today(content: FrameLayout) {
        val col = ui.scrollPage(content)
        val now = System.currentTimeMillis()
        val todayEd = PrayerCalc.today(now)
        val date = LocalDate.ofEpochDay(day)

        // Header shared by every tab: the mark and the name, settings, then the date in two lines
        val h = if (day == todayEd) PrayerCalc.hijriNow(now, prefs) else PrayerCalc.hijri(day, prefs)
        ui.tabHeader(col, "Mawqut", true, date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", en)) + " · " + prefs.place,
            "${h.first} ${PrayerCalc.HIJRI_MONTHS[h.second]} ${h.third}", Arabic.hijri(h), gear())

        val label = when (day) { todayEd -> "Today"; todayEd + 1 -> "Tomorrow"; todayEd - 1 -> "Yesterday"; else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM", en)) }
        ui.pager(col, label, "Previous day", "Next day", { day--; render() }, { day++; render() }, { day = todayEd; render() })

        val pts = PrayerCalc.allOfDay(day, prefs)
        // Forbidden times: a notice while one is on, and the screen redraws when it starts or ends
        val forbidden = if (prefs.showForbidden) PrayerCalc.forbidden(day, prefs) else emptyList()
        if (day == todayEd && forbidden.isNotEmpty()) {
            forbidden.firstOrNull { now in it.from until it.to }?.let { f ->
                val c = ui.card(col)
                c.background = ui.round((ui.p.accent and 0xFFFFFF) or (0x2E shl 24), Tok.RADIUS)
                c.setPadding(ui.px(16), ui.px(12), ui.px(16), ui.px(12))
                c.addView(ui.text("Forbidden time · until ${Fmt.time(this, f.to)}", Tok.BODY, ui.p.accent))
                c.addView(ui.text(f.name, Tok.LABEL, ui.p.muted), ui.lp().apply { topMargin = ui.px(2) })
            }
            (forbidden.flatMap { listOf(it.from, it.to) }.filter { it > now }.minOrNull())?.let { next ->
                col.postDelayed({ if (!isFinishing && day == PrayerCalc.today(System.currentTimeMillis())) render() }, next - now + 500)
            }
        }
        run {
            // The dial on every day. Today: live, with the sun now and the next prayer. Other days: that day's daylight.
            val isToday = day == todayEd
            val times = PrayerCalc.dayTimes(day, prefs)
            val salahs = (todayEd..todayEd + 1).flatMap { PrayerCalc.dayTimes(it, prefs) }.filter { it.salah }
            val next = if (isToday) salahs.firstOrNull { it.at > now } else null
            val dial = DayDial(this, ui.p, this).apply {
                live = isToday
                nightEnd = PrayerCalc.dayTimes(day + 1, prefs)[1].at
                sunrise = times[1].at; sunset = times[5].at
                prevSunset = PrayerCalc.dayTimes(day - 1, prefs)[5].at
                nextSunrise = PrayerCalc.dayTimes(day + 1, prefs)[1].at
                marks = times.filter { it.salah }.map { DayDial.Mark(it.name, it.at) }
                nextName = next?.name ?: ""; nextAt = next?.at ?: 0L
                contentDescription = next?.let { "Next prayer ${it.name} at ${Fmt.time(this@MainActivity, it.at)}" }
                    ?: "Sunrise ${Fmt.time(this@MainActivity, times[1].at)}, sunset ${Fmt.time(this@MainActivity, times[5].at)}"
            }
            col.addView(dial, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(250)).apply { bottomMargin = ui.px(8) })
        }

        // Every time of the day, the current period marked
        val current = if (day == todayEd) pts.lastOrNull { it.at <= now } else null
        val w = ui.colDp(listOf("Adhan", "Iqama", "12:33", "12:33 "), Tok.BODY)
        val card = ui.card(col)
        ui.tableRow(card, listOf("", "Adhan", "Iqama"), 0, Tok.BODY, header = true, col = w)
        for (p in pts) {
            val iq = if (p.salah) Fmt.time(this, p.at + prefs.iqama(p.key) * 60_000L) else ""
            val row = ui.tableRow(card, listOf(p.name, Fmt.time(this, p.at), iq), 0, Tok.BODY, plate = p == current, dim = !p.salah, dimFrom = 2, col = w)
            // a gold dot before the current period, an empty slot elsewhere, so names stay aligned
            row.addView(View(this).apply { if (p == current) background = ui.oval(ui.p.accent) },
                0, LinearLayout.LayoutParams(ui.px(6), ui.px(6)).apply { marginEnd = ui.px(10) })
        }
        if (forbidden.isNotEmpty())
            ui.caption(col, "Forbidden times: " + forbidden.joinToString(" · ") { "${Fmt.time(this, it.from)}–${Fmt.time(this, it.to)}" })
        ui.accentLink(col, "Prepare for the next prayer") { sub = "prepare"; render() }
        ui.accentLink(col, "Whole month") { month = YearMonth.from(date); sub = "month"; render() }
    }

    // ---------------------------------------------------------------- Month

    private fun monthView(content: FrameLayout) {
        val col = ui.scrollPage(content)
        ui.header(col, "Month", { sub = null; render() }, gear())
        ui.pager(col, month.format(DateTimeFormatter.ofPattern("MMMM yyyy", en)), "Previous month", "Next month",
            { month = month.minusMonths(1); render() }, { month = month.plusMonths(1); render() }, { month = YearMonth.now(Zones.current); render() })
        val wide = resources.configuration.screenWidthDp >= 600
        val keys = if (wide) listOfNotNull("fajr", "sunrise", "duha", "dhuhr", "asr", "maghrib", if (prefs.ishaFixed) "maghribend" else null, "isha", "midnight", "lastthird")
                   else listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha")
        val names = mapOf("fajr" to "Fajr", "sunrise" to "Sunrise", "duha" to "Duha", "dhuhr" to "Dhuhr", "asr" to "Asr", "maghrib" to "Maghrib",
            "maghribend" to "Shafaq", "isha" to "Isha", "midnight" to "Midnight", "lastthird" to "Last \u2153")
        // Compact table: tight columns so six times fit on a phone. Columns keep their full width;
        // only if they still do not fit (very large text) does the table scroll sideways.
        val cardPad = 6
        // Each column as wide as its own heading or its widest time, plus a gap
        // Times are measured across the whole month, so a column never cuts a time that gains a digit (9:59 to 10:00)
        val samples = (1..month.lengthOfMonth()).map { PrayerCalc.allOfDay(month.atDay(it).toEpochDay(), prefs).associateBy { p -> p.key } }
        val widths = keys.map { k ->
            val t = samples.mapNotNull { it[k]?.let { p -> Fmt.time(this, p.at) } }.maxByOrNull { it.length } ?: "12:33"
            maxOf(ui.colDp(listOf(names.getValue(k)), Tok.CAPTION, gap = 8), ui.colDp(listOf(t.replace(Regex("\\d"), "0")), Tok.LABEL, gap = 8))
        }
        val first = ui.colDp(listOf("30 We"), Tok.LABEL, gap = 6)
        // every time column as wide as the widest, so the columns are evenly spaced and each heading sits over its times
        val even = widths.maxOrNull() ?: 0
        val needPx = ui.px(first + even * keys.size + 8 + 2 * cardPad)
        val roomPx = resources.displayMetrics.widthPixels - ui.px(2 * Tok.EDGE)
        val scroll = needPx > roomPx
        val holder = ui.vertical().apply { background = ui.round(ui.cardFill, Tok.RADIUS); setPadding(ui.px(cardPad), ui.px(2), ui.px(cardPad), ui.px(2)) }
        val card = ui.vertical()
        if (scroll) {
            holder.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = true; addView(card, ViewGroup.LayoutParams(needPx - ui.px(2 * cardPad), ViewGroup.LayoutParams.WRAP_CONTENT)) })
        } else holder.addView(card, ui.lp())
        col.addView(holder, ui.lp())
        // Spare room is shared out so the columns spread across the card
        val spare = if (scroll) 0 else ((roomPx - needPx) / resources.displayMetrics.density / keys.size).toInt()
        val cw = keys.map { even + spare }
        ui.tableRow(card, listOf("") + keys.map { names.getValue(it) }, first, Tok.LABEL, header = true, pad = 4, cols = cw, centre = true)
        val todayEd = PrayerCalc.today(System.currentTimeMillis())
        for (d in 1..month.lengthOfMonth()) {
            val ed = month.atDay(d).toEpochDay()
            val h = PrayerCalc.hijri(ed, prefs)
            if (d == 1 || h.first == 1) ui.tableLabel(card, (if (h.first == 1) "1 " else "") + "${PrayerCalc.HIJRI_MONTHS[h.second]} ${h.third}")
            val all = PrayerCalc.allOfDay(ed, prefs).associateBy { it.key }
            val label = "$d " + if (Tr.ar) Tr.weekLetters()[LocalDate.ofEpochDay(ed).dayOfWeek.value % 7] else LocalDate.ofEpochDay(ed).format(DateTimeFormatter.ofPattern("EEE", en)).take(2)
            ui.tableRow(card, listOf(label) + keys.map { k -> all[k]?.let { Fmt.time(this, it.at) } ?: "" }, first, Tok.LABEL, plate = ed == todayEd, pad = 4, cols = cw, centre = true)
        }
        if (scroll) ui.caption(col, "Swipe the table sideways for more times.")
        ui.accentLink(col, "Save as PDF") {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf")
                .putExtra(Intent.EXTRA_TITLE, "Prayer times ${month.format(DateTimeFormatter.ofPattern("MMMM yyyy", en))}.pdf"), REQ_PDF)
        }
    }

    // ---------------------------------------------------------------- Prepare

    private fun prepare(content: FrameLayout) {
        val col = ui.scrollPage(content)
        val now = System.currentTimeMillis()
        val ed = PrayerCalc.today(now)
        val salahs = (ed..ed + 1).flatMap { PrayerCalc.dayTimes(it, prefs) }.filter { it.salah }
        // Between an adhan and its iqama, prepare for that one; otherwise for the next
        val p = salahs.firstOrNull { now < it.at + prefs.iqama(it.key) * 60_000L } ?: salahs.last()
        val iq = p.at + prefs.iqama(p.key) * 60_000L
        ui.header(col, p.name, { sub = null; render() }, gear())
        ui.subtitle(col, if (now < p.at) "Next prayer" else "Adhan has been called")

        val c = ui.card(col)
        ui.tableRow(c, listOf("Adhan", Fmt.time(this, p.at)), 120, Tok.BODY)
        ui.tableRow(c, listOf("Iqama", Fmt.time(this, iq)), 120, Tok.BODY)
        val target = if (now < p.at) p.at else iq
        val cdRow = ui.horizontal().apply { minimumHeight = ui.px(Tok.LIST_ROW); setPadding(ui.px(10), 0, ui.px(10), 0) }
        cdRow.addView(ui.text(if (now < p.at) "Adhan in" else "Iqama in"), ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        cdRow.addView(Chronometer(this).apply {
            base = SystemClock.elapsedRealtime() + (target - now); isCountDown = true
            textSize = Tok.BODY; setTextColor(ui.p.accent); start()
        })
        c.addView(cdRow, ui.lp())

        ui.section(col, "Sunnah prayers")
        val s = ui.card(col)
        val sunnah = SunnahText.line(p.key, p.name == "Jumu'ah", prefs.madhhab)
        ui.tableRow(s, listOf(sunnah), 0, Tok.BODY).also { (it.getChildAt(0).layoutParams as LinearLayout.LayoutParams).apply { width = 0; weight = 1f } }

        ui.section(col, "Reminder")
        val r = ui.card(col)
        for (m in listOf(5, 10)) {
            val at = iq - m * 60_000L
            if (at > now) ui.navRow(r, "Remind me $m min before iqama", Fmt.time(this, at)) {
                askNotify()
                Alerts.once(applicationContext, at, "Iqama in $m min", "${p.name} iqama at ${Fmt.time(this, iq)}")
                Toast.makeText(this, "Reminder set for ${Fmt.time(this, at)}", Toast.LENGTH_SHORT).show()
            }
        }
        if (r.childCount == 0) ui.navRow(r, "Too close to iqama for a reminder") {}

        ui.accentLink(col, "Find a mosque") {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${prefs.lat},${prefs.lng}?q=mosque"))) }
        }
    }

    private fun here(): Location = Here.last(this) ?: Location("prefs").apply { latitude = prefs.lat; longitude = prefs.lng }

    private fun loadMosques() {
        mosquesLoading = true
        val from = here()
        Thread {
            val q = "[out:json][timeout:20];(node[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"](around:3000,${from.latitude},${from.longitude});" +
                "way[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"](around:3000,${from.latitude},${from.longitude}););out center 60;"
            // A reply with a "remark" and no places is the service saying it failed (busy, timed out)
            fun ok(b: String?) = b != null && runCatching { val o = JSONObject(b); !(o.has("remark") && o.optJSONArray("elements")?.length() == 0) }.getOrDefault(false)
            val body = listOf("https://overpass-api.de/api/interpreter?data=", "https://overpass.private.coffee/api/interpreter?data=", "https://overpass.kumi.systems/api/interpreter?data=")
                .asSequence().map { Weather.get(it + Uri.encode(q)) }.firstOrNull { ok(it) }
            val found = ArrayList<Triple<String, Double, Double>>()
            runCatching {
                val els = JSONObject(body!!).getJSONArray("elements")
                for (i in 0 until els.length()) {
                    val e = els.getJSONObject(i)
                    val c = e.optJSONObject("center")
                    val lat = c?.optDouble("lat") ?: e.optDouble("lat")
                    val lng = c?.optDouble("lon") ?: e.optDouble("lon")
                    if (lat.isNaN() || lng.isNaN()) continue
                    val tags = e.optJSONObject("tags")
                    val name = tags?.optString("name:en")?.takeIf { it.isNotBlank() } ?: tags?.optString("name")?.takeIf { it.isNotBlank() } ?: "Mosque"
                    found += Triple(name, lat, lng)
                }
            }
            val d = FloatArray(1)
            val sorted = found.sortedBy { Location.distanceBetween(from.latitude, from.longitude, it.second, it.third, d); d[0] }
            runOnUiThread {
                mosquesLoading = false
                mosquesFrom = from
                mosques = if (body == null) null else sorted
                mosquesFailed = body == null
                if (tab == "prayers" && sub == "prepare") render()
            }
        }.start()
    }

    // ---------------------------------------------------------------- Calendar

    private fun hijriStart(ed: Long): Long = ed - (PrayerCalc.hijri(ed, prefs).first - 1)
    private fun nextHijri(start: Long): Long = if (PrayerCalc.hijri(start + 29, prefs).first == 1) start + 29 else start + 30

    private fun calendar(content: FrameLayout) {
        val col = ui.scrollPage(content)
        run {
            val now = System.currentTimeMillis()
            val h = PrayerCalc.hijriNow(now, prefs)
            ui.tabHeader(col, "Calendar", false, LocalDate.ofEpochDay(PrayerCalc.today(now)).format(DateTimeFormatter.ofPattern("EEEE d MMMM", en)) + " · " + prefs.place,
                "${h.first} ${PrayerCalc.HIJRI_MONTHS[h.second]} ${h.third}", Arabic.hijri(h), gear())
        }
        ui.pager(col, if (calOffset == 0) "Current month" else "Back to current month", "Previous month", "Next month",
            { calOffset--; render() }, { calOffset++; render() }, { calOffset = 0; render() })
        val wide = resources.configuration.screenWidthDp >= 600
        val count = if (wide) 2 else 1
        val todayEd = PrayerCalc.today(System.currentTimeMillis())
        val months = ArrayList<List<Long>>()
        if (prefs.calendarHijriFirst) {
            var s = hijriStart(todayEd)
            repeat(abs(calOffset)) { s = if (calOffset > 0) nextHijri(s) else hijriStart(s - 1) }
            repeat(count) { val e = nextHijri(s); months += (s until e).toList(); s = e }
        } else {
            val base = YearMonth.now(Zones.current).plusMonths(calOffset.toLong())
            repeat(count) { i -> val m = base.plusMonths(i.toLong()); months += (1..m.lengthOfMonth()).map { m.atDay(it).toEpochDay() } }
        }
        val weeks = months.maxOf { (LocalDate.ofEpochDay(it.first()).dayOfWeek.value % 7 + it.size + 6) / 7 }
        var row: LinearLayout? = null
        months.forEachIndexed { i, days ->
            val block = monthBlock(days, todayEd, i == 0, weeks)
            if (wide) {
                if (i % 2 == 0) { row = ui.horizontal().apply { gravity = Gravity.TOP; isBaselineAligned = false }; col.addView(row, ui.lp().apply { topMargin = ui.px(if (i == 0) 0 else Tok.GAP) }) }
                // Both cards of a pair take the taller one's height
                row!!.addView(block, ui.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { if (i % 2 == 1) marginStart = ui.px(Tok.GAP) })
            } else {
                col.addView(block, ui.lp().apply { topMargin = ui.px(if (i == 0) 0 else Tok.GAP) })
                if (i == 0) comingUp(col, todayEd)
            }
        }
        if (wide) comingUp(col, todayEd)
    }

    /** The next three marked dates, with a countdown to each. */
    private fun comingUp(col: LinearLayout, todayEd: Long) {
        ui.section(col, "Coming up")
        val card = ui.card(col)
        var found = 0
        for (k in 1L..400L) {
            if (found == 3) break
            val ed = todayEd + k
            val hd = PrayerCalc.hijri(ed, prefs)
            val name = IslamicDates.upcoming(hd.second, hd.first) ?: continue
            found++
            val when_ = if (k == 1L) "Tomorrow" else "in $k days"
            ui.navRow(card, name, when_, "${hd.first} ${PrayerCalc.HIJRI_MONTHS[hd.second]} · " +
                LocalDate.ofEpochDay(ed).format(DateTimeFormatter.ofPattern("EEE d MMM", en))) { openOccasion(hd.second, hd.first) }
        }
        ui.navRow(card, "More", "The year ahead") { subBack = null; sub = "year"; render() }
    }

    private fun openOccasion(month: Int, day: Int, from: String? = sub) {
        val key = Occasions.keyFor(month, day) ?: return
        subBack = from; sub = "occasion:$key"; render()
    }

    /** Every marked date of the coming twelve months. */
    private fun yearPage(content: FrameLayout) {
        val col = ui.scrollPage(content)
        ui.header(col, "The year ahead", { sub = null; render() })
        val todayEd = PrayerCalc.today(System.currentTimeMillis())
        var card: LinearLayout? = null
        var lastMonth = -1
        var shownTen = false
        for (k in 0L..365L) {
            val ed = todayEd + k
            val hd = PrayerCalc.hijri(ed, prefs)
            val label = IslamicDates.label(hd.second, hd.first) ?: continue
            if (hd.second == 11 && hd.first in 2..8) continue // the first ten days: listed once, on the 1st
            if (hd.second == 11 && hd.first == 1) { if (shownTen) continue; shownTen = true }
            if (hd.second != lastMonth) {
                ui.section(col, "${PrayerCalc.HIJRI_MONTHS[hd.second]} ${hd.third}")
                card = ui.card(col); lastMonth = hd.second
            }
            val when_ = when (k) { 0L -> "Today"; 1L -> "Tomorrow"; else -> "in $k days" }
            ui.navRow(card!!, label.substringBefore(" (").let { if (it.startsWith("Odd night")) "Odd night of the last ten" else it }, when_,
                "${hd.first} ${PrayerCalc.HIJRI_MONTHS[hd.second]} · " + LocalDate.ofEpochDay(ed).format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", en))) {
                openOccasion(hd.second, hd.first, "year")
            }
        }
        ui.caption(col, "Dates follow the calculation set in Settings. Months that begin with the sighting of the moon may start a day later. The white days, 13 to 15 of each month, are on the calendar.")
    }

    /** A short page on one marked date. */
    private fun occasionPage(content: FrameLayout, key: String) {
        val o = Occasions.of(key) ?: run { sub = null; calendar(content); return }
        val col = ui.scrollPage(content)
        ui.header(col, o.title, { sub = subBack; subBack = null; render() })
        // Arabic name, a little larger for reading
        col.addView(ui.text(o.arabic, 22f, ui.p.accent).apply {
            setPadding(ui.px(4), 0, 0, ui.px(2))
            // left-aligned like the rest of the page
            layoutDirection = View.LAYOUT_DIRECTION_LTR; textDirection = View.TEXT_DIRECTION_ANY_RTL
            gravity = Gravity.LEFT; textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        }, ui.lp())
        ui.subtitle(col, o.whenText)
        fun block(title: String, body: String) {
            ui.section(col, title)
            val c = ui.card(col)
            c.addView(ui.text(body, Tok.BODY, ui.p.text, lines = 40).apply { setLineSpacing(0f, 1.3f); setPadding(0, ui.px(14), 0, ui.px(14)) }, ui.lp())
        }
        block("What it is", o.what)
        block("What is done", o.practice)
        o.note?.let { block("Note", it) }
        block("Sources", o.sources)
        ui.caption(col, "Brief notes for reference. For rulings, ask a scholar you trust.")
    }

    private fun monthBlock(days: List<Long>, todayEd: Long, first: Boolean, weeks: Int): LinearLayout {
        val hijriFirst = prefs.calendarHijriFirst
        val block = ui.vertical().apply { background = ui.round(ui.cardFill, Tok.RADIUS); setPadding(ui.px(Tok.PAD), ui.px(10), ui.px(Tok.PAD), ui.px(Tok.PAD)) }
        val h0 = PrayerCalc.hijri(days.first(), prefs)
        val g0 = LocalDate.ofEpochDay(days.first()); val g1 = LocalDate.ofEpochDay(days.last())
        val hijriName = "${PrayerCalc.HIJRI_MONTHS[h0.second]} ${h0.third}"
        val gregName = g0.format(DateTimeFormatter.ofPattern("MMMM yyyy", en))
        val gregRange = if (g0.month == g1.month) gregName else g0.format(DateTimeFormatter.ofPattern("MMM", en)) + " – " + g1.format(DateTimeFormatter.ofPattern("MMM yyyy", en))
        val hLast = PrayerCalc.hijri(days.last(), prefs)
        val hijriRange = if (h0.second == hLast.second) hijriName else "${PrayerCalc.HIJRI_MONTHS[h0.second]} – ${PrayerCalc.HIJRI_MONTHS[hLast.second]} ${hLast.third}"

        val titleRow = ui.horizontal().apply { minimumHeight = ui.px(Tok.BUTTON) }
        val titles = ui.vertical()
        titles.addView(ui.text(if (hijriFirst) hijriName else gregName, 17f, medium = true), ui.lp())
        titles.addView(ui.text(if (hijriFirst) gregRange else hijriRange, Tok.CAPTION, ui.p.muted).apply { setPadding(0, ui.px(3), 0, 0) }, ui.lp())
        titleRow.addView(titles, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // the same Hijri | Gregorian switch as on the month widget. Beside the title on a phone; under it when two months
        // share the width, so the month name is never cut short.
        val beside = resources.configuration.screenWidthDp < 600
        val pill = if (first) calSwitch(hijriFirst) else null
        if (pill != null && beside) titleRow.addView(pill, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_VERTICAL })
        block.addView(titleRow, ui.lp())
        if (pill != null && !beside) block.addView(pill, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.px(8) })

        val week = ui.horizontal().apply { setPadding(0, ui.px(10), 0, ui.px(4)) }
        for (w in Tr.weekLetters())
            week.addView(ui.text(w, Tok.CAPTION, ui.p.muted).apply { gravity = Gravity.CENTER }, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        block.addView(week, ui.lp())

        val lead = LocalDate.ofEpochDay(days.first()).dayOfWeek.value % 7
        val cells: List<Long?> = List<Long?>(lead) { null } + days
        // As many week rows as the month needs (two months side by side take the longer one's)
        for (r in 0 until weeks) {
            val line = ui.horizontal()
            for (c in 0 until 7) {
                val ed = cells.getOrNull(r * 7 + c)
                line.addView(if (ed == null) View(this) else dayCell(ed, todayEd, hijriFirst), ui.lp(0, ui.px(48), 1f))
            }
            block.addView(line, ui.lp())
        }
        val key = if (hijriFirst) IslamicDates.legend(h0.second) else days.mapNotNull { ed ->
            val h = PrayerCalc.hijri(ed, prefs)
            IslamicDates.label(h.second, h.first)?.let { l -> l to "${LocalDate.ofEpochDay(ed).dayOfMonth} · ${l.substringBefore(" (")}" }
        }.distinctBy { it.first }.map { it.second }
        for (l in key) block.addView(ui.text(l, Tok.CAPTION, ui.p.muted).apply {
            setPadding(0, ui.px(6), 0, ui.px(6))
            // each line of the key opens the page on that date
            Occasions.keyForLine(l)?.let { k -> setOnClickListener { subBack = null; sub = "occasion:$k"; render() } }
        }, ui.lp())
        return block
    }

    /** Hijri | Gregorian, an outlined pill with the chosen side filled, as on the month widget. */
    private fun calSwitch(hijriFirst: Boolean): View {
        val pill = ui.horizontal().apply {
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = ui.px(20).toFloat(); setStroke(ui.px(1), ui.p.line) }
            setPadding(ui.px(3), ui.px(3), ui.px(3), ui.px(3))
        }
        listOf("Hijri" to true, "Gregorian" to false).forEach { (label, hijri) ->
            val on = hijri == hijriFirst
            pill.addView(ui.text(label, Tok.LABEL, if (on) ui.p.accent else ui.p.text).apply {
                gravity = Gravity.CENTER; minHeight = ui.px(34); setPadding(ui.px(12), 0, ui.px(12), 0)
                if (on) background = ui.round(ui.p.plate, 17f)
                contentDescription = "$label calendar" + if (on) ", selected" else ""
                setOnClickListener { if (!on) { prefs.calendarHijriFirst = hijri; calOffset = 0; render() } }
            })
        }
        return pill
    }

    private fun dayCell(ed: Long, todayEd: Long, hijriFirst: Boolean): View {
        val h = PrayerCalc.hijri(ed, prefs)
        val g = LocalDate.ofEpochDay(ed).dayOfMonth
        val event = IslamicDates.label(h.second, h.first) != null
        val cell = ui.vertical().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, ui.px(5), 0, 0) }
        if (ed == todayEd) cell.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(ui.p.plate); cornerRadius = ui.px(Tok.PLATE).toFloat(); setStroke(ui.px(1.5f), ui.p.accent)
        }
        cell.addView(ui.text((if (hijriFirst) h.first else g).toString(), Tok.BODY, if (event) ui.p.accent else ui.p.text, medium = event).apply { gravity = Gravity.CENTER }, ui.lp())
        cell.addView(ui.text((if (hijriFirst) g else h.first).toString(), Tok.CAPTION, ui.p.muted).apply { gravity = Gravity.CENTER }, ui.lp().apply { topMargin = ui.px(1) })
        // The White Days (Ayyam al-Bid): a thin line under the pair, in the theme's widget accent (red on Grid Notes), as on the month widget
        if (IslamicDates.whiteDay(h.second, h.first)) cell.addView(View(this).apply { background = ui.round(widgetAccent(prefs.theme), 1f) },
            LinearLayout.LayoutParams(ui.px(16), ui.px(1.5f).coerceAtLeast(2)).apply { topMargin = ui.px(2); gravity = Gravity.CENTER_HORIZONTAL })
        // a marked day opens its page
        if (Occasions.keyFor(h.second, h.first) != null) cell.setOnClickListener { openOccasion(h.second, h.first) }
        return cell
    }

    // ---------------------------------------------------------------- Weather

    private fun wxKey(extra: String) = "${prefs.lat},${prefs.lng},${prefs.forecastModel},${prefs.celsius},$extra"

    private fun weather(content: FrameLayout) {
        val col = ui.scrollPage(content)
        ui.tabHeader(col, "Weather", false, prefs.place + " · " + MODEL_NAMES[prefs.forecastModel], "Pull down to refresh", null, gear())
        ui.pullToRefresh(col) { cache.remove(wxKey("main")); render() }
        val unit = if (prefs.celsius) "celsius" else "fahrenheit"
        val wind = if (prefs.celsius) "kmh" else "mph"
        val url = String.format(Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day,surface_pressure" +
            "&hourly=temperature_2m,precipitation_probability,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max,precipitation_sum,wind_speed_10m_max,wind_direction_10m_dominant" +
            "&timezone=auto&forecast_days=7&temperature_unit=%s&wind_speed_unit=%s%s", prefs.lat, prefs.lng, unit, wind, Weather.modelParam(prefs))
        val o = fetched(wxKey("main"), url) ?: run { ui.caption(col, "Loading\u2026"); return }
        if (o.length() == 0) { ui.caption(col, "Couldn't reach the forecast. Check the connection and pull down to refresh."); return }

        val cur = o.getJSONObject("current")
        val daily = o.getJSONObject("daily")
        fun num(v: Double) = if (v.isNaN()) "\u2013" else v.roundToInt().toString()
        fun dArr(k: String, i: Int) = daily.optJSONArray(k)?.optDouble(i) ?: Double.NaN

        val hero = ui.horizontal().apply { gravity = Gravity.BOTTOM; setPadding(ui.px(4), ui.px(4), 0, ui.px(4)) }
        hero.addView(ui.text(num(cur.optDouble("temperature_2m")) + "\u00B0", 72f).apply {
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL); letterSpacing = -0.04f })
        val side = ui.vertical().apply { setPadding(ui.px(14), 0, 0, ui.px(8)) }
        side.addView(ui.text(Weather.word(cur.optInt("weather_code")), Tok.BODY), ui.lp())
        side.addView(ui.text((if (Tr.ar) "العظمى " else "H ") + "${num(dArr("temperature_2m_max", 0))}\u00B0 · " + (if (Tr.ar) "الصغرى " else "L ") + "${num(dArr("temperature_2m_min", 0))}\u00B0", Tok.LABEL, ui.p.muted).apply { setPadding(0, ui.px(4), 0, 0) }, ui.lp())
        side.addView(ui.text("Feels like ${num(cur.optDouble("apparent_temperature"))}\u00B0", Tok.LABEL, ui.p.muted).apply { setPadding(0, ui.px(2), 0, 0) }, ui.lp())
        hero.addView(side)
        col.addView(hero, ui.lp())

        val td = PrayerCalc.today(System.currentTimeMillis())
        val t = PrayerCalc.dayTimes(td, prefs)
        val dayMin = (t[5].at - t[1].at) / 60_000
        fun clock(iso: String?): String = runCatching { java.time.LocalDateTime.parse(iso).atZone(zone).toInstant().toEpochMilli().let { Fmt.time(this, it) } }.getOrDefault("\u2013")
        val tiles = listOf(
            "Humidity" to num(cur.optDouble("relative_humidity_2m")) + "%",
            "Wind" to num(cur.optDouble("wind_speed_10m")) + if (prefs.celsius) " km/h" else " mph",
            "UV" to num(dArr("uv_index_max", 0)),
            "Rain chance" to num(dArr("precipitation_probability_max", 0)) + "%",
            "Rain today" to (dArr("precipitation_sum", 0).let { if (it.isNaN()) "\u2013" else "%.1f mm".format(it) }),
            "Pressure" to num(cur.optDouble("surface_pressure")) + " hPa",
            "Sunrise" to Fmt.time(this, t[1].at),
            "Sunset" to Fmt.time(this, t[5].at),
            "Daylight" to "${dayMin / 60}h ${dayMin % 60}m")
        // As many tiles to a row as fit whole: 2, 3 or 6
        val tileNeed = ui.px(2 * Tok.PAD + Tok.GAP / 2) + tiles.maxOf { maxOf(ui.measure(it.first, Tok.CAPTION), ui.measure(it.second, Tok.BODY)) }
        val per = listOf(3, 2).first { it == 2 || tileNeed * it <= resources.displayMetrics.widthPixels - ui.px(2 * Tok.EDGE) }
        for (r in 0 until (tiles.size + per - 1) / per) {
            val line = ui.horizontal().apply { setPadding(0, ui.px(if (r == 0) 6 else Tok.GAP / 2), 0, 0) }
            for (c in 0 until per) {
                if (r * per + c >= tiles.size) { line.addView(View(this), ui.lp(0, 1, 1f).apply { marginStart = ui.px(Tok.GAP / 2) }); continue }
                val (label, value) = tiles[r * per + c]
                val t = ui.vertical().apply { background = ui.round(ui.cardFill, Tok.RADIUS); setPadding(ui.px(Tok.PAD), ui.px(10), ui.px(Tok.PAD), ui.px(12)) }
                t.addView(ui.text(label, Tok.CAPTION, ui.p.muted), ui.lp())
                t.addView(ui.text(value, Tok.BODY).apply { setPadding(0, ui.px(4), 0, 0) }, ui.lp())
                line.addView(t, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (c > 0) marginStart = ui.px(Tok.GAP / 2) })
            }
            col.addView(line, ui.lp())
        }

        ui.section(col, "Next 24 hours")
        val hourly = o.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val nowMs = System.currentTimeMillis()
        val strip = ui.horizontal().apply { background = ui.round(ui.cardFill, Tok.RADIUS); setPadding(ui.px(8), ui.px(10), ui.px(8), ui.px(10)) }
        var shown = 0
        for (i in 0 until times.length()) {
            val t = runCatching { java.time.LocalDateTime.parse(times.getString(i)).atZone(zone).toInstant().toEpochMilli() }.getOrNull() ?: continue
            if (t < nowMs - 3_600_000L || shown >= 24) continue
            shown++
            val c = ui.vertical().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(ui.px(8), 0, ui.px(8), 0) }
            c.addView(ui.text(if (shown == 1) "Now" else Instant.ofEpochMilli(t).atZone(zone).hour.toString(), Tok.CAPTION, ui.p.muted))
            c.addView(ui.text(num(hourly.getJSONArray("temperature_2m").optDouble(i)) + "\u00B0", Tok.BODY).apply { setPadding(0, ui.px(6), 0, ui.px(6)) })
            val rain = hourly.optJSONArray("precipitation_probability")?.optDouble(i) ?: Double.NaN
            c.addView(ui.text(if (rain.isNaN() || rain < 10) " " else "${rain.roundToInt()}%", Tok.CAPTION, ui.p.accent))
            strip.addView(c)
        }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) }, ui.lp())

        ui.section(col, "Next 7 days")
        val week = ui.card(col)
        val maxs = (0 until 7).map { dArr("temperature_2m_max", it) }.filter { !it.isNaN() }
        val mins = (0 until 7).map { dArr("temperature_2m_min", it) }.filter { !it.isNaN() }
        val lo = mins.minOrNull() ?: 0.0; val hi = maxs.maxOrNull() ?: 1.0
        val dates = daily.getJSONArray("time")
        for (i in 0 until dates.length()) {
            val r = ui.horizontal().apply { minimumHeight = ui.px(Tok.LIST_ROW) }
            val name = if (i == 0) "Today" else LocalDate.parse(dates.getString(i)).format(DateTimeFormatter.ofPattern("EEE", en))
            r.addView(ui.text(name), ui.lp(ui.px(58), ViewGroup.LayoutParams.WRAP_CONTENT))
            r.addView(ui.text(Weather.word(daily.getJSONArray("weather_code").optInt(i)), Tok.LABEL, ui.p.muted), ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(ui.text(num(dArr("temperature_2m_min", i)) + "\u00B0", Tok.BODY, ui.p.muted).apply { gravity = Gravity.END }, ui.lp(ui.px(36), ViewGroup.LayoutParams.WRAP_CONTENT))
            r.addView(RangeBar(this, ui.p, lo, hi, dArr("temperature_2m_min", i), dArr("temperature_2m_max", i)), LinearLayout.LayoutParams(ui.px(72), ui.px(6)).apply { marginStart = ui.px(8); marginEnd = ui.px(8) })
            r.addView(ui.text(num(dArr("temperature_2m_max", i)) + "\u00B0").apply { gravity = Gravity.END }, ui.lp(ui.px(32), ViewGroup.LayoutParams.WRAP_CONTENT))
            // the day's detail under it: rain, wind and UV
            val day = ui.vertical().apply { setPadding(0, ui.px(8), 0, ui.px(8)) }
            day.addView(r, ui.lp())
            val rainPct = dArr("precipitation_probability_max", i); val rainMm = dArr("precipitation_sum", i)
            val windMax = dArr("wind_speed_10m_max", i); val windDir = dArr("wind_direction_10m_dominant", i)
            val bits = listOfNotNull(
                if (rainPct.isNaN()) null else "Rain ${rainPct.roundToInt()}%" + (if (!rainMm.isNaN() && rainMm >= 0.1) " · %.1f mm".format(rainMm) else ""),
                if (windMax.isNaN()) null else "Wind ${windMax.roundToInt()} ${if (prefs.celsius) "km/h" else "mph"}" + (if (windDir.isNaN()) "" else " " + compass(windDir)),
                dArr("uv_index_max", i).let { if (it.isNaN()) null else "UV ${it.roundToInt()}" })
            day.addView(ui.text(bits.joinToString(" · "), Tok.CAPTION, ui.p.muted, lines = 2).apply { setPadding(ui.px(58), ui.px(2), 0, 0) }, ui.lp())
            if (week.childCount > 0) week.addView(View(this).apply { setBackgroundColor(ui.p.line) }, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 1))
            week.addView(day, ui.lp())
        }
        ui.accentLink(col, "Compare forecasts") { sub = "compare"; render() }
        ui.caption(col, "Forecast from Open-Meteo.")
    }

    private fun compare(content: FrameLayout) {
        val col = ui.scrollPage(content)
        ui.header(col, "Compare", { sub = null; render() }, gear())
        ui.subtitle(col, "Each model's own high and low, as published")
        val unit = if (prefs.celsius) "celsius" else "fahrenheit"
        val models = listOf("best_match" to "Auto", "ecmwf_ifs025" to "ECMWF", "gfs_seamless" to "GFS", "icon_seamless" to "ICON")
        val url = String.format(Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=7&temperature_unit=%s&models=%s",
            prefs.lat, prefs.lng, unit, models.joinToString(",") { it.first })
        val o = fetched(wxKey("compare"), url) ?: run { ui.caption(col, "Loading\u2026"); return }
        if (o.length() == 0) { ui.caption(col, "Couldn't reach the forecast."); return }
        val daily = o.getJSONObject("daily")
        val card = ui.card(col)
        val cw = ui.colDp(listOf("44°/44°", "ECMWF"), Tok.LABEL)
        ui.tableRow(card, listOf("") + models.map { it.second }, 0, Tok.LABEL, header = true, col = cw)
        val dates = daily.getJSONArray("time")
        for (i in 0 until dates.length()) {
            val name = if (i == 0) "Today" else LocalDate.parse(dates.getString(i)).format(DateTimeFormatter.ofPattern("EEE", en))
            val cells = models.map { (k, _) ->
                val h = daily.optJSONArray("temperature_2m_max_$k")?.optDouble(i) ?: Double.NaN
                val l = daily.optJSONArray("temperature_2m_min_$k")?.optDouble(i) ?: Double.NaN
                if (h.isNaN() || l.isNaN()) "\u2013" else "${h.roundToInt()}\u00B0/${l.roundToInt()}\u00B0"
            }
            ui.tableRow(card, listOf(name) + cells, 0, Tok.LABEL, col = cw)
        }
        ui.caption(col, "Auto is Open-Meteo Auto, the forecast this app uses by default: it takes the highest-resolution model for your location at each point of the forecast. The other columns are each model's own forecast, not averaged.")
    }

    /** Wind direction as one of eight compass points: where the wind comes from. */
    private fun compass(deg: Double): String = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(((deg % 360) + 382.5) / 45).toInt() % 8]

    /** JSON from the cache, or null while it loads (then the page redraws). An empty object means it failed. */
    private fun fetched(key: String, url: String): JSONObject? {
        cache[key]?.let { (at, o) -> if (System.currentTimeMillis() - at < 20 * 60_000L) return o }
        if (key in loading) return null
        loading += key
        Thread {
            val body = Weather.get(url)
            val o = body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
            runOnUiThread {
                loading -= key
                cache[key] = (if (o.length() == 0) 0L else System.currentTimeMillis()) to o
                if (tab == "weather") render()
            }
        }.start()
        return null
    }

    // ---------------------------------------------------------------- Qibla

    private fun qiblaPage(content: FrameLayout) {
        val col = ui.scrollPage(content)
        val bearing0 = run {
            val la = Math.toRadians(prefs.lat); val ln = Math.toRadians(prefs.lng)
            ((Math.toDegrees(atan2(sin(Math.toRadians(39.8262) - ln), cos(la) * tan(Math.toRadians(21.4225)) - sin(la) * cos(Math.toRadians(39.8262) - ln))) + 360) % 360).toFloat()
        }
        val dist0 = FloatArray(1).also { Location.distanceBetween(prefs.lat, prefs.lng, 21.4225, 39.8262, it) }
        val camBtn = android.widget.FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setStroke(ui.px(1.5f), ui.p.text) }
            addView(TabIcon(this@MainActivity, "camera", ui.p.text), android.widget.FrameLayout.LayoutParams(ui.px(22), ui.px(22), Gravity.CENTER))
            contentDescription = "Qibla on the camera"; isClickable = true; isFocusable = true
            setOnClickListener { startActivity(Intent(this@MainActivity, QiblaCameraActivity::class.java)) }
        }
        val actions = arrayOf(gear())
        ui.tabHeader(col, "Qibla", false, prefs.place, "${bearing0.roundToInt()}\u00B0 from north · ${"%,d".format((dist0[0] / 1000).roundToInt())} km to the Kaaba", null, *actions)
        val lat = Math.toRadians(prefs.lat); val lng = Math.toRadians(prefs.lng)
        val kLat = Math.toRadians(21.4225); val kLng = Math.toRadians(39.8262)
        val bearing = ((Math.toDegrees(atan2(sin(kLng - lng), cos(lat) * tan(kLat) - sin(lat) * cos(kLng - lng))) + 360) % 360).toFloat()
        val dist = FloatArray(1)
        Location.distanceBetween(prefs.lat, prefs.lng, 21.4225, 39.8262, dist)
        val v = QiblaView(this, ui.p, bearing)
        qibla = v
        // the dial, with the camera button beside the turn readout
        val dialBox = FrameLayout(this)
        dialBox.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(420)))
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
            dialBox.addView(camBtn, FrameLayout.LayoutParams(ui.px(Tok.BUTTON), ui.px(Tok.BUTTON), Gravity.TOP or Gravity.END).apply { topMargin = ui.px(45); marginEnd = ui.px(48) })
        // the map: the Qibla line over the streets, with no compass; mirrored on the left of the readout
        val mapBtn = android.widget.FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setStroke(ui.px(1.5f), ui.p.text) }
            addView(TabIcon(this@MainActivity, "map", ui.p.text), android.widget.FrameLayout.LayoutParams(ui.px(22), ui.px(22), Gravity.CENTER))
            contentDescription = "Qibla on a map"; isClickable = true; isFocusable = true
            setOnClickListener { startActivity(Intent(this@MainActivity, QiblaMapActivity::class.java)) }
        }
        dialBox.addView(mapBtn, FrameLayout.LayoutParams(ui.px(Tok.BUTTON), ui.px(Tok.BUTTON), Gravity.TOP or Gravity.START).apply { topMargin = ui.px(45); marginStart = ui.px(48) })
        col.addView(dialBox, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(420)).apply { topMargin = ui.px(4) })
        val sensor = if (Compass(this, {}, { _, _ -> }).available) Unit else null
        val tip = ui.horizontal().apply { gravity = Gravity.TOP; background = ui.round(ui.cardFill, Tok.RADIUS); setPadding(ui.px(Tok.PAD), ui.px(Tok.PAD), ui.px(Tok.PAD), ui.px(Tok.PAD)) }
        accuracyDot = View(this).apply { background = ui.oval(ui.p.muted) }
        tip.addView(accuracyDot, LinearLayout.LayoutParams(ui.px(8), ui.px(8)).apply { topMargin = ui.px(6); marginEnd = ui.px(12) })
        val tt = ui.vertical()
        accuracyText = ui.text(if (sensor == null) "No compass on this phone" else "Checking the compass\u2026", Tok.BODY)
        tt.addView(accuracyText, ui.lp())
        accuracyHint = ui.text(if (sensor == null) "Use the bearing above with a separate compass." else HINT_FLAT,
            Tok.LABEL, ui.p.muted, lines = 5).apply { setPadding(0, ui.px(3), 0, 0); setLineSpacing(0f, 1.15f) }
        tt.addView(accuracyHint, ui.lp())
        val calSheet = CalibrateSheet(this, ui)
        if (sensor != null) tt.addView(ui.text("Calibrate", Tok.LABEL, ui.p.text, medium = true).apply {
            gravity = Gravity.CENTER; setPadding(ui.px(16), ui.px(6), ui.px(16), ui.px(6)); minHeight = ui.px(36)
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = ui.px(18).toFloat(); setStroke(ui.px(1.5f), ui.p.text) }
            isClickable = true; setOnClickListener { calSheet.show() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.px(10) })
        tip.addView(tt, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(tip, ui.lp().apply { topMargin = ui.px(Tok.GAP) })
        declination = Kaaba.declination(prefs.lat, prefs.lng)
        val cmp = Compass(this, { r ->
            calSheet.turn(r)
            SensorManager.getOrientation(r, ori)
            // the compass points to magnetic north; the Qibla's bearing is from true north
            qibla?.setHeading(((Math.toDegrees(ori[0].toDouble()) + declination + 0f + 360) % 360).toFloat())
        }, { lvl, er -> level = lvl; errDeg = er?.roundToInt()?.coerceAtLeast(1); showAccuracy(); calSheet.update(lvl, er) },
            prefs.lat, prefs.lng, { bad -> interference = bad; showAccuracy() })
        compass = cmp
        if (cmp.available) cmp.start()
    }

    private val HINT_FLAT = "Hold the phone flat, away from metal. When the gold arc closes, you are facing the Qibla."

    private fun stopCompass() {
        compass?.stop(); compass = null
        qibla = null
    }
    private var compass: Compass? = null

    private val rot = FloatArray(9)
    private val ori = FloatArray(3)
    override fun onSensorChanged(e: SensorEvent) {}
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    /** Compass accuracy as Android reports it (High, Medium, Low, Unreliable), with the error in degrees when known. */
    private fun showAccuracy() {
        if (interference) {
            accuracyText?.text = Tr.t("Qibla direction may not be accurate")
            accuracyHint?.text = Tr.t("There may be magnetic interference nearby. For a more accurate result, move away from metal and electronics, then try again.")
            accuracyDot?.background = ui.oval(0xFFE08A6B.toInt())
            return
        }
        val (word, colour) = when (level) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High" to 0xFF7BC79A.toInt()
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium" to ui.p.accent
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low" to 0xFFE08A6B.toInt()
            SensorManager.SENSOR_STATUS_UNRELIABLE -> "Unreliable" to 0xFFE06A5C.toInt()
            else -> return
        }
        accuracyText?.text = Tr.t("Compass accuracy: $word" + (errDeg?.let { " · \u00B1$it\u00B0" } ?: ""))
        accuracyHint?.text = Tr.t(HINT_FLAT)
        accuracyDot?.background = ui.oval(colour)
    }
    private var level = -2
    private var errDeg: Int? = null
    private var declination = 0f
    private var accuracyText: android.widget.TextView? = null
    private var accuracyHint: android.widget.TextView? = null
    private var interference = false
    private var accuracyDot: View? = null

    // ---------------------------------------------------------------- First run

    private fun setup(content: FrameLayout) {
        val col = ui.scrollPage(content)
        when (setupStep) {
            1 -> {
                ui.header(col, "Where are you?", null)
                ui.subtitle(col, "Step 1 of 3. Now: ${prefs.place}")
                PlacePicker(this, ui, { setupStep = 2; render() }, { phoneLocation() }).build(col)
                val t = ui.card(col, Tok.GAP)
                ui.switchRow(t, "Travel mode", prefs.travelMode, "Follows you to a new city. Needs location set to Allow all the time") {
                    prefs.travelMode = it; if (it) askAlways()
                }
                ui.primary(col, "Next") { setupStep = 2; render() }
            }
            2 -> {
                ui.header(col, "Calculation", { onBackPressed() })
                ui.subtitle(col, "Step 2 of 3. You can change each part later in Settings.")
                val c = ui.card(col)
                val uq = prefs.ishaAuth == Method.UMM_AL_QURA.name && !prefs.hanafiAsr
                ui.choiceRow(c, "Umm al-Qura (official)", uq, "Asr Standard · Isha 90 min after Maghrib") {
                    prefs.fajrAuth = Method.UMM_AL_QURA; prefs.hanafiAsr = false; prefs.ishaAuth = Method.UMM_AL_QURA.name; prefs.maghribEndsWhite = false; prefs.ramadanDelay = true; render()
                }
                ui.choiceRow(c, "Hanafi", prefs.hanafiAsr && prefs.ishaAuth == ISHA_WHITE, "Asr at twice the shadow · Isha at the white twilight") {
                    prefs.hanafiAsr = true; prefs.ishaAuth = ISHA_WHITE; prefs.maghribEndsWhite = true; prefs.ramadanDelay = false; render()
                }
                ui.choiceRow(c, "Shafi'i, Maliki, Hanbali", !prefs.hanafiAsr && prefs.ishaAuth == ISHA_RED, "Asr at equal shadow · Isha at the red twilight") {
                    prefs.hanafiAsr = false; prefs.ishaAuth = ISHA_RED; prefs.maghribEndsWhite = false; prefs.ramadanDelay = false; render()
                }
                ui.primary(col, "Next") { setupStep = 3; render() }
            }
            else -> {
                ui.header(col, "Notifications", { onBackPressed() })
                ui.subtitle(col, "Step 3 of 3. A short tone at each adhan. Off unless you turn it on.")
                val c = ui.card(col)
                ui.switchRow(c, "Notify at each adhan", prefs.notifyOn) { prefs.notifyOn = it; if (it) askNotify() }
                ui.primary(col, "Done") {
                    prefs.setupDone = true; setupStep = 0
                    Alerts.schedule(applicationContext); SalahWidgetProvider.refreshAll(this); render()
                }
            }
        }
    }

    private fun askNotify() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !Alerts.canNotify(this)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
    }

    private fun phoneLocation() {
        if (!Here.granted(this)) { requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOC); return }
        Here.fresh(this) { loc ->
            if (loc == null) { Toast.makeText(this, "Couldn't find your location. Check that location is on.", Toast.LENGTH_LONG).show(); return@fresh }
            Prefs(this).travelMode = true // the phone's location keeps following the phone
            Here.use(this, loc) { render() }
            if (setupStep == 1) setupStep = 2
            render()
        }
    }

    /**
     * "Allow all the time" is never offered in Android's first location prompt. The app asks for
     * location first; once that is allowed, Android opens a page that has "Allow all the time".
     */
    private fun askAlways() {
        when {
            !Here.granted(this) -> requestPermissions(
                if (android.os.Build.VERSION.SDK_INT == 29) arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_ALWAYS)
            !Here.always(this) -> requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), REQ_BG)
        }
    }

    /** Travel mode, checked each time the app opens. */
    private fun travelCheck() {
        Here.travel(this, background = false) { moved ->
            if (!moved || isFinishing) return@travel
            mosques = null; cache.clear(); render()
            Toast.makeText(this, "Location updated: ${Prefs(this).place}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (requestCode == REQ_LOC && ok) phoneLocation()
        if (requestCode == REQ_ALWAYS && ok && android.os.Build.VERSION.SDK_INT >= 30) askAlways()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode == REQ_PDF && resultCode == RESULT_OK) {
            val ok = runCatching { contentResolver.openOutputStream(uri)!!.use { Timetable.pdf(this, prefs, month.year, month.monthValue, it) } }.isSuccess
            Toast.makeText(this, if (ok) "Timetable saved" else "Couldn't save the timetable", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val REQ_LOC = 7
        private const val REQ_NOTIFY = 8
        private const val REQ_PDF = 9
        private const val REQ_ALWAYS = 10
        private const val REQ_BG = 11
        private val cache = HashMap<String, Pair<Long, JSONObject>>()
        private val loading = HashSet<String>()
    }
}

/** A day's low-to-high range on the week's scale. */
class RangeBar(context: Context, private val p: Palette, private val lo: Double, private val hi: Double,
               private val a: Double, private val b: Double) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val r = height / 2f
        paint.color = p.ctrl
        c.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, paint)
        if (a.isNaN() || b.isNaN() || hi <= lo) return
        val x0 = ((a - lo) / (hi - lo) * width).toFloat(); val x1 = ((b - lo) / (hi - lo) * width).toFloat()
        paint.color = p.accent
        c.drawRoundRect(RectF(x0, 0f, maxOf(x1, x0 + height), height.toFloat()), r, r, paint)
    }
}

/**
 * The Qibla compass: a dial that turns with the phone, the Kaaba at the centre, and a gold arc from
 * where the phone points to the Qibla. The arc shrinks as you turn and closes when you face it.
 */
class QiblaView(context: Context, private val p: Palette, private val bearing: Float) : View(context) {
    private var shown = 0f
    private var started = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = context.resources.displayMetrics.density
    private val fs = context.resources.configuration.fontScale

    fun setHeading(h: Float) {
        if (!started) { shown = h; started = true }
        var diff = h - shown
        if (diff > 180) diff -= 360
        if (diff < -180) diff += 360
        shown = (shown + diff * 0.2f + 360) % 360
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val topText = 78 * d * fs
        val r = minOf(w / 2f - 24 * d, (height - topText) / 2f - 18 * d)
        val cx = w / 2f; val cy = topText + 16 * d + r
        // turn still to make: -180..180, positive = turn right
        var turn = bearing - shown
        if (turn > 180) turn -= 360
        if (turn < -180) turn += 360
        val facing = kotlin.math.abs(turn) < 3

        // instruction
        paint.style = Paint.Style.FILL; paint.textAlign = Paint.Align.CENTER
        paint.color = p.muted; paint.textSize = 13 * d * fs; paint.letterSpacing = 0.06f
        c.drawTextT(if (!started) "QIBLA" else if (facing) "FACING THE QIBLA" else if (turn > 0) "TURN RIGHT" else "TURN LEFT", cx, 18 * d * fs, paint)
        paint.letterSpacing = 0f
        paint.color = p.accent; paint.textSize = 44 * d * fs; paint.isFakeBoldText = true
        c.drawTextT(if (!started) "${bearing.roundToInt()}\u00B0" else if (facing) "\u2713" else "${kotlin.math.abs(turn).roundToInt()}\u00B0", cx, 66 * d * fs, paint)
        paint.isFakeBoldText = false

        // dial face
        paint.color = p.card; c.drawCircle(cx, cy, r, paint)
        c.save(); c.rotate(-shown, cx, cy)
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 72) {
            val big = i % 6 == 0
            paint.color = if (big) p.muted else dim(p.muted, 0.45f)
            paint.strokeWidth = (if (big) 2f else 1.2f) * d
            c.save(); c.rotate(i * 5f, cx, cy)
            c.drawLine(cx, cy - r + 4 * d, cx, cy - r + (if (big) 16 else 10) * d, paint)
            c.restore()
        }
        paint.style = Paint.Style.FILL; paint.textSize = 14 * d * fs; paint.isFakeBoldText = true
        for ((i, l) in listOf("N", "E", "S", "W").withIndex()) {
            c.save(); c.rotate(i * 90f, cx, cy)
            paint.color = if (i == 0) p.accent else p.muted
            c.drawTextT(l, cx, cy - r + 36 * d, paint)
            c.restore()
        }
        paint.isFakeBoldText = false
        // the Qibla line from the Kaaba outwards
        c.save(); c.rotate(bearing, cx, cy)
        paint.style = Paint.Style.STROKE; paint.color = p.accent; paint.strokeWidth = 4 * d
        c.drawLine(cx, cy - 34 * d, cx, cy - r + 4 * d, paint)
        c.restore()
        c.restore()

        // the turn still to make, along the rim from the top (where the phone points)
        if (started && !facing) {
            paint.style = Paint.Style.STROKE; paint.color = p.accent; paint.strokeWidth = 5 * d
            val rr = r + 8 * d
            c.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), -90f, turn, false, paint)
        }
        // phone direction marker
        paint.style = Paint.Style.FILL; paint.color = p.text
        c.drawPath(Path().apply { moveTo(cx - 8 * d, cy - r - 22 * d); lineTo(cx + 8 * d, cy - r - 22 * d); lineTo(cx, cy - r - 10 * d); close() }, paint)

        // the Kaaba at the centre
        val k = 17 * d
        val cube = Path().apply { moveTo(cx, cy - k); lineTo(cx + k, cy - k * 0.55f); lineTo(cx + k, cy + k * 0.6f); lineTo(cx, cy + k); lineTo(cx - k, cy + k * 0.6f); lineTo(cx - k, cy - k * 0.55f); close() }
        paint.color = p.bg; c.drawPath(cube, paint)
        paint.style = Paint.Style.STROKE; paint.color = p.accent; paint.strokeWidth = 2 * d; paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(cube, paint)
        c.drawPath(Path().apply { moveTo(cx - k, cy - k * 0.55f); lineTo(cx, cy - k * 0.1f); lineTo(cx + k, cy - k * 0.55f); moveTo(cx, cy - k * 0.1f); lineTo(cx, cy + k) }, paint)
        paint.style = Paint.Style.FILL
    }

    private fun dim(c: Int, a: Float) = android.graphics.Color.argb((255 * a).toInt(), android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c))
}
