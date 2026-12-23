package com.mishkat.salahwidget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

/**
 * The Qibla on a map: a line from where you are to the Kaaba, drawn over OpenStreetMap, north up.
 * It needs no compass, so magnetic interference cannot throw it off: you line it up with the streets
 * and walls around you.
 *
 * OpenStreetMap's tile rules are kept: a stable name of our own in every request, no Referer, the
 * contributors credited on screen, tiles cached for 7 days, and only what is on screen is fetched.
 */
object MapTiles {
    /** The one place the tile address lives, so another provider can replace it. */
    const val URL = "https://tile.openstreetmap.org/%d/%d/%d.png"
    const val CREDIT = "\u00A9 OpenStreetMap contributors"
    const val CREDIT_LINK = "https://www.openstreetmap.org/copyright"
    const val AGENT = "Mawqut/1 (Android prayer times app; github.com/mishkat-taiba/Salah-Time-Widget-)"
    const val KEEP_MS = 7L * 24 * 3600 * 1000
}

class QiblaMapActivity : Activity() {
    private lateinit var map: QiblaMapView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ui = Ui(this)
        val prefs = Prefs(this)
        map = QiblaMapView(this, ui.p, { finish() })
        // start at the saved place, then move to a fresh GPS fix
        map.setPosition(prefs.lat, prefs.lng, null)
        Here.last(this)?.let { map.setPosition(it.latitude, it.longitude, it.accuracy) }
        Here.fresh(this) { l -> if (l != null) map.setPosition(l.latitude, l.longitude, l.accuracy) }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(ui.p.bg or 0xFF000000.toInt())
            addView(map, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        })
    }

    override fun onDestroy() { super.onDestroy(); map.close() }
}

class QiblaMapView(context: Context, private val p: Palette, private val onClose: () -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    private val fs = resources.configuration.fontScale
    private fun dp(v: Float) = v * d
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val medium = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    private val panel = if (p.light) (p.card and 0xFFFFFF) or (0xEB shl 24) else (p.bg and 0xFFFFFF) or (0xE0 shl 24)

    /** The tiles drawn larger than 256 px on dense screens, so streets and names stay readable. */
    private val tilePx = 256f * maxOf(1f, d * 0.62f)
    /** Zoom as a fraction: whole steps pick the tiles, the rest scales them. */
    private var zoom = 17.0
    private var lat = 0.0; private var lng = 0.0; private var acc: Float? = null
    /** The map's centre, as world coordinates at zoom 0 (0..1). Dragging moves it away from you. */
    private var cxw = 0.5; private var cyw = 0.5
    private var followed = true

    private val mem = object : LruCache<String, Bitmap>(64) {}
    private val loading = HashSet<String>()
    /** Tiles that failed, and when: not asked again for 30 s, so no network means no flood of requests. */
    private val failed = HashMap<String, Long>()
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val dir = File(context.cacheDir, "tiles")

    fun setPosition(la: Double, ln_: Double, accuracy: Float?) {
        lat = la; lng = ln_; acc = accuracy
        if (followed) { cxw = wx(lng); cyw = wy(lat) }
        invalidate()
    }

    fun close() = pool.shutdownNow()

    private fun wx(lon: Double) = (lon + 180.0) / 360.0
    private fun wy(la: Double): Double { val r = Math.toRadians(la); return (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 }

    // ------------------------------------------------------------ gestures

    private var lastX = 0f; private var lastY = 0f; private var dragging = false
    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(det: ScaleGestureDetector): Boolean {
            zoom = (zoom + ln(det.scaleFactor.toDouble()) / ln(2.0)).coerceIn(4.0, 19.0); invalidate(); return true
        }
    })
    private val closeRect = RectF(); private val creditRect = RectF(); private val meRect = RectF()

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y; dragging = false }
            MotionEvent.ACTION_MOVE -> if (!scaler.isInProgress && e.pointerCount == 1) {
                val dx = e.x - lastX; val dy = e.y - lastY
                if (dragging || abs(dx) + abs(dy) > dp(6f)) {
                    dragging = true; followed = false
                    val world = tilePx * 2.0.pow(zoom)
                    cxw -= dx / world; cyw -= dy / world
                    lastX = e.x; lastY = e.y; invalidate()
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> dragging = true
            MotionEvent.ACTION_UP -> if (!dragging) {
                when {
                    closeRect.contains(e.x, e.y) -> onClose()
                    creditRect.contains(e.x, e.y) -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MapTiles.CREDIT_LINK))) }
                    meRect.contains(e.x, e.y) -> { followed = true; cxw = wx(lng); cyw = wy(lat); zoom = 17.0; invalidate() }
                }
            }
        }
        return true
    }

    // ------------------------------------------------------------ drawing

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val z = floor(zoom).toInt().coerceIn(0, 19)
        val k = 2.0.pow(zoom - z).toFloat()
        val ts = tilePx * k
        val n = 1 shl z
        // the screen's top-left corner in tile coordinates
        val ox = cxw * n - w / 2 / ts; val oy = cyw * n - h / 2 / ts
        val tx0 = floor(ox).toInt(); val ty0 = floor(oy).toInt()
        val tx1 = floor(ox + w / ts).toInt(); val ty1 = floor(oy + h / ts).toInt()
        paint.color = if (p.light) 0xFFE8E4DC.toInt() else 0xFF1A1F26.toInt(); paint.style = Paint.Style.FILL
        c.drawRect(0f, 0f, w, h, paint)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            if (ty < 0 || ty >= n) continue
            val x = ((tx % n) + n) % n
            val bmp = tile(z, x, ty)
            val left = ((tx - ox) * ts).toFloat(); val top = ((ty - oy) * ts).toFloat()
            if (bmp != null) c.drawBitmap(bmp, null, RectF(left, top, left + ts, top + ts), paint)
        }
        // in dark themes, the map is dimmed a little so the line stands out
        if (!p.light) { paint.color = 0x33000000; c.drawRect(0f, 0f, w, h, paint) }

        // you, and the line to the Kaaba from you
        val world = tilePx * 2.0.pow(zoom)
        val mx = (w / 2 + (wx(lng) - cxw) * world).toFloat()
        val my = (h / 2 + (wy(lat) - cyw) * world).toFloat()
        val bearing = Kaaba.bearing(lat, lng)
        // the map keeps angles true where you are, so the bearing can be drawn as it is
        val rad = Math.toRadians(bearing.toDouble())
        val len = (w + h) * 2
        val ex = mx + (sin(rad) * len).toFloat(); val ey = my - (cos(rad) * len).toFloat()
        paint.strokeCap = Paint.Cap.ROUND
        paint.style = Paint.Style.STROKE; paint.color = 0x99000000.toInt(); paint.strokeWidth = dp(7f)
        c.drawLine(mx, my, ex, ey, paint)
        paint.color = p.accent; paint.strokeWidth = dp(4f)
        c.drawLine(mx, my, ex, ey, paint)
        // the accuracy of your position, as a soft circle
        acc?.let {
            val metresPerPx = 40075016.686 * cos(Math.toRadians(lat)) / world
            paint.style = Paint.Style.FILL; paint.color = 0x332F80ED
            c.drawCircle(mx, my, (it / metresPerPx).toFloat().coerceAtLeast(dp(10f)), paint)
        }
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        c.drawCircle(mx, my, dp(9f), paint)
        paint.color = 0xFF2F80ED.toInt()
        c.drawCircle(mx, my, dp(6.5f), paint)

        top(c, w)
        bottom(c, w, h, bearing)
        credit(c, w, h)
    }

    private fun top(c: Canvas, w: Float) {
        val r = dp(22f)
        // close, top right
        val cx = w - dp(16f) - r; val cy = dp(40f) + r
        closeRect.set(cx - r - dp(8f), cy - r - dp(8f), cx + r + dp(8f), cy + r + dp(8f))
        paint.style = Paint.Style.FILL; paint.color = panel
        c.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2.2f); paint.color = p.text; paint.strokeCap = Paint.Cap.ROUND
        val a = dp(7f)
        c.drawLine(cx - a, cy - a, cx + a, cy + a, paint); c.drawLine(cx - a, cy + a, cx + a, cy - a, paint)
        // back to you, below it
        val my = cy + 2 * r + dp(12f)
        meRect.set(cx - r - dp(8f), my - r - dp(8f), cx + r + dp(8f), my + r + dp(8f))
        paint.style = Paint.Style.FILL; paint.color = panel
        c.drawCircle(cx, my, r, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2f); paint.color = if (followed) p.accent else p.text
        c.drawCircle(cx, my, dp(7f), paint)
        c.drawLine(cx, my - dp(12f), cx, my - dp(8f), paint); c.drawLine(cx, my + dp(8f), cx, my + dp(12f), paint)
        c.drawLine(cx - dp(12f), my, cx - dp(8f), my, paint); c.drawLine(cx + dp(8f), my, cx + dp(12f), my, paint)
    }

    private fun bottom(c: Canvas, w: Float, h: Float, bearing: Float) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(16f) * fs; typeface = medium; color = p.text }
        val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(12.5f) * fs; color = p.muted }
        val title = "Qibla ${bearing.roundToInt()}\u00B0 from north \u00B7 ${"%,d".format(Kaaba.km(lat, lng))} km"
        val body = "Line the gold line up with the streets and walls around you. It needs no compass." +
            (acc?.let { " Your position is within about ${it.roundToInt()} m." } ?: " Finding your position\u2026")
        val room = w - dp(28f) - dp(32f)
        val lines = wrapText(body, sp, room)
        val boxH = dp(14f) + tp.textSize + dp(6f) + lines.size * sp.textSize * 1.3f + dp(10f)
        val bot = h - dp(40f) - dp(22f)
        val box = RectF(dp(14f), bot - boxH, w - dp(14f), bot)
        paint.style = Paint.Style.FILL; paint.color = panel
        c.drawRoundRect(box, dp(16f), dp(16f), paint)
        c.drawTextT(title, box.left + dp(16f), box.top + dp(14f) + tp.textSize * 0.9f, tp)
        var y = box.top + dp(20f) + tp.textSize + sp.textSize
        for (l in lines) { c.drawTextT(l, box.left + dp(16f), y, sp); y += sp.textSize * 1.3f }
    }

    /** OpenStreetMap's credit, bottom right, always shown; it opens their copyright page. */
    private fun credit(c: Canvas, w: Float, h: Float) {
        val cp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(11f) * fs; color = p.text; textAlign = Paint.Align.RIGHT }
        val tw = cp.measureTextT(MapTiles.CREDIT)
        val y = h - dp(40f)
        creditRect.set(w - dp(14f) - tw - dp(12f), y - dp(6f), w - dp(8f), y + cp.textSize + dp(6f))
        paint.style = Paint.Style.FILL; paint.color = panel
        c.drawRoundRect(creditRect, dp(6f), dp(6f), paint)
        c.drawTextT(MapTiles.CREDIT, w - dp(20f), y + cp.textSize * 0.85f, cp)
    }

    private fun wrapText(s: String, p: Paint, room: Float): List<String> {
        val out = ArrayList<String>(); var cur = ""
        for (word in s.split(" ")) {
            val t = if (cur.isEmpty()) word else "$cur $word"
            if (p.measureTextT(t) <= room || cur.isEmpty()) cur = t else { out += cur; cur = word }
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    // ------------------------------------------------------------ tiles

    /** A tile from memory, else from the 7-day cache on disk, else fetched in the background. */
    private fun tile(z: Int, x: Int, y: Int): Bitmap? {
        val key = "$z/$x/$y"
        mem.get(key)?.let { return it }
        if (key in loading) return null
        failed[key]?.let { if (System.currentTimeMillis() - it < 30_000) return null }
        loading += key
        pool.execute {
            val f = File(dir, "$z/$x/$y.png")
            var bmp: Bitmap? = null
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < MapTiles.KEEP_MS) bmp = BitmapFactory.decodeFile(f.path)
            if (bmp == null) runCatching {
                val con = (URL(MapTiles.URL.format(z, x, y)).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", MapTiles.AGENT)
                    connectTimeout = 10_000; readTimeout = 15_000
                    // an expired tile asks only whether it changed
                    if (f.exists()) ifModifiedSince = f.lastModified()
                }
                when (con.responseCode) {
                    200 -> {
                        val bytes = con.inputStream.use { it.readBytes() }
                        f.parentFile?.mkdirs(); f.writeBytes(bytes)
                        bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                    304 -> { f.setLastModified(System.currentTimeMillis()); bmp = BitmapFactory.decodeFile(f.path) }
                }
                con.disconnect()
            }
            // with no network, an old tile is still better than none
            if (bmp == null && f.exists()) bmp = BitmapFactory.decodeFile(f.path)
            main.post {
                loading -= key
                val b = bmp
                if (b != null) { failed.remove(key); mem.put(key, b); invalidate() } else failed[key] = System.currentTimeMillis()
            }
        }
        return null
    }
}
