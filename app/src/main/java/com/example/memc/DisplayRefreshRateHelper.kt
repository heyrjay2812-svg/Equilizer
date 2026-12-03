package com.example.memc

import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface
import com.example.model.DisplayModeSummary
import com.example.model.DisplayRefreshReport
import kotlin.math.roundToInt

object DisplayRefreshRateHelper {

    fun inspectDisplay(context: Context): DisplayRefreshReport = runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display: Display? = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: @Suppress("DEPRECATION") (context as? Activity)?.windowManager?.defaultDisplay

        if (display == null) {
            return DisplayRefreshReport(
                statusNote = "Display service unavailable — using default 60 Hz pacing.",
            )
        }

        val activeMode = display.mode
        val supported = display.supportedModes.orEmpty().map { mode ->
            DisplayModeSummary(
                modeId = mode.modeId,
                width = mode.physicalWidth,
                height = mode.physicalHeight,
                refreshRateHz = mode.refreshRate,
                isActive = mode.modeId == activeMode.modeId,
            )
        }.sortedWith(compareByDescending<DisplayModeSummary> { it.refreshRateHz }.thenByDescending { it.width * it.height })

        val maxHz = supported.maxOfOrNull { it.refreshRateHz } ?: activeMode.refreshRate
        val supports120 = maxHz >= 118f
        val supports90 = maxHz >= 88f

        val note = when {
            supports120 -> "Hardware 120 Hz panel detected (${activeMode.physicalWidth}×${activeMode.physicalHeight} @ ${activeMode.refreshRate.roundToInt()} Hz active). Full 120 FPS MEMC output supported."
            supports90 -> "Display supports up to ${maxHz.roundToInt()} Hz. GPU MEMC synthesizes up to 120 FPS motion fields and paces frames to panel VSync."
            else -> "Display panel max refresh is ${maxHz.roundToInt()} Hz. GPU MEMC runs real-time optical flow up to 120 FPS pipeline and outputs cleanly synced frames."
        }

        DisplayRefreshReport(
            displayName = display.name ?: "Android TV Display",
            currentRefreshHz = activeMode.refreshRate,
            maxSupportedHz = maxHz,
            supports120Hz = supports120,
            supports90Hz = supports90,
            activeModeId = activeMode.modeId,
            activeResolution = "${activeMode.physicalWidth} × ${activeMode.physicalHeight}",
            supportedModes = supported,
            statusNote = note,
        )
    }.getOrElse {
        DisplayRefreshReport(
            statusNote = "Standard 60 Hz display pacing active.",
        )
    }

    fun applyRefreshRatePreference(
        activity: Activity?,
        outputSurface: Surface?,
        targetFps: Float,
        autoSwitch: Boolean,
    ) {
        if (activity == null) return
        val desiredFps = targetFps.coerceIn(24f, 120f)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && outputSurface != null && outputSurface.isValid) {
            runCatching {
                val strategy = if (autoSwitch) {
                    Surface.CHANGE_FRAME_RATE_ALWAYS
                } else {
                    Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                }
                outputSurface.setFrameRate(
                    desiredFps,
                    Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                    strategy,
                )
            }
        }

        if (autoSwitch) {
            val report = inspectDisplay(activity)
            if (report.maxSupportedHz > report.currentRefreshHz + 5f && desiredFps > report.currentRefreshHz + 5f) {
                val currentMode = report.supportedModes.firstOrNull { it.isActive }
                val currentW = currentMode?.width ?: 1920
                val currentH = currentMode?.height ?: 1080
                val sameResModes = report.supportedModes.filter { it.width == currentW && it.height == currentH }
                val bestModeId = MemcMath.selectPreferredDisplayModeId(
                    modes = sameResModes,
                    currentWidth = currentW,
                    currentHeight = currentH,
                    targetFps = desiredFps,
                )
                if (bestModeId != null && bestModeId != report.activeModeId) {
                    activity.runOnUiThread {
                        runCatching {
                            val lp = activity.window.attributes
                            if (lp.preferredDisplayModeId != bestModeId) {
                                lp.preferredDisplayModeId = bestModeId
                                activity.window.attributes = lp
                            }
                        }
                    }
                }
            }
        }
    }
}
