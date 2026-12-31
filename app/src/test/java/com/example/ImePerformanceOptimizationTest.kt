package com.example

import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.PerformanceMode
import com.example.ime.BackgroundRenderHelper
import com.example.ime.DevicePerformanceProfile
import com.example.ime.DeviceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImePerformanceOptimizationTest {

    @Test
    fun classifyHardware_detectsLowEndBalancedAndHighEndAccurately() {
        val gb = 1024L * 1024L * 1024L

        assertEquals(
            DeviceTier.LOW_END,
            DevicePerformanceProfile.classifyHardware(
                isLowRamDevice = true,
                totalMemBytes = 4L * gb,
                cpuCores = 8
            )
        )
        assertEquals(
            DeviceTier.LOW_END,
            DevicePerformanceProfile.classifyHardware(
                isLowRamDevice = false,
                totalMemBytes = 3L * gb,
                cpuCores = 8
            )
        )
        assertEquals(
            DeviceTier.LOW_END,
            DevicePerformanceProfile.classifyHardware(
                isLowRamDevice = false,
                totalMemBytes = 4L * gb,
                cpuCores = 4
            )
        )
        assertEquals(
            DeviceTier.BALANCED,
            DevicePerformanceProfile.classifyHardware(
                isLowRamDevice = false,
                totalMemBytes = 6L * gb,
                cpuCores = 8
            )
        )
        assertEquals(
            DeviceTier.HIGH_END,
            DevicePerformanceProfile.classifyHardware(
                isLowRamDevice = false,
                totalMemBytes = 8L * gb,
                cpuCores = 8
            )
        )
    }

    @Test
    fun autoMode_activatesUltraFastOptimizationsOnLowEndDevices() {
        DevicePerformanceProfile.overrideForTesting(
            tier = DeviceTier.LOW_END,
            mode = PerformanceMode.AUTO
        )

        assertTrue(DevicePerformanceProfile.isUltraFastActive())
        assertFalse(DevicePerformanceProfile.enableSpeculativeWarmup())
        assertFalse(DevicePerformanceProfile.enableKeyLiftEffect())
        assertTrue(DevicePerformanceProfile.shouldTrimHeavyBitmapsWhenHidden())
        assertEquals(480 to 320, DevicePerformanceProfile.backgroundDecodeMaxSize())
        assertEquals(2, DevicePerformanceProfile.maxBackgroundRawCacheEntries())
        assertEquals(4, DevicePerformanceProfile.maxBackgroundRenderedCacheEntries())
    }

    @Test
    fun manualOverrides_respectUltraFastAndStandardOnAnyHardware() {
        DevicePerformanceProfile.overrideForTesting(
            tier = DeviceTier.HIGH_END,
            mode = PerformanceMode.ULTRA_FAST
        )
        assertTrue(DevicePerformanceProfile.isUltraFastActive())
        assertFalse(DevicePerformanceProfile.enableKeyLiftEffect())
        assertFalse(DevicePerformanceProfile.enableSpeculativeWarmup())
        assertEquals(480 to 320, DevicePerformanceProfile.backgroundDecodeMaxSize())

        DevicePerformanceProfile.overrideForTesting(
            tier = DeviceTier.LOW_END,
            mode = PerformanceMode.STANDARD
        )
        assertFalse(DevicePerformanceProfile.isUltraFastActive())
        assertTrue(DevicePerformanceProfile.enableKeyLiftEffect())
        assertTrue(DevicePerformanceProfile.enableSpeculativeWarmup())
        assertEquals(720 to 480, DevicePerformanceProfile.backgroundDecodeMaxSize())
    }

    @Test
    fun adaptivePredictionDebounce_widensDuringRapidTypingBursts() {
        DevicePerformanceProfile.overrideForTesting(
            tier = DeviceTier.LOW_END,
            mode = PerformanceMode.AUTO
        )
        val rapidLowEnd = DevicePerformanceProfile.predictionDebounceMs(interKeyDeltaMs = 80L)
        val calmLowEnd = DevicePerformanceProfile.predictionDebounceMs(interKeyDeltaMs = 350L)
        assertTrue("Rapid typing debounce should exceed calm typing debounce on low-end", rapidLowEnd > calmLowEnd)

        assertTrue(
            DevicePerformanceProfile.shouldSkipEmojiScanOnRapidChar(
                interKeyDeltaMs = 90L,
                currentWordLength = 1
            )
        )
        assertFalse(
            DevicePerformanceProfile.shouldSkipEmojiScanOnRapidChar(
                interKeyDeltaMs = 90L,
                currentWordLength = 2
            )
        )
        assertFalse(
            DevicePerformanceProfile.shouldSkipEmojiScanOnRapidChar(
                interKeyDeltaMs = 300L,
                currentWordLength = 1
            )
        )
    }

    @Test
    fun keyboardSettings_defaultsToAutoPerformanceModeAndTrimMemoryIsSafe() {
        val defaults = KeyboardSettings()
        assertEquals(PerformanceMode.AUTO, defaults.performanceMode)
        assertEquals(PerformanceMode.ULTRA_FAST, PerformanceMode.fromCode("ultra_fast"))
        assertEquals(PerformanceMode.STANDARD, PerformanceMode.fromCode("standard"))
        assertEquals(PerformanceMode.AUTO, PerformanceMode.fromCode("unknown_value"))

        BackgroundRenderHelper.trimMemory(aggressive = true)
        val (rawCount, renderedCount) = BackgroundRenderHelper.cacheSnapshotSizes()
        assertEquals(0, rawCount)
        assertEquals(0, renderedCount)
    }
}
