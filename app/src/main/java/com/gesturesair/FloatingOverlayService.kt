package com.gesturesair

import android.app.*
import android.content.Intent
import android.graphics.*
import android.os.IBinder
import android.view.*
import android.widget.TextView
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class FloatingOverlayService : Service(), LifecycleOwner {

    // ── Lifecycle for CameraX ─────────────────────────────────────────────
    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    // ── Gesture state machine (runs on main thread via HandDetector callback)
    //   IDLE  → no valid pose
    //   COUNT → valid pose accumulating stable frames
    //   DONE  → fired, waiting for hand reset
    private companion object {
        const val STABLE_NEEDED = 5      // ~0.17s at 30fps — faster response
        const val COOLDOWN_MS   = 900L
        const val CHANNEL_ID    = "gesture_overlay"
        const val NOTIF_ID      = 1
    }

    private var gState     = "IDLE"
    private var gStableVal = 0
    private var gStableN   = 0
    private var lastFireMs = 0L

    // ── Window ────────────────────────────────────────────────────────────
    private lateinit var windowManager: WindowManager
    private lateinit var overlayRoot:   View
    private lateinit var tvIcon:        TextView
    private lateinit var tvProgress:    TextView
    private lateinit var layoutParams:  WindowManager.LayoutParams
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var paramStartX = 0
    private var paramStartY = 0
    private var moved       = false

    // ── Camera ────────────────────────────────────────────────────────────
    private lateinit var handDetector:   HandDetector
    private lateinit var cameraExecutor: ExecutorService

    // ─────────────────────────────────────────────────────────────────────
    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())

        // HandDetector delivers results on main thread via callback
        handDetector  = HandDetector(this, ::processFingerCount)
        cameraExecutor = Executors.newSingleThreadExecutor()

        setupOverlay()
        startCamera()
    }

    // ── Overlay ───────────────────────────────────────────────────────────
    private fun setupOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayRoot   = LayoutInflater.from(this).inflate(R.layout.overlay_view, null)
        tvIcon        = overlayRoot.findViewById(R.id.tvIcon)
        tvProgress    = overlayRoot.findViewById(R.id.tvProgress)

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 16
            y = 400
        }

        overlayRoot.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    paramStartX = layoutParams.x
                    paramStartY = layoutParams.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = touchStartX - event.rawX
                    val dy = event.rawY - touchStartY
                    if (!moved && (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8)) moved = true
                    if (moved) {
                        layoutParams.x = (paramStartX + dx).toInt().coerceAtLeast(0)
                        layoutParams.y = (paramStartY + dy).toInt().coerceAtLeast(0)
                        windowManager.updateViewLayout(overlayRoot, layoutParams)
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(overlayRoot, layoutParams)
        setOverlayIdle()
    }

    // ── CameraX ───────────────────────────────────────────────────────────
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val analysis = ImageAnalysis.Builder()
                .setTargetResolution(android.util.Size(640, 480))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
                .also { it.setAnalyzer(cameraExecutor, ::analyzeFrame) }

            try {
                provider.unbindAll()
                provider.bindToLifecycle(
                    this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis
                )
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeFrame(imageProxy: ImageProxy) {
        val timestampMs = imageProxy.imageInfo.timestamp / 1_000_000L
        val rotation    = imageProxy.imageInfo.rotationDegrees

        val raw = imageProxyToBitmap(imageProxy)
        imageProxy.close()

        // Rotate to portrait orientation so MediaPipe sees the hand correctly
        val bitmap = rotateBitmap(raw, rotation)
        raw.recycle()

        handDetector.detectAsync(bitmap, timestampMs)
        bitmap.recycle()
    }

    private fun imageProxyToBitmap(proxy: ImageProxy): Bitmap {
        val plane       = proxy.planes[0]
        val pixelStride = plane.pixelStride
        val rowStride   = plane.rowStride
        val w           = proxy.width
        val h           = proxy.height
        val bmp = Bitmap.createBitmap(
            rowStride / pixelStride, h, Bitmap.Config.ARGB_8888
        )
        bmp.copyPixelsFromBuffer(plane.buffer)
        return if (rowStride / pixelStride != w)
            Bitmap.createBitmap(bmp, 0, 0, w, h)
        else bmp
    }

    private fun rotateBitmap(src: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return src
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    // ── State machine (main thread) ───────────────────────────────────────
    private fun processFingerCount(count: Int) {
        val nowMs = System.currentTimeMillis()

        if (count !in 1..2) {
            resetState()
            setOverlayIdle()
            return
        }

        if (gState == "DONE") return

        if (count != gStableVal) {
            gStableVal = count
            gStableN   = 1
            gState     = "COUNT"
            setOverlayCounting(count, 1)
            return
        }

        gStableN++
        setOverlayCounting(count, gStableN)

        if (gState == "COUNT"
            && gStableN >= STABLE_NEEDED
            && nowMs - lastFireMs >= COOLDOWN_MS
        ) {
            gState     = "DONE"
            lastFireMs = nowMs
            fireGesture(if (count == 1) "UP" else "DOWN")
        }
    }

    private fun resetState() {
        gState     = "IDLE"
        gStableVal = 0
        gStableN   = 0
    }

    private fun fireGesture(direction: String) {
        GestureAccessibilityService.instance?.performSwipe(direction)
        setOverlayFired(direction)
        overlayRoot.postDelayed({ resetState(); setOverlayIdle() }, 900L)
    }

    // ── Overlay states ────────────────────────────────────────────────────
    private fun setOverlayIdle() {
        tvIcon.text = "✋"
        tvIcon.setTextColor(Color.parseColor("#00d4ff"))
        tvIcon.background.setTint(Color.parseColor("#DD16213e"))
        tvProgress.text = ""
    }

    private fun setOverlayCounting(count: Int, n: Int) {
        val pct   = (n * 100 / STABLE_NEEDED).coerceAtMost(100)
        val color = if (count == 1) "#00ff88" else "#7788ff"
        tvIcon.text = if (count == 1) "☝" else "✌"
        tvIcon.setTextColor(Color.parseColor(color))
        tvIcon.background.setTint(Color.parseColor("#DD16213e"))
        tvProgress.text = "$pct%"
    }

    private fun setOverlayFired(direction: String) {
        val color = if (direction == "UP") "#00ff88" else "#7788ff"
        tvIcon.text = if (direction == "UP") "▲" else "▼"
        tvIcon.setTextColor(Color.parseColor(color))
        tvIcon.background.setTint(Color.parseColor("#DD0a2a18"))
        tvProgress.text = "✓"
    }

    // ── Notification ──────────────────────────────────────────────────────
    private fun createNotificationChannel() {
        val ch = NotificationChannel(CHANNEL_ID, "Gestures Air",
            NotificationManager.IMPORTANCE_LOW)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val stopPi = PendingIntent.getService(
            this, 0,
            Intent(this, FloatingOverlayService::class.java).apply { action = "STOP" },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Gestures Air is running")
            .setContentText("Show 1 or 2 fingers to navigate reels")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_delete, "Stop", stopPi)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") stopSelf()
        return START_STICKY
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────
    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        if (::overlayRoot.isInitialized) windowManager.removeView(overlayRoot)
        cameraExecutor.shutdown()
        if (::handDetector.isInitialized) handDetector.close()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
