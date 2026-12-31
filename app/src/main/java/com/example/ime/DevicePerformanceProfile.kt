package com.example.ime

import android.app.ActivityManager
import android.content.Context
import com.example.data.preferences.PerformanceMode

enum class DeviceTier(val labelAr: String) {
    LOW_END("جهاز اقتصادي / ذاكرة محدودة"),
    BALANCED("جهاز متوسط"),
    HIGH_END("جهاز قوي")
}

/**
 * Hardware-aware runtime performance profiler for Mr. Keyboard.
 *
 * Automatically classifies device RAM/CPU capacity and adapts:
 * - Prediction debounce cadence during rapid typing bursts
 * - Speculative engine warm-up vs. zero-lag lazy initialization
 * - Background bitmap decode dimensions and cache caps
 * - Per-key lift/layout invalidations on low-end GPUs
 * - Idle & onTrimMemory bitmap reclamation
 *
 * All features, gestures, themes, and layouts remain 100% intact across every tier.
 */
object DevicePerformanceProfile {

    private const val LOW_RAM_THRESHOLD_BYTES = 3_800L * 1024L * 1024L   // <= ~3.8 GB RAM
    private const val MID_RAM_THRESHOLD_BYTES = 6_200L * 1024L * 1024L   // <= ~6.2 GB RAM

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    var detectedTier: DeviceTier = DeviceTier.BALANCED
        private set

    @Volatile
    var activeUserMode: PerformanceMode = PerformanceMode.AUTO
        private set

    @Volatile
    var totalRamMb: Int = 0
        private set

    @Volatile
    var cpuCoreCount: Int = 4
        private set

    @Volatile
    var isSystemLowRam: Boolean = false
        private set

    fun init(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRam = am?.isLowRamDevice ?: false
        val totalBytes = try {
            val info = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(info)
            info.totalMem
        } catch (_: Throwable) {
            0L
        }
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        isSystemLowRam = lowRam
        totalRamMb = if (totalBytes > 0L) (totalBytes / (1024L * 1024L)).toInt() else 0
        cpuCoreCount = cores
        detectedTier = classifyHardware(
            isLowRamDevice = lowRam,
            totalMemBytes = totalBytes,
            cpuCores = cores
        )
        initialized = true
    }

    fun classifyHardware(
        isLowRamDevice: Boolean,
        totalMemBytes: Long,
        cpuCores: Int
    ): DeviceTier {
        if (isLowRamDevice) return DeviceTier.LOW_END
        if (totalMemBytes in 1L..LOW_RAM_THRESHOLD_BYTES) return DeviceTier.LOW_END
        if (cpuCores <= 4 && (totalMemBytes == 0L || totalMemBytes <= MID_RAM_THRESHOLD_BYTES)) {
            return DeviceTier.LOW_END
        }
        if (totalMemBytes in 1L..MID_RAM_THRESHOLD_BYTES || cpuCores <= 6) {
            return DeviceTier.BALANCED
        }
        return DeviceTier.HIGH_END
    }

    fun updateUserMode(mode: PerformanceMode) {
        activeUserMode = mode
    }

    internal fun overrideForTesting(
        tier: DeviceTier,
        mode: PerformanceMode = PerformanceMode.AUTO
    ) {
        detectedTier = tier
        activeUserMode = mode
        initialized = true
    }

    fun isUltraFastActive(mode: PerformanceMode = activeUserMode): Boolean {
        return when (mode) {
            PerformanceMode.ULTRA_FAST -> true
            PerformanceMode.STANDARD -> false
            PerformanceMode.AUTO -> detectedTier == DeviceTier.LOW_END
        }
    }

    fun effectiveTier(mode: PerformanceMode = activeUserMode): DeviceTier {
        return when (mode) {
            PerformanceMode.ULTRA_FAST -> DeviceTier.LOW_END
            PerformanceMode.STANDARD -> DeviceTier.HIGH_END
            PerformanceMode.AUTO -> detectedTier
        }
    }

    /**
     * Adaptive suggestion debounce delay (ms) that widens smoothly during fast typing bursts
     * so prediction threads never contend with touch input on weak CPUs.
     */
    fun predictionDebounceMs(
        mode: PerformanceMode = activeUserMode,
        interKeyDeltaMs: Long
    ): Long {
        return when (effectiveTier(mode)) {
            DeviceTier.LOW_END -> if (interKeyDeltaMs in 1L..160L) 68L else 46L
            DeviceTier.BALANCED -> if (interKeyDeltaMs in 1L..120L) 42L else 26L
            DeviceTier.HIGH_END -> if (interKeyDeltaMs in 1L..110L) 26L else 18L
        }
    }

    /**
     * During ultra-fast single-character bursts, defer heavy emoji-word scanning until at least
     * 2 characters are typed or the user pauses slightly.
     */
    fun shouldSkipEmojiScanOnRapidChar(
        mode: PerformanceMode = activeUserMode,
        interKeyDeltaMs: Long,
        currentWordLength: Int
    ): Boolean {
        if (currentWordLength != 1) return false
        return when (effectiveTier(mode)) {
            DeviceTier.LOW_END -> interKeyDeltaMs in 1L..180L
            DeviceTier.BALANCED -> interKeyDeltaMs in 1L..110L
            DeviceTier.HIGH_END -> false
        }
    }

    fun aiSuggestionPauseMs(mode: PerformanceMode = activeUserMode): Long {
        return when (effectiveTier(mode)) {
            DeviceTier.LOW_END -> 760L
            DeviceTier.BALANCED -> 600L
            DeviceTier.HIGH_END -> 520L
        }
    }

    fun backgroundDecodeMaxSize(mode: PerformanceMode = activeUserMode): Pair<Int, Int> {
        return if (isUltraFastActive(mode)) {
            480 to 320
        } else {
            720 to 480
        }
    }

    fun maxBackgroundRawCacheEntries(mode: PerformanceMode = activeUserMode): Int {
        return if (isUltraFastActive(mode)) 2 else 6
    }

    fun maxBackgroundRenderedCacheEntries(mode: PerformanceMode = activeUserMode): Int {
        return if (isUltraFastActive(mode)) 4 else 12
    }

    fun maxTonedEmojiCacheEntries(mode: PerformanceMode = activeUserMode): Int {
        return if (isUltraFastActive(mode)) 56 else 180
    }

    /**
     * On low-end / ultra-fast devices, avoid speculative background warm-ups of heavy engines
     * (translation, handwriting, on-device AI, full emoji catalog) at boot; load them lazily on demand.
     */
    fun enableSpeculativeWarmup(mode: PerformanceMode = activeUserMode): Boolean {
        return !isUltraFastActive(mode)
    }

    /**
     * Disabling per-key lift translation/z-index elevation in Ultra-Fast mode removes layout/placement
     * passes on every single character tap while keeping instant draw-phase press feedback.
     */
    fun enableKeyLiftEffect(mode: PerformanceMode = activeUserMode): Boolean {
        return !isUltraFastActive(mode)
    }

    fun shouldTrimHeavyBitmapsWhenHidden(mode: PerformanceMode = activeUserMode): Boolean {
        return effectiveTier(mode) != DeviceTier.HIGH_END
    }

    fun summaryBadgeAr(mode: PerformanceMode = activeUserMode): String {
        val ramPart = if (totalRamMb > 0) " • ${"%.1f".format(totalRamMb / 1024f)} GB RAM" else ""
        return when {
            mode == PerformanceMode.ULTRA_FAST -> "تسريع فائق مفعّل يدوياً$ramPart"
            mode == PerformanceMode.STANDARD -> "الوضع القياسي الكامل$ramPart"
            detectedTier == DeviceTier.LOW_END -> "تلقائي: تسريع فائق مفعّل (${detectedTier.labelAr}$ramPart)"
            detectedTier == DeviceTier.BALANCED -> "تلقائي: أداء متوازن (${detectedTier.labelAr}$ramPart)"
            else -> "تلقائي: أداء كامل (${detectedTier.labelAr}$ramPart)"
        }
    }
}
