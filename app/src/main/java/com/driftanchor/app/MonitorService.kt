package com.driftanchor.app

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.CountDownTimer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.Locale

class MonitorService : Service() {

    companion object {
        const val ACTION_TEST_PAUSE = "com.driftanchor.app.ACTION_TEST_PAUSE"
        private const val CHANNEL_ID = "driftanchor_monitor"
        private const val NOTIF_ID = 101
        private const val POLL_MS = 2_000L
        private const val FLUSH_INTERVAL_MS = 30_000L
        private const val SESSION_RESET_AWAY_MS = 45_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private lateinit var usageStatsManager: UsageStatsManager
    private lateinit var powerManager: PowerManager
    private lateinit var keyguardManager: KeyguardManager

    private var pillView: TextView? = null
    private var pillParams: WindowManager.LayoutParams? = null
    private var lastPillLabel: String? = null
    private var lastPillColor: Int? = null
    private var lastOrientation: Int = -1
    private var pauseView: View? = null
    private var breathTimer: CountDownTimer? = null

    private var currentForegroundPkg: String? = null
    private var lastTriggerPkg: String? = null
    private var lastTriggerTimeMs = 0L
    private val recentSwitches = ArrayDeque<Long>()

    private var sessionScrollMs = 0L
    private var unsavedScrollMs = 0L
    private var awayFromTriggersMs = 0L
    private var lastPingBucket = 0
    private var lastSessionCheckInBucket = 0
    private var snoozeUntilMs = 0L
    private var intentionalEndMs = 0L

    private val pollRunnable = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, POLL_MS)
        }
    }

    private val countdownTickRunnable = object : Runnable {
        override fun run() {
            if (intentionalEndMs > 0L && pillView != null) {
                renderPillTextAndColor()
                handler.postDelayed(this, 1_000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        startForegroundNotification()
        handler.post(pollRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null && !Prefs.isEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_TEST_PAUSE) {
            showPatternPauseOverlay(testMode = true)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        handler.removeCallbacks(countdownTickRunnable)
        flushScrollStats()
        breathTimer?.cancel()
        removePill()
        removePauseOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.orientation != lastOrientation) {
            lastOrientation = newConfig.orientation
            val tv = pillView
            val params = pillParams
            if (tv != null && params != null) {
                val landscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
                applyPillCorner(params, landscape)
                try {
                    windowManager.updateViewLayout(tv, params)
                } catch (_: Exception) {}
            }
        }
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "DriftAnchor Awareness",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Tracks app-switching loops and time awareness gently."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("DriftAnchor is keeping watch")
            .setContentText("Shame-free time & app-switch anchor active")
            .setSmallIcon(R.drawable.ic_anchor)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun tick() {
        val isScreenAwake = powerManager.isInteractive && !keyguardManager.isKeyguardLocked
        if (!isScreenAwake) {
            removePill()
            awayFromTriggersMs += POLL_MS
            if (awayFromTriggersMs >= SESSION_RESET_AWAY_MS) {
                resetSession()
            }
            return
        }

        val now = System.currentTimeMillis()
        val detected = queryCurrentForegroundApp(now)
        if (detected != null) {
            currentForegroundPkg = detected
        }

        val fg = currentForegroundPkg ?: return
        val triggerApps = Prefs.getTriggerApps(this)
        val inTriggerApp = triggerApps.contains(fg)

        if (inTriggerApp) {
            awayFromTriggersMs = 0L
            sessionScrollMs += POLL_MS
            unsavedScrollMs += POLL_MS
            if (unsavedScrollMs >= FLUSH_INTERVAL_MS) {
                flushScrollStats()
            }

            val windowMs = Prefs.getWindowMinutes(this) * 60_000L
            if (lastTriggerPkg != null && (now - lastTriggerTimeMs) > windowMs) {
                lastTriggerPkg = null
            }
            while (recentSwitches.isNotEmpty() && (now - recentSwitches.first()) > windowMs) {
                recentSwitches.removeFirst()
            }

            if (lastTriggerPkg != null && lastTriggerPkg != fg) {
                recentSwitches.addLast(now)
                Prefs.incrementSwitchCount(this)
            }
            lastTriggerPkg = fg
            lastTriggerTimeMs = now

            val pingMin = Prefs.getPingMinutes(this)
            if (pingMin > 0) {
                val bucket = (sessionScrollMs / (pingMin * 60_000L)).toInt()
                if (bucket > lastPingBucket) {
                    lastPingBucket = bucket
                    gentleHapticPing()
                }
            }

            val limitMin = Prefs.getSessionLimitMinutes(this)
            if (limitMin > 0) {
                val bucket = (sessionScrollMs / (limitMin * 60_000L)).toInt()
                if (bucket > lastSessionCheckInBucket) {
                    lastSessionCheckInBucket = bucket
                    if (now > snoozeUntilMs && pauseView == null) {
                        gentleHapticPing()
                        showPatternPauseOverlay(
                            testMode = false,
                            timerExpired = false,
                            longSessionMins = (sessionScrollMs / 60_000L).toInt()
                        )
                    }
                }
            }

            if (intentionalEndMs > 0L && now >= intentionalEndMs && pauseView == null) {
                intentionalEndMs = 0L
                handler.removeCallbacks(countdownTickRunnable)
                gentleHapticPing()
                showPatternPauseOverlay(testMode = false, timerExpired = true)
            }

            if (Prefs.isPillEnabled(this) && pauseView == null) {
                updateOrShowPill()
            } else if (!Prefs.isPillEnabled(this)) {
                removePill()
            }

            val threshold = Prefs.getSwitchThreshold(this)
            if (recentSwitches.size >= threshold && now > snoozeUntilMs && pauseView == null) {
                showPatternPauseOverlay(testMode = false)
            }
        } else {
            awayFromTriggersMs += POLL_MS
            if (awayFromTriggersMs >= SESSION_RESET_AWAY_MS) {
                resetSession()
            } else if (fg == packageName) {
                removePill()
            }
        }
    }

    private fun resetSession() {
        flushScrollStats()
        sessionScrollMs = 0L
        lastPingBucket = 0
        lastSessionCheckInBucket = 0
        intentionalEndMs = 0L
        handler.removeCallbacks(countdownTickRunnable)
        snoozeUntilMs = 0L
        removePill()
    }

    private fun flushScrollStats() {
        if (unsavedScrollMs > 0L) {
            Prefs.addScrollTime(this, unsavedScrollMs)
            unsavedScrollMs = 0L
        }
    }

    private fun queryCurrentForegroundApp(now: Long): String? {
        return try {
            val events = usageStatsManager.queryEvents(now - 10_000L, now)
            val event = UsageEvents.Event()
            var latestPkg: String? = null
            var latestTime = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val isForeground = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    @Suppress("DEPRECATION")
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND)
                if (isForeground && event.timeStamp >= latestTime) {
                    val pkg = event.packageName
                    if (pkg != "com.android.systemui" && !pkg.contains("inputmethod")) {
                        latestTime = event.timeStamp
                        latestPkg = pkg
                    }
                }
            }
            latestPkg
        } catch (_: Exception) {
            null
        }
    }

    private fun gentleHapticPing() {
        triggerHapticPing(this)
    }

    private fun isLandscape(): Boolean {
        return resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    private fun applyPillCorner(params: WindowManager.LayoutParams, isLandscape: Boolean) {
        val corner = Prefs.getPillCorner(this, isLandscape)
        params.gravity = when (corner) {
            0 -> Gravity.TOP or Gravity.END
            1 -> Gravity.TOP or Gravity.START
            2 -> Gravity.CENTER_VERTICAL or Gravity.START
            else -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
        params.x = when (corner) {
            0, 1, 2 -> dp(16)
            else -> 0
        }
        params.y = when (corner) {
            0, 1 -> if (isLandscape) dp(72) else dp(104)
            2 -> 0
            else -> if (isLandscape) dp(24) else dp(42)
        }
    }

    private fun renderPillTextAndColor() {
        val tv = pillView ?: return
        val label: String
        val bgColor: Int
        if (intentionalEndMs > 0L) {
            val remainingMs = (intentionalEndMs - System.currentTimeMillis()).coerceAtLeast(0L)
            val totalSec = ((remainingMs + 999L) / 1000L).toInt()
            label = String.format(Locale.US, "⏳ %d:%02d", totalSec / 60, totalSec % 60)
            bgColor = if (remainingMs < 60_000L) UiColors.AMBER else UiColors.SAND
        } else {
            val mins = (sessionScrollMs / 60_000L).toInt()
            val secs = ((sessionScrollMs % 60_000L) / 1000L).toInt()
            val timeText = if (mins > 0) "${mins}m" else "${secs}s"
            label = "⏱ $timeText  •  ↻ ${recentSwitches.size}"
            bgColor = when {
                mins >= 25 -> UiColors.TERRACOTTA
                mins >= 12 -> UiColors.AMBER
                else -> UiColors.SAGE
            }
        }

        if (label != lastPillLabel) {
            tv.text = label
            lastPillLabel = label
        }
        if (bgColor != lastPillColor) {
            tv.background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(bgColor)
                alpha = 230
            }
            lastPillColor = bgColor
        }
    }

    private fun updateOrShowPill() {
        if (!Settings.canDrawOverlays(this)) return

        val orientation = resources.configuration.orientation
        val landscape = orientation == Configuration.ORIENTATION_LANDSCAPE

        if (pillView == null) {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                applyPillCorner(this, landscape)
            }

            val tv = TextView(this).apply {
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiColors.BG)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                elevation = 8f
                contentDescription = "Scroll time and app switch counter. Tap to open, long-press to move corner."
                setOnClickListener {
                    val open = Intent(this@MonitorService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    startActivity(open)
                }
                setOnLongClickListener {
                    val currentlyLandscape = isLandscape()
                    val nextCorner = (Prefs.getPillCorner(this@MonitorService, currentlyLandscape) + 1) % 4
                    Prefs.setPillCorner(this@MonitorService, currentlyLandscape, nextCorner)
                    pillParams?.let { p ->
                        applyPillCorner(p, currentlyLandscape)
                        try {
                            windowManager.updateViewLayout(this, p)
                        } catch (_: Exception) {}
                    }
                    true
                }
            }

            try {
                windowManager.addView(tv, params)
                pillView = tv
                pillParams = params
                lastOrientation = orientation
                lastPillLabel = null
                lastPillColor = null
            } catch (_: Exception) {
                return
            }
        } else if (orientation != lastOrientation) {
            lastOrientation = orientation
            val tv = pillView
            val p = pillParams
            if (tv != null && p != null) {
                applyPillCorner(p, landscape)
                try {
                    windowManager.updateViewLayout(tv, p)
                } catch (_: Exception) {}
            }
        }

        renderPillTextAndColor()

        handler.removeCallbacks(countdownTickRunnable)
        if (intentionalEndMs > 0L && pillView != null) {
            handler.postDelayed(countdownTickRunnable, 1_000L)
        }
    }

    private fun removePill() {
        handler.removeCallbacks(countdownTickRunnable)
        pillView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }
        pillView = null
        pillParams = null
        lastPillLabel = null
        lastPillColor = null
    }

    private fun showPatternPauseOverlay(
        testMode: Boolean,
        timerExpired: Boolean = false,
        longSessionMins: Int = 0
    ) {
        if (!Settings.canDrawOverlays(this)) return
        removePill()
        removePauseOverlay()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#EE121619"))
            setPadding(dp(24), dp(36), dp(24), dp(36))
            isFocusableInTouchMode = true
            requestFocus()
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(26), dp(24), dp(26))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(UiColors.CARD)
                setStroke(dp(1), UiColors.BORDER)
            }
        }

        val switches = if (testMode) 4 else recentSwitches.size
        val windowMin = Prefs.getWindowMinutes(this)
        val sessionMin = (sessionScrollMs / 60_000L).toInt()

        val eyebrow = TextView(this).apply {
            text = "PATTERN PAUSE • NO SHAME"
            textSize = 11f
            letterSpacing = 0.12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiColors.SAGE)
        }

        val headline = TextView(this).apply {
            text = when {
                testMode -> "Preview: Here's what pops up when app-hopping kicks in."
                timerExpired -> "Your 5 intentional minutes are up."
                longSessionMins > 0 -> "You've been scrolling for ${longSessionMins} mins straight."
                else -> "You've hopped between $switches apps in $windowMin mins."
            }
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiColors.TEXT_PRIMARY)
            setPadding(0, dp(10), 0, dp(8))
        }

        val sub = TextView(this).apply {
            text = when {
                timerExpired -> "Ready to wrap up, or want another intentional check-in?"
                longSessionMins > 0 -> "Checking in, no shame—still intentional, or stuck in a tunnel?"
                else -> "Current scroll time: ${sessionMin}m. Are we scrolling to Rest, Stimulate, or Avoid something?"
            }
            textSize = 14f
            setTextColor(Color.parseColor("#AAB6B1"))
            setPadding(0, 0, 0, dp(20))
        }

        val contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun renderMainChoices() {
            contentContainer.removeAllViews()

            contentContainer.addView(makeActionButton("🌱  Pick a 2-Min Dopamine Starter", UiColors.SAGE, UiColors.SAGE_DARK_TEXT) {
                renderDopamineStarters(contentContainer) { renderMainChoices() }
            })
            contentContainer.addView(spacer(10))
            contentContainer.addView(makeActionButton("🫁  15-Second Breathing Anchor", UiColors.CARD_ALT, UiColors.TEXT_PRIMARY) {
                renderBreathingReset(contentContainer) { renderMainChoices() }
            })
            contentContainer.addView(spacer(10))
            contentContainer.addView(makeActionButton("⏱  5 More Intentional Minutes", UiColors.CARD_ALT, UiColors.SAND) {
                snoozeFiveMinutes()
            })
            contentContainer.addView(spacer(10))
            contentContainer.addView(makeActionButton("🏠  I'm Done — Go Home", Color.parseColor("#362727"), UiColors.EXIT_TEXT) {
                removePauseOverlay()
                goHome()
            })
        }

        renderMainChoices()

        root.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                removePauseOverlay()
                goHome()
                true
            } else false
        }

        card.addView(eyebrow)
        card.addView(headline)
        card.addView(sub)
        card.addView(contentContainer)
        root.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        try {
            windowManager.addView(root, params)
            pauseView = root
        } catch (_: Exception) {
        }
    }

    private fun snoozeFiveMinutes() {
        val end = System.currentTimeMillis() + 5 * 60_000L
        intentionalEndMs = end
        snoozeUntilMs = end
        recentSwitches.clear()
        removePauseOverlay()
    }

    private fun renderDopamineStarters(container: LinearLayout, onBack: () -> Unit) {
        container.removeAllViews()
        val starters = Prefs.getDopamineMenu(this).shuffled().take(3)

        container.addView(TextView(this).apply {
            text = "Pick ONE tiny reset (zero perfection required):"
            textSize = 13f
            setTextColor(UiColors.SAND)
            setPadding(0, 0, 0, dp(10))
        })

        starters.forEach { item ->
            container.addView(makeActionButton("•  $item", Color.parseColor("#26332F"), UiColors.TEXT_PRIMARY) {
                removePauseOverlay()
                goHome()
            })
            container.addView(spacer(8))
        }

        container.addView(makeActionButton("← Back", UiColors.CARD, UiColors.TEXT_MUTED) { onBack() })
    }

    private fun renderBreathingReset(container: LinearLayout, onBack: () -> Unit) {
        container.removeAllViews()
        breathTimer?.cancel()

        val statusTv = TextView(this).apply {
            text = "Breathe in..."
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(UiColors.SAGE)
            setPadding(0, dp(18), 0, dp(8))
        }

        val countTv = TextView(this).apply {
            text = "15s"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#AAB6B1"))
            setPadding(0, 0, 0, dp(18))
        }

        container.addView(statusTv)
        container.addView(countTv)
        container.addView(makeActionButton("Skip", UiColors.CARD, UiColors.TEXT_MUTED) {
            breathTimer?.cancel()
            onBack()
        })

        breathTimer = object : CountDownTimer(15_000L, 1_000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secLeft = (millisUntilFinished / 1000L).toInt() + 1
                val elapsed = 15 - secLeft
                statusTv.text = when {
                    elapsed < 4 -> "Inhale slowly..."
                    elapsed < 8 -> "Hold gently..."
                    else -> "Long, slow exhale..."
                }
                countTv.text = "${secLeft}s"
            }

            override fun onFinish() {
                container.removeAllViews()
                statusTv.text = "Nice reset 🌱"
                countTv.text = "Notice how your shoulders feel."
                container.addView(statusTv)
                container.addView(countTv)
                container.addView(makeActionButton("🏠  Go Home", UiColors.SAGE, UiColors.SAGE_DARK_TEXT) {
                    removePauseOverlay()
                    goHome()
                })
                container.addView(spacer(8))
                container.addView(makeActionButton("⏱  Continue (5 intentional mins)", UiColors.CARD_ALT, UiColors.SAND) {
                    snoozeFiveMinutes()
                })
                container.addView(spacer(8))
                container.addView(makeActionButton("Back to options", UiColors.CARD, UiColors.TEXT_MUTED) { onBack() })
            }
        }.start()
    }

    private fun makeActionButton(label: String, bgColor: Int, textColor: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(bgColor)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun spacer(dpHeight: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(dpHeight))
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        })
    }

    private fun removePauseOverlay() {
        breathTimer?.cancel()
        pauseView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }
        pauseView = null
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
