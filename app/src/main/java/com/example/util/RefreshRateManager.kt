package com.example.util

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DisplayModeSpec(
    val modeId: Int,
    val width: Int,
    val height: Int,
    val refreshRateHz: Float
)

/**
 * Dynamically unlocks the highest supported display refresh rate (60Hz, 90Hz, 120Hz, 144Hz+)
 * while automatically adapting to Android system display settings, Battery Saver mode, and
 * device thermal throttling notifications.
 */
class RefreshRateManager(private val activity: Activity) {

    private val appContext = activity.applicationContext
    private val displayManager = appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var attached = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY || displayId == currentDisplay()?.displayId) {
                applyOptimalRefreshRate()
            }
        }
    }

    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                applyOptimalRefreshRate()
            }
        }
    }

    private val thermalListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener {
            mainHandler.post { applyOptimalRefreshRate() }
        }
    } else {
        null
    }

    fun attach() {
        if (attached) return
        attached = true

        displayManager?.registerDisplayListener(displayListener, mainHandler)
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                powerSaveReceiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        val listener = thermalListener
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && listener is PowerManager.OnThermalStatusChangedListener) {
            runCatching { powerManager?.addThermalStatusListener(listener) }
        }
        applyOptimalRefreshRate()
    }

    fun detach() {
        if (!attached) return
        attached = false
        displayManager?.unregisterDisplayListener(displayListener)
        runCatching { appContext.unregisterReceiver(powerSaveReceiver) }
        val listener = thermalListener
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && listener is PowerManager.OnThermalStatusChangedListener) {
            runCatching { powerManager?.removeThermalStatusListener(listener) }
        }
    }

    fun applyOptimalRefreshRate() {
        val display = currentDisplay() ?: return
        val activeMode = display.mode
        val supportedSpecs = display.supportedModes.map { mode ->
            DisplayModeSpec(
                modeId = mode.modeId,
                width = mode.physicalWidth,
                height = mode.physicalHeight,
                refreshRateHz = mode.refreshRate
            )
        }

        val batterySaver = powerManager?.isPowerSaveMode == true
        val thermalThrottled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >=
                PowerManager.THERMAL_STATUS_SEVERE
        } else {
            false
        }

        _isPowerConstrained.value = batterySaver || thermalThrottled

        val preferredModeId = selectPreferredDisplayModeId(
            modes = supportedSpecs,
            currentWidth = activeMode.physicalWidth,
            currentHeight = activeMode.physicalHeight,
            isBatterySaver = batterySaver,
            isThermalThrottled = thermalThrottled
        )

        val window = activity.window ?: return
        val attrs = window.attributes
        if (attrs.preferredDisplayModeId != preferredModeId) {
            attrs.preferredDisplayModeId = preferredModeId
            window.attributes = attrs
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplay(): Display? {
        val fromActivity = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                activity.windowManager?.defaultDisplay
            }
        }.getOrNull()
        return fromActivity ?: runCatching {
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull()
    }

    companion object {
        private val _isPowerConstrained = MutableStateFlow(false)
        val isPowerConstrained: StateFlow<Boolean> = _isPowerConstrained.asStateFlow()

        /**
         * Pure-JVM testable display mode selector. Returns the highest refresh rate mode ID
         * matching the current display resolution when unconstrained, or 0 (system default)
         * when Android Battery Saver or thermal throttling is active.
         */
        internal fun selectPreferredDisplayModeId(
            modes: List<DisplayModeSpec>,
            currentWidth: Int,
            currentHeight: Int,
            isBatterySaver: Boolean,
            isThermalThrottled: Boolean
        ): Int {
            if (isBatterySaver || isThermalThrottled) return 0
            val best = modes
                .filter { it.width == currentWidth && it.height == currentHeight }
                .maxByOrNull { it.refreshRateHz }
                ?: return 0
            return if (best.refreshRateHz > 60.5f) best.modeId else 0
        }
    }
}
