package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.core.content.res.ResourcesCompat
import com.example.data.local.MrKeyboardDatabase
import com.example.data.preferences.BackgroundPreset
import com.example.data.preferences.KeyboardPreferences
import com.example.data.preferences.KeyboardSettings
import com.example.data.repository.KeyboardRepository
import com.example.engine.IosEmojiAtlas
import com.example.engine.PredictionEngine
import com.example.ime.BackgroundRenderHelper
import com.example.ime.DevicePerformanceProfile
import com.example.ime.KeyboardLayouts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MrKeyboardApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob())

    @Volatile
    private var imeWarmUpStarted = false

    val repository: KeyboardRepository by lazy {
        val database = MrKeyboardDatabase.getInstance(this)
        val preferences = KeyboardPreferences(this)
        KeyboardRepository(
            context = this,
            database = database,
            preferences = preferences
        )
    }

    val translatorEngine: com.example.engine.TranslatorEngine by lazy {
        com.example.engine.TranslatorEngine(this)
    }

    val extraPackManager: com.example.engine.ExtraPackManager by lazy {
        com.example.engine.ExtraPackManager.getInstance(this)
    }

    val localLlmModelManager: com.example.engine.LocalLlmModelManager by lazy {
        com.example.engine.LocalLlmModelManager.getInstance(this)
    }

    @Volatile
    var cachedInitialSettings: KeyboardSettings = KeyboardSettings()
        private set

    override fun onCreate() {
        super.onCreate()
        // Ultra-fast startup: only lightweight in-memory flags run here.
        // No Room DB, no DataStore reads, no fonts, no LLM, no packs, no Settings are loaded until visibly needed.
        com.example.data.ai.PersonalGeminiConfig.init(this)
        DevicePerformanceProfile.init(this)
    }

    /**
     * Triggered strictly when the IME service actually starts — never during cold app UI launch.
     */
    fun warmUpForImeIfNeeded() {
        if (imeWarmUpStarted) return
        synchronized(this) {
            if (imeWarmUpStarted) return
            imeWarmUpStarted = true
        }
        appScope.launch(Dispatchers.IO) {
            val settings = runCatching { repository.settingsFlow.first() }.getOrElse { KeyboardSettings() }
            cachedInitialSettings = settings
            DevicePerformanceProfile.updateUserMode(settings.performanceMode)

            if (settings.backgroundPreset != BackgroundPreset.DEFAULT) {
                runCatching {
                    BackgroundRenderHelper.loadBackgroundBitmapAsync(
                        context = this@MrKeyboardApp,
                        preset = settings.backgroundPreset,
                        customPath = settings.customBackgroundPath,
                        blurRadius = settings.backgroundBlur,
                        gpuBlur = BackgroundRenderHelper.supportsHardwareBlur
                    )
                }
            }

            // Preload the 2 primary Arabic/UI fonts so the first keyboard frame has zero font pop-in
            PRIMARY_FONT_RES_IDS.forEach { fontRes ->
                runCatching { ResourcesCompat.getFont(this@MrKeyboardApp, fontRes) }
            }

            val isUltraFast = DevicePerformanceProfile.isUltraFastActive(settings.performanceMode)
            delay(if (isUltraFast) 1800L else 600L)
            runCatching { repository.ensureIraqiDictionarySeeded() }

            if (!isUltraFast) {
                SECONDARY_FONT_RES_IDS.forEach { fontRes ->
                    runCatching { ResourcesCompat.getFont(this@MrKeyboardApp, fontRes) }
                }
            }
        }
        appScope.launch(Dispatchers.Default) {
            KeyboardLayouts.warmUp()
            delay(if (DevicePerformanceProfile.isUltraFastActive()) 650L else 350L)
            PredictionEngine.warmUp()
            if (DevicePerformanceProfile.enableSpeculativeWarmup()) {
                delay(1200L)
                com.example.engine.OfflineBilingualDictionary.warmUp()
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                BackgroundRenderHelper.trimMemory(aggressive = true)
                IosEmojiAtlas.trimSheetBitmaps()
                appScope.launch(Dispatchers.Default) {
                    runCatching { com.example.engine.LocalLlmModelManager.loadedOrNull()?.unloadEngine() }
                }
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                BackgroundRenderHelper.trimMemory(aggressive = false)
                if (DevicePerformanceProfile.shouldTrimHeavyBitmapsWhenHidden()) {
                    IosEmojiAtlas.trimSheetBitmaps()
                }
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        BackgroundRenderHelper.trimMemory(aggressive = true)
        IosEmojiAtlas.trimSheetBitmaps()
        appScope.launch(Dispatchers.Default) {
            runCatching { com.example.engine.LocalLlmModelManager.loadedOrNull()?.unloadEngine() }
        }
    }

    private companion object {
        val PRIMARY_FONT_RES_IDS = intArrayOf(
            R.font.cairo,
            R.font.readex_pro
        )
        val SECONDARY_FONT_RES_IDS = intArrayOf(
            R.font.outfit,
            R.font.rakkas,
            R.font.merienda,
            R.font.plus_jakarta_sans
        )
    }
}
