package com.evim.anaekran

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Google TV ana ekranı öne geldiğinde bizim ana ekranı açar.
 * Yalnızca Google'ın ana ekran paketini dinler; ekrandaki içeriği okumaz.
 */
class YonlendirmeServisi : AccessibilityService() {
    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (e.packageName != GOOGLE_EV) return
        if (e.className?.toString()?.endsWith("HomeActivity") != true) return
        // "Google TV" kartıyla bilerek gidildiyse karışma
        if (System.currentTimeMillis() - Ayarlar(this).googleTvZamani < 5000) return
        startActivity(Intent(this, HomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }
    override fun onInterrupt() {}
    companion object { const val GOOGLE_EV = "com.google.android.apps.tv.launcherx" }
}
