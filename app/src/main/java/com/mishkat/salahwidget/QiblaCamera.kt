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

/** Whether an alignment set to a known qibla applies here: only within about 1 km of where it was set. */
fun alignHere(context: Context): Boolean {
    val prefs = Prefs(context)
    if (!prefs.qiblaCalibrated) return false
    val at = Here.last(context)
    val lat = at?.latitude ?: prefs.lat; val lng = at?.longitude ?: prefs.lng
    val d = FloatArray(1)
    Location.distanceBetween(lat, lng, prefs.qiblaAlignLat, prefs.qiblaAlignLng, d)
    return d[0] <= 1000f
}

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
 * The phone's orientation for the Qibla. The heading comes from the raw accelerometer and magnetometer:
 * on some phones (Honor and Huawei among them) Android's combined rotation sensor gives a poorer heading.
 * The combined sensor is still read for its own estimate of the error in degrees, when the phone gives one.
 * onTurn gets the rotation matrix (device to world: x east, y north, z up).
 */
class Compass(context: Context, private val onTurn: (FloatArray) -> Unit, private val onAccuracy: (Int, Float?) -> Unit,
              lat: Double = 0.0, lng: Double = 0.0, private val onField: (Boolean) -> Unit = {}) : SensorEventListener {
    /** The earth's field here: its strength (microtesla) and dip below the horizon (degrees). */
    private val expected = GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis())
    private val expStrength = expected.fieldStrength / 1000f
    private val expDip = expected.inclination
    private var disturbed = false
    private var fieldCount = 0
    private val sm = context.getSystemService(SensorManager::class.java)
    private val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val rotv = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    val available get() = (accel != null && mag != null) || rotv != null
    private val raw get() = accel != null && mag != null
    private val g = FloatArray(3); private val m = FloatArray(3)
    private var hasG = false; private var hasM = false
    private val r = FloatArray(9)
    private var level = -2
    private var err: Float? = null

    fun start() {
        if (raw) {
            sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
            sm.registerListener(this, mag, SensorManager.SENSOR_DELAY_GAME)
        }
        rotv?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }
    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> { smooth(g, e.values, hasG, 0.15f); hasG = true }
            Sensor.TYPE_MAGNETIC_FIELD -> { smooth(m, e.values, hasM, 0.15f); hasM = true }
            Sensor.TYPE_ROTATION_VECTOR -> {
                if (e.values.size > 4 && e.values[4] >= 0f) {
                    val de = Math.toDegrees(e.values[4].toDouble()).toFloat()
                    if (err == null || abs(de - err!!) >= 0.5f) { err = de; onAccuracy(level, err) }
                }
                if (!raw) { SensorManager.getRotationMatrixFromVector(r, e.values); onTurn(r) }
                return
            }
        }
        if (hasG && hasM && SensorManager.getRotationMatrix(r, null, g, m)) { onTurn(r); checkField() }
    }

    /**
     * Interference: metal and electronics bend the field, and the compass can still rate itself High.
     * When the measured strength is more than 15% off, or the dip more than 10° off, the reading is not to be trusted.
     * A few readings in a row are needed to change the verdict, so it does not flicker.
     */
    private fun checkField() {
        val mm = kotlin.math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])
        val gg = kotlin.math.sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
        if (mm < 1f || gg < 1f) return
        // the accelerometer points up at rest, so the field's downward part is against it
        val down = -(m[0] * g[0] + m[1] * g[1] + m[2] * g[2]) / (mm * gg)
        val dip = Math.toDegrees(asin(down.toDouble().coerceIn(-1.0, 1.0))).toFloat()
        val bad = abs(mm / expStrength - 1f) > 0.15f || abs(dip - expDip) > 10f
        if (bad != disturbed) { fieldCount++; if (fieldCount >= 15) { disturbed = bad; fieldCount = 0; onField(bad) } } else fieldCount = 0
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
        overlay = QiblaOverlay(this, ui.p, Kaaba.bearing(prefs.lat, prefs.lng), Kaaba.km(prefs.lat, prefs.lng), { finish() }, { pill() }, { calibrate.show() })
        qiblaBearing = Kaaba.bearing(prefs.lat, prefs.lng)
        root.addView(texture, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        sheet = calibrateSheet(ui)
        root.addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        setContentView(root)
        val here = alignHere(this)
        offset = if (prefs.qiblaCalibrated && here) prefs.qiblaOffset else 0f
        overlay.calibrated = prefs.qiblaOffset.takeIf { prefs.qiblaCalibrated }
        overlay.paused = prefs.qiblaCalibrated && !here
        declination = Kaaba.declination(prefs.lat, prefs.lng)
        calibrate = CalibrateSheet(this, ui)
        compass = Compass(this, { turn(it) }, { lvl, er -> overlay.level = lvl; overlay.err = er; overlay.invalidate(); calibrate.update(lvl, er) },
            prefs.lat, prefs.lng, { bad -> overlay.interference = bad; overlay.invalidate() })
    }
    private lateinit var compass: Compass
    private lateinit var sheet: View
    private lateinit var calibrate: CalibrateSheet
    private var qiblaBearing = 0f
    private var offset = 0f
    /** The heading before any manual correction, for calibrating. */
    private var rawHeading = Float.NaN

    private fun pill() {
        val prefs = Prefs(this)
        if (prefs.qiblaCalibrated) {
            android.app.AlertDialog.Builder(this)
                .setTitle("Reset the alignment?")
                .setMessage("The compass will go back to the phone's own reading.")
                .setPositiveButton("Reset") { _, _ ->
                    prefs.qiblaCalibrated = false; prefs.qiblaOffset = 0f; offset = 0f
                    overlay.calibrated = null; overlay.invalidate()
                }
                .setNegativeButton("Cancel", null).show()
        } else sheet.visibility = View.VISIBLE
    }

    /** Aligning to a known qibla, opened from the pill: three steps, then Set or Cancel. */
    private fun calibrateSheet(ui: Ui): View {
        val col = ui.vertical().apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(ui.p.card or 0xFF000000.toInt())
                cornerRadii = floatArrayOf(ui.px(24).toFloat(), ui.px(24).toFloat(), ui.px(24).toFloat(), ui.px(24).toFloat(), 0f, 0f, 0f, 0f)
            }
            setPadding(ui.px(24), ui.px(20), ui.px(24), ui.px(28))
            visibility = View.GONE; isClickable = true
        }
        col.addView(ui.text("Align to a known Qibla", 20f, medium = true), ui.lp().apply { bottomMargin = ui.px(6) })
        col.addView(ui.text("Calibrate first. Align only if it is still off.", Tok.LABEL, ui.p.muted, lines = 2), ui.lp().apply { bottomMargin = ui.px(14) })
        listOf("Stand where you know the qibla, such as facing a masjid's miḥrāb.",
            "Hold the phone upright and point the camera straight at it.",
            "Tap Set. Mawqut corrects this phone's compass from then on, in the camera and on the dial.").forEachIndexed { i, step ->
            val row = ui.horizontal().apply { gravity = android.view.Gravity.TOP }
            row.addView(ui.text("${i + 1}", Tok.LABEL, ui.p.accent, medium = true).apply {
                gravity = android.view.Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setStroke(ui.px(1.5f), ui.p.accent) }
            }, android.widget.LinearLayout.LayoutParams(ui.px(24), ui.px(24)).apply { marginEnd = ui.px(12) })
            row.addView(ui.text(step, Tok.BODY, ui.p.text, lines = 4).apply { setLineSpacing(0f, 1.2f) }, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            col.addView(row, ui.lp().apply { bottomMargin = ui.px(12) })
        }
        val set = ui.text("Set this as the Qibla", 16f, if (ui.p.light) Color.WHITE else 0xFF141820.toInt(), medium = true).apply {
            gravity = android.view.Gravity.CENTER; background = ui.round(ui.p.accent, 24f); isClickable = true
            setOnClickListener {
                if (rawHeading.isNaN()) return@setOnClickListener
                // the correction that turns this heading into the Qibla's bearing
                val o = (((qiblaBearing - rawHeading) + 540f) % 360f) - 180f
                val at = Here.last(this@QiblaCameraActivity)
                Prefs(this@QiblaCameraActivity).apply {
                    qiblaOffset = o; qiblaCalibrated = true
                    qiblaAlignLat = at?.latitude ?: lat; qiblaAlignLng = at?.longitude ?: lng
                }
                this@QiblaCameraActivity.overlay.paused = false
                offset = o; this@QiblaCameraActivity.overlay.calibrated = o; this@QiblaCameraActivity.overlay.invalidate()
                col.visibility = View.GONE
                android.widget.Toast.makeText(this@QiblaCameraActivity, "Aligned: corrected by ${abs(o).roundToInt()}\u00B0", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        col.addView(set, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(48)).apply { topMargin = ui.px(8) })
        col.addView(ui.text("Cancel", Tok.BODY, ui.p.text, medium = true).apply {
            gravity = android.view.Gravity.CENTER; isClickable = true; setOnClickListener { col.visibility = View.GONE }
        }, ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.px(48)).apply { topMargin = ui.px(4) })
        return col
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (sheet.visibility == View.VISIBLE) sheet.visibility = View.GONE else super.onBackPressed()
    }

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
        // smooth the heading a little, on the circle
        if (!started) { sinA = sin(az); cosA = cos(az); started = true }
        else { sinA += (sin(az) - sinA) * 0.2; cosA += (cos(az) - cosA) * 0.2 }
        rawHeading = ((Math.toDegrees(atan2(sinA, cosA)) + declination + 360) % 360).toFloat()
        val heading = (rawHeading + offset + 360f) % 360f
        val elevation = Math.toDegrees(asin(up.toDouble().coerceIn(-1.0, 1.0))).toFloat()
        // how far the phone is turned about the camera's axis: the horizon is drawn level with the world
        val roll = Math.toDegrees(atan2(rot[6].toDouble(), rot[7].toDouble())).toFloat()
        overlay.update(heading, elevation, roll)
    }
}

/** Everything drawn over the camera picture. Colours follow the app's theme. */
class QiblaOverlay(context: Context, private val p: Palette, private val qibla: Float, private val km: Int, private val onBack: () -> Unit, private val onPill: () -> Unit, private val onCalibrate: () -> Unit) : View(context) {
    /** The manual correction in degrees, or null when the compass is used as it is. */
    var calibrated: Float? = null
    /** An alignment set somewhere else: shown, not applied. */
    var paused = false
    /** The field here is not what the earth's should be: the reading may be off. */
    var interference = false
    var fovX = 60f
    var fovY = 75f
    var level = -2
    var noCamera = false
    var noCompass = false
    var err: Float? = null
    private var heading = 0f; private var elevation = 0f; private var roll = 0f
    private var have = false
    private var facing = false

    private val d = resources.displayMetrics.density
    private val fs = resources.configuration.fontScale
    private fun dp(v: Float) = v * d
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val green = if (p.light) 0xFF1E8246.toInt() else 0xFF58CC78.toInt()
    private val red = 0xFFE8564A.toInt()
    private val panel = if (p.light) (p.card and 0xFFFFFF) or (0xDC shl 24) else (p.bg and 0xFFFFFF) or (0xB4 shl 24)

    fun update(h: Float, e: Float, r: Float) {
        heading = h; elevation = e; roll = r; have = true
        val delta = wrap(qibla - heading)
        // the buzz: once on coming within 3°, again only after leaving 5°
        if (!facing && abs(delta) <= 3f && abs(elevation) < 55f) { facing = true; vibrate() }
        else if (facing && abs(delta) > 5f) facing = false
        invalidate()
    }

    private fun wrap(a: Float) = ((a + 540f) % 360f) - 180f

    @Suppress("DEPRECATION")
    private fun vibrate() = runCatching {
        val v = context.getSystemService(Vibrator::class.java)
        v.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private val backRect = RectF()
    private val pillRect = RectF()
    private val calRect = RectF()

    override fun onTouchEvent(ev: android.view.MotionEvent): Boolean {
        val hit = backRect.contains(ev.x, ev.y) || pillRect.contains(ev.x, ev.y) || calRect.contains(ev.x, ev.y)
        if (ev.action == android.view.MotionEvent.ACTION_UP) {
            if (calRect.contains(ev.x, ev.y)) { onCalibrate(); return true }
            if (backRect.contains(ev.x, ev.y)) { onBack(); return true }
            if (pillRect.contains(ev.x, ev.y)) { onPill(); return true }
        }
        return ev.action == android.view.MotionEvent.ACTION_DOWN && hit
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2
        topBar(c, w)
        when {
            noCamera -> { message(c, w, h, "Camera not available", "Allow the camera for Mawqut in the phone's settings, or use the Qibla dial."); return }
            noCompass -> { message(c, w, h, "No compass on this phone", "Use the bearing on the Qibla page with a separate compass."); return }
            !have -> { message(c, w, h, "Checking the compass\u2026", ""); return }
        }
        if (abs(elevation) >= 55f) {
            message(c, w, h, "Hold the phone upright", "Point the camera ahead of you, as if taking a photo.")
            accuracy(c, w, h); return
        }
        // the horizon: level with the world, and higher or lower as the camera tilts
        val pxX = w / fovX; val pxY = h / fovY
        val hy = h / 2 + elevation * pxY
        val delta = wrap(qibla - heading)
        val kx = cx + delta * pxX
        val onScreen = abs(kx - cx) < w / 2 - dp(36f)
        c.save()
        c.rotate(roll, cx, h / 2)
        // where you are facing: a short white tick above and below the horizon, in the middle
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2f); paint.color = Color.WHITE; paint.strokeCap = Paint.Cap.ROUND
        c.drawLine(cx, hy - dp(26f), cx, hy - dp(10f), paint); c.drawLine(cx, hy + dp(10f), cx, hy + dp(26f), paint)
        if (onScreen) {
            margin(c, kx, hy, (if (interference) maxOf(err ?: 0f, 25f) else (err ?: guessErr())) * pxX)
            kaaba(c, kx, hy)
            arrow(c, kx, hy - dp(42f), if (facing) green else red)
            label(c, kx, hy + dp(40f), if (facing) "Facing the Qibla" else turnText(delta), if (facing) green else p.text,
                "${"%,d".format(km)} km to the Kaaba \u00B7 ${qibla.roundToInt()}\u00B0")
        } else {
            // off screen: an arrow at the edge, the way to turn
            val right = delta > 0
            val ex = if (right) w - dp(28f) else dp(28f)
            paint.style = Paint.Style.FILL; paint.color = red
            val s = dp(22f)
            val tri = Path().apply {
                if (right) { moveTo(ex + s * 0.6f, hy); lineTo(ex - s * 0.5f, hy - s); lineTo(ex - s * 0.5f, hy + s) }
                else { moveTo(ex - s * 0.6f, hy); lineTo(ex + s * 0.5f, hy - s); lineTo(ex + s * 0.5f, hy + s) }
                close()
            }
            c.drawPath(tri, paint)
            label(c, if (right) w - dp(130f) else dp(130f), hy + dp(40f), turnText(delta), p.text, "${"%,d".format(km)} km to the Kaaba")
        }
        c.restore()
        accuracy(c, w, h)
    }

    /** When the phone gives no error in degrees: a rough one from its accuracy level. */
    private fun guessErr() = when (level) { SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> 5f; SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> 12f; else -> 25f }

    private fun turnText(delta: Float) = (if (delta > 0) "Turn right " else "Turn left ") + "${abs(delta).roundToInt()}\u00B0"

    /** The compass's margin: a soft line either side of the Kaaba, as long as the error, fading out at its ends. */
    private fun margin(c: Canvas, kx: Float, hy: Float, half: Float) {
        val inner = dp(22f)
        val len = (half - inner).coerceAtLeast(dp(14f))
        paint.style = Paint.Style.FILL
        // three bands, wider and fainter outwards: a soft edge rather than a hard one
        for ((th, alpha) in listOf(dp(5.5f) to 0.18f, dp(3.5f) to 0.4f, dp(2f) to 1f)) {
            for (sgn in listOf(-1f, 1f)) {
                val x0 = kx + sgn * inner; val x1 = kx + sgn * (inner + len)
                val col = p.accent and 0xFFFFFF
                val a0 = (255 * alpha).toInt()
                paint.shader = LinearGradient(x0, 0f, x1, 0f, (a0 shl 24) or col, col, Shader.TileMode.CLAMP)
                c.drawRect(minOf(x0, x1), hy - th / 2, maxOf(x0, x1), hy + th / 2, paint)
            }
        }
        paint.shader = null
    }

    private fun kaaba(c: Canvas, kx: Float, hy: Float) {
        val s = dp(18f)
        val r = RectF(kx - s, hy - s * 1.05f, kx + s, hy + s * 0.95f)
        paint.style = Paint.Style.FILL; paint.color = 0xFF141416.toInt()
        c.drawRect(r, paint)
        paint.color = 0xFFD6B25C.toInt()
        c.drawRect(r.left, hy - s * 0.55f, r.right, hy - s * 0.33f, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2f); paint.color = if (facing) p.accent else Color.WHITE
        c.drawRect(r, paint)
    }

    /** A small navigation arrow, pointing ahead. */
    private fun arrow(c: Canvas, x: Float, y: Float, col: Int) {
        val s = dp(9f)
        val path = Path().apply { moveTo(x, y - s * 1.3f); lineTo(x + s, y + s); lineTo(x, y + s * 0.45f); lineTo(x - s, y + s); close() }
        paint.style = Paint.Style.FILL; paint.color = col; c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1.5f); paint.color = Color.WHITE; paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, paint)
    }

    private fun label(c: Canvas, x: Float, y: Float, l1: String, c1: Int, l2: String) {
        text.textSize = dp(17f) * fs; text.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        val w1 = text.measureText(l1); val h1 = text.textSize
        val t2 = Paint(text).apply { textSize = dp(12.5f) * fs; typeface = android.graphics.Typeface.DEFAULT }
        val w2 = t2.measureText(l2); val h2 = t2.textSize
        val bw = maxOf(w1, w2) + dp(28f)
        val bx = x.coerceIn(bw / 2 + dp(8f), width - bw / 2 - dp(8f))
        paint.style = Paint.Style.FILL; paint.color = panel; paint.shader = null
        c.drawRoundRect(RectF(bx - bw / 2, y, bx + bw / 2, y + h1 + h2 + dp(26f)), dp(14f), dp(14f), paint)
        text.color = c1; text.textAlign = Paint.Align.CENTER
        c.drawText(l1, bx, y + dp(9f) + h1 * 0.85f, text)
        t2.color = p.muted; t2.textAlign = Paint.Align.CENTER
        c.drawText(l2, bx, y + dp(15f) + h1 + h2 * 0.85f, t2)
    }

    /** Close: a round X on a soft dark disc, top right. Back closes too. */
    private fun topBar(c: Canvas, w: Float) {
        val r = dp(22f); val cx = w - dp(16f) - r; val cy = dp(40f) + r
        backRect.set(cx - r - dp(8f), cy - r - dp(8f), cx + r + dp(8f), cy + r + dp(8f))
        paint.style = Paint.Style.FILL; paint.shader = null; paint.color = 0x73000000
        c.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(2.2f); paint.color = Color.WHITE; paint.strokeCap = Paint.Cap.ROUND
        val a = dp(7f)
        c.drawLine(cx - a, cy - a, cx + a, cy + a, paint); c.drawLine(cx - a, cy + a, cx + a, cy - a, paint)
    }

    private fun accuracy(c: Canvas, w: Float, h: Float) {
        val (word, col) = when (level) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High" to 0xFF7BC79A.toInt()
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium" to p.accent
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low" to 0xFFE08A6B.toInt()
            SensorManager.SENSOR_STATUS_UNRELIABLE -> "Unreliable" to 0xFFE06A5C.toInt()
            else -> "Checking" to p.muted
        }
        var line = "Compass accuracy: $word" + (err?.let { " \u00B7 \u00B1${it.roundToInt().coerceAtLeast(1)}\u00B0" } ?: "")
        var dotCol = col
        var hint = if (level == SensorManager.SENSOR_STATUS_ACCURACY_HIGH || level == SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM)
            "Face the middle of the line. The arrow marks the exact bearing."
        else "Calibrate to improve it."
        if (interference) {
            line = "Qibla direction may not be accurate"; dotCol = 0xFFE08A6B.toInt()
            hint = "There may be magnetic interference nearby. For a more accurate result, move away from metal and electronics, then try again."
        }
        text.textSize = dp(15f) * fs; text.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        val t2 = Paint(text).apply { textSize = dp(12.5f) * fs; typeface = android.graphics.Typeface.DEFAULT; color = p.muted; textAlign = Paint.Align.LEFT }
        val room = w - dp(28f) - dp(52f)
        val lines = wrapText(hint, t2, room)
        val calTp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(13f) * fs; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); color = p.text; textAlign = Paint.Align.CENTER }
        val calH = dp(30f) * maxOf(1f, fs * 0.9f)
        val boxH = dp(22f) + text.textSize + dp(6f) + lines.size * t2.textSize * 1.3f + dp(10f) + calH
        val bottom = h - dp(40f) - dp(52f)
        val box = RectF(dp(14f), bottom - boxH, w - dp(14f), bottom)
        paint.style = Paint.Style.FILL; paint.color = panel; paint.shader = null
        c.drawRoundRect(box, dp(16f), dp(16f), paint)
        paint.color = dotCol
        c.drawCircle(box.left + dp(24f), box.top + dp(11f) + text.textSize * 0.55f, dp(4.5f), paint)
        text.color = p.text; text.textAlign = Paint.Align.LEFT
        c.drawText(line, box.left + dp(40f), box.top + dp(11f) + text.textSize * 0.9f, text)
        var y = box.top + dp(17f) + text.textSize + t2.textSize
        for (l in lines) { c.drawText(l, box.left + dp(40f), y, t2); y += t2.textSize * 1.3f }
        // Calibrate: an outlined button inside the panel, under the reading it improves
        val cw = calTp.measureText("Calibrate") + dp(32f)
        val ct = y - t2.textSize + dp(10f)
        calRect.set(box.left + dp(40f), ct, box.left + dp(40f) + cw, ct + calH)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1.5f); paint.color = p.text
        c.drawRoundRect(calRect, calH / 2, calH / 2, paint)
        c.drawText("Calibrate", calRect.centerX(), calRect.centerY() + calTp.textSize * 0.35f, calTp)
        pill(c, w, bottom + dp(12f))
    }

    /** One small pill under the panel: Align to a known Qibla, or, while that correction is on, the reminder that resets it. */
    private fun pill(c: Canvas, w: Float, top: Float) {
        val cal = calibrated
        val label = when {
            cal == null -> "Align to a known Qibla"
            paused -> "Aligned to a known Qibla \u00B7 paused here \u00B7 Reset"
            else -> "Aligned to a known Qibla \u00B7 ${abs(cal).roundToInt()}\u00B0 \u00B7 Reset"
        }
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = dp(13.5f) * fs; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            color = if (cal == null) p.text else p.accent; textAlign = Paint.Align.CENTER
        }
        val dot = if (cal == null) 0f else dp(14f)
        val pw = tp.measureText(label) + dp(32f) + dot; val ph = dp(32f) * maxOf(1f, fs * 0.9f)
        pillRect.set(w / 2 - pw / 2, top, w / 2 + pw / 2, top + ph)
        paint.style = Paint.Style.FILL; paint.shader = null; paint.color = panel
        c.drawRoundRect(pillRect, ph / 2, ph / 2, paint)
        if (cal != null) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1.5f); paint.color = p.accent
            c.drawRoundRect(pillRect, ph / 2, ph / 2, paint)
            paint.style = Paint.Style.FILL
            c.drawCircle(pillRect.left + dp(16f), pillRect.centerY(), dp(3.5f), paint)
        }
        c.drawText(label, w / 2 + dot / 2, pillRect.centerY() + tp.textSize * 0.35f, tp)
    }


    private fun message(c: Canvas, w: Float, h: Float, title: String, body: String) {
        text.textSize = dp(18f) * fs; text.color = Color.WHITE; text.textAlign = Paint.Align.CENTER
        text.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        text.setShadowLayer(dp(3f), 0f, dp(1f), 0x99000000.toInt())
        c.drawText(title, w / 2, h / 2 - dp(10f), text)
        val t2 = Paint(text).apply { textSize = dp(14f) * fs; typeface = android.graphics.Typeface.DEFAULT }
        var y = h / 2 + dp(18f)
        for (l in wrapText(body, t2, w - dp(64f))) { c.drawText(l, w / 2, y, t2); y += t2.textSize * 1.35f }
        text.clearShadowLayer()
    }

    private fun wrapText(s: String, p: Paint, room: Float): List<String> {
        if (s.isEmpty()) return emptyList()
        val out = ArrayList<String>(); var cur = ""
        for (word in s.split(" ")) {
            val t = if (cur.isEmpty()) word else "$cur $word"
            if (p.measureText(t) <= room || cur.isEmpty()) cur = t else { out += cur; cur = word }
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
 * Calibrate the compass: the figure of eight, with the accuracy shown live. It closes by itself once the
 * accuracy is High. It changes no setting; it lets the phone's magnetometer settle.
 */
class CalibrateSheet(private val activity: Activity, private val ui: Ui) {
    private var dialog: android.app.Dialog? = null
    private var status: android.widget.TextView? = null
    private var dot: View? = null

    fun show() {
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
        status = ui.text("Checking\u2026", Tok.BODY, ui.p.text, medium = true, lines = 2).also { row.addView(it, ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
        col.addView(row, ui.lp())
        col.addView(ui.text("Closes by itself when accuracy is High.", Tok.LABEL, ui.p.muted, lines = 2), ui.lp().apply { topMargin = ui.px(8) })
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
            setOnDismissListener { dialog = null }
            show()
        }
    }

    /** The compass's accuracy as it changes; at High the sheet closes. */
    fun update(level: Int, err: Float?) {
        val s = status ?: return
        val (word, colour) = when (level) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High" to 0xFF7BC79A.toInt()
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium" to ui.p.accent
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low" to 0xFFE08A6B.toInt()
            SensorManager.SENSOR_STATUS_UNRELIABLE -> "Unreliable" to 0xFFE06A5C.toInt()
            else -> return
        }
        val high = level == SensorManager.SENSOR_STATUS_ACCURACY_HIGH
        s.text = "Accuracy: $word" + (err?.let { " \u00B7 \u00B1${it.roundToInt().coerceAtLeast(1)}\u00B0" } ?: "") + if (high) "  \u2713" else "  \u2026keep going"
        dot?.background = ui.oval(colour)
        if (high) s.postDelayed({ dialog?.dismiss() }, 900)
    }
}
