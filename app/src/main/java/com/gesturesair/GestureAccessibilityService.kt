package com.gesturesair

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class GestureAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: GestureAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /**
     * Simulate a vertical swipe across the centre of the screen.
     *
     * "UP"   → finger travels bottom→top  = next reel in Instagram/TikTok
     * "DOWN" → finger travels top→bottom  = previous reel
     */
    fun performSwipe(direction: String) {
        val dm     = resources.displayMetrics
        val cx     = dm.widthPixels  / 2f
        val height = dm.heightPixels

        val startY: Float
        val endY:   Float
        if (direction == "UP") {
            startY = height * 0.78f
            endY   = height * 0.22f
        } else {
            startY = height * 0.22f
            endY   = height * 0.78f
        }

        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 320L))
            .build()

        dispatchGesture(gesture, null, null)
    }
}
