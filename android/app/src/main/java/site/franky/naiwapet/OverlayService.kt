package site.franky.naiwapet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 悬浮窗服务：一个透明的正方形窗口，里面是 WebView，装的还是桌面版那套 renderer。
 *
 * 位置由 [PetWorld] 算，每帧 WindowManager.updateViewLayout 把窗口挪过去。
 * 这里不做任何动画 —— 动画全在网页里，窗口只负责"在哪儿"。
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_START = "site.franky.naiwapet.START"
        const val ACTION_STOP = "site.franky.naiwapet.STOP"
        private const val CHANNEL_ID = "naiwa_pet"
        private const val NOTIF_ID = 42

        @Volatile
        var isRunning = false
            private set
    }

    private lateinit var wm: WindowManager
    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private lateinit var params: WindowManager.LayoutParams

    private val world = PetWorld()
    private val handler = Handler(Looper.getMainLooper())
    private var lastFrame = 0L
    private var lastMode = ""

    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var downAt = 0L
    private var dragging = false

    private val frameLoop = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val dt = if (lastFrame == 0L) 0.016f
            else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.05f)
            lastFrame = now
            tick(dt)
            handler.postDelayed(this, 16L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundSafely()
        buildOverlay()
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try {
            if (this::root.isInitialized) wm.removeView(root)
        } catch (_: Throwable) {
        }
        try {
            if (this::web.isInitialized) web.destroy()
        } catch (_: Throwable) {
        }
        isRunning = false
        super.onDestroy()
    }

    // ── 窗口 ──────────────────────────────────────────────────────

    private fun buildOverlay() {
        val dm = resources.displayMetrics
        val ratio = Prefs.ratio(this)
        val roleW = dm.widthPixels * ratio
        val size = (roleW * 1.3f).toInt().coerceAtLeast(80)

        world.resize(dm.widthPixels, dm.heightPixels, size)
        world.start()

        web = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = true
            settings.textZoom = 100
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            isLongClickable = false
            setOnTouchListener(touchListener)
            loadUrl("file:///android_asset/renderer/index.html")
        }

        root = FrameLayout(this).apply {
            addView(web, FrameLayout.LayoutParams(size, size))
        }

        params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (world.cx - world.half).toInt()
            y = (world.cy - world.half).toInt()
        }

        wm.addView(root, params)
        lastFrame = 0L
        handler.post(frameLoop)
    }

    private fun tick(dt: Float) {
        world.update(dt)

        params.x = (world.cx - world.half).toInt()
        params.y = (world.cy - world.half).toInt()
        root.rotation = world.rot
        try {
            wm.updateViewLayout(root, params)
        } catch (_: Throwable) {
            // 窗口被系统回收时忽略
        }

        val mode = world.modeName()
        if (mode != lastMode) {
            lastMode = mode
            js("window.petDrive({mode:'$mode',facing:${world.facing()}})")
        }

        world.pendingAction?.let { act ->
            world.pendingAction = null
            val i = act.indexOf(':')
            val name = if (i < 0) act else act.substring(0, i)
            val impact = if (i < 0) "0.6" else act.substring(i + 1)
            js("window.petDrive({action:'$name',impact:$impact})")
        }
    }

    private fun js(code: String) {
        try {
            web.evaluateJavascript(code, null)
        } catch (_: Throwable) {
        }
    }

    // ── 触摸：拖动 / 点击 ─────────────────────────────────────────

    private val touchListener = View.OnTouchListener { _, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                lastRawX = ev.rawX
                lastRawY = ev.rawY
                downAt = SystemClock.uptimeMillis()
                dragging = false
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - lastRawX
                val dy = ev.rawY - lastRawY
                if (!dragging && hypot(ev.rawX - downRawX, ev.rawY - downRawY) > 8f * resources.displayMetrics.density) {
                    dragging = true
                }
                if (dragging) {
                    world.dragBy(dx, dy)
                    lastRawX = ev.rawX
                    lastRawY = ev.rawY
                }
                true
            }
            MotionEvent.ACTION_UP -> {
                val dt = SystemClock.uptimeMillis() - downAt
                if (!dragging && dt < 350) {
                    js("window.petDrive({action:'poke'})")
                } else {
                    world.endDrag()
                }
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                world.endDrag()
                true
            }
            else -> true
        }
    }

    // ── 前台通知 ─────────────────────────────────────────────────

    private fun startForegroundSafely() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "奶蛙", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val n = builder
            .setContentTitle("奶蛙在溜达")
            .setContentText("点这里设置，或者点「收工」让它回家")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "收工", stop).build())
            .build()

        startForeground(NOTIF_ID, n)
    }
}
