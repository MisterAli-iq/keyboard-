package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MrKeyboardApp
import com.example.data.local.ClipboardEntity
import com.example.data.local.IraqiWordEntity
import com.example.data.local.PersonalWordEntity
import com.example.data.preferences.AiButtonPosition
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.BackgroundPreset
import com.example.data.preferences.DefaultKeyboardSizes
import com.example.data.preferences.HandwritingMode
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.KeyboardThemeId
import com.example.data.preferences.MrCaptureTargetLanguage
import com.example.data.preferences.MrGestureSettings
import com.example.data.preferences.MrPostCaptureAction
import com.example.data.preferences.OneHandedSide
import com.example.data.preferences.PerformanceMode
import com.example.data.preferences.SoundProfile
import com.example.data.preferences.SwipeDeleteMode
import com.example.data.preferences.ToolbarToolId
import com.example.engine.AiSuggestionEngine
import com.example.engine.AiSuggestionResult
import com.example.engine.ExtraPackManager
import com.example.engine.ExtraPackStatus
import com.example.engine.FancyFontStyle
import com.example.engine.HandwritingEngine
import com.example.engine.InkModelState
import com.example.engine.InkPoint
import com.example.engine.KeyboardSoundPlayer
import com.example.engine.LocalLlmModelManager
import com.example.engine.LocalLlmModelVariant
import com.example.engine.LocalLlmStatus
import com.example.engine.LocalRewriteStyle
import com.example.engine.LocalTranslateTarget
import com.example.engine.OfflineVoicePackManager
import com.example.engine.PredictionEngine
import com.example.engine.SoundKeyKind
import com.example.engine.SuggestionItem
import com.example.engine.TranslationLanguagePack
import com.example.engine.TranslationLanguagePackItem
import com.example.engine.TranslatorEngine
import com.example.ime.ComposingSyncHelper
import com.example.ime.MrKeyboardService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ImeStatus(
    val isEnabled: Boolean = false,
    val isDefault: Boolean = false
)

data class BackgroundDraft(
    val preset: BackgroundPreset = BackgroundPreset.DEFAULT,
    val customPath: String = "",
    val blur: Float = 0f,
    val darkness: Float = 0.35f,
    val keyOpacity: Float = 0.88f,
    val initialized: Boolean = false
)

data class SizeDraft(
    val keyboardHeightDp: Float = DefaultKeyboardSizes.HEIGHT_DP,
    val keySizeScale: Float = DefaultKeyboardSizes.KEY_SIZE_SCALE,
    val keyTextScale: Float = DefaultKeyboardSizes.KEY_TEXT_SCALE,
    val bottomBarHeightDp: Float = DefaultKeyboardSizes.BOTTOM_BAR_HEIGHT_DP,
    val initialized: Boolean = false
)

sealed interface AiSuggestionsUiState {
    data object Idle : AiSuggestionsUiState
    data object Loading : AiSuggestionsUiState
    data class Success(val suggestions: List<SuggestionItem>) : AiSuggestionsUiState
    data class Error(val message: String) : AiSuggestionsUiState
}

/**
 * Strictly viewport-lazy ViewModel:
 * - Zero heavy engines (Local LLM, Handwriting, Translator, Voice, SoundPool, PredictionEngine)
 *   are created until the matching visible screen explicitly calls `ensure*Loaded()`.
 * - Room flows stay cold (`SharingStarted.WhileSubscribed(5000)`) unless the active screen collects them.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MrKeyboardApp
    private val repository by lazy { app.repository }
    private val extraPackManager by lazy { app.extraPackManager }
    private val localLlmModelManager by lazy { app.localLlmModelManager }
    private val translatorEngine by lazy { app.translatorEngine }
    private val handwritingEngine by lazy { HandwritingEngine(application) }
    private val voicePackManager by lazy { OfflineVoicePackManager.getInstance(application) }
    private val predictionEngine by lazy { PredictionEngine() }
    private val aiSuggestionEngine by lazy { AiSuggestionEngine(app) }

    @Volatile
    private var soundPlayerInstance: KeyboardSoundPlayer? = null
    private fun getOrCreateSoundPlayer(): KeyboardSoundPlayer =
        soundPlayerInstance ?: synchronized(this) {
            soundPlayerInstance ?: KeyboardSoundPlayer(app).also { soundPlayerInstance = it }
        }

    // Screen-level lazy activation flags (only true once that screen actually becomes visible)
    @Volatile
    var isHomeLoaded: Boolean = false
        private set

    @Volatile
    var isCustomizeLoaded: Boolean = false
        private set

    @Volatile
    var isSettingsLoaded: Boolean = false
        private set

    @Volatile
    private var isExtraPackStatusBound: Boolean = false

    val isSoundPlayerInitialized: Boolean
        get() = soundPlayerInstance != null

    val settings: StateFlow<KeyboardSettings> by lazy {
        repository.settingsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), KeyboardSettings())
    }

    val clipboardItems: StateFlow<List<ClipboardEntity>> by lazy {
        repository.clipboardItems
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    val iraqiWords: StateFlow<List<IraqiWordEntity>> by lazy {
        repository.iraqiWords
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    val personalWords: StateFlow<List<PersonalWordEntity>> by lazy {
        repository.personalWords
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    // Lightweight cold mirrors — zero underlying manager creation until Settings or Home visibly binds them
    private val _arabicInkModelState = MutableStateFlow(InkModelState.CHECKING)
    val arabicInkModelState: StateFlow<InkModelState> = _arabicInkModelState.asStateFlow()

    private val _englishInkModelState = MutableStateFlow(InkModelState.CHECKING)
    val englishInkModelState: StateFlow<InkModelState> = _englishInkModelState.asStateFlow()

    private val _isTranslatorReady = MutableStateFlow(false)
    val isTranslatorReady: StateFlow<Boolean> = _isTranslatorReady.asStateFlow()

    private val _isTranslatorDownloading = MutableStateFlow(false)
    val isTranslatorDownloading: StateFlow<Boolean> = _isTranslatorDownloading.asStateFlow()

    private val _translatorMessage = MutableStateFlow<String?>(null)
    val translatorMessage: StateFlow<String?> = _translatorMessage.asStateFlow()

    private val _isVoicePackReady = MutableStateFlow(false)
    val isVoicePackReady: StateFlow<Boolean> = _isVoicePackReady.asStateFlow()

    private val _isVoiceArabicReady = MutableStateFlow(false)
    val isVoiceArabicReady: StateFlow<Boolean> = _isVoiceArabicReady.asStateFlow()

    private val _isVoiceEnglishReady = MutableStateFlow(false)
    val isVoiceEnglishReady: StateFlow<Boolean> = _isVoiceEnglishReady.asStateFlow()

    private val _isVoicePackDownloading = MutableStateFlow(false)
    val isVoicePackDownloading: StateFlow<Boolean> = _isVoicePackDownloading.asStateFlow()

    private val _voicePackProgress = MutableStateFlow(0f)
    val voicePackProgress: StateFlow<Float> = _voicePackProgress.asStateFlow()

    private val _voicePackMessage = MutableStateFlow<String?>(null)
    val voicePackMessage: StateFlow<String?> = _voicePackMessage.asStateFlow()

    private val _extraPackStatus = MutableStateFlow(ExtraPackStatus())
    val extraPackStatus: StateFlow<ExtraPackStatus> = _extraPackStatus.asStateFlow()

    private val _localLlmStatus = MutableStateFlow(LocalLlmStatus())
    val localLlmStatus: StateFlow<LocalLlmStatus> = _localLlmStatus.asStateFlow()

    private val _translationLanguagePacks = MutableStateFlow<List<TranslationLanguagePackItem>>(emptyList())
    val translationLanguagePacks: StateFlow<List<TranslationLanguagePackItem>> =
        _translationLanguagePacks.asStateFlow()

    private val _imeStatus = MutableStateFlow(ImeStatus())
    val imeStatus: StateFlow<ImeStatus> = _imeStatus.asStateFlow()

    private val _bgDraft = MutableStateFlow(BackgroundDraft())
    val bgDraft: StateFlow<BackgroundDraft> = _bgDraft.asStateFlow()

    private val _sizeDraft = MutableStateFlow(SizeDraft())
    val sizeDraft: StateFlow<SizeDraft> = _sizeDraft.asStateFlow()

    private val _previewSuggestions = MutableStateFlow<List<SuggestionItem>>(emptyList())
    val previewSuggestions: StateFlow<List<SuggestionItem>> = _previewSuggestions.asStateFlow()

    private val _aiSuggestionsUiState = MutableStateFlow<AiSuggestionsUiState>(AiSuggestionsUiState.Idle)
    val aiSuggestionsUiState: StateFlow<AiSuggestionsUiState> = _aiSuggestionsUiState.asStateFlow()
    private var aiTestJob: Job? = null

    /**
     * Loads strictly what the visible Home screen needs:
     * IME enabled/default status + lightweight extra pack card state (off main thread).
     */
    fun ensureHomeLoaded() {
        refreshImeStatus()
        if (isHomeLoaded) return
        isHomeLoaded = true
        bindExtraPackStatusIfNeeded()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { extraPackManager.refreshStatus() }
            runCatching { extraPackManager.autoStartAfterInstallIfNeeded() }
        }
    }

    /**
     * Loads strictly what the visible Customization screen needs:
     * background/size drafts + prediction snapshot for live preview keyboard.
     */
    fun ensureCustomizeLoaded() {
        if (isCustomizeLoaded) return
        isCustomizeLoaded = true
        viewModelScope.launch {
            repository.settingsFlow.collect { s ->
                if (!_bgDraft.value.initialized) {
                    _bgDraft.value = BackgroundDraft(
                        preset = s.backgroundPreset,
                        customPath = s.customBackgroundPath,
                        blur = s.backgroundBlur,
                        darkness = s.backgroundDarkness,
                        keyOpacity = s.keyOpacity,
                        initialized = true
                    )
                }
                if (!_sizeDraft.value.initialized) {
                    _sizeDraft.value = SizeDraft(
                        keyboardHeightDp = s.keyboardHeightDp,
                        keySizeScale = s.keySizeScale,
                        keyTextScale = s.keyTextScale,
                        bottomBarHeightDp = s.bottomBarHeightDp,
                        initialized = true
                    )
                }
                refreshPreviewSuggestions(s)
            }
        }
        viewModelScope.launch {
            combine(repository.iraqiWords, repository.personalWords) { _, _ -> Unit }
                .collect {
                    val snap = repository.getSnapshotForPrediction()
                    withContext(Dispatchers.Default) {
                        predictionEngine.updateSnapshot(snap)
                    }
                    refreshPreviewSuggestions(settings.value)
                }
        }
    }

    /**
     * Loads strictly what the visible Settings screen needs — never runs during Home launch.
     */
    fun ensureSettingsLoaded() {
        if (isSettingsLoaded) return
        isSettingsLoaded = true
        bindExtraPackStatusIfNeeded()

        viewModelScope.launch(Dispatchers.IO) {
            // Bind Local LLM status lazily
            val llm = localLlmModelManager
            launch { llm.status.collect { _localLlmStatus.value = it } }

            // Bind Translation language packs lazily
            val packs = extraPackManager
            launch { packs.translationLanguagePacks.collect { _translationLanguagePacks.value = it } }

            // Bind Handwriting, Translator & Voice pack flows lazily
            val hw = handwritingEngine
            launch { hw.arabicModelState.collect { _arabicInkModelState.value = it } }
            launch { hw.englishModelState.collect { _englishInkModelState.value = it } }

            val tr = translatorEngine
            launch { tr.isModelReady.collect { _isTranslatorReady.value = it } }
            launch { tr.isDownloading.collect { _isTranslatorDownloading.value = it } }
            launch { tr.downloadMessage.collect { _translatorMessage.value = it } }

            val vp = voicePackManager
            launch { vp.isPackReady.collect { _isVoicePackReady.value = it } }
            launch { vp.isArabicReady.collect { _isVoiceArabicReady.value = it } }
            launch { vp.isEnglishReady.collect { _isVoiceEnglishReady.value = it } }
            launch { vp.isDownloading.collect { _isVoicePackDownloading.value = it } }
            launch { vp.downloadProgress.collect { _voicePackProgress.value = it } }
            launch { vp.statusMessage.collect { _voicePackMessage.value = it } }

            // Refresh statuses off the UI thread once Settings becomes visible
            runCatching { packs.refreshStatus() }
            runCatching { hw.refreshModelStatuses() }
            runCatching { tr.checkModelAvailability() }
            runCatching { vp.refreshPackAvailability() }
            runCatching { llm.refreshStatus() }

            var lastReadyCount = -1
            packs.status.collect { st ->
                if (st.readyCount != lastReadyCount) {
                    lastReadyCount = st.readyCount
                    runCatching { hw.refreshModelStatuses() }
                    runCatching { tr.checkModelAvailability() }
                    runCatching { vp.refreshPackAvailability() }
                }
            }
        }
    }

    private fun bindExtraPackStatusIfNeeded() {
        if (isExtraPackStatusBound) return
        synchronized(this) {
            if (isExtraPackStatusBound) return
            isExtraPackStatusBound = true
        }
        viewModelScope.launch(Dispatchers.IO) {
            extraPackManager.status.collect { _extraPackStatus.value = it }
        }
    }

    override fun onCleared() {
        super.onCleared()
        soundPlayerInstance?.release()
        soundPlayerInstance = null
    }

    private fun refreshPreviewSuggestions(s: KeyboardSettings) {
        viewModelScope.launch(Dispatchers.Default) {
            val base = predictionEngine.getSuggestions(
                currentWord = "",
                previousWord = "",
                language = s.activeLanguage,
                iraqiDialectEnabled = s.iraqiDialectEnabled,
                predictionsEnabled = s.predictionsEnabled,
                autoCorrectEnabled = s.autoCorrectEnabled
            )
            val emojiPairs = if (s.predictionsEnabled && !s.disableEmojiSuggestions) {
                com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
                    currentWord = "",
                    previousWord = "",
                    localSuggestions = base,
                    recentEmojis = s.recentEmojis,
                    emojiUsageCounts = s.emojiUsageCounts,
                    wordEmojiUsage = s.wordEmojiUsage,
                    emojiSkinTones = s.emojiSkinTones,
                    hiddenNormalized = s.hiddenSuggestions,
                    maxPairs = 2
                )
            } else {
                emptyList()
            }
            val next = if (emojiPairs.isEmpty()) {
                base
            } else {
                com.example.engine.SmartEmojiSuggestionEngine.mergeEmojiPairsAtFront(
                    emojiWordSuggestions = emojiPairs,
                    otherSuggestions = base
                )
            }
            if (_previewSuggestions.value != next) {
                _previewSuggestions.value = next
            }
        }
    }

    /**
     * Ultra-lightweight IME check only. Does NOT touch Settings, LLM, Handwriting, Translator, or Voice packs.
     */
    fun refreshImeStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val ctx = getApplication<Application>()
                val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                val expectedComponent = ComponentName(ctx, MrKeyboardService::class.java)
                val enabledList = imm?.enabledInputMethodList.orEmpty()
                val isEnabled = enabledList.any { it.component == expectedComponent }
                val defaultIme = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
                val isDefault = defaultIme == expectedComponent.flattenToShortString() ||
                    defaultIme == expectedComponent.flattenToString()
                val status = ImeStatus(isEnabled = isEnabled, isDefault = isDefault)
                if (_imeStatus.value != status) {
                    _imeStatus.value = status
                }
            }
            // Only refresh already-loaded Settings resources if the user actually opened Settings
            if (isSettingsLoaded) {
                runCatching { extraPackManager.refreshStatus() }
                runCatching { handwritingEngine.refreshModelStatuses() }
                runCatching { translatorEngine.checkModelAvailability() }
                runCatching { voicePackManager.refreshPackAvailability() }
            }
        }
    }

    // --- Background Customization Draft & Save ---
    fun updateDraftPreset(preset: BackgroundPreset) {
        _bgDraft.value = _bgDraft.value.copy(preset = preset)
    }

    fun updateDraftBlur(blur: Float) {
        _bgDraft.value = _bgDraft.value.copy(blur = blur.coerceIn(0f, 25f))
    }

    fun updateDraftDarkness(darkness: Float) {
        _bgDraft.value = _bgDraft.value.copy(darkness = darkness.coerceIn(0f, 0.85f))
    }

    fun updateDraftKeyOpacity(opacity: Float) {
        _bgDraft.value = _bgDraft.value.copy(keyOpacity = opacity.coerceIn(0.25f, 1.0f))
    }

    fun onCustomBackgroundPicked(uri: Uri, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val savedPath = repository.saveCustomBackgroundFromUri(uri)
            if (savedPath != null) {
                _bgDraft.value = _bgDraft.value.copy(
                    preset = BackgroundPreset.CUSTOM,
                    customPath = savedPath
                )
                onDone(true)
            } else {
                onDone(false)
            }
        }
    }

    fun saveBackgroundDraft(onSaved: () -> Unit) {
        val d = _bgDraft.value
        viewModelScope.launch {
            repository.saveBackgroundSettings(
                preset = d.preset,
                customPath = d.customPath,
                blur = d.blur,
                darkness = d.darkness,
                keyOpacity = d.keyOpacity
            )
            onSaved()
        }
    }

    fun resetBackgroundToDefault(onReset: () -> Unit) {
        viewModelScope.launch {
            repository.resetBackgroundToDefault()
            _bgDraft.value = BackgroundDraft(
                preset = BackgroundPreset.DEFAULT,
                customPath = "",
                blur = 0f,
                darkness = 0.35f,
                keyOpacity = 0.88f,
                initialized = true
            )
            onReset()
        }
    }

    // --- Size Customization Draft & Save ---
    fun updateDraftHeight(heightDp: Float) {
        _sizeDraft.value = _sizeDraft.value.copy(
            keyboardHeightDp = heightDp.coerceIn(
                DefaultKeyboardSizes.MIN_HEIGHT_DP,
                DefaultKeyboardSizes.MAX_HEIGHT_DP
            )
        )
    }

    fun updateDraftKeySizeScale(scale: Float) {
        _sizeDraft.value = _sizeDraft.value.copy(keySizeScale = scale.coerceIn(0.75f, 1.15f))
    }

    fun updateDraftKeyTextScale(scale: Float) {
        _sizeDraft.value = _sizeDraft.value.copy(keyTextScale = scale.coerceIn(0.80f, 1.60f))
    }

    fun updateDraftBottomBarHeight(heightDp: Float) {
        _sizeDraft.value = _sizeDraft.value.copy(bottomBarHeightDp = heightDp.coerceIn(36f, 62f))
    }

    fun saveSizeDraft(onSaved: () -> Unit) {
        val d = _sizeDraft.value
        viewModelScope.launch {
            repository.saveSizeSettings(
                keyboardHeightDp = d.keyboardHeightDp,
                keySizeScale = d.keySizeScale,
                keyTextScale = d.keyTextScale,
                bottomBarHeightDp = d.bottomBarHeightDp
            )
            onSaved()
        }
    }

    fun resetSizeToDefault(onReset: () -> Unit) {
        viewModelScope.launch {
            repository.resetSizeToDefault()
            _sizeDraft.value = SizeDraft(
                keyboardHeightDp = DefaultKeyboardSizes.HEIGHT_DP,
                keySizeScale = DefaultKeyboardSizes.KEY_SIZE_SCALE,
                keyTextScale = DefaultKeyboardSizes.KEY_TEXT_SCALE,
                bottomBarHeightDp = DefaultKeyboardSizes.BOTTOM_BAR_HEIGHT_DP,
                initialized = true
            )
            onReset()
        }
    }

    // --- Sound Settings & Preview ---
    fun setSoundEnabled(enabled: Boolean) = viewModelScope.launch { repository.setSoundEnabled(enabled) }

    fun setSoundProfile(profile: SoundProfile) = viewModelScope.launch {
        repository.setSoundProfile(profile)
    }

    fun setSoundVolume(volume: Float) = viewModelScope.launch {
        repository.setSoundVolume(volume)
    }

    fun setDistinctSpaceDeleteSound(enabled: Boolean) = viewModelScope.launch {
        repository.setDistinctSpaceDeleteSound(enabled)
    }

    fun previewSoundProfile(profile: SoundProfile, kind: SoundKeyKind = SoundKeyKind.NORMAL) {
        getOrCreateSoundPlayer().previewProfile(profile, settings.value.soundVolume, kind)
    }

    // --- General Settings ---
    fun setLanguage(lang: KeyboardLanguage) = viewModelScope.launch { repository.setLanguage(lang) }
    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch { repository.setThemeMode(mode) }
    fun setKeyboardThemeId(themeId: KeyboardThemeId) = viewModelScope.launch { repository.setKeyboardThemeId(themeId) }
    fun setVibrationEnabled(enabled: Boolean) = viewModelScope.launch { repository.setVibrationEnabled(enabled) }
    fun setAutoCorrectEnabled(enabled: Boolean) = viewModelScope.launch { repository.setAutoCorrectEnabled(enabled) }
    fun setPredictionsEnabled(enabled: Boolean) = viewModelScope.launch { repository.setPredictionsEnabled(enabled) }
    fun setDisableEmojiSuggestions(disabled: Boolean) = viewModelScope.launch { repository.setDisableEmojiSuggestions(disabled) }
    fun setAiSuggestionsEnabled(enabled: Boolean) = viewModelScope.launch { repository.setAiSuggestionsEnabled(enabled) }
    fun setAiButtonPosition(position: AiButtonPosition) = viewModelScope.launch { repository.setAiButtonPosition(position) }
    fun setAiExecutionMode(mode: com.example.data.preferences.AiExecutionMode) = viewModelScope.launch {
        localLlmModelManager.setExecutionMode(mode)
        repository.setAiExecutionMode(mode)
    }
    fun setIraqiDialectEnabled(enabled: Boolean) = viewModelScope.launch { repository.setIraqiDialectEnabled(enabled) }
    fun setPerformanceMode(mode: PerformanceMode) = viewModelScope.launch {
        com.example.ime.DevicePerformanceProfile.updateUserMode(mode)
        repository.setPerformanceMode(mode)
    }

    fun testAiContextualSuggestions(contextText: String) {
        val trimmed = contextText.trimStart()
        if (trimmed.isBlank()) {
            _aiSuggestionsUiState.value = AiSuggestionsUiState.Error("اكتب جملة أو كلمة أولاً لتجربة فهم الذكاء الاصطناعي.")
            return
        }
        val currentSettings = settings.value
        val cursorCtx = ComposingSyncHelper.extractCursorWordContext(
            textBeforeCursor = trimmed,
            composingWord = "",
            lastDisplayedComposing = ""
        )
        aiTestJob?.cancel()
        aiTestJob = viewModelScope.launch {
            _aiSuggestionsUiState.value = AiSuggestionsUiState.Loading
            try {
                val result = withContext(Dispatchers.IO) {
                    aiSuggestionEngine.suggestForContext(
                        textBeforeCursor = trimmed,
                        currentWord = cursorCtx.currentWord,
                        language = currentSettings.activeLanguage,
                        iraqiDialectEnabled = currentSettings.iraqiDialectEnabled,
                        hiddenNormalized = currentSettings.hiddenSuggestions,
                        deepMode = true,
                        bypassCache = true
                    )
                }
                when (result) {
                    is AiSuggestionResult.Success -> {
                        if (result.suggestions.isNotEmpty()) {
                            _aiSuggestionsUiState.value = AiSuggestionsUiState.Success(result.suggestions)
                        } else {
                            _aiSuggestionsUiState.value = AiSuggestionsUiState.Error("لم يتم العثور على اقتراحات لهذا النص.")
                        }
                    }
                    is AiSuggestionResult.Error -> {
                        _aiSuggestionsUiState.value = AiSuggestionsUiState.Error(result.message)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _aiSuggestionsUiState.value = AiSuggestionsUiState.Error(
                    t.localizedMessage ?: "تعذّر الاتصال بالذكاء الاصطناعي."
                )
            }
        }
    }

    fun clearAiTestState() {
        aiTestJob?.cancel()
        _aiSuggestionsUiState.value = AiSuggestionsUiState.Idle
    }

    fun setHandwritingMode(mode: HandwritingMode) = viewModelScope.launch { repository.setHandwritingMode(mode) }
    fun setSpacebarCursorSwipeEnabled(enabled: Boolean) = viewModelScope.launch { repository.setSpacebarCursorSwipeEnabled(enabled) }
    fun setBackspaceSwipeDeleteEnabled(enabled: Boolean) = viewModelScope.launch { repository.setBackspaceSwipeDeleteEnabled(enabled) }
    fun setSwipeDeleteMode(mode: SwipeDeleteMode) = viewModelScope.launch { repository.setSwipeDeleteMode(mode) }
    fun setShowNumberRow(visible: Boolean) = viewModelScope.launch { repository.setShowNumberRow(visible) }
    fun setShowTopBar(visible: Boolean) = viewModelScope.launch { repository.setShowTopBar(visible) }
    fun setOneHandedModeEnabled(enabled: Boolean) = viewModelScope.launch { repository.setOneHandedModeEnabled(enabled) }
    fun setOneHandedSide(side: OneHandedSide) = viewModelScope.launch { repository.setOneHandedSide(side) }
    fun setFloatingKeyboardEnabled(enabled: Boolean) = viewModelScope.launch { repository.setFloatingKeyboardEnabled(enabled) }
    fun setFloatingKeyboardOffset(offsetXFraction: Float, offsetYDp: Float) =
        viewModelScope.launch { repository.setFloatingKeyboardOffset(offsetXFraction, offsetYDp) }
    fun setFancyFontStyle(style: FancyFontStyle) = viewModelScope.launch { repository.setFancyFontStyle(style) }
    fun setIncognitoModeEnabled(enabled: Boolean) = viewModelScope.launch { repository.setIncognitoModeEnabled(enabled) }
    fun setDynamicColorEnabled(enabled: Boolean) = viewModelScope.launch { repository.setDynamicColorEnabled(enabled) }
    fun setToolbarToolVisible(tool: ToolbarToolId, visible: Boolean) =
        viewModelScope.launch { repository.setToolbarToolVisible(tool, visible) }
    fun moveToolbarTool(tool: ToolbarToolId, delta: Int) =
        viewModelScope.launch { repository.moveToolbarTool(tool, delta) }
    fun resetToolbarToDefault() = viewModelScope.launch { repository.resetToolbarToDefault() }
    fun setShortcutsEnabled(enabled: Boolean) = viewModelScope.launch { repository.setShortcutsEnabled(enabled) }
    fun setShortcutsAutoExpandOnSpaceOrEnter(enabled: Boolean) =
        viewModelScope.launch { repository.setShortcutsAutoExpandOnSpaceOrEnter(enabled) }
    fun addOrUpdateShortcut(trigger: String, expansion: String, existingId: String? = null) =
        viewModelScope.launch { repository.addOrUpdateShortcut(trigger, expansion, existingId) }
    fun deleteShortcut(id: String) = viewModelScope.launch { repository.deleteShortcut(id) }
    fun clearAllShortcuts() = viewModelScope.launch { repository.clearAllShortcuts() }
    fun resetShortcutsToDefault() = viewModelScope.launch { repository.resetShortcutsToDefault() }
    fun clearLearnedWords() = viewModelScope.launch { repository.clearLearnedWords() }
    fun updateMrGestureSettings(transform: (MrGestureSettings) -> MrGestureSettings) =
        viewModelScope.launch { repository.updateMrGestureSettings(transform) }
    fun setMrCaptureTargetLanguage(language: MrCaptureTargetLanguage) =
        viewModelScope.launch { repository.setMrCaptureTargetLanguage(language) }
    fun setMrPostCaptureAction(action: MrPostCaptureAction) =
        viewModelScope.launch { repository.setMrPostCaptureAction(action) }
    fun setMrNotificationShortcutEnabled(enabled: Boolean) =
        viewModelScope.launch { repository.setMrNotificationShortcutEnabled(enabled) }
    fun dismissMrFirstUseHint() = viewModelScope.launch { repository.dismissMrFirstUseHint() }
    fun setMrShowFirstUseHint(show: Boolean) =
        viewModelScope.launch { repository.setMrShowFirstUseHint(show) }

    // --- Handwriting, Offline Translation & Offline Voice (lazily initialized on demand) ---
    fun downloadInkModel(lang: KeyboardLanguage) {
        ensureSettingsLoaded()
        handwritingEngine.downloadModel(lang)
    }

    fun downloadTranslatorPack() {
        ensureSettingsLoaded()
        translatorEngine.downloadOfflinePack()
    }

    fun downloadVoicePack() {
        ensureSettingsLoaded()
        voicePackManager.downloadOfflineVoicePack(settings.value.activeLanguage)
    }

    fun downloadAiProofreadPack() {
        ensureSettingsLoaded()
        extraPackManager.downloadAiProofreadPack()
    }

    fun deleteAiProofreadPack() {
        ensureSettingsLoaded()
        extraPackManager.deleteAiProofreadPack()
    }

    fun downloadIosEmojiPack() {
        ensureSettingsLoaded()
        extraPackManager.downloadIosEmojiPack()
    }

    fun deleteIosEmojiPack() {
        ensureSettingsLoaded()
        extraPackManager.deleteIosEmojiPack()
    }

    fun downloadLexiconPack() {
        ensureSettingsLoaded()
        extraPackManager.downloadLexiconPack()
    }

    fun deleteLexiconPack() {
        ensureSettingsLoaded()
        extraPackManager.deleteLexiconPack()
    }

    fun downloadHandwritingPack() {
        ensureSettingsLoaded()
        extraPackManager.downloadHandwritingPack()
    }

    fun deleteHandwritingPack() {
        ensureSettingsLoaded()
        extraPackManager.deleteHandwritingPack()
    }

    fun downloadOptionalVoicePack() {
        ensureSettingsLoaded()
        extraPackManager.downloadVoicePack()
    }

    fun deleteOptionalVoicePack() {
        ensureSettingsLoaded()
        extraPackManager.deleteVoicePack()
    }

    fun downloadTranslationLanguage(pack: TranslationLanguagePack) {
        ensureSettingsLoaded()
        extraPackManager.downloadTranslationLanguage(pack)
    }

    fun deleteTranslationLanguage(pack: TranslationLanguagePack) {
        ensureSettingsLoaded()
        extraPackManager.deleteTranslationLanguage(pack)
    }

    fun downloadFullExtraPack() {
        bindExtraPackStatusIfNeeded()
        extraPackManager.downloadAllPacks(manualTrigger = true)
    }

    fun deleteFullExtraPack() {
        ensureSettingsLoaded()
        extraPackManager.deleteAllPacks()
        translatorEngine.deleteOfflineModels()
        voicePackManager.deleteOfflineModels()
        handwritingEngine.deleteDownloadedModels()
    }

    // --- Independent Standalone Local LLM Pack (strictly lazy) ---
    fun selectLocalLlmVariant(variant: LocalLlmModelVariant) {
        ensureSettingsLoaded()
        localLlmModelManager.selectVariant(variant)
    }

    fun startLocalLlmDownload() {
        ensureSettingsLoaded()
        localLlmModelManager.startDownload()
    }

    fun pauseLocalLlmDownload() {
        ensureSettingsLoaded()
        localLlmModelManager.pauseDownload()
    }

    fun setLocalLlmEnabled(enabled: Boolean) {
        ensureSettingsLoaded()
        localLlmModelManager.setEnabled(enabled)
    }

    fun setLocalLlmAutoUnloadIdle(enabled: Boolean) {
        ensureSettingsLoaded()
        localLlmModelManager.setAutoUnloadIdleEnabled(enabled)
    }

    fun deleteLocalLlm() {
        ensureSettingsLoaded()
        localLlmModelManager.deleteModel()
    }

    suspend fun rewriteWithLocalAi(text: String, style: LocalRewriteStyle) =
        localLlmModelManager.rewriteInStyle(text, style)

    suspend fun summarizeWithLocalAi(text: String) =
        localLlmModelManager.summarizeConversation(text)

    suspend fun contextualTranslateWithLocalAi(text: String, target: LocalTranslateTarget) =
        localLlmModelManager.contextualTranslate(text, target)

    suspend fun recognizeHandwriting(strokes: List<List<InkPoint>>, lang: KeyboardLanguage): Pair<List<String>, Boolean> {
        val res = handwritingEngine.recognize(strokes, lang)
        return res.candidates to res.usedMlKit
    }

    // --- Clipboard ---
    fun addManualClip(text: String) = viewModelScope.launch { repository.saveClipText(text) }
    fun toggleClipPin(item: ClipboardEntity) = viewModelScope.launch { repository.toggleClipPin(item) }
    fun deleteClip(id: Long) = viewModelScope.launch { repository.deleteClip(id) }
    fun clearUnpinnedClips() = viewModelScope.launch { repository.clearUnpinnedClips() }
    fun clearAllClips() = viewModelScope.launch { repository.clearAllClips() }

    // --- Iraqi Dictionary ---
    fun addIraqiWord(word: String, meaning: String, category: String) =
        viewModelScope.launch { repository.addIraqiWord(word, meaning, category) }

    fun updateIraqiWord(entity: IraqiWordEntity) =
        viewModelScope.launch { repository.updateIraqiWord(entity) }

    fun toggleIraqiFavorite(entity: IraqiWordEntity) =
        viewModelScope.launch { repository.toggleIraqiFavorite(entity) }

    fun deleteIraqiWord(id: Long) =
        viewModelScope.launch { repository.deleteIraqiWord(id) }

    fun exportIraqiDictionaryJson(onResult: (String) -> Unit) {
        viewModelScope.launch {
            onResult(repository.exportIraqiDictionaryJson())
        }
    }

    fun importIraqiDictionaryJson(json: String, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            try {
                val count = repository.importIraqiDictionaryJson(json)
                onResult(Result.success(count))
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }
    }

    // --- Personal Dictionary ---
    fun addPersonalWord(word: String, shortcut: String, category: String, notes: String) =
        viewModelScope.launch { repository.addPersonalWord(word, shortcut, category, notes) }

    fun updatePersonalWord(entity: PersonalWordEntity) =
        viewModelScope.launch { repository.updatePersonalWord(entity) }

    fun deletePersonalWord(id: Long) =
        viewModelScope.launch { repository.deletePersonalWord(id) }
}
