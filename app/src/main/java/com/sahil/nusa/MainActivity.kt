package com.sahil.nusa

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var taskStorage: TaskStorage

    private lateinit var tvOverlayStatus: TextView
    private lateinit var btnToggleOverlay: Button
    private lateinit var btnManualFocus: Button
    private lateinit var btnDockSettings: Button
    private lateinit var tvStudyTime: TextView
    private lateinit var tvDistractionTime: TextView
    private lateinit var tvSelfControlScore: TextView
    private lateinit var tvScoreDetail: TextView
    private lateinit var tvEmptyAppUsage: TextView
    private lateinit var llAppUsageContainer: LinearLayout
    private lateinit var tvHoursLeft: TextView
    private lateinit var btnOpenTracker: Button
    private lateinit var btnAddManualTask: Button
    private lateinit var btnRawDebugMain: Button
    private lateinit var tvEmptyTasks: TextView
    private lateinit var llTasksContainer: LinearLayout
    private lateinit var switchExtraApps: SwitchCompat
    private lateinit var tvTrackerUrl: TextView
    private lateinit var btnEditUrl: TextView

    private lateinit var rowOverlayPerm: LinearLayout
    private lateinit var rowAccessibilityPerm: LinearLayout
    private lateinit var rowBatteryPerm: LinearLayout
    private lateinit var tvOverlayPermStatus: TextView
    private lateinit var tvAccessibilityPermStatus: TextView
    private lateinit var tvBatteryPermStatus: TextView

    private val uiHandler = Handler(Looper.getMainLooper())
    private val uiRefreshRunnable = object : Runnable {
        override fun run() {
            refreshDashboardStats()
            refreshOverlayStatus()
            renderAppUsage()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        taskStorage = TaskStorage(this)
        bindViews()
        setupListeners()
        requestNotificationPermissionIfNeeded()
    }

    private fun bindViews() {
        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        btnToggleOverlay = findViewById(R.id.btnToggleOverlay)
        btnManualFocus = findViewById(R.id.btnManualFocus)
        btnDockSettings = findViewById(R.id.btnDockSettings)
        tvStudyTime = findViewById(R.id.tvStudyTime)
        tvDistractionTime = findViewById(R.id.tvDistractionTime)
        tvSelfControlScore = findViewById(R.id.tvSelfControlScore)
        tvScoreDetail = findViewById(R.id.tvScoreDetail)
        tvEmptyAppUsage = findViewById(R.id.tvEmptyAppUsage)
        llAppUsageContainer = findViewById(R.id.llAppUsageContainer)
        tvHoursLeft = findViewById(R.id.tvHoursLeft)
        btnOpenTracker = findViewById(R.id.btnOpenTracker)
        btnAddManualTask = findViewById(R.id.btnAddManualTask)
        btnRawDebugMain = findViewById(R.id.btnRawDebugMain)
        tvEmptyTasks = findViewById(R.id.tvEmptyTasks)
        llTasksContainer = findViewById(R.id.llTasksContainer)
        switchExtraApps = findViewById(R.id.switchExtraApps)
        tvTrackerUrl = findViewById(R.id.tvTrackerUrl)
        btnEditUrl = findViewById(R.id.btnEditUrl)

        rowOverlayPerm = findViewById(R.id.rowOverlayPerm)
        rowAccessibilityPerm = findViewById(R.id.rowAccessibilityPerm)
        rowBatteryPerm = findViewById(R.id.rowBatteryPerm)
        tvOverlayPermStatus = findViewById(R.id.tvOverlayPermStatus)
        tvAccessibilityPermStatus = findViewById(R.id.tvAccessibilityPermStatus)
        tvBatteryPermStatus = findViewById(R.id.tvBatteryPermStatus)
    }

    @SuppressLint("BatteryLife")
    private fun setupListeners() {
        btnToggleOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant 'Display Over Other Apps' first.", Toast.LENGTH_SHORT).show()
                openOverlayPermissionSettings()
                return@setOnClickListener
            }

            if (NotchOverlayService.isRunning) {
                stopService(Intent(this, NotchOverlayService::class.java))
            } else {
                startOverlayService(null)
            }
            uiHandler.postDelayed({ refreshOverlayStatus() }, 250L)
        }

        btnManualFocus.setOnClickListener {
            val nextActive = !taskStorage.isManualFocusActive()
            taskStorage.setManualFocusActive(nextActive)
            if (Settings.canDrawOverlays(this)) {
                startOverlayService(
                    if (nextActive) NotchOverlayService.ACTION_MANUAL_FOCUS_START
                    else NotchOverlayService.ACTION_MANUAL_FOCUS_STOP
                )
            }
            refreshManualFocusButton()
        }

        btnDockSettings.setOnClickListener {
            startActivity(Intent(this, DockSettingsActivity::class.java))
        }

        btnOpenTracker.setOnClickListener {
            startActivity(Intent(this, TrackerWebViewActivity::class.java))
        }

        btnAddManualTask.setOnClickListener {
            showAddManualTaskDialog()
        }

        btnRawDebugMain.setOnClickListener {
            showRawDebugDialog()
        }

        switchExtraApps.isChecked = taskStorage.isExtraDistractionEnabled()
        switchExtraApps.setOnCheckedChangeListener { _, isChecked ->
            taskStorage.setExtraDistractionEnabled(isChecked)
        }

        btnEditUrl.setOnClickListener {
            showEditUrlDialog()
        }

        rowOverlayPerm.setOnClickListener {
            openOverlayPermissionSettings()
        }

        rowAccessibilityPerm.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        rowBatteryPerm.setOnClickListener {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionsStatus()
        refreshOverlayStatus()
        refreshManualFocusButton()
        refreshDashboardStats()
        renderAppUsage()
        renderTasksList()
        tvTrackerUrl.text = taskStorage.getTrackerUrl()
        uiHandler.postDelayed(uiRefreshRunnable, 1000L)
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(uiRefreshRunnable)
    }

    private fun startOverlayService(action: String?) {
        val intent = Intent(this, NotchOverlayService::class.java).apply {
            if (action != null) this.action = action
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun refreshOverlayStatus() {
        if (NotchOverlayService.isRunning) {
            tvOverlayStatus.text = "● Overlay Active"
            tvOverlayStatus.setTextColor(Color.parseColor("#10B981"))
            btnToggleOverlay.text = "Stop Pill"
            btnToggleOverlay.backgroundTintList =
                ContextCompat.getColorStateList(this, android.R.color.holo_red_dark)
        } else {
            tvOverlayStatus.text = "○ Overlay Stopped"
            tvOverlayStatus.setTextColor(Color.parseColor("#8B949E"))
            btnToggleOverlay.text = "Start Pill"
            btnToggleOverlay.backgroundTintList =
                android.content.res.ColorStateList.valueOf(Color.parseColor("#10B981"))
        }
    }

    private fun refreshManualFocusButton() {
        val active = taskStorage.isManualFocusActive()
        btnManualFocus.text = if (active) "Focus: ON" else "Focus: OFF"
        btnManualFocus.backgroundTintList = android.content.res.ColorStateList.valueOf(
            Color.parseColor(if (active) "#1F6FEB" else "#21262D")
        )
    }

    private fun refreshDashboardStats() {
        val studySec = taskStorage.getTodayStudySeconds()
        val distractSec = taskStorage.getTodayDistractionSeconds()
        val earlyQuits = taskStorage.getEarlyQuits()
        val angryHits = taskStorage.getAngryHits()

        tvStudyTime.text = formatDuration(studySec)
        tvDistractionTime.text = formatDuration(distractSec)

        val totalAttempts = earlyQuits + angryHits
        val scorePct = if (totalAttempts == 0) 100 else ((earlyQuits * 100) / totalAttempts)
        tvSelfControlScore.text = "${scorePct}%"
        tvScoreDetail.text = "Early quits (<5m): $earlyQuits  •  Angry hits (5m+): $angryHits"
    }

    private fun renderAppUsage() {
        val usage = taskStorage.getTodayAppUsage().take(6)
        llAppUsageContainer.removeAllViews()
        if (usage.isEmpty()) {
            tvEmptyAppUsage.visibility = View.VISIBLE
            return
        }
        tvEmptyAppUsage.visibility = View.GONE
        usage.forEach { (pkg, secs) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(4, 8, 4, 8)
            }
            val tvName = TextView(this).apply {
                text = resolveAppLabel(pkg)
                textSize = 13f
                setTextColor(Color.parseColor("#F0F6FC"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvTime = TextView(this).apply {
                text = formatDuration(secs)
                textSize = 12.5f
                setTextColor(Color.parseColor("#7AD6FF"))
            }
            row.addView(tvName)
            row.addView(tvTime)
            llAppUsageContainer.addView(row)
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        return when (pkg) {
            "com.instagram.android" -> "Instagram"
            "com.google.android.youtube" -> "YouTube"
            "xyz.penpencil.physicswalabatch" -> "Physics Wallah"
            "com.snapchat.android" -> "Snapchat"
            "com.reddit.frontpage" -> "Reddit"
            packageName -> "Nusa Mobile"
            else -> try {
                val info = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(info).toString()
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }
        }
    }

    private fun renderTasksList() {
        tvHoursLeft.text = taskStorage.getHoursLeft()
        val tasks = taskStorage.getTasks()
        llTasksContainer.removeAllViews()

        if (tasks.isEmpty()) {
            tvEmptyTasks.visibility = View.VISIBLE
            return
        }

        tvEmptyTasks.visibility = View.GONE
        tasks.forEach { task ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(20, 18, 20, 18)
                setBackgroundResource(R.drawable.bg_glass_card)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 14
                layoutParams = lp
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvSubj = TextView(this).apply {
                text = if (task.isOverdue) "OVERDUE • ${task.subject}" else task.subject
                textSize = 11f
                setTextColor(Color.parseColor(if (task.isOverdue) "#FF3B30" else "#8B949E"))
            }

            val tvTitle = TextView(this).apply {
                text = task.title
                textSize = 13.5f
                setTextColor(Color.parseColor("#F0F6FC"))
            }

            textCol.addView(tvSubj)
            textCol.addView(tvTitle)

            val tvTag = TextView(this).apply {
                text = task.tag
                textSize = 11f
                setPadding(16, 6, 16, 6)
                setTextColor(
                    Color.parseColor(
                        when {
                            task.isOverdue -> "#FF3B30"
                            task.tag == "DPP" -> "#F59E0B"
                            else -> "#10B981"
                        }
                    )
                )
            }

            row.addView(textCol)
            row.addView(tvTag)
            llTasksContainer.addView(row)
        }
    }

    private fun refreshPermissionsStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        tvOverlayPermStatus.text = if (overlayOk) "Granted ✓" else "Tap to Grant"
        tvOverlayPermStatus.setTextColor(Color.parseColor(if (overlayOk) "#10B981" else "#FF3B30"))

        val accessOk = isAccessibilityServiceEnabled()
        tvAccessibilityPermStatus.text = if (accessOk) "Enabled ✓" else "Tap to Enable"
        tvAccessibilityPermStatus.setTextColor(Color.parseColor(if (accessOk) "#10B981" else "#FF3B30"))

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryOk = pm.isIgnoringBatteryOptimizations(packageName)
        tvBatteryPermStatus.text = if (batteryOk) "Unrestricted ✓" else "Tap to Allow"
        tvBatteryPermStatus.setTextColor(Color.parseColor(if (batteryOk) "#10B981" else "#F59E0B"))
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponent = ComponentName(this, NusaAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val componentStr = splitter.next()
            val enabledComponent = ComponentName.unflattenFromString(componentStr)
            if (enabledComponent != null && enabledComponent == expectedComponent) {
                return true
            }
        }
        return false
    }

    private fun showAddManualTaskDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etSubject = EditText(this).apply {
            hint = "Subject (e.g., PHYSICS)"
        }
        val etTitle = EditText(this).apply {
            hint = "Task (e.g., 01 Work Power Energy)"
        }
        container.addView(etSubject)
        container.addView(etTitle)

        AlertDialog.Builder(this)
            .setTitle("Add Manual Backup Task")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val subj = etSubject.text.toString().trim().ifBlank { "STUDY" }
                val title = etTitle.text.toString().trim()
                if (title.isNotEmpty()) {
                    taskStorage.addManualTask(subj, title)
                    renderTasksList()
                    Toast.makeText(this, "Task added!", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showEditUrlDialog() {
        val et = EditText(this).apply {
            setText(taskStorage.getTrackerUrl())
            setPadding(48, 24, 48, 24)
        }
        AlertDialog.Builder(this)
            .setTitle("PW Tracker 360 URL")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                val url = et.text.toString().trim()
                if (url.startsWith("http")) {
                    taskStorage.setTrackerUrl(url)
                    tvTrackerUrl.text = url
                } else {
                    Toast.makeText(this, "Enter a valid http/https URL", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showRawDebugDialog() {
        val scroll = ScrollView(this)
        val tv = TextView(this).apply {
            text = taskStorage.getRawDump()
            setPadding(40, 32, 40, 32)
            textSize = 12f
        }
        scroll.addView(tv)

        AlertDialog.Builder(this)
            .setTitle("Last PW Tracker Raw Text")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    101
                )
            }
        }
    }

    private fun formatDuration(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return when {
            h > 0 -> String.format(Locale.US, "%dh %dm", h, m)
            m > 0 -> String.format(Locale.US, "%dm %ds", m, s)
            else -> String.format(Locale.US, "%ds", s)
        }
    }
}
