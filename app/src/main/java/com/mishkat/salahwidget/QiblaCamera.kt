package com.mishkat.salahwidget

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** The Kaaba's position. */
object Kaaba {
    const val LAT = 21.4225
    const val LNG = 39.8262
    /** Bearing from true north, in degrees, from a place to the Kaaba. */
    fun bearing(lat: Double, lng: Double): Float {
        val la = Math.toRadians(lat); val ln = Math.toRadians(lng)
        val kLat = Math.toRadians(LAT); val kLng = Math.toRadians(LNG)
        return ((Math.toDegrees(atan2(sin(kLng - ln), cos(la) * tan(kLat) - sin(la) * cos(kLng - ln))) + 360) % 360).toFloat()
    }
    fun km(lat: Double, lng: Double): Int = FloatArray(1).also { Location.distanceBetween(lat, lng, LAT, LNG, it) }.let { (it[0] / 1000).roundToInt() }
    /** How far magnetic north is from true north here, in degrees east. The phone's compass points to magnetic north. */
    fun declination(lat: Double, lng: Double): Float =
        GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis()).declination
}

/**
 * The phone's orientation for the Qibla. Movement comes from the gyroscope (Android's game rotation sensor, which
 * uses no magnetometer), so it is smooth and keeps with the camera picture. It does not know where north is: the
 * magnetometer supplies that, averaged over about two seconds, so its noise and a shaking hand do not reach the screen.
 * A phone with no gyroscope falls back to the accelerometer and magnetometer.
 * onTurn gets the rotation matrix (device to world: x east, y north, z up).
 */
class Compass(context: Context, private val onTurn: (FloatArray) -> Unit, private val onAccuracy: (Int, Float?) -> Unit,
              lat: Double = 0.0, lng: Double = 0.0, private val onField: (Boolean) -> Unit = {}) : SensorEventListener {
    /** The earth's field here: its strength (microtesla) and dip below the horizon (degrees). */
    private val expected = GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis())
    private val expStrength = expected.fieldStrength / 1000f
    private val expDip = expected.inclination
    private val sm = context.getSystemService(SensorManager::class.java)
    private val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val rotv = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val game = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    val available get() = (accel != null && mag != null) || rotv != null
    private val raw get() = accel != null && mag != null
    /** True once the gyroscope is giving the movement: no more smoothing is needed. */
    var steady = false; private set
    private val g = FloatArray(3); private val m = FloatArray(3)
    private var hasG = false; private var hasM = false
    private val r = FloatArray(9)
    private val gr = FloatArray(9)
    private val out = FloatArray(9)
    // the turn that brings the gyroscope's own frame round to magnetic north, averaged on the circle
    private var offSin = 0.0; private var offCos = 0.0
    private var offN = 0; private var offAt = 0L
    private var level = -2
    private var err: Float? = null

    fun start() {
        offN = 0; offAt = 0L; fieldAt = 0L; fieldSince = 0L
        if (raw) {
            sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
            sm.registerListener(this, mag, SensorManager.SENSOR_DELAY_GAME)
            game?.let { sm.registerListener(this, it, 10_000) }
        }
        rotv?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }
    fun stop() { sm.unregisterListener(this); steady = false }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> { smooth(g, e.values, hasG, 0.15f); hasG = true }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                smooth(m, e.values, hasM, 0.15f); hasM = true
                if (steady) { north(e.values, e.timestamp); return }
            }
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(gr, e.values); steady = true
                if (offN < 5) return // a few readings of north first
                val k = kotlin.math.hypot(offSin, offCos); if (k < 1e-6) return
                val s = (offSin / k).toFloat(); val c = (offCos / k).toFloat()
                for (i in 0..2) { out[i] = c * gr[i] - s * gr[3 + i]; out[3 + i] = s * gr[i] + c * gr[3 + i]; out[6 + i] = gr[6 + i] }
                onTurn(out); return
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                if (e.values.size > 4 && e.values[4] >= 0f) {
                    val de = Math.toDegrees(e.values[4].toDouble()).toFloat()
                    if (err == null || abs(de - err!!) >= 0.5f) { err = de; onAccuracy(level, err) }
                }
                if (!raw) { SensorManager.getRotationMatrixFromVector(r, e.values); onTurn(r) }
                return
            }
        }
        if (!steady && hasG && hasM && SensorManager.getRotationMatrix(r, null, g, m)) {
            onTurn(r)
            val v = FloatArray(3) { r[3 * it] * m[0] + r[3 * it + 1] * m[1] + r[3 * it + 2] * m[2] }
            checkField(v, e.timestamp)
        }
    }

    /** One magnetometer reading, turned into the gyroscope's frame: where north lies in it. Quick at first, then slow. */
    private fun north(v: FloatArray, at: Long) {
        val w = FloatArray(3) { gr[3 * it] * v[0] + gr[3 * it + 1] * v[1] + gr[3 * it + 2] * v[2] }
        val h = kotlin.math.hypot(w[0].toDouble(), w[1].toDouble())
        if (h < 1.0) return
        // the turn that carries the horizontal field (w0, w1) onto north (0, 1)
        val s = w[0] / h; val c = w[1] / h
        val dt = if (offAt == 0L) 0.02 else ((at - offAt) / 1e9).coerceIn(0.0, 0.2)
        offAt = at; offN++
        val k = maxOf(dt / 2.0, 1.0 / offN)
        offSin += (s - offSin) * k; offCos += (c - offCos) * k
        checkField(w, at)
    }

    private var disturbed = false
    private var fieldSince = 0L
    private var fieldAt = 0L
    private val f = FloatArray(3)

    /**
     * Interference: metal and electronics bend the field, and the compass can still rate itself High.
     * The warning comes on only when the field is well off (strength by 30%, or dip by 18 degrees) for two seconds, and goes
     * only when it is clearly good again (15%, 9 degrees) for two seconds. In between it stays as it is, so passing a lamp or a
     * table does not switch it on and off.
     */
    private fun checkField(w: FloatArray, at: Long) {
        val dt = if (fieldAt == 0L) 1.0 else ((at - fieldAt) / 1e9).coerceIn(0.0, 0.5)
        fieldAt = at
        val k = minOf(1.0, dt / 0.5).toFloat()
        for (i in 0..2) f[i] += (w[i] - f[i]) * k
        val flat = kotlin.math.hypot(f[0], f[1])
        val strength = kotlin.math.hypot(flat, f[2])
        if (strength < 1f) return
        val offS = abs(strength / expStrength - 1f)
        val offD = abs(Math.toDegrees(atan2(-f[2].toDouble(), flat.toDouble())).toFloat() - expDip)
        val change = if (disturbed) offS < 0.15f && offD < 9f else offS > 0.30f || offD > 18f
        if (!change) { fieldSince = 0L; return }
        if (fieldSince == 0L) fieldSince = at
        if (at - fieldSince > 2_000_000_000L) { disturbed = !disturbed; fieldSince = 0L; onField(disturbed) }
    }

    private fun smooth(out: FloatArray, v: FloatArray, started: Boolean, k: Float) {
        for (i in 0..2) out[i] = if (started) out[i] + (v[i] - out[i]) * k else v[i]
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {
        // the magnetometer's accuracy is the compass's (the combined sensor's, where it is the only one)
        if (s?.type == Sensor.TYPE_MAGNETIC_FIELD || (!raw && s?.type == Sensor.TYPE_ROTATION_VECTOR)) { level = a; onAccuracy(level, err) }
    }
}

/**
 * The Qibla through the camera: hold the phone upright and a Kaaba marker sits on the horizon in the
 * Qibla's direction. A line either side of it, as long as the compass's error, shows how far to trust it.
 * Nothing is recorded or saved: the picture is only shown.
 */
class QiblaCameraActivity : Activity() {
    private lateinit var texture: TextureView
    private lateinit var overlay: QiblaOverlay
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    /** The camera's field of view as shown on screen, in degrees: across and up-down. */
    private var fovX = 60f
    private var fovY = 75f
    private var bufLong = 4; private var bufShort = 3

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val ui = Ui(this)
        val prefs = Prefs(this)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        texture = TextureView(this)
        overlay = QiblaOverlay(this, ui.p, Kaaba.bearing(prefs.lat, prefs.lng), Kaaba.km(prefs.lat, prefs.lng), { finish() }, { calibrate.show() })
        root.addView(texture, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        // the old "align to a known qibla" correction is gone: clear any saved one
        if (prefs.qiblaCalibrated) { prefs.qiblaCalibrated = false; prefs.qiblaOffset = 0f }
        declination = Kaaba.declination(prefs.lat, prefs.lng)
        calibrate = CalibrateSheet(this, ui)
        compass = Compass(this, { turn(it); calibrate.turn(it) }, { lvl, er -> overlay.level = lvl; overlay.err = er; overlay.invalidate(); calibrate.update(lvl, er) },
            prefs.lat, prefs.lng, { bad -> overlay.interference = bad; overlay.invalidate() })
    }
    private lateinit var compass: Compass
    private lateinit var calibrate: CalibrateSheet


    override fun onResume() {
        super.onResume()
        if (compass.available) compass.start() else { overlay.noCompass = true; overlay.invalidate() }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 11); return
        }
        startCamera()
    }

    override fun onPause() {
        super.onPause()
        compass.stop()
        stopCamera()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        if (code != 11) return
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) startCamera()
        else { overlay.noCamera = true; overlay.invalidate() }
    }

    // ------------------------------------------------------------ camera

    private fun startCamera() {
        if (texture.isAvailable) openCamera() else texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) = openCamera()
            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) = fit()
            override fun onSurfaceTextureDestroyed(s: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun openCamera() {
        if (camera != null) return
        val cm = getSystemService(CameraManager::class.java)
        val id = runCatching { cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } }
            .getOrNull() ?: run { overlay.noCamera = true; overlay.invalidate(); return }
        val ch = cm.getCameraCharacteristics(id)
        // the preview: a 4:3 size of moderate resolution, which shows the sensor's whole field of view
        val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
        val size = sizes.filter { abs(it.width * 3 - it.height * 4) < 8 && it.width <= 1920 }.maxByOrNull { it.width * it.height }
            ?: sizes.filter { it.width <= 1920 }.maxByOrNull { it.width * it.height } ?: return
        bufLong = maxOf(size.width, size.height); bufShort = minOf(size.width, size.height)
        // field of view from the lens and sensor; in portrait, across the screen is the sensor's short side
        val focal = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
        val phys = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        if (focal != null && phys != null && focal > 0f) {
            val shortSide = minOf(phys.width, phys.height); val longSide = maxOf(phys.width, phys.height)
            fovX = Math.toDegrees(2 * atan(shortSide / (2.0 * focal))).toFloat()
            fovY = Math.toDegrees(2 * atan(longSide / (2.0 * focal))).toFloat()
        }
        thread = HandlerThread("qibla-camera").also { it.start() }
        handler = Handler(thread!!.looper)
        runCatching {
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(c: CameraDevice) { camera = c; preview(size.width, size.height) }
                override fun onDisconnected(c: CameraDevice) { c.close(); camera = null }
                override fun onError(c: CameraDevice, error: Int) { c.close(); camera = null; runOnUiThread { overlay.noCamera = true; overlay.invalidate() } }
            }, handler)
        }.onFailure { overlay.noCamera = true; overlay.invalidate() }
    }

    private fun preview(w: Int, h: Int) {
        val c = camera ?: return
        val st = texture.surfaceTexture ?: return
        st.setDefaultBufferSize(w, h)
        val surface = Surface(st)
        runOnUiThread { fit() }
        val req = c.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(surface)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }
        @Suppress("DEPRECATION")
        c.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(s: CameraCaptureSession) { session = s; runCatching { s.setRepeatingRequest(req.build(), null, handler) } }
            override fun onConfigureFailed(s: CameraCaptureSession) { runOnUiThread { overlay.noCamera = true; overlay.invalidate() } }
        }, handler)
    }

    /** Fills the screen with the picture, cropping its sides rather than stretching it; and tells the overlay how wide a view that leaves. */
    private fun fit() {
        val vw = texture.width.toFloat(); val vh = texture.height.toFloat()
        if (vw <= 0 || vh <= 0) return
        // in portrait the picture is bufShort wide and bufLong high; scaled to the screen's height
        val shownW = vh * bufShort / bufLong
        val sx = if (shownW >= vw) shownW / vw else 1f
        val sy = if (shownW >= vw) 1f else vw / shownW
        texture.setTransform(Matrix().apply { setScale(sx, sy, vw / 2, vh / 2) })
        // what part of the lens's view is on screen
        overlay.fovX = Math.toDegrees(2 * atan(tan(Math.toRadians(fovX / 2.0)) / sx)).toFloat()
        overlay.fovY = Math.toDegrees(2 * atan(tan(Math.toRadians(fovY / 2.0)) / sy)).toFloat()
    }

    private fun stopCamera() {
        runCatching { session?.close() }; session = null
        runCatching { camera?.close() }; camera = null
        thread?.quitSafely(); thread = null; handler = null
    }

    // ------------------------------------------------------------ compass

    private var declination = 0f
    private var sinA = 0.0; private var cosA = 1.0
    private var started = false

    private fun turn(rot: FloatArray) {
        // where the back camera points: the phone's -Z axis in world terms (x east, y north, z up)
        val east = -rot[2]; val north = -rot[5]; val up = -rot[8]
        val az = atan2(east.toDouble(), north.toDouble())
        // without a gyroscope the heading is smoothed a little, on the circle; with one it already keeps with the picture
        val k = if (compass.steady) 1.0 else 0.2
        if (!started) { sinA = sin(az); cosA = cos(az); started = true }
        else { sinA += (sin(az) - sinA) * k; cosA += (cos(az) - cosA) * k }
        val heading = ((Math.toDegrees(atan2(sinA, cosA)) + declination + 360) % 360).toFloat()
        val elevation = Math.toDegrees(asin(up.toDouble().coerceIn(-1.0, 1.0))).toFloat()
        // how far the phone is turned about the camera's axis: the horizon is drawn level with the world
        val roll = Math.toDegrees(atan2(rot[6].toDouble(), rot[7].toDouble())).toFloat()
        overlay.update(heading, elevation, roll)
    }
}

/**
 * Everything drawn over the camera picture: a path on the ground leading to a Kaaba pin on the horizon,
 * a scale along the horizon at 15°, 30°, 45° and 60° either side of the Kaaba, a ring where you face,
 * a small compass, and the status panel. Colours follow the app's theme.
 */
class QiblaOverlay(context: Context, private val p: Palette, private val qibla: Float, private val km: Int,
                   private val onBack: () -> Unit, private val onCalibrate: () -> Unit) : View(context) {
    var fovX = 60f
    var fovY = 75f
    var level = -2
    var noCamera = false
    var noCompass = false
    var err: Float? = null
    /** The field here is not what the earth's should be: the reading may be off. */
    var interference = false
    private var heading = 0f; private var elevation = 0f; private var roll = 0f
    private var have = false
    private var facing = false
    /** The turn shown, in steps of 5°. It changes only once the turn is 4° from what is shown, so it neither flickers nor lags. */
    private var shownTurn = 0

    private val d = resources.displayMetrics.density
    private val fs = resources.configuration.fontScale
    private fun dp(v: Float) = v * d
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val green = if (p.light) 0xFF1E8246.toInt() else 0xFF58CC78.toInt()
    private val panel = if (p.light) (p.card and 0xFFFFFF) or (0xDC shl 24) else (p.bg and 0xFFFFFF) or (0xB4 shl 24)
    private val medium = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)

    fun update(h: Float, e: Float, r: Float) {
        heading = h; elevation = e; roll = r; have = true
        val delta = wrap(qibla - heading)
        // the buzz: once on coming within 3°, again only after leaving 5°
        if (!facing && abs(delta) <= 3f && abs(elevation) < 55f) { facing = true; vibrate() }
        else if (facing && abs(delta) > 5f) facing = false
        if (abs(wrap(delta - shownTurn)) > 4f) shownTurn = (delta / 5f).roundToInt() * 5
        invalidate()
    }

    private fun wrap(a: Float) = ((a + 540f) % 360f) - 180f

    @Suppress("DEPRECATION")
    private fun vibrate() = runCatching {
        context.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private val backRect = RectF()
    private val calRect = RectF()

    override fun onTouchEvent(ev: android.view.MotionEvent): Boolean {
        val hit = backRect.contains(ev.x, ev.y) || calRect.contains(ev.x, ev.y)
        if (ev.action == android.view.MotionEvent.ACTION_UP) {
            if (backRect.contains(ev.x, ev.y)) { onBack(); return true }
            if (calRect.contains(ev.x, ev.y)) { onCalibrate(); return true }
        }
        return ev.action == android.view.MotionEvent.ACTION_DOWN && hit
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2
        calRect.setEmpty()
        when {
            noCamera -> { message(c, w, h, "Camera not available", "Allow the camera for Mawqut in the phone's settings, or use the Qibla dial."); closeButton(c, w); return }
            noCompass -> { message(c, w, h, "No compass on this phone", "Use the bearing on the Qibla page with a separate compass."); closeButton(c, w); return }
            !have -> { message(c, w, h, "Checking the compass\u2026", ""); closeButton(c, w); return }
        }
        if (abs(elevation) >= 55f) {
            message(c, w, h, "Hold the phone upright", "Point the camera ahead of you, as if taking a photo.")
            closeButton(c, w); bottom(c, w, h, 0f); return
        }
        val pxX = w / fovX; val pxY = h / fovY
        val hy = h / 2 + elevation * pxY
        val delta = wrap(qibla - heading)
        val kx = cx + delta * pxX
        c.save()
        c.rotate(roll, cx, h / 2)
        path(c, w, h, hy, kx, cx + delta * pxX * 2.2f)
        scale(c, w, hy, kx, pxX)
        // where you face: a ring in the middle, just below the horizon
        paint.shader = null; paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2f); paint.color = Color.WHITE
        c.drawCircle(cx, hy + dp(56f), dp(20f), paint)
        if (kx > -dp(60f) && kx < w + dp(60f)) pin(c, kx, hy)
        distance(c, kx, hy, cx + delta * pxX * 2.2f, h)
        c.restore()
        closeButton(c, w)
        bottom(c, w, h, delta)
    }

    /** The path on the ground: wide at the bottom of the screen, narrowing to the horizon under the Kaaba. */
    private fun path(c: Canvas, w: Float, h: Float, hy: Float, kx: Float, bx: Float) {
        val y0 = h - dp(90f); val y1 = hy + dp(10f)
        if (y0 <= y1) return
        val w0 = dp(46f); val w1 = dp(3f)
        val path = Path().apply {
            moveTo(bx - w0, y0); lineTo(bx + w0, y0); lineTo(kx + w1, y1); lineTo(kx - w1, y1); close()
        }
        val col = p.accent and 0xFFFFFF
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, y0, 0f, y1, (0xC8 shl 24) or col, (0x55 shl 24) or col, Shader.TileMode.CLAMP)
        c.drawPath(path, paint)
        paint.shader = null
    }

    /** The scale along the horizon: fixed numbers that slide with the Kaaba, so they never flicker. */
    private fun scale(c: Canvas, w: Float, hy: Float, kx: Float, pxX: Float) {
        paint.shader = null; paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1f); paint.color = 0x46FFFFFF
        c.drawLine(-w, hy, 2 * w, hy, paint)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(11.5f) * fs; typeface = medium; color = Color.WHITE; textAlign = Paint.Align.CENTER }
        for (deg in intArrayOf(15, 30, 45, 60)) for (sgn in intArrayOf(-1, 1)) {
            val x = kx + sgn * deg * pxX
            if (x < -dp(30f) || x > w + dp(30f)) continue
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1.5f); paint.color = 0xB4FFFFFF.toInt()
            c.drawLine(x, hy - dp(8f), x, hy + dp(8f), paint)
            val lab = "$deg\u00B0"
            val lw = tp.measureTextT(lab) + dp(12f); val lh = tp.textSize + dp(8f)
            val r = RectF(x - lw / 2, hy + dp(12f), x + lw / 2, hy + dp(12f) + lh)
            paint.style = Paint.Style.FILL; paint.color = 0x6E000000
            c.drawRoundRect(r, lh / 2, lh / 2, paint)
            c.drawTextT(lab, x, r.centerY() + tp.textSize * 0.35f, tp)
        }
    }

    /** The Kaaba pin, standing on the horizon. Its outline turns gold when you face it. */
    private fun pin(c: Canvas, kx: Float, hy: Float) {
        val r = dp(26f); val tipY = hy - dp(4f); val cy = tipY - r * 1.6f
        val body = Path().apply {
            addCircle(kx, cy, r, Path.Direction.CW)
            moveTo(kx - r * 0.62f, cy + r * 0.78f); lineTo(kx, tipY); lineTo(kx + r * 0.62f, cy + r * 0.78f); close()
        }
        paint.shader = null; paint.style = Paint.Style.FILL; paint.color = (p.bg and 0xFFFFFF) or (0xEB shl 24)
        c.drawPath(body, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2f); paint.color = p.accent
        c.drawCircle(kx, cy, r, paint)
        // the Kaaba inside
        val s = r * 0.48f
        paint.style = Paint.Style.FILL; paint.color = 0xFF141416.toInt()
        c.drawRect(kx - s, cy - s, kx + s, cy + s * 0.95f, paint)
        paint.color = 0xFFD6B25C.toInt()
        c.drawRect(kx - s, cy - s * 0.5f, kx + s, cy - s * 0.3f, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1.2f); paint.color = if (facing) p.accent else Color.WHITE
        c.drawRect(kx - s, cy - s, kx + s, cy + s * 0.95f, paint)
    }

    /** The distance, as a tag on the path. */
    private fun distance(c: Canvas, kx: Float, hy: Float, bx: Float, h: Float) {
        val y = hy + (h - dp(90f) - hy) * 0.32f
        val x = (kx + (bx - kx) * 0.32f).coerceIn(dp(60f), width - dp(60f))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(14f) * fs; typeface = medium; color = p.text; textAlign = Paint.Align.CENTER }
        val lab = "${"%,d".format(km)} km"
        val lw = tp.measureTextT(lab) + dp(24f); val lh = tp.textSize + dp(14f)
        val r = RectF(x - lw / 2, y - lh / 2, x + lw / 2, y + lh / 2)
        paint.shader = null; paint.style = Paint.Style.FILL; paint.color = panel
        c.drawRoundRect(r, dp(10f), dp(10f), paint)
        c.drawTextT(lab, x, y + tp.textSize * 0.35f, tp)
    }

    /** Close: a round X on a soft dark disc, top right. Back closes too. */
    private fun closeButton(c: Canvas, w: Float) {
        val r = dp(22f); val cx = w - dp(16f) - r; val cy = dp(40f) + r
        backRect.set(cx - r - dp(8f), cy - r - dp(8f), cx + r + dp(8f), cy + r + dp(8f))
        paint.shader = null; paint.style = Paint.Style.FILL; paint.color = 0x73000000
        c.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2.2f); paint.color = Color.WHITE; paint.strokeCap = Paint.Cap.ROUND
        val a = dp(7f)
        c.drawLine(cx - a, cy - a, cx + a, cy + a, paint); c.drawLine(cx - a, cy + a, cx + a, cy - a, paint)
    }

    /** The bottom: a small compass with the Qibla as a sector, and the status panel with Calibrate. */
    private fun bottom(c: Canvas, w: Float, h: Float, delta: Float) {
        val (word, col) = when (level) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High" to 0xFF7BC79A.toInt()
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium" to p.accent
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low" to 0xFFE08A6B.toInt()
            SensorManager.SENSOR_STATUS_UNRELIABLE -> "Unreliable" to 0xFFE06A5C.toInt()
            else -> "Checking" to p.muted
        }
        val title = when {
            !have -> "Checking\u2026"
            facing -> "Facing the Qibla"
            shownTurn == 0 -> "Nearly there"
            else -> (if (shownTurn > 0) "Turn right about " else "Turn left about ") + "${abs(shownTurn)}\u00B0"
        }
        val sub = if (interference) "May be off: metal nearby" // one line, so the panel keeps its height
            else "Compass accuracy: $word" + (err?.let { " \u00B7 \u00B1${it.roundToInt().coerceAtLeast(1)}\u00B0" } ?: "")
        val dotCol = if (interference) 0xFFE08A6B.toInt() else col

        val margin = dp(14f); val gap = dp(10f)
        val cr = dp(42f)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(16f) * fs; typeface = medium; color = if (facing) green else p.text }
        val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(12.5f) * fs; color = if (interference) (if (p.light) 0xFFB0452F.toInt() else 0xFFE08A6B.toInt()) else p.muted }
        val left = margin + 2 * cr + gap
        val room = w - margin - left - dp(40f)
        val lines = wrapText(sub, sp, room)
        val calTp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(13f) * fs; typeface = medium; color = p.text; textAlign = Paint.Align.CENTER }
        val calH = dp(30f) * maxOf(1f, fs * 0.9f)
        val boxH = dp(14f) + tp.textSize + dp(6f) + lines.size * sp.textSize * 1.3f + dp(8f) + calH + dp(12f)
        val bottomY = h - dp(40f)
        val box = RectF(left, bottomY - boxH, w - margin, bottomY)
        paint.shader = null; paint.style = Paint.Style.FILL; paint.color = panel
        c.drawRoundRect(box, dp(16f), dp(16f), paint)
        paint.color = dotCol
        c.drawCircle(box.left + dp(16f), box.top + dp(14f) + tp.textSize * 0.55f, dp(4.5f), paint)
        c.drawTextT(title, box.left + dp(30f), box.top + dp(14f) + tp.textSize * 0.9f, tp)
        var y = box.top + dp(20f) + tp.textSize + sp.textSize
        for (l in lines) { c.drawTextT(l, box.left + dp(30f), y, sp); y += sp.textSize * 1.3f }
        // Calibrate, inside the panel, under the reading it improves
        val cw = calTp.measureTextT("Calibrate") + dp(32f)
        val ct = y - sp.textSize + dp(10f)
        calRect.set(box.left + dp(30f), ct, box.left + dp(30f) + cw, ct + calH)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1.5f); paint.color = p.text
        c.drawRoundRect(calRect, calH / 2, calH / 2, paint)
        c.drawTextT("Calibrate", calRect.centerX(), calRect.centerY() + calTp.textSize * 0.35f, calTp)
        // the small compass: where the Qibla lies, as a sector, even when it is behind you
        val ccx = margin + cr; val ccy = bottomY - cr
        paint.style = Paint.Style.FILL; paint.color = panel
        c.drawCircle(ccx, ccy, cr, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1.5f); paint.color = p.accent
        c.drawCircle(ccx, ccy, cr, paint)
        if (have) {
            paint.style = Paint.Style.FILL; paint.color = (p.accent and 0xFFFFFF) or (0x8C shl 24)
            val rr = cr - dp(5f)
            c.drawArc(RectF(ccx - rr, ccy - rr, ccx + rr, ccy + rr), -90f + delta - 16f, 32f, true, paint)
        }
        paint.style = Paint.Style.FILL; paint.color = p.text
        c.drawCircle(ccx, ccy, dp(5f), paint)
    }

    private fun message(c: Canvas, w: Float, h: Float, title: String, body: String) {
        text.textSize = dp(18f) * fs; text.color = Color.WHITE; text.textAlign = Paint.Align.CENTER; text.typeface = medium
        text.setShadowLayer(dp(3f), 0f, dp(1f), 0x99000000.toInt())
        c.drawTextT(title, w / 2, h / 2 - dp(10f), text)
        val t2 = Paint(text).apply { textSize = dp(14f) * fs; typeface = android.graphics.Typeface.DEFAULT }
        var y = h / 2 + dp(18f)
        for (l in wrapText(body, t2, w - dp(64f))) { c.drawTextT(l, w / 2, y, t2); y += t2.textSize * 1.35f }
        text.clearShadowLayer()
    }

    private fun wrapText(s: String, p: Paint, room: Float): List<String> {
        if (s.isEmpty()) return emptyList()
        val out = ArrayList<String>(); var cur = ""
        for (word in s.split(" ")) {
            val t = if (cur.isEmpty()) word else "$cur $word"
            if (p.measureTextT(t) <= room || cur.isEmpty()) cur = t else { out += cur; cur = word }
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }
}

/** A figure of eight with a phone moving along it: how to calibrate the compass. */
class FigureEight(context: Context, private val col: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val start = System.currentTimeMillis()
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2; val cy = h / 2
        val ax = w * 0.36f; val ay = h * 0.32f
        val path = Path()
        for (i in 0..120) {
            val t = i / 120.0 * 2 * Math.PI
            val x = cx + ax * sin(t).toFloat(); val y = cy + ay * sin(2 * t).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val d = resources.displayMetrics.density
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 3 * d; paint.color = col; paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, paint)
        // the phone, once round the figure every 3 s, tilting as it goes
        val t = ((System.currentTimeMillis() - start) % 3000) / 3000.0 * 2 * Math.PI
        val x = cx + ax * sin(t).toFloat(); val y = cy + ay * sin(2 * t).toFloat()
        c.save(); c.rotate((25 * cos(t)).toFloat(), x, y)
        val pw = 13 * d; val ph = 24 * d
        paint.style = Paint.Style.FILL; paint.color = 0xFFECEFF4.toInt()
        c.drawRoundRect(RectF(x - pw, y - ph, x + pw, y + ph), 4 * d, 4 * d, paint)
        paint.color = 0xFF17243A.toInt()
        c.drawRoundRect(RectF(x - pw + 3 * d, y - ph + 4 * d, x + pw - 3 * d, y + ph - 6 * d), 2 * d, 2 * d, paint)
        c.restore()
        postInvalidateOnAnimation()
    }
}

/**
 * Calibrate the compass: the figure of eight, with the progress shown live. It follows how far the phone has
 * been turned, and closes by itself once that is enough and the accuracy is High. It always comes to an end: the
 * phone often rates itself High before starting and says nothing more, and some never reach High.
 * It changes no setting; it lets the phone's magnetometer settle.
 */
class CalibrateSheet(private val activity: Activity, private val ui: Ui) {
    private var dialog: android.app.Dialog? = null
    private var status: android.widget.TextView? = null
    private var dot: View? = null
    private var level = -2
    private var err: Float? = null
    private var turned = 0f
    private var finished = false
    private val last = FloatArray(9)
    private var lastAt = 0L

    fun show() {
        if (dialog != null) return
        turned = 0f; finished = false; lastAt = 0L
        val col = ui.vertical().apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(ui.p.card or 0xFF000000.toInt())
                val r = ui.px(24).toFloat(); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(ui.px(24), ui.px(20), ui.px(24), ui.px(24))
        }
        col.addView(ui.text("Calibrate the compass", 20f, medium = true), ui.lp().apply { bottomMargin = ui.px(8) })
        col.addView(FigureEight(activity, ui.p.accent), ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(150)))
        col.addView(ui.text("Move the phone in a figure of eight, tilting and turning it as you go, three or four times. Stay away from metal and electronics.",
            Tok.BODY, ui.p.text, lines = 6).apply { setLineSpacing(0f, 1.2f) }, ui.lp().apply { topMargin = ui.px(8); bottomMargin = ui.px(14) })
        val row = ui.horizontal().apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        dot = View(activity).also { row.addView(it, android.widget.LinearLayout.LayoutParams(ui.px(10), ui.px(10)).apply { marginEnd = ui.px(10) }) }
        status = ui.text("Start moving the phone", Tok.BODY, ui.p.text, medium = true, lines = 2).also { row.addView(it, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
        col.addView(row, ui.lp())
        col.addView(ui.text("Closes by itself when it is finished.", Tok.LABEL, ui.p.muted, lines = 2), ui.lp().apply { topMargin = ui.px(8) })
        col.addView(ui.text("Done", Tok.BODY, ui.p.text, medium = true).apply {
            gravity = android.view.Gravity.CENTER; isClickable = true; setOnClickListener { dialog?.dismiss() }
        }, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(48)).apply { topMargin = ui.px(8) })
        dialog = android.app.Dialog(activity).apply {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            setContentView(col)
            window?.apply {
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setGravity(android.view.Gravity.BOTTOM)
            }
            setOnDismissListener { dialog = null; status = null; dot = null }
            show()
        }
        refresh()
    }

    /** The compass's accuracy as it changes. Kept even while the sheet is closed, as the phone only reports changes. */
    fun update(level: Int, err: Float?) { this.level = level; this.err = err; refresh() }

    /** Each new orientation: adds up how far the phone has been turned, ten times a second. */
    fun turn(r: FloatArray) {
        if (dialog == null || finished) return
        val now = System.currentTimeMillis()
        if (lastAt == 0L) { System.arraycopy(r, 0, last, 0, 9); lastAt = now; return }
        if (now - lastAt < 100) return
        var tr = 0f
        for (i in 0..8) tr += r[i] * last[i]
        val deg = Math.toDegrees(kotlin.math.acos(((tr - 1) / 2).toDouble().coerceIn(-1.0, 1.0))).toFloat()
        System.arraycopy(r, 0, last, 0, 9); lastAt = now
        if (deg < 3f) return // a hand held still
        turned += deg
        refresh()
    }

    private fun refresh() {
        val s = status ?: return
        if (finished) return
        val (word, colour) = when (level) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High" to 0xFF7BC79A.toInt()
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium" to ui.p.accent
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low" to 0xFFE08A6B.toInt()
            SensorManager.SENSOR_STATUS_UNRELIABLE -> "Unreliable" to 0xFFE06A5C.toInt()
            else -> "" to ui.p.muted
        }
        val acc = if (word.isEmpty()) "" else " Accuracy: $word" + (err?.let { " \u00B7 \u00B1${it.roundToInt().coerceAtLeast(1)}\u00B0" } ?: "")
        dot?.background = ui.oval(colour)
        val poor = level == SensorManager.SENSOR_STATUS_ACCURACY_LOW || level == SensorManager.SENSOR_STATUS_UNRELIABLE
        when {
            turned == 0f -> s.text = Tr.t("Start moving the phone")
            turned < NEEDED -> s.text = Tr.t("Calibrating\u2026 ${(turned / NEEDED * 100).toInt()}%")
            // enough movement and High; or twice as much, and as good as this phone gets here
            level == SensorManager.SENSOR_STATUS_ACCURACY_HIGH || (turned >= 2 * NEEDED && !poor) -> {
                finished = true
                s.text = "Calibrated \u2713$acc"
                @Suppress("DEPRECATION")
                runCatching { activity.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)) }
                s.postDelayed({ runCatching { dialog?.dismiss() } }, 1500)
            }
            turned >= 2 * NEEDED -> s.text = Tr.t("Still low here. Move away from metal and try again.")
            else -> s.text = Tr.t("Keep going.$acc")
        }
    }

    private companion object {
        /** About three figures of eight, in degrees of turning. */
        const val NEEDED = 900f
    }
}
