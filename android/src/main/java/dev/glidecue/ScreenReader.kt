package dev.glidecue

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

// Local, one-frame screen reading. No projection token survives this session.
class ProjectionConsent : ComponentActivity() {
    private lateinit var hint: TextView
    private val grant = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        val token = response.data
        if (response.resultCode != RESULT_OK || token == null) {
            hint.text = "Screen permission declined. Nothing captured."
        } else try {
            startForegroundService(Intent(this, ScreenReader::class.java).putExtra("grant", token))
            finish()
        } catch (_: RuntimeException) {
            hint.text = "Could not start sharing. Keep SkyGlide visible and try again."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hint = TextView(this).apply {
            textSize = 18f
            text = "Read one screen locally\n\nAllow a floating Read / Stop bar. Choose one app in the Android sharing prompt when available. Android can share your entire display on older phones. Avoid private screens. Tap Read once to extract text, then sharing ends. No frame is saved or sent."
        }
        val overlay = Button(this).apply {
            text = "Allow floating controls"
            setOnClickListener {
                try { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
                catch (_: RuntimeException) { this@ProjectionConsent.hint.text = "Open Settings → Apps → Special access → Display over other apps." }
            }
        }
        val start = Button(this).apply {
            text = "Choose screen"
            filterTouchesWhenObscured = true
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@ProjectionConsent)) {
                    Toast.makeText(context, "Allow floating controls first.", Toast.LENGTH_LONG).show()
                } else {
                    val manager = getSystemService(MediaProjectionManager::class.java)
                    grant.launch(manager.createScreenCaptureIntent())
                }
            }
        }
        setContentView(ScrollView(this).apply {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(48, 90, 48, 48)
                addView(hint)
                addView(overlay)
                addView(start)
                addView(Button(context).apply { text = "Cancel"; setOnClickListener { finish() } })
            })
        })
    }
}

class ScreenReader : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var panel: LinearLayout? = null
    private var closed = false
    private var started = false
    private val timeout = Runnable { end("Screen session expired.") }
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() { if (projection != null) end("Android ended screen sharing.") }
    }
    override fun onBind(intent: Intent?) = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val grant = intent?.getParcelableExtra<Intent>("grant")
        if (grant == null || started || closed) {
            end()
            return START_NOT_STICKY
        }
        started = true
        try {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("screen", "Screen reader", NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this, 11, Intent(this, ScreenReader::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val note = Notification.Builder(this, "screen").setSmallIcon(R.drawable.icon)
                .setContentTitle("SkyGlide screen session").setContentText("Tap to stop")
                .setOngoing(true).setContentIntent(stop).build()
            if (Build.VERSION.SDK_INT >= 29) startForeground(86, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            else startForeground(86, note)
            require(Settings.canDrawOverlays(this))
            val projectionManager = getSystemService(MediaProjectionManager::class.java)
            val capture = requireNotNull(projectionManager.getMediaProjection(Activity.RESULT_OK, grant))
            projection = capture
            capture.registerCallback(callback, handler)
            val bar = LinearLayout(this).apply {
                setBackgroundColor(0xf21b2d49.toInt())
                setPadding(12, 8, 12, 8)
            }
            val wm = getSystemService(WindowManager::class.java)
            val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL }
            val readButton = Button(this).apply {
                text = "Screen · Read once"
                filterTouchesWhenObscured = true
                setOnClickListener {
                    isEnabled = false
                    text = "Reading…"
                    try { read(capture, this) } catch (_: RuntimeException) { end("Capture failed. Try another window.") }
                }
            }
            bar.addView(readButton)
            bar.addView(Button(this).apply { text = "Stop"; setOnClickListener { end() } })
            wm.addView(bar, params)
            panel = bar
            handler.postDelayed(timeout, 60000)
        } catch (_: RuntimeException) { end("Screen unavailable. Check permissions and retry.") }
        return START_NOT_STICKY
    }

    private fun read(capture: MediaProjection, button: Button) {
        check(display == null)
        val metrics = resources.displayMetrics
        val scale = minOf(1f, 1600f / maxOf(metrics.widthPixels, metrics.heightPixels))
        val w = (metrics.widthPixels * scale).toInt()
        val h = (metrics.heightPixels * scale).toInt()
        val images = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = images
        images.setOnImageAvailableListener({ source ->
            if (closed || source !== reader) return@setOnImageAvailableListener
            try {
                val frame = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                val bitmap = frame.use {
                    val plane = it.planes.single()
                    require(plane.pixelStride == 4)
                    val padded = Bitmap.createBitmap(plane.rowStride / 4, h, Bitmap.Config.ARGB_8888)
                    padded.copyPixelsFromBuffer(plane.buffer)
                    Bitmap.createBitmap(padded, 0, 0, w, h).also { cropped -> if (cropped !== padded) padded.recycle() }
                }
                stopCapture()
                val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                ocr.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener { task ->
                    ocr.close()
                    bitmap.recycle()
                    if (!closed) {
                        val text = if (task.isSuccessful) task.result.text else ""
                        val result = when {
                            text.isBlank() -> "No text found."
                            privateText(text) -> "Private text hidden."
                            else -> voiceStopReason(text) ?: text.take(1200)
                        }
                        button.text = result
                        button.maxWidth = (resources.displayMetrics.widthPixels * .63f).toInt()
                        button.maxLines = 12
                        button.isEnabled = true
                        button.setOnClickListener { end() }
                        handler.removeCallbacks(timeout)
                        handler.postDelayed(timeout, 30000)
                    }
                }
            } catch (_: RuntimeException) { end("Could not read this frame.") }
        }, handler)
        display = requireNotNull(capture.createVirtualDisplay("SkyGlide one frame", w, h, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, images.surface, null, handler))
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, 8000)
    }

    private fun stopCapture() {
        reader?.setOnImageAvailableListener(null, null)
        display?.release()
        display = null
        reader?.close()
        reader = null
        val current = projection
        projection = null
        current?.unregisterCallback(callback)
        current?.stop()
    }
    private fun end(reason: String = "") {
        if (closed) return
        closed = true
        handler.removeCallbacksAndMessages(null)
        stopCapture()
        panel?.let { if (it.isAttachedToWindow) getSystemService(WindowManager::class.java).removeView(it) }
        panel = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        if (reason.isNotEmpty()) Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
    }
    override fun onDestroy() { end(); super.onDestroy() }
}
