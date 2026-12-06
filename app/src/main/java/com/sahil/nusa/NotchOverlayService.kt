package com.sahil.nusa

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.Locale

class NotchOverlayService : Service() {

    enum class MascotState {
        IDLE,
        EXPANDED_DASHBOARD,
        HAPPY_STUDY,
        YOUTUBE_PROMPT,
        WATCHFUL,
        ANNOYED_REMINDER,
        ANGRY_EGO_HIT
    }

    companion object {
        const val ACTION_APP_CHANGED = "com.sahil.nusa.ACTION_APP_CHANGED"
        const val ACTION_MANUAL_FOCUS_START = "com.sahil.nusa.ACTION_MANUAL_FOCUS_START"
        const val ACTION_MANUAL_FOCUS_STOP = "com.sahil.nusa.ACTION_MANUAL_FOCUS_STOP"
        const val ACTION_REFRESH_OVERLAY = "com.sahil.nusa.ACTION_REFRESH_OVERLAY"
        const val ACTION_REFRESH_SETTINGS = "com.sahil.nusa.ACTION_REFRESH_SETTINGS"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"

        private const val CHANNEL_ID = "nusa_overlay_channel"
        private const val NOTIFICATION_ID = 1001

        private const val PW_PACKAGE = "xyz.penpencil.physicswalabatch"
        private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        private const val INSTAGRAM_PACKAGE = "com.instagram.android"
        private const val SNAPCHAT_PACKAGE = "com.snapchat.android"
        private const val REDDIT_PACKAGE = "com.reddit.frontpage"

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private lateinit var windowManager: WindowManager
    private lateinit var taskStorage: TaskStorage
    private lateinit var pillRoot: LinearLayout
    private lateinit var windowParams: WindowManager.LayoutParams

    private lateinit var kukoAvatar: KukoAvatarView
    private lateinit var tvCompactStatus: TextView
    private lateinit var llExpandedBody: LinearLayout
    private lateinit var tvMessage: TextView
    private lateinit var tvSubMessage: TextView
    private lateinit var llDashboardPanel: LinearLayout
    private lateinit var tvDockStats: TextView
    private lateinit var tvDockTasks: TextView
    private lateinit var btnOpenApp: TextView
    private lateinit var btnCollapseDock: TextView
    private lateinit var llYoutubeButtons: LinearLayout
    private lateinit var btnLecture: TextView
    private lateinit var btnOther: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var currentState = MascotState.IDLE
    private var currentPackage = ""
    private var currentAppSessionSeconds = 0L

    private var youtubeLectureMuted = false
    private var isTrackingDistraction = false
    private var distractionAppLabel = "Insta"
    private var distractionSeconds = 0L
    private var angryHitRecorded = false
    private var quoteIndex = 0

    private var sizeAnimator: ValueAnimator? = null
    private var borderPulseAnimator: ValueAnimator? = null

    private val youtubePromptTimeoutRunnable = Runnable {
        if (currentState == MascotState.YOUTUBE_PROMPT) {
            startDistractionEscalation("YT")
        }
    }

    private val collapseHappyRunnable = Runnable {
        if (currentState == MascotState.HAPPY_STUDY) {
            transitionToState(MascotState.IDLE)
        }
    }

    private val tickerRunnable = object : Runnable {
        override fun run() {
            onSecondTick()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        taskStorage = TaskStorage(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        createNotificationChannel()
        startForegroundCompat()
        setupOverlayView()
        applyDockSettings(animateSize = false)
        transitionToState(MascotState.IDLE, animate = false)
        handler.postDelayed(tickerRunnable, 1000L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()

        when (intent?.action) {
            ACTION_APP_CHANGED -> {
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: ""
                if (pkg.isNotBlank()) {
                    handlePackageChange(pkg)
                }
            }
            ACTION_MANUAL_FOCUS_START -> {
                stopDistractionTracking(awardEarlyQuit = false)
                transitionToState(MascotState.HAPPY_STUDY)
                scheduleHappyCollapse()
            }
            ACTION_MANUAL_FOCUS_STOP -> {
                if (currentState == MascotState.HAPPY_STUDY || currentState == MascotState.IDLE) {
                    transitionToState(MascotState.IDLE)
                }
            }
            ACTION_REFRESH_OVERLAY -> {
                updateIdleText()
                if (currentState == MascotState.EXPANDED_DASHBOARD) {
                    updateExpandedDashboardContent()
                }
            }
            ACTION_REFRESH_SETTINGS -> {
                applyDockSettings(animateSize = true)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        sizeAnimator?.cancel()
        borderPulseAnimator?.cancel()
        if (::pillRoot.isInitialized && pillRoot.isAttachedToWindow) {
            windowManager.removeView(pillRoot)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Nusa Notch Overlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Nusa Focus Notch Companion active"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun startForegroundCompat() {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Nusa Focus Active")
            .setContentText("Monitoring apps & PW Tracker 360")
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun setupOverlayView() {
        val inflater = LayoutInflater.from(this)
        pillRoot = inflater.inflate(R.layout.overlay_notch, null) as LinearLayout

        kukoAvatar = pillRoot.findViewById(R.id.kukoAvatar)
        tvCompactStatus = pillRoot.findViewById(R.id.tvCompactStatus)
        llExpandedBody = pillRoot.findViewById(R.id.llExpandedBody)
        tvMessage = pillRoot.findViewById(R.id.tvMessage)
        tvSubMessage = pillRoot.findViewById(R.id.tvSubMessage)
        llDashboardPanel = pillRoot.findViewById(R.id.llDashboardPanel)
        tvDockStats = pillRoot.findViewById(R.id.tvDockStats)
        tvDockTasks = pillRoot.findViewById(R.id.tvDockTasks)
        btnOpenApp = pillRoot.findViewById(R.id.btnOpenApp)
        btnCollapseDock = pillRoot.findViewById(R.id.btnCollapseDock)
        llYoutubeButtons = pillRoot.findViewById(R.id.llYoutubeButtons)
        btnLecture = pillRoot.findViewById(R.id.btnLecture)
        btnOther = pillRoot.findViewById(R.id.btnOther)

        btnLecture.setOnClickListener {
            handler.removeCallbacks(youtubePromptTimeoutRunnable)
            youtubeLectureMuted = true
            stopDistractionTracking(awardEarlyQuit = false)
            transitionToState(MascotState.HAPPY_STUDY)
            scheduleHappyCollapse()
        }

        btnOther.setOnClickListener {
            handler.removeCallbacks(youtubePromptTimeoutRunnable)
            youtubeLectureMuted = false
            startDistractionEscalation("YT")
        }

        btnOpenApp.setOnClickListener {
            transitionToState(if (isTrackingDistraction) MascotState.WATCHFUL else MascotState.IDLE)
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(launchIntent)
        }

        btnCollapseDock.setOnClickListener {
            transitionToState(if (isTrackingDistraction) MascotState.WATCHFUL else MascotState.IDLE)
        }

        pillRoot.setOnClickListener {
            when (currentState) {
                MascotState.IDLE,
                MascotState.WATCHFUL,
                MascotState.HAPPY_STUDY -> transitionToState(MascotState.EXPANDED_DASHBOARD)
                MascotState.EXPANDED_DASHBOARD -> transitionToState(
                    if (isTrackingDistraction) MascotState.WATCHFUL else MascotState.IDLE
                )
                else -> Unit
            }
        }

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val dock = taskStorage.getDockSettings()
        windowParams = WindowManager.LayoutParams(
            dp(dock.idleWidthDp),
            dp(dock.idleHeightDp),
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = dp(dock.xOffsetDp)
            y = dp(dock.yOffsetDp)
        }

        windowManager.addView(pillRoot, windowParams)
    }

    private fun applyDockSettings(animateSize: Boolean) {
        if (!::pillRoot.isInitialized) return
        val dock = taskStorage.getDockSettings()

        kukoAvatar.setCustomAccentColor(parseColorSafe(dock.accentColorHex, "#7AD6FF"))

        val bg = pillRoot.background.mutate() as? GradientDrawable
        if (bg != null) {
            val baseBg = parseColorSafe(dock.bgColorHex, "#0D1117")
            val bgWithAlpha = Color.argb(
                dock.bgAlpha.coerceIn(60, 255),
                Color.red(baseBg),
                Color.green(baseBg),
                Color.blue(baseBg)
            )
            bg.setColor(bgWithAlpha)
            bg.cornerRadius = dpFloat(dock.cornerRadiusDp.toFloat()).toFloat()
            val borderColor = when (currentState) {
                MascotState.HAPPY_STUDY -> Color.parseColor("#10B981")
                MascotState.YOUTUBE_PROMPT, MascotState.ANNOYED_REMINDER -> Color.parseColor("#F59E0B")
                MascotState.ANGRY_EGO_HIT -> Color.parseColor("#FF3B30")
                else -> parseColorSafe(dock.borderColorHex, "#30363D")
            }
            bg.setStroke(dpFloat(dock.borderWidthDp), borderColor)
            pillRoot.background = bg
        }

        windowParams.x = dp(dock.xOffsetDp)
        windowParams.y = dp(dock.yOffsetDp)
        if (currentState == MascotState.IDLE) {
            animatePillSize(dp(dock.idleWidthDp), dp(dock.idleHeightDp), animateSize)
            updateIdleText()
        } else if (pillRoot.isAttachedToWindow) {
            windowManager.updateViewLayout(pillRoot, windowParams)
        }
    }

    private fun handlePackageChange(pkg: String) {
        if (pkg == currentPackage) return
        currentPackage = pkg
        currentAppSessionSeconds = 0L

        if (pkg != YOUTUBE_PACKAGE) {
            handler.removeCallbacks(youtubePromptTimeoutRunnable)
            youtubeLectureMuted = false
        }

        val extraEnabled = taskStorage.isExtraDistractionEnabled()
        val isDistractingApp = pkg == INSTAGRAM_PACKAGE ||
            (extraEnabled && (pkg == SNAPCHAT_PACKAGE || pkg == REDDIT_PACKAGE))

        when {
            pkg == YOUTUBE_PACKAGE -> {
                stopDistractionTracking(awardEarlyQuit = false)
                if (youtubeLectureMuted) {
                    transitionToState(MascotState.HAPPY_STUDY)
                    scheduleHappyCollapse()
                } else {
                    transitionToState(MascotState.YOUTUBE_PROMPT)
                    handler.removeCallbacks(youtubePromptTimeoutRunnable)
                    handler.postDelayed(youtubePromptTimeoutRunnable, 15_000L)
                }
            }
            isDistractingApp -> {
                val label = when (pkg) {
                    INSTAGRAM_PACKAGE -> "Insta"
                    SNAPCHAT_PACKAGE -> "Snap"
                    REDDIT_PACKAGE -> "Reddit"
                    else -> "App"
                }
                startDistractionEscalation(label)
            }
            pkg == PW_PACKAGE -> {
                val hadDistraction = isTrackingDistraction
                stopDistractionTracking(awardEarlyQuit = true)
                transitionToState(
                    MascotState.HAPPY_STUDY,
                    customMessage = if (hadDistraction) "Back to PW! 💪" else "Locked in! 💪"
                )
                scheduleHappyCollapse()
            }
            else -> {
                val hadEarlyQuit = stopDistractionTracking(awardEarlyQuit = true)
                if (hadEarlyQuit) {
                    transitionToState(MascotState.HAPPY_STUDY, customMessage = "Good exit! 💪")
                    scheduleHappyCollapse()
                } else if (currentState != MascotState.IDLE &&
                    currentState != MascotState.HAPPY_STUDY &&
                    currentState != MascotState.EXPANDED_DASHBOARD
                ) {
                    transitionToState(MascotState.IDLE)
                } else if (currentState == MascotState.IDLE) {
                    updateIdleText()
                }
            }
        }
    }

    private fun startDistractionEscalation(label: String) {
        if (isTrackingDistraction && distractionAppLabel == label) return
        distractionAppLabel = label
        distractionSeconds = 0L
        angryHitRecorded = false
        isTrackingDistraction = true
        transitionToState(MascotState.WATCHFUL)
    }

    private fun stopDistractionTracking(awardEarlyQuit: Boolean): Boolean {
        if (!isTrackingDistraction) return false
        val earlyQuit = awardEarlyQuit && !angryHitRecorded && distractionSeconds >= 5L
        if (earlyQuit) {
            taskStorage.incrementEarlyQuit()
        }
        isTrackingDistraction = false
        distractionSeconds = 0L
        angryHitRecorded = false
        return earlyQuit
    }

    private fun onSecondTick() {
        currentAppSessionSeconds++
        if (currentPackage.isNotBlank()) {
            taskStorage.addAppUsageSeconds(currentPackage, 1L)
        }

        if (isTrackingDistraction) {
            distractionSeconds++
            taskStorage.addDistractionSeconds(1L)

            when {
                distractionSeconds < 120L -> {
                    if (currentState != MascotState.WATCHFUL && currentState != MascotState.EXPANDED_DASHBOARD) {
                        transitionToState(MascotState.WATCHFUL)
                    } else if (currentState == MascotState.WATCHFUL) {
                        tvCompactStatus.text = "$distractionAppLabel ${formatMMSS(distractionSeconds)}"
                    }
                }
                distractionSeconds < 300L -> {
                    if (currentState != MascotState.ANNOYED_REMINDER) {
                        transitionToState(MascotState.ANNOYED_REMINDER)
                    } else {
                        tvCompactStatus.text = "$distractionAppLabel ${formatMMSS(distractionSeconds)}"
                        if (distractionSeconds % 10L == 0L) {
                            updateAnnoyedContent()
                        }
                    }
                }
                else -> {
                    if (currentState != MascotState.ANGRY_EGO_HIT) {
                        transitionToState(MascotState.ANGRY_EGO_HIT)
                    } else {
                        tvCompactStatus.text = "$distractionAppLabel ${formatMMSS(distractionSeconds)}"
                        if (distractionSeconds % 12L == 0L) {
                            quoteIndex++
                            updateAngryContent()
                        }
                    }
                }
            }
        } else {
            val isStudying = currentPackage == PW_PACKAGE ||
                (currentPackage == YOUTUBE_PACKAGE && youtubeLectureMuted) ||
                taskStorage.isManualFocusActive()
            if (isStudying) {
                taskStorage.addStudySeconds(1L)
            }
            if (currentState == MascotState.IDLE) {
                updateIdleText()
            } else if (currentState == MascotState.EXPANDED_DASHBOARD) {
                updateExpandedDashboardContent()
            }
        }
    }

    private fun transitionToState(
        newState: MascotState,
        animate: Boolean = true,
        customMessage: String? = null
    ) {
        currentState = newState
        kukoAvatar.setState(newState)
        handler.removeCallbacks(collapseHappyRunnable)
        stopBorderPulse()

        val dock = taskStorage.getDockSettings()

        when (newState) {
            MascotState.IDLE -> {
                updateIdleText()
                llExpandedBody.visibility = View.GONE
                llDashboardPanel.visibility = View.GONE
                llYoutubeButtons.visibility = View.GONE
                tvSubMessage.visibility = View.GONE
                setPillStroke(parseColorSafe(dock.borderColorHex, "#30363D"), dock.borderWidthDp)
                animatePillSize(dp(dock.idleWidthDp), dp(dock.idleHeightDp), animate)
            }
            MascotState.EXPANDED_DASHBOARD -> {
                tvCompactStatus.text = taskStorage.getHoursLeft()
                llExpandedBody.visibility = View.VISIBLE
                tvMessage.visibility = View.GONE
                tvSubMessage.visibility = View.GONE
                llYoutubeButtons.visibility = View.GONE
                llDashboardPanel.visibility = View.VISIBLE
                updateExpandedDashboardContent()
                setPillStroke(parseColorSafe(dock.accentColorHex, "#7AD6FF"), 1.8f)
                animatePillSize(dp(330), dp(228), animate)
            }
            MascotState.HAPPY_STUDY -> {
                tvCompactStatus.text = customMessage ?: "Locked in! 💪"
                llExpandedBody.visibility = View.GONE
                llDashboardPanel.visibility = View.GONE
                llYoutubeButtons.visibility = View.GONE
                tvSubMessage.visibility = View.GONE
                setPillStroke(Color.parseColor("#10B981"), 2f)
                animatePillSize(dp(180), dp(38), animate)
            }
            MascotState.YOUTUBE_PROMPT -> {
                tvCompactStatus.text = "YouTube"
                llExpandedBody.visibility = View.VISIBLE
                tvMessage.visibility = View.VISIBLE
                tvMessage.text = "Watching a lecture or scrolling?"
                tvSubMessage.visibility = View.GONE
                llDashboardPanel.visibility = View.GONE
                llYoutubeButtons.visibility = View.VISIBLE
                setPillStroke(Color.parseColor("#F59E0B"), 1.8f)
                animatePillSize(dp(280), dp(92), animate)
            }
            MascotState.WATCHFUL -> {
                tvCompactStatus.text = "$distractionAppLabel ${formatMMSS(distractionSeconds)}"
                llExpandedBody.visibility = View.GONE
                llDashboardPanel.visibility = View.GONE
                llYoutubeButtons.visibility = View.GONE
                tvSubMessage.visibility = View.GONE
                setPillStroke(parseColorSafe(dock.borderColorHex, "#30363D"), dock.borderWidthDp)
                animatePillSize(dp(166), dp(dock.idleHeightDp.coerceAtLeast(34)), animate)
            }
            MascotState.ANNOYED_REMINDER -> {
                tvCompactStatus.text = "$distractionAppLabel ${formatMMSS(distractionSeconds)}"
                llExpandedBody.visibility = View.VISIBLE
                tvMessage.visibility = View.VISIBLE
                llDashboardPanel.visibility = View.GONE
                llYoutubeButtons.visibility = View.GONE
                tvSubMessage.visibility = View.VISIBLE
                updateAnnoyedContent()
                setPillStroke(Color.parseColor("#F59E0B"), 2f)
                animatePillSize(dp(320), dp(116), animate)
            }
            MascotState.ANGRY_EGO_HIT -> {
                if (!angryHitRecorded) {
                    angryHitRecorded = true
                    taskStorage.incrementAngryHit()
                    triggerSharpVibration()
                }
                tvCompactStatus.text = "$distractionAppLabel ${formatMMSS(distractionSeconds)}"
                llExpandedBody.visibility = View.VISIBLE
                tvMessage.visibility = View.VISIBLE
                llDashboardPanel.visibility = View.GONE
                llYoutubeButtons.visibility = View.GONE
                tvSubMessage.visibility = View.VISIBLE
                updateAngryContent()
                startBorderPulse()
                animatePillSize(dp(340), dp(156), animate)
            }
        }
    }

    private fun updateExpandedDashboardContent() {
        val studyMin = taskStorage.getTodayStudySeconds() / 60
        val distractMin = taskStorage.getTodayDistractionSeconds() / 60
        val early = taskStorage.getEarlyQuits()
        val angry = taskStorage.getAngryHits()
        val total = early + angry
        val score = if (total == 0) 100 else (early * 100) / total
        tvDockStats.text = "Study: ${studyMin}m • Distract: ${distractMin}m • Score: $score%"

        val tasks = taskStorage.getTasks()
        tvDockTasks.text = if (tasks.isEmpty()) {
            "No pending tasks synced. Open Nusa to sync PW Tracker 360."
        } else {
            tasks.take(4).joinToString("\n") { t ->
                val tag = if (t.isOverdue) "OVERDUE" else t.tag
                "• [$tag] ${t.subject}: ${t.title}"
            }
        }
    }

    private fun updateIdleText() {
        val dock = taskStorage.getDockSettings()
        if (dock.showCurrentApp && currentPackage.isNotBlank()) {
            val appName = friendlyAppName(currentPackage)
            tvCompactStatus.text = "$appName ${formatMMSS(currentAppSessionSeconds)}"
            return
        }

        val studySec = taskStorage.getTodayStudySeconds()
        val focusPrefix = if (taskStorage.isManualFocusActive()) "Focus" else "Nusa"
        tvCompactStatus.text = if (studySec >= 60) {
            "$focusPrefix ${studySec / 60}m"
        } else {
            focusPrefix
        }
    }

    private fun friendlyAppName(pkg: String): String {
        return when (pkg) {
            PW_PACKAGE -> "PW"
            YOUTUBE_PACKAGE -> "YT"
            INSTAGRAM_PACKAGE -> "Insta"
            SNAPCHAT_PACKAGE -> "Snap"
            REDDIT_PACKAGE -> "Reddit"
            packageName -> "Nusa"
            else -> {
                try {
                    val info = packageManager.getApplicationInfo(pkg, 0)
                    packageManager.getApplicationLabel(info).toString().take(8)
                } catch (_: Exception) {
                    pkg.substringAfterLast('.').take(8)
                }
            }
        }
    }

    private fun updateAnnoyedContent() {
        val mins = (distractionSeconds / 60).coerceAtLeast(2)
        val tasks = taskStorage.getTasks()
        val hoursLeft = taskStorage.getHoursLeft()

        val taskPreview = if (tasks.isEmpty()) {
            "[Today's PW Targets]"
        } else {
            tasks.take(2).joinToString(" & ") { t ->
                val prefix = if (t.isOverdue) "OVERDUE " else "${t.subject}: "
                "[$prefix${t.title}]"
            }
        }

        tvMessage.text = "${mins}m wasted on $distractionAppLabel. Still pending: $taskPreview."
        tvSubMessage.text = "$hoursLeft — close $distractionAppLabel & lock in."
    }

    private fun updateAngryContent() {
        val tasks = taskStorage.getTasks()
        val nextTask = tasks.firstOrNull()?.let { "${it.subject}: ${it.title}" }
            ?: "your next PW Tracker 360 lecture"
        val hoursLeft = taskStorage.getHoursLeft()

        val quotes = listOf(
            "What about your future? Are you expecting to become a successful man scrolling reels like this?",
            "Your competition is finishing [$nextTask] right now while you waste time here. Close this app and prove you actually want it.",
            "You still have [$hoursLeft] left on Tracker 360 today. Stop lying to yourself and go study."
        )
        tvMessage.text = quotes[quoteIndex % quotes.size]
        tvSubMessage.text = "Exit $distractionAppLabel to unlock your focus streak."
    }

    private fun scheduleHappyCollapse() {
        handler.removeCallbacks(collapseHappyRunnable)
        handler.postDelayed(collapseHappyRunnable, 3000L)
    }

    private fun animatePillSize(targetWidth: Int, targetHeight: Int, animate: Boolean) {
        sizeAnimator?.cancel()
        if (!animate || !pillRoot.isAttachedToWindow) {
            windowParams.width = targetWidth
            windowParams.height = targetHeight
            if (pillRoot.isAttachedToWindow) {
                windowManager.updateViewLayout(pillRoot, windowParams)
            }
            return
        }

        val startWidth = windowParams.width
        val startHeight = windowParams.height
        sizeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300L
            interpolator = if (targetWidth > startWidth) {
                OvershootInterpolator(0.8f)
            } else {
                DecelerateInterpolator()
            }
            addUpdateListener { anim ->
                val fraction = anim.animatedValue as Float
                windowParams.width = (startWidth + (targetWidth - startWidth) * fraction).toInt()
                windowParams.height = (startHeight + (targetHeight - startHeight) * fraction).toInt()
                if (pillRoot.isAttachedToWindow) {
                    windowManager.updateViewLayout(pillRoot, windowParams)
                }
            }
            start()
        }
    }

    private fun setPillStroke(color: Int, widthDp: Float) {
        val gd = pillRoot.background.mutate() as? GradientDrawable ?: return
        gd.setStroke(dpFloat(widthDp), color)
        pillRoot.background = gd
    }

    private fun startBorderPulse() {
        borderPulseAnimator?.cancel()
        borderPulseAnimator = ValueAnimator.ofObject(
            ArgbEvaluator(),
            Color.parseColor("#FF3B30"),
            Color.parseColor("#7F1D1D")
        ).apply {
            duration = 650L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                setPillStroke(anim.animatedValue as Int, 2.5f)
            }
            start()
        }
    }

    private fun stopBorderPulse() {
        borderPulseAnimator?.cancel()
        borderPulseAnimator = null
    }

    private fun triggerSharpVibration() {
        val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        val pattern = longArrayOf(0, 180, 90, 260)
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun parseColorSafe(hex: String, fallback: String): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            Color.parseColor(fallback)
        }
    }

    private fun formatMMSS(totalSeconds: Long): String {
        val m = totalSeconds / 60
        val s = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun dpFloat(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
