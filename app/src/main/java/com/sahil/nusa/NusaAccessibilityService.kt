package com.sahil.nusa

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

class NusaAccessibilityService : AccessibilityService() {

    private var lastForegroundPackage: String = ""

    private val ignoredPackages = setOf(
        "com.android.systemui",
        "com.miui.notification",
        "com.xiaomi.misettings",
        "com.google.android.inputmethod.latin",
        "com.android.inputmethod.latin",
        "com.miui.securitycenter"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg.isBlank() || pkg in ignoredPackages) return
        if (pkg == lastForegroundPackage) return

        lastForegroundPackage = pkg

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
