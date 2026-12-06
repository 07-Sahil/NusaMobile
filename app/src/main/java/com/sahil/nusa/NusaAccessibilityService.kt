package com.sahil.nusa

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

class NusaAccessibilityService : AccessibilityService() {

    private var lastSentPackage: String = ""

    private val ignoredPackages = setOf(
        "com.android.systemui",
        "com.miui.notification",
        "com.xiaomi.misettings",
        "com.google.android.inputmethod.latin",
        "com.android.inputmethod.latin",
        "com.miui.securitycenter",
        "com.android.permissioncontroller"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }

        val eventPkg = event.packageName?.toString()
        val rootPkg = try {
            rootInActiveWindow?.packageName?.toString()
        } catch (_: Exception) {
            null
        }

        val pkg = when {
            !rootPkg.isNullOrBlank() && rootPkg !in ignoredPackages -> rootPkg
            !eventPkg.isNullOrBlank() && eventPkg !in ignoredPackages -> eventPkg
            else -> return
        }

        if (pkg == lastSentPackage && NotchOverlayService.isRunning) return
        lastSentPackage = pkg

        if (Settings.canDrawOverlays(this)) {
            val intent = Intent(this, NotchOverlayService::class.java).apply {
                action = NotchOverlayService.ACTION_APP_CHANGED
                putExtra(NotchOverlayService.EXTRA_PACKAGE_NAME, pkg)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }

    override fun onInterrupt() {
        // No-op
    }
}
