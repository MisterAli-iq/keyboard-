package com.example.ime

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.widget.FrameLayout
import com.example.engine.SoundKeyKind

/**
 * Unlocks maximum native display refresh rate (90Hz / 120Hz / 144Hz) for keyboard & app windows,
 * delivers zero-buffering touch input via [UnbufferedTouchHostLayout], and deduplicates instant
 * touch-down tactile/audio feedback so key response feels instantaneous on every device.
 */
object DisplayRefreshRateHelper {

    data class DisplayModeSpec(
        val modeId: Int,
        val physicalWidth: Int,
        val physicalHeight: Int,
        val refreshRate: Float
    )

    /**
     * Picks the highest refresh-rate display mode matching the active physical resolution
     * so high-refresh screens (90Hz/120Hz/144Hz) run smoothly without triggering a resolution switch.
     */
    fun selectHighestRefreshRateMode(
        supportedModes: List<DisplayModeSpec>,
        currentWidth: Int,
        currentHeight: Int
    ): DisplayModeSpec? {
        if (supportedModes.isEmpty()) return null
        val sameResolution = supportedModes.filter {
            it.physicalWidth == currentWidth && it.physicalHeight == currentHeight
        }
        val candidates = if (sameResolution.isNotEmpty()) sameResolution else supportedModes
        return candidates.maxByOrNull { it.refreshRate }
    }

    /**
     * Requests the display's maximum supported refresh rate on [window] without changing resolution.
     * Prevents OEM smart-refresh throttling (Samsung One UI, Xiaomi MIUI/HyperOS, Oppo ColorOS)
     * from dropping the keyboard window down to 60Hz on 90/120/144Hz screens.
     */
    fun requestHighRefreshRate(window: Window?, context: Context) {
        if (window == null) return
        runCatching {
            val dm = context.getSystemService(DisplayManager::class.java) ?: return
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return
            val activeMode = display.mode ?: return
            val supported = display.supportedModes?.map { m ->
                DisplayModeSpec(
                    modeId = m.modeId,
                    physicalWidth = m.physicalWidth,
                    physicalHeight = m.physicalHeight,
                    refreshRate = m.refreshRate
                )
            }.orEmpty()
            val best = selectHighestRefreshRateMode(
                supportedModes = supported,
                currentWidth = activeMode.physicalWidth,
                currentHeight = activeMode.physicalHeight
            ) ?: return

            val attrs = window.attributes
            var changed = false
            if (best.refreshRate > 60.5f) {
                if (attrs.preferredDisplayModeId != best.modeId) {
                    attrs.preferredDisplayModeId = best.modeId
                    changed = true
                }
                if (attrs.preferredRefreshRate != best.refreshRate) {
                    attrs.preferredRefreshRate = best.refreshRate
                    changed = true
                }
            }
            if (changed) {
                window.attributes = attrs
            }

            if (Build.VERSION.SDK_INT >= 35) {
                runCatching {
                    window.setFrameRateBoostOnTouchEnabled(true)
                }
                runCatching {
                    window.decorView.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                }
            }
        }
    }
}

/**
 * Lightweight root container for the IME ComposeView that calls [requestUnbufferedDispatch]
 * on every finger down (`ACTION_DOWN` & `ACTION_POINTER_DOWN`), eliminating Android's 8-16ms
 * VSync touch batching delay on all Android devices (60Hz, 90Hz, 120Hz, 144Hz).
 */
class UnbufferedTouchHostLayout(context: Context) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            runCatching { requestUnbufferedDispatch(ev) }
        }
        return super.dispatchTouchEvent(ev)
    }
}

/**
 * Prevents double haptic/sound playback when feedback fires immediately on finger touch-down
 * and the key action commits milliseconds later on finger-up, while still allowing normal
 * feedback for rapid repeat deletes or programmatic triggers.
 */
internal class TouchDownFeedbackDeduplicator(
    private val windowMs: Long = 220L,
    private val clockMs: () -> Long = { SystemClock.uptimeMillis() }
) {
    @Volatile
    private var lastTouchDownTimeMs: Long = -1L
    @Volatile
    private var lastTouchDownKind: SoundKeyKind? = null

    fun recordTouchDown(kind: SoundKeyKind) {
        lastTouchDownTimeMs = clockMs()
        lastTouchDownKind = kind
    }

    /**
     * Returns `true` if feedback was already played on touch-down for this tap and should be skipped
     * on release (consuming the record so subsequent taps/repeats always play normally).
     */
    fun consumeIfAlreadyPlayedOnTouchDown(kind: SoundKeyKind): Boolean {
        val prevTime = lastTouchDownTimeMs
        val prevKind = lastTouchDownKind
        if (prevTime < 0L || prevKind != kind) return false
        val delta = clockMs() - prevTime
        if (delta in 0L..windowMs) {
            lastTouchDownTimeMs = -1L
            lastTouchDownKind = null
            return true
        }
        return false
    }

    fun clear() {
        lastTouchDownTimeMs = -1L
        lastTouchDownKind = null
    }

    companion object {
        fun soundKindForKeyType(keyType: KeyType): SoundKeyKind = when (keyType) {
            KeyType.DELETE -> SoundKeyKind.DELETE
            KeyType.SPACE -> SoundKeyKind.SPACE
            else -> SoundKeyKind.NORMAL
        }
    }
}
