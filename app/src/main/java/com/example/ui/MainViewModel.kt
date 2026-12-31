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
import com.example.engine.ExtraPackStatus
import com.example.engine.FancyFontStyle
import com.example.engine.HandwritingEngine
import com.example.engine.InkModelState
import com.example.engine.InkPoint
import com.example.engine.KeyboardSoundPlayer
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

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as MrKeyboardApp).repository
    private val extraPackManager = (application as MrKeyboardApp).extraPackManager
    private val handwritingEngine = HandwritingEngine(application)
    private val predictionEngine = PredictionEngine()
    private val aiSuggestionEngine = AiSuggestionEngine()
    private val translatorEngine = (application as MrKeyboardApp).translatorEngine
    private val voicePackManager = OfflineVoicePackManager.getInstance(application)
    private val soundPlayer = KeyboardSoundPlayer(application)

    val settings: StateFlow<KeyboardSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), KeyboardSettings())

    val clipboardItems: StateFlow<List<ClipboardEntity>> = repository.clipboardItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val iraqiWords: StateFlow<List<IraqiWordEntity>> = repository.iraqiWords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalWords: StateFlow<List<PersonalWordEntity>> = repository.personalWords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val arabicInkModelState: StateFlow<InkModelState> = handwritingEngine.arabicModelState
    val englishInkModelState: StateFlow<InkModelState> = handwritingEngine.englishModelState
    val isTranslatorReady: StateFlow<Boolean> = translatorEngine.isModelReady
    val isTranslatorDownloading: StateFlow<Boolean> = translatorEngine.isDownloading
    val translatorMessage: StateFlow<String?> = translatorEngine.downloadMessage
    val isVoicePackReady: StateFlow<Boolean> = voicePackManager.isPackReady
    val isVoiceArabicReady: StateFlow<Boolean> = voicePackManager.isArabicReady
    val isVoiceEnglishReady: StateFlow<Boolean> = voicePackManager.isEnglishReady
    val isVoicePackDownloading: StateFlow<Boolean> = voicePackManager.isDownloading
    val voicePackProgress: StateFlow<Float> = voicePackManager.downloadProgress
    val voicePackMessage: StateFlow<String?> = voicePackManager.statusMessage
    val extraPackStatus: StateFlow<ExtraPackStatus> = extraPackManager.status
    val translationLanguagePacks: StateFlow<List<TranslationLanguagePackItem>> =
        extraPackManager.translationLanguagePacks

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

    init {
        refreshImeStatus()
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
        viewModelScope.launch {
            var lastReadyCount = -1
            extraPackManager.status.collect { st ->
                if (st.readyCount != lastReadyCount) {
                    lastReadyCount = st.readyCount
                    runCatching { handwritingEngine.refreshModelStatuses() }
                    runCatching { translatorEngine.checkModelAvailability() }
                    runCatching { voicePackManager.refreshPackAvailability() }
                }
            }
        }
        extraPackManager.autoStartAfterInstallIfNeeded()
    }

    override fun onCleared() {
        super.onCleared()
        soundPlayer.release()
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
            runCatching { extraPackManager.refreshStatus() }
            runCatching { handwritingEngine.refreshModelStatuses() }
            runCatching { translatorEngine.checkModelAvailability() }
            runCatching { voicePackManager.refreshPackAvailability() }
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
        soundPlayer.previewProfile(profile, settings.value.soundVolume, kind)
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

    // --- Handwriting, Offline Translation & Offline Voice ---
    fun downloadInkModel(lang: KeyboardLanguage) = handwritingEngine.downloadModel(lang)
    fun downloadTranslatorPack() = translatorEngine.downloadOfflinePack()
    fun downloadVoicePack() = voicePackManager.downloadOfflineVoicePack(settings.value.activeLanguage)

    fun downloadAiProofreadPack() {
        extraPackManager.downloadAiProofreadPack()
    }

    fun deleteAiProofreadPack() {
        extraPackManager.deleteAiProofreadPack()
    }

    fun downloadIosEmojiPack() = extraPackManager.downloadIosEmojiPack()
    fun deleteIosEmojiPack() = extraPackManager.deleteIosEmojiPack()
    fun downloadLexiconPack() = extraPackManager.downloadLexiconPack()
    fun deleteLexiconPack() = extraPackManager.deleteLexiconPack()
    fun downloadHandwritingPack() = extraPackManager.downloadHandwritingPack()
    fun deleteHandwritingPack() = extraPackManager.deleteHandwritingPack()
    fun downloadOptionalVoicePack() = extraPackManager.downloadVoicePack()
    fun deleteOptionalVoicePack() = extraPackManager.deleteVoicePack()

    fun downloadTranslationLanguage(pack: TranslationLanguagePack) {
        extraPackManager.downloadTranslationLanguage(pack)
    }

    fun deleteTranslationLanguage(pack: TranslationLanguagePack) {
        extraPackManager.deleteTranslationLanguage(pack)
    }

    fun downloadFullExtraPack() {
        extraPackManager.downloadAllPacks(manualTrigger = true)
    }

    fun deleteFullExtraPack() {
        extraPackManager.deleteAllPacks()
        translatorEngine.deleteOfflineModels()
        voicePackManager.deleteOfflineModels()
        handwritingEngine.deleteDownloadedModels()
    }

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
