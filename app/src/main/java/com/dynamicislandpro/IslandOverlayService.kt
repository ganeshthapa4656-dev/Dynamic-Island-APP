package com.dynamicislandpro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.animation.ValueAnimator
import android.graphics.Color as AndroidColor

/** User-enabled overlay. It masks the camera area; it cannot alter the physical cutout. */
class IslandOverlayService : Service() {
    private lateinit var wm: WindowManager
    private var island: IslandView? = null
    private var params: WindowManager.LayoutParams? = null
    private var idleW = 32
    private var idleH = 32
    private var centerX = 0
    private var topY = 0
    private var expanded = false
    private var media = false
    private var playing = false
    private var currentKey: String? = null
    private var currentContentIntent: PendingIntent? = null
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("island_settings", MODE_PRIVATE) }
    private val collapse = Runnable { collapseToIdle() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                    if (charging) showActivity("Charging", "Battery connected", "Charging", true)
                    else if (island?.title == "Charging") collapseToIdle()
                }
                ACTION_ISLAND_EVENT -> {
                    val kind = intent.getStringExtra("kind") ?: "Notification"
                    if (kind == "Call" && !prefs.getBoolean("calls_enabled", true)) return
                    if (kind != "Call" && !prefs.getBoolean("all_notifications", true)) return
                    media = false
                    currentKey = intent.getStringExtra("key")
                    currentContentIntent = intent.getParcelableExtra("content_intent")
                    showActivity(intent.getStringExtra("title") ?: kind, intent.getStringExtra("subtitle") ?: "", kind, false)
                }
                ACTION_MEDIA_STATE -> {
                    if (!prefs.getBoolean("media_enabled", true)) return
                    val active = intent.getBooleanExtra("active", false)
                    if (!active) {
                        if (media) collapseToIdle()
                    } else {
                        media = true
                        playing = intent.getBooleanExtra("playing", false)
                        showActivity(intent.getStringExtra("title") ?: "Now playing", intent.getStringExtra("subtitle") ?: "", "Media", true)
                    }
                }
                ACTION_NOTIFICATION_REMOVED -> {
                    val key = intent.getStringExtra("key")
                    if (!media && key != null && key == currentKey) collapseToIdle()
                }
                ACTION_PHONE_STATE_CHANGED -> {
                    val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                    if (state == TelephonyManager.EXTRA_STATE_RINGING) showActivity("Incoming call", "Phone is ringing", "Call", true)
                    else if (state == TelephonyManager.EXTRA_STATE_OFFHOOK) showActivity("Call in progress", "Tap to return to call", "Call", true)
                    else if (state == TelephonyManager.EXTRA_STATE_IDLE && island?.kind == "Call") collapseToIdle()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(7, buildForegroundNotification())
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(ACTION_ISLAND_EVENT)
            addAction(ACTION_MEDIA_STATE)
            addAction(ACTION_NOTIFICATION_REMOVED)
            addAction(ACTION_PHONE_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(receiver, f)
        addIsland()
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        battery?.let { receiver.onReceive(this, it) }
    }

    private fun buildForegroundNotification(): Notification {
        val channel = "dynamic_island_service"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(channel, "Dynamic Island overlay", NotificationManager.IMPORTANCE_MIN)
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channel) else Notification.Builder(this)
        return builder.setContentTitle("Dynamic Island Pro").setContentText("Island overlay is active")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setOngoing(true).build()
    }

    private fun addIsland() {
        val metrics = if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics else null
        val bounds = metrics?.windowInsets?.displayCutout?.boundingRects?.maxByOrNull { it.width() * it.height() }
        val density = resources.displayMetrics.density
        idleW = (bounds?.width() ?: (32 * density).toInt()).coerceAtLeast((18 * density).toInt())
        idleH = (bounds?.height() ?: (32 * density).toInt()).coerceAtLeast((18 * density).toInt())
        centerX = bounds?.centerX() ?: resources.displayMetrics.widthPixels / 2
        topY = bounds?.top ?: 0
        val v = IslandView(this) { action ->
            when (action) {
                "previous", "play_pause", "next" -> sendBroadcast(Intent(ACTION_MEDIA_CONTROL).setPackage(packageName).putExtra("command", action))
                "open" -> {
                    try { currentContentIntent?.send() } catch (_: Exception) { }
                    collapseToIdle()
                }
            }
        }
        island = v
        val p = WindowManager.LayoutParams(
            idleW, idleH, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = (centerX - idleW / 2).coerceAtLeast(0)
        p.y = topY.coerceAtLeast(0)
        params = p
        try { wm.addView(v, p) } catch (_: Exception) { stopSelf() }
    }

    private fun showActivity(title: String, subtitle: String, kind: String, sticky: Boolean) {
        handler.removeCallbacks(collapse)
        expanded = true
        val view = island ?: return
        view.setContent(title, subtitle, kind, playing)
        val density = resources.displayMetrics.density
        val targetW = if (kind == "Media") (prefs.getFloat("pill_width", 290f) * density).toInt() else (260 * density).toInt()
        val targetH = ((if (kind == "Media") 58f else 50f) * density).toInt()
        val p = params ?: return
        animateTo(p, targetW, targetH, (centerX - targetW / 2).coerceAtLeast(0), (topY - (4 * density).toInt()).coerceAtLeast(0))
        if (!sticky) {
            val delay = (prefs.getFloat("collapse_seconds", 4f) * 1000).toLong()
            handler.postDelayed(collapse, delay)
        }
    }

    private fun collapseToIdle() {
        handler.removeCallbacks(collapse)
        expanded = false
        media = false
        currentKey = null
        currentContentIntent = null
        island?.setContent("", "", "Idle", false)
        val p = params ?: return
        animateTo(p, idleW, idleH, (centerX - idleW / 2).coerceAtLeast(0), topY.coerceAtLeast(0))
    }

    private fun animateTo(p: WindowManager.LayoutParams, w: Int, h: Int, x: Int, y: Int) {
        val view = island ?: return
        val startW = p.width.toFloat(); val startH = p.height.toFloat()
        val startX = p.x.toFloat(); val startY = p.y.toFloat()
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 330
            interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                p.width = (startW + (w - startW) * f).toInt().coerceAtLeast(1)
                p.height = (startH + (h - startH) * f).toInt().coerceAtLeast(1)
                p.x = (startX + (x - startX) * f).toInt()
                p.y = (startY + (y - startY) * f).toInt()
                try { wm.updateViewLayout(view, p) } catch (_: Exception) {}
            }
            start()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        island?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        island = null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_ISLAND_EVENT = "com.dynamicislandpro.ISLAND_EVENT"
        const val ACTION_MEDIA_STATE = "com.dynamicislandpro.MEDIA_STATE"
        const val ACTION_MEDIA_CONTROL = "com.dynamicislandpro.MEDIA_CONTROL"
        const val ACTION_NOTIFICATION_REMOVED = "com.dynamicislandpro.NOTIFICATION_REMOVED"
        const val ACTION_PHONE_STATE_CHANGED = "android.intent.action.PHONE_STATE"
    }
}

private class IslandView(context: Context, private val onAction: (String) -> Unit) : View(context) {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.BLACK }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; textSize = 12f * resources.displayMetrics.density; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private val gray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB8BFCC.toInt(); textSize = 10f * resources.displayMetrics.density }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; strokeWidth = 2.2f * resources.displayMetrics.density; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    var title: String = ""
        private set
    var kind: String = "Idle"
        private set
    private var subtitle = ""
    private var playing = false
    fun setContent(t: String, s: String, k: String, isPlaying: Boolean) {
        title = t; subtitle = s; kind = k; playing = isPlaying; invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat(); val w = width.toFloat()
        canvas.drawRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, bg)
        if (kind == "Idle" || title.isBlank()) return
        val d = resources.displayMetrics.density
        if (kind == "Media") {
            canvas.drawText(title.take(22), 16f*d, h/2 - 2*d, white)
            canvas.drawText(subtitle.take(24), 16f*d, h/2 + 13*d, gray)
            val cy = h/2
            val x1 = w - 76*d; val x2 = w - 48*d; val x3 = w - 20*d
            drawPrevious(canvas, x1, cy, d)
            if (playing) {
                canvas.drawRect(x2-3*d, cy-7*d, x2-0.5f*d, cy+7*d, white)
                canvas.drawRect(x2+2*d, cy-7*d, x2+4.5f*d, cy+7*d, white)
            } else {
                val path = android.graphics.Path().apply { moveTo(x2-4*d,cy-8*d); lineTo(x2+7*d,cy); lineTo(x2-4*d,cy+8*d); close() }
                canvas.drawPath(path, white)
            }
            drawNext(canvas, x3, cy, d)
        } else {
            canvas.drawText(title.take(32), w/2, h/2 - 1*d, white)
            canvas.drawText(subtitle.take(40), w/2, h/2 + 13*d, gray)
        }
    }
    private fun drawPrevious(c: Canvas, x: Float, y: Float, d: Float) {
        c.drawLine(x-7*d,y-8*d,x-7*d,y+8*d,line)
        val p = android.graphics.Path().apply { moveTo(x+5*d,y-8*d); lineTo(x-5*d,y); lineTo(x+5*d,y+8*d) }
        c.drawPath(p,line)
    }
    private fun drawNext(c: Canvas, x: Float, y: Float, d: Float) {
        c.drawLine(x+7*d,y-8*d,x+7*d,y+8*d,line)
        val p = android.graphics.Path().apply { moveTo(x-5*d,y-8*d); lineTo(x+5*d,y); lineTo(x-5*d,y+8*d) }
        c.drawPath(p,line)
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            if (kind == "Media") {
                val third = width / 3f
                val d = resources.displayMetrics.density
                when {
                    event.x > width - 34f * d -> onAction("next")
                    event.x > width - 62f * d -> onAction("play_pause")
                    event.x > width - 90f * d -> onAction("previous")
                    else -> onAction("play_pause")
                }
            } else onAction("open")
            performClick()
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
