package com.example.goalpreceptor

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.roundToInt

class AntiScrollService : Service() {
    private val prefs by lazy { AntiScrollSettings.prefs(this) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val windowContext by lazy {
        val display = requireNotNull(getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
        createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }
    private val windows by lazy { windowContext.getSystemService(WindowManager::class.java) }

    private var running = false
    private var interactive = false
    private var offSince: Long? = null
    private var lastTick = 0L
    private var activeMillis = 0L
    private var snoozes = 0
    private var snoozedUntilActive = 0L
    private var breakUntil = 0L

    private var showingTimer = false
    private var bubbleX = 1f
    private var bubbleY = 0.5f

    private enum class Overlay { Hidden, Bubble, Countdown, Warning, Break }
    private var displayed = Overlay.Hidden
    private var overlayView: View? = null
    private var countdown: TextView? = null

    private val tick = Runnable { refresh() }
    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refresh()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            disable()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (!running) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            registerReceiver(screenEvents, filter, RECEIVER_NOT_EXPORTED)
            bubbleX = prefs.getFloat(BUBBLE_X, 1f).coerceIn(0f, 1f)
            bubbleY = prefs.getFloat(BUBBLE_Y, 0.5f).coerceIn(0f, 1f)
            running = true
            lastTick = SystemClock.elapsedRealtime()
        }
        refresh()
        return START_STICKY
    }

    private fun refresh() {
        handler.removeCallbacks(tick)
        if (!prefs.getBoolean(AntiScrollSettings.ENABLED, false) || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val now = SystemClock.elapsedRealtime()
        val screenOn = power.isInteractive
        val awake = screenOn && !keyguard.isKeyguardLocked
        if (interactive && breakUntil == 0L) activeMillis += now - lastTick
        lastTick = now
        if (!screenOn) {
            if (offSince == null) offSince = now
        } else {
            if (offSince?.let { now - it > RESET_AFTER_MILLIS } == true) resetSession()
            offSince = null
        }
        interactive = awake

        if (breakUntil != 0L && now >= breakUntil) {
            breakUntil = 0L
            resetSession()
        }
        val remaining = maxOf(limitMillis(), snoozedUntilActive) - activeMillis
        val next = when {
            !awake -> Overlay.Hidden
            breakUntil > now -> Overlay.Break
            remaining <= 0L -> Overlay.Warning
            showingTimer -> Overlay.Countdown
            else -> Overlay.Bubble
        }
        if (next != Overlay.Countdown) showingTimer = false
        show(next)
        when (next) {
            Overlay.Break -> countdown?.text = getString(R.string.anti_scroll_break, (breakUntil - now + 999) / 1_000)
            Overlay.Countdown -> {
                val seconds = (remaining + 999) / 1_000
                countdown?.text = getString(R.string.anti_scroll_next_warning, seconds / 60, seconds % 60)
            }
            else -> Unit
        }
        if (screenOn) handler.postDelayed(tick, 1_000)
    }

    private fun limitMillis(): Long =
        prefs.getInt(AntiScrollSettings.LIMIT, AntiScrollSettings.DEFAULT_LIMIT)
            .coerceIn(1, AntiScrollSettings.MAX_LIMIT) * 60_000L

    private fun snooze() {
        if (displayed != Overlay.Warning) return
        snoozes++
        if (snoozes >= 3) {
            breakUntil = SystemClock.elapsedRealtime() + BREAK_MILLIS
            if (AntiScrollSettings.canLock(this)) {
                try {
                    getSystemService(DevicePolicyManager::class.java)?.lockNow()
                } catch (_: SecurityException) {
                    // Access may have been removed while the widget was running.
                }
            }
        } else {
            snoozedUntilActive = activeMillis + SNOOZE_MILLIS
        }
        refresh()
    }

    private fun resetSession() {
        activeMillis = 0L
        snoozes = 0
        snoozedUntilActive = 0L
    }

    private fun disable() {
        prefs.edit().putBoolean(AntiScrollSettings.ENABLED, false).apply()
        removeOverlay()
        stopSelf()
    }

    private fun show(mode: Overlay) {
        if (displayed == mode) return
        removeOverlay()
        if (mode == Overlay.Hidden) return

        val view = when (mode) {
            Overlay.Bubble -> bubbleView()
            Overlay.Countdown -> timerView()
            Overlay.Warning -> warningView()
            Overlay.Break -> TextView(windowContext).apply {
                setBackgroundColor(Color.rgb(12, 19, 23))
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                textSize = 24f
                setPadding(dp(24), dp(24), dp(24), dp(24))
                isClickable = true
                countdown = this
            }
            Overlay.Hidden -> return
        }
        val bubbleSize = dp(BUBBLE_SIZE_DP)
        val (availableWidth, availableHeight) = usableScreen()
        val panelWidth = minOf(dp(264), availableWidth)
        val params = WindowManager.LayoutParams(
            when (mode) {
                Overlay.Break -> WindowManager.LayoutParams.MATCH_PARENT
                Overlay.Bubble -> bubbleSize
                else -> panelWidth
            },
            when (mode) {
                Overlay.Break -> WindowManager.LayoutParams.MATCH_PARENT
                Overlay.Bubble -> bubbleSize
                else -> WindowManager.LayoutParams.WRAP_CONTENT
            },
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (mode == Overlay.Bubble || mode == Overlay.Warning) {
                gravity = Gravity.TOP or Gravity.LEFT
                x = (dp(EDGE_MARGIN_DP) + (bubbleX * dragRange(availableWidth)).roundToInt())
                    .coerceAtMost((availableWidth - width).coerceAtLeast(0))
                y = dp(EDGE_MARGIN_DP) + (bubbleY * dragRange(availableHeight)).roundToInt()
                if (mode == Overlay.Bubble) alpha = 0.58f
            } else {
                gravity = Gravity.CENTER
            }
        }
        try {
            windows.addView(view, params)
            overlayView = view
            displayed = mode
        } catch (_: SecurityException) {
            countdown = null
        } catch (_: WindowManager.BadTokenException) {
            countdown = null
        }
    }

    private fun usableScreen(): Pair<Int, Int> {
        val metrics = windows.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        return (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(1) to
            (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(1)
    }

    private fun dragRange(available: Int): Int = (available - dp(BUBBLE_SIZE_DP + 2 * EDGE_MARGIN_DP)).coerceAtLeast(0)

    private fun showTimer() {
        showingTimer = true
        refresh()
    }

    private fun bubbleView(): View = View(windowContext).apply {
        background = panel(Color.TRANSPARENT, stroke = Color.argb(88, 255, 255, 255))
        contentDescription = getString(R.string.anti_scroll_timer_bubble)
        isFocusable = true
        setOnClickListener { showTimer() }

        var startX = 0f
        var startY = 0f
        var windowX = 0
        var windowY = 0
        var dragging = false
        val threshold = ViewConfiguration.get(windowContext).scaledTouchSlop
        val detector = GestureDetector(windowContext, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onDoubleTap(e: MotionEvent): Boolean = true
            override fun onDoubleTapEvent(e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_UP && !dragging) performClick()
                return true
            }
        })

        setOnTouchListener { view, event ->
            val params = view.layoutParams as WindowManager.LayoutParams
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    windowX = params.x
                    windowY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    if (dragging || hypot(dx, dy) > threshold) {
                        dragging = true
                        val (width, height) = usableScreen()
                        val maxX = dragRange(width)
                        val maxY = dragRange(height)
                        val margin = dp(EDGE_MARGIN_DP)
                        params.x = (windowX + dx).roundToInt().coerceIn(margin, margin + maxX)
                        params.y = (windowY + dy).roundToInt().coerceIn(margin, margin + maxY)
                        if (maxX > 0) bubbleX = (params.x - margin).toFloat() / maxX
                        if (maxY > 0) bubbleY = (params.y - margin).toFloat() / maxY
                        windows.updateViewLayout(view, params)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                    prefs.edit().putFloat(BUBBLE_X, bubbleX).putFloat(BUBBLE_Y, bubbleY).apply()
                }
            }
            if (dragging) {
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    MotionEvent.obtain(event).apply {
                        action = MotionEvent.ACTION_CANCEL
                        detector.onTouchEvent(this)
                        recycle()
                    }
                }
            } else {
                detector.onTouchEvent(event)
            }
            true
        }
    }

    private fun timerView(): View = LinearLayout(windowContext).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(8), dp(16), dp(12))
        background = panel(Color.rgb(26, 40, 45))
        addView(action("×") {
            showingTimer = false
            refresh()
        }.apply {
            contentDescription = getString(R.string.close)
            textSize = 22f
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { gravity = Gravity.END })
        addView(TextView(windowContext).apply {
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            textSize = 20f
            countdown = this
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun warningView(): View = LinearLayout(windowContext).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = panel(Color.rgb(26, 40, 45))
        val header = LinearLayout(windowContext).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(windowContext).apply {
                setText(R.string.anti_scroll_warning)
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(dp(4), 0, dp(8), 0)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(action("×", ::snooze).apply {
                contentDescription = getString(
                    if (snoozes == 2) R.string.anti_scroll_third_snooze else R.string.anti_scroll_snooze,
                )
                textSize = 22f
            })
        }
        addView(header)
        addView(TextView(windowContext).apply {
            text = getString(R.string.anti_scroll_snooze_count, snoozes)
            setTextColor(Color.rgb(198, 214, 217))
            setPadding(dp(4), 0, dp(4), 0)
        })
        addView(action(getString(R.string.anti_scroll_stop), ::disable).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL })
    }

    private fun action(label: String, callback: () -> Unit) = TextView(windowContext).apply {
        text = label
        setTextColor(Color.rgb(193, 234, 226))
        gravity = Gravity.CENTER
        minWidth = dp(48)
        minHeight = dp(48)
        isFocusable = true
        setOnClickListener { callback() }
    }

    private fun panel(color: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(22).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun removeOverlay() {
        overlayView?.let { if (it.isAttachedToWindow) windows.removeViewImmediate(it) }
        overlayView = null
        countdown = null
        displayed = Overlay.Hidden
    }

    private fun dp(value: Int) = (value * windowContext.resources.displayMetrics.density + 0.5f).toInt()

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.anti_scroll_widget), NotificationManager.IMPORTANCE_LOW),
        )
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 1, Intent(this, AntiScrollService::class.java).setAction(STOP), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(getString(R.string.anti_scroll_widget))
            .setContentText(getString(R.string.anti_scroll_active))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.anti_scroll_stop), stop).build())
            .build()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (running) {
            removeOverlay()
            refresh()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (running) unregisterReceiver(screenEvents)
        removeOverlay()
        super.onDestroy()
    }

    private companion object {
        const val BUBBLE_SIZE_DP = 56
        const val EDGE_MARGIN_DP = 16
        const val BUBBLE_X = "bubble_x"
        const val BUBBLE_Y = "bubble_y"
        const val CHANNEL = "anti_scroll_monkey"
        const val NOTIFICATION_ID = 143
        const val STOP = "com.example.goalpreceptor.STOP_ANTI_SCROLL"
        const val RESET_AFTER_MILLIS = 60_000L
        const val SNOOZE_MILLIS = 60_000L
        const val BREAK_MILLIS = 30_000L
    }
}
