package com.sahil.nusa

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class DockSettingsActivity : AppCompatActivity() {

    private lateinit var taskStorage: TaskStorage
    private lateinit var currentSettings: DockSettings

    private lateinit var tvXValue: TextView
    private lateinit var tvYValue: TextView
    private lateinit var tvWidthValue: TextView
    private lateinit var tvHeightValue: TextView
    private lateinit var tvRadiusValue: TextView
    private lateinit var tvAlphaValue: TextView

    private lateinit var seekX: SeekBar
    private lateinit var seekY: SeekBar
    private lateinit var seekWidth: SeekBar
    private lateinit var seekHeight: SeekBar
    private lateinit var seekRadius: SeekBar
    private lateinit var seekAlpha: SeekBar

    private lateinit var llBgColors: LinearLayout
    private lateinit var llAccentColors: LinearLayout
    private lateinit var llBorderColors: LinearLayout
    private lateinit var switchShowApp: SwitchCompat
    private lateinit var btnResetDock: Button

    private val bgSwatches = listOf("#0D1117", "#000000", "#0A192F", "#1C1F26", "#1A1025")
    private val accentSwatches = listOf("#7AD6FF", "#10B981", "#3B82F6", "#F59E0B", "#FF3B30", "#A855F7")
    private val borderSwatches = listOf("#30363D", "#7AD6FF", "#10B981", "#F59E0B", "#FF3B30", "#FFFFFF")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dock_settings)

        taskStorage = TaskStorage(this)
        currentSettings = taskStorage.getDockSettings()

        findViewById<TextView>(R.id.btnBackDockSettings).setOnClickListener { finish() }

        tvXValue = findViewById(R.id.tvXValue)
        tvYValue = findViewById(R.id.tvYValue)
        tvWidthValue = findViewById(R.id.tvWidthValue)
        tvHeightValue = findViewById(R.id.tvHeightValue)
        tvRadiusValue = findViewById(R.id.tvRadiusValue)
        tvAlphaValue = findViewById(R.id.tvAlphaValue)

        seekX = findViewById(R.id.seekX)
        seekY = findViewById(R.id.seekY)
        seekWidth = findViewById(R.id.seekWidth)
        seekHeight = findViewById(R.id.seekHeight)
        seekRadius = findViewById(R.id.seekRadius)
        seekAlpha = findViewById(R.id.seekAlpha)

        llBgColors = findViewById(R.id.llBgColors)
        llAccentColors = findViewById(R.id.llAccentColors)
        llBorderColors = findViewById(R.id.llBorderColors)
        switchShowApp = findViewById(R.id.switchShowApp)
        btnResetDock = findViewById(R.id.btnResetDock)

        bindControlsToSettings()
        setupListeners()
    }

    private fun bindControlsToSettings() {
        seekX.progress = (currentSettings.xOffsetDp + 120).coerceIn(0, 240)
        seekY.progress = currentSettings.yOffsetDp.coerceIn(0, 100)
        seekWidth.progress = (currentSettings.idleWidthDp - 110).coerceIn(0, 160)
        seekHeight.progress = (currentSettings.idleHeightDp - 26).coerceIn(0, 34)
        seekRadius.progress = (currentSettings.cornerRadiusDp - 4).coerceIn(0, 28)
        seekAlpha.progress = (currentSettings.bgAlpha - 60).coerceIn(0, 195)
        switchShowApp.isChecked = currentSettings.showCurrentApp

        updateValueLabels()
        renderSwatches(llBgColors, bgSwatches, currentSettings.bgColorHex) { hex ->
            currentSettings = currentSettings.copy(bgColorHex = hex)
            saveAndApplyLive()
            renderSwatches(llBgColors, bgSwatches, hex) {}
        }
        renderSwatches(llAccentColors, accentSwatches, currentSettings.accentColorHex) { hex ->
            currentSettings = currentSettings.copy(accentColorHex = hex)
            saveAndApplyLive()
            renderSwatches(llAccentColors, accentSwatches, hex) {}
        }
        renderSwatches(llBorderColors, borderSwatches, currentSettings.borderColorHex) { hex ->
            currentSettings = currentSettings.copy(borderColorHex = hex)
            saveAndApplyLive()
            renderSwatches(llBorderColors, borderSwatches, hex) {}
        }
    }

    private fun setupListeners() {
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                currentSettings = currentSettings.copy(
                    xOffsetDp = seekX.progress - 120,
                    yOffsetDp = seekY.progress,
                    idleWidthDp = seekWidth.progress + 110,
                    idleHeightDp = seekHeight.progress + 26,
                    cornerRadiusDp = seekRadius.progress + 4,
                    bgAlpha = seekAlpha.progress + 60
                )
                updateValueLabels()
                saveAndApplyLive()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }

        seekX.setOnSeekBarChangeListener(listener)
        seekY.setOnSeekBarChangeListener(listener)
        seekWidth.setOnSeekBarChangeListener(listener)
        seekHeight.setOnSeekBarChangeListener(listener)
        seekRadius.setOnSeekBarChangeListener(listener)
        seekAlpha.setOnSeekBarChangeListener(listener)

        switchShowApp.setOnCheckedChangeListener { _, isChecked ->
            currentSettings = currentSettings.copy(showCurrentApp = isChecked)
            saveAndApplyLive()
        }

        btnResetDock.setOnClickListener {
            taskStorage.resetDockSettings()
            currentSettings = taskStorage.getDockSettings()
            bindControlsToSettings()
            saveAndApplyLive()
            Toast.makeText(this, "Reset to Redmi 14C 5G defaults", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateValueLabels() {
        tvXValue.text = "${currentSettings.xOffsetDp} dp"
        tvYValue.text = "${currentSettings.yOffsetDp} dp"
        tvWidthValue.text = "${currentSettings.idleWidthDp} dp"
        tvHeightValue.text = "${currentSettings.idleHeightDp} dp"
        tvRadiusValue.text = "${currentSettings.cornerRadiusDp} dp"
        val pct = ((currentSettings.bgAlpha / 255f) * 100).toInt()
        tvAlphaValue.text = "$pct%"
    }

    private fun renderSwatches(
        container: LinearLayout,
        colors: List<String>,
        selectedHex: String,
        onSelect: (String) -> Unit
    ) {
        container.removeAllViews()
        val sizePx = (34 * resources.displayMetrics.density).toInt()
        val marginPx = (10 * resources.displayMetrics.density).toInt()

        colors.forEach { hex ->
            val v = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    marginEnd = marginPx
                }
                val gd = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(hex))
                    if (hex.equals(selectedHex, ignoreCase = true)) {
                        setStroke((3 * resources.displayMetrics.density).toInt(), Color.WHITE)
                    } else {
                        setStroke((1 * resources.displayMetrics.density).toInt(), Color.parseColor("#30363D"))
                    }
                }
                background = gd
                setOnClickListener {
                    onSelect(hex)
                    bindControlsToSettings()
                }
            }
            container.addView(v)
        }
    }

    private fun saveAndApplyLive() {
        taskStorage.saveDockSettings(currentSettings)
        if (Settings.canDrawOverlays(this)) {
            val intent = Intent(this, NotchOverlayService::class.java).apply {
                action = NotchOverlayService.ACTION_REFRESH_SETTINGS
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }
}
