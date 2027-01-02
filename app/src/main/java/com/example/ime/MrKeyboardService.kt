package com.example.ime

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.InputType
import android.util.Log
import androidx.core.content.ContextCompat
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.MrKeyboardApp
import com.example.R
import com.example.data.ai.configureAppCheck
import com.example.data.ai.prewarmAppCheckToken
import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.LearnedWordEntity
import com.example.data.preferences.HandwritingMode
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.OneHandedSide
import com.example.data.preferences.SwipeDeleteMode
import com.example.data.repository.ArabicNormalizer
import com.example.data.repository.KeyboardRepository
import com.example.engine.AiAlternativesResult
import com.example.engine.AiProofreadAlternative
import com.example.engine.AiProofreadEngine
import com.example.engine.AiProofreadResult
import com.example.engine.AiProofreadSession
import com.example.engine.AiProofreadTier
import com.example.engine.AiProofreadUiState
import com.example.engine.AiSuggestionEngine
import com.example.engine.AiOverlayMode
import com.example.engine.AiSmartReplyEngine
import com.example.engine.AiSmartReplyResult
import com.example.engine.AiSmartReplySession
import com.example.engine.AiSuggestionResult
import com.example.engine.FancyFontStyle
import com.example.engine.FancyFontTransformer
import com.example.engine.FrameCaptureResult
import com.example.engine.GeminiChatEngine
import com.example.engine.GeminiChatMessage
import com.example.engine.GeminiChatScreenContext
import com.example.engine.GeminiChatTurnResult
import com.example.engine.GeminiChatUiState
import com.example.engine.HandwritingEngine
import com.example.engine.IosEmojiAtlas
import com.example.engine.KeyboardSoundPlayer
import com.example.engine.MrCapturedTextBridge
import com.example.engine.MrOverlayActions
import com.example.engine.PredictionEngine
import com.example.engine.SmartEmojiSuggestionEngine
import com.example.engine.SoundKeyKind
import com.example.engine.SuggestionItem
import com.example.engine.SuggestionSource
import com.example.engine.TextShortcutEngine
import com.example.engine.TranslationDirection
import com.example.engine.TranslationTextHelper
import com.example.engine.TranslatorEngine
import com.example.engine.VoiceInputController
import com.example.overlay.MrCapturePermissionActivity
import com.example.overlay.MrFloatingCaptureService
import com.example.overlay.MrScreenCaptureAccessibilityService
import com.example.overlay.SmartReplyScanFlashOverlay
import com.example.ui.theme.MrKeyboardTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class MrKeyboardService :
    InputMethodService(),
    LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("MrKeyboardService", "Recovered coroutine error", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + serviceExceptionHandler)
    private lateinit var repository: KeyboardRepository
    private val cloudRepositoryDelegate: CloudSyncRepository? by lazy {
        try {
            CloudSyncRepository(
                FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
            )
        } catch (t: Throwable) {
            Log.w("MrKeyboardService", "CloudSyncRepository unavailable", t)
            null
        }
    }

    private fun safeCurrentUserId(): String? = try {
        Firebase.auth.currentUser?.uid
    } catch (_: Throwable) {
        null
    }

    private fun safeCloudRepository(): CloudSyncRepository? = cloudRepositoryDelegate
    private val predictionEngine = PredictionEngine()
    private val aiSuggestionEngine by lazy { AiSuggestionEngine(applicationContext) }
    private val aiProofreadEngine by lazy { AiProofreadEngine(applicationContext) }
    private val aiSmartReplyEngine by lazy { AiSmartReplyEngine(applicationContext) }
    private val geminiChatEngine by lazy { GeminiChatEngine(applicationContext) }
    private lateinit var handwritingEngine: HandwritingEngine
    private lateinit var translatorEngine: TranslatorEngine
    private lateinit var voiceController: VoiceInputController
    private lateinit var soundPlayer: KeyboardSoundPlayer

    @Volatile
    private var latestSettings = KeyboardSettings()
    @Volatile
    private var latestClipboardItems: List<com.example.data.local.ClipboardEntity> = emptyList()
    private val suggestionsState = MutableStateFlow<List<SuggestionItem>>(emptyList())
    private val aiThinkingState = MutableStateFlow(false)
    private val aiStatusMessageState = MutableStateFlow<String?>(null)
    private val aiProofreadUiState = MutableStateFlow(AiProofreadUiState())
    private val geminiChatUiState = MutableStateFlow(GeminiChatUiState())
    private var geminiNextMessageId: Long = 1L
    private var activeProofreadSession: AiProofreadSession? = null
    private var activeSmartReplySession: AiSmartReplySession? = null
    private var lastSmartReplyDialect: com.example.data.preferences.AiProofreadDialect? = null
    @Volatile
    private var smartReplyOpenOverlayWhenCaptured: Boolean = false
    @Volatile
    private var smartReplyOpenGeminiWhenCaptured: Boolean = false
    @Volatile
    private var pendingSmartReplyVisibleText: String = ""
    private val deletedWordsStack = SmartDeletedWordsStack()
    private val deletedUndoCountState = MutableStateFlow(0)
    private var pendingFreshDeletionSession = false
    private val imeActionLabelState = mutableStateOf("")
    private val initialKeyboardLayerState = mutableStateOf(KeyboardLayer.LETTERS)
    private val sessionResetTokenState = mutableIntStateOf(0)
    private val translateClearTokenState = mutableIntStateOf(0)
    @Volatile
    private var liveTranslationIgnoreSelectionUntilMs: Long = 0L
    @Volatile
    private var proofreadRestartGuardUntilMs: Long = 0L
    private var activeEditorIdentity: AiProofreadEditorHelper.EditorIdentity? = null
    private var lastLiveCommittedText: String = ""
    private var isWindowCurrentlyShown = false
    private var needsSessionReset = false
    private var didResetForCurrentShow = false
    private var cachedInputView: ComposeView? = null
    private var heightPersistJob: Job? = null

    private data class LastShortcutExpansion(
        val insertedText: String,
        val expansionCore: String
    )

    private data class LastAutoCorrection(
        val originalWord: String,
        val originalDisplay: String,
        val correctedDisplay: String,
        val separator: String,
        val previousWordBeforeCorrection: String
    )

    private val composingWord = StringBuilder()
    private var lastDisplayedComposing = ""
    private var lastComposingMutationMs = 0L
    private var lastShortcutExpansion: LastShortcutExpansion? = null
    private var lastAutoCorrection: LastAutoCorrection? = null
    private var suppressedAutoCorrectWord: String? = null
    private val sessionRejectedAutoCorrectWords = HashSet<String>()
    private val recentContextBuffer = StringBuilder(96)
    private var recentContextSynced = false
    private var previousWord = ""
    private var isPasswordField = false
    private var currentImeOptions = EditorInfo.IME_ACTION_NONE
    private var resolvedEnterAction = ImeEnterActionResolver.resolve(null)
    @Volatile
    private var hasLoadedSnapshot = false
    private var snapshotJob: Job? = null
    private var predictionJob: Job? = null
    private var aiPredictionJob: Job? = null
    private var aiProofreadJob: Job? = null
    private var aiProofreadPrefetchJob: Job? = null
    private var aiSmartReplyCaptureJob: Job? = null
    private var aiSmartReplyCaptureWatchdogJob: Job? = null
    private var aiSmartReplyJob: Job? = null
    private var geminiChatJob: Job? = null
    private var aiStatusClearJob: Job? = null
    @Volatile
    private var lastLiveAiContextKey: String = ""
    @Volatile
    private var suggestionRequestVersion = 0L
    @Volatile
    private var lastKeyTapUptimeMs: Long = 0L
    @Volatile
    private var lastInterKeyDeltaMs: Long = Long.MAX_VALUE
    private var idleTrimJob: Job? = null
    private var persistUndoJob: Job? = null
    private val feedbackExecutor = Executors.newSingleThreadExecutor()
    private val touchDownFeedbackDeduplicator = TouchDownFeedbackDeduplicator()

    private val cachedVibrator: Vibrator? by lazy {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        }
    }

    private var clipboardManager: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (latestSettings.incognitoModeEnabled) return@OnPrimaryClipChangedListener
        serviceScope.launch(Dispatchers.IO) {
            captureCurrentPrimaryClip()
        }
    }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        configureAppCheck(this, null)
        serviceScope.launch(Dispatchers.IO) {
            prewarmAppCheckToken(this@MrKeyboardService)
        }
        savedStateRegistryController.performRestore(null)
        moveLifecycleTo(Lifecycle.Event.ON_CREATE)

        val app = application as MrKeyboardApp
        app.warmUpForImeIfNeeded()
        repository = app.repository
        translatorEngine = app.translatorEngine
        handwritingEngine = HandwritingEngine(applicationContext)
        latestSettings = app.cachedInitialSettings
        soundPlayer = KeyboardSoundPlayer(this)
        voiceController = VoiceInputController(
            context = this,
            onPartialSpeech = { partial ->
                commitComposingBuffer(applyAutoCorrect = false)
                currentInputConnection?.setComposingText(partial, 1)
            },
            onFinalSpeech = { text ->
                clearLocalComposingState()
                val decorated = if (!isPasswordField && latestSettings.fancyFontStyle != FancyFontStyle.OFF) {
                    FancyFontTransformer.transformText(text, latestSettings.fancyFontStyle)
                } else text
                currentInputConnection?.commitText("$decorated ", 1)
                if (!isPasswordField && !latestSettings.incognitoModeEnabled) {
                    serviceScope.launch {
                        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                        var prev = previousWord
                        tokens.forEach { token ->
                            val saved = repository.learnWord(token, latestSettings.activeLanguage, prev)
                            syncLearnedWordToCloud(saved)
                            prev = token
                        }
                        if (tokens.isNotEmpty()) {
                            previousWord = tokens.last()
                        }
                    }
                }
                refreshSuggestions()
            },
            onFinishSpeechSession = {
                currentInputConnection?.finishComposingText()
            },
            onPermissionRequired = {
                openMicPermissionPrompt()
            }
        )
        serviceScope.launch(Dispatchers.IO) {
            DevicePerformanceProfile.init(this@MrKeyboardService)
            val current = latestSettings
            DevicePerformanceProfile.updateUserMode(current.performanceMode)
            if (current.backgroundPreset != com.example.data.preferences.BackgroundPreset.DEFAULT) {
                BackgroundRenderHelper.loadBackgroundBitmapAsync(
                    context = this@MrKeyboardService,
                    preset = current.backgroundPreset,
                    customPath = current.customBackgroundPath,
                    blurRadius = current.backgroundBlur,
                    gpuBlur = BackgroundRenderHelper.supportsHardwareBlur
                )
            }
            val savedDeletedChunks = repository.getSavedDeletedUndoChunks()
            if (savedDeletedChunks.isNotEmpty()) {
                withContext(Dispatchers.Main.immediate) {
                    if (deletedWordsStack.isEmpty) {
                        deletedWordsStack.importChunks(savedDeletedChunks)
                        deletedUndoCountState.value = deletedWordsStack.size
                        pendingFreshDeletionSession = !deletedWordsStack.isEmpty
                    }
                }
            }
            // Defer non-critical engine warm-ups well past initial IME frame render;
            // on low-RAM / Ultra-Fast devices, keep heavy engines strictly lazy on first feature tap.
            if (DevicePerformanceProfile.enableSpeculativeWarmup(current.performanceMode)) {
                delay(2400L)
                runCatching { handwritingEngine.refreshModelStatuses() }
                delay(400L)
                runCatching { translatorEngine.checkModelAvailability() }
                runCatching { translatorEngine.warmUp() }
                delay(500L)
                runCatching { aiProofreadEngine.warmUp() }
                delay(500L)
                runCatching { aiProofreadEngine.warmUpOnDevice() }
                delay(600L)
                IosEmojiAtlas.loadCatalogIfNeeded(this@MrKeyboardService)
            }
            delay(if (DevicePerformanceProfile.isUltraFastActive(current.performanceMode)) 5000L else 1200L)
            runCatching {
                val signedInUid = safeCurrentUserId()
                if (!signedInUid.isNullOrBlank()) {
                    safeCloudRepository()?.fetchCloudLearnedWords(signedInUid)?.onSuccess { remoteWords ->
                        if (remoteWords.isNotEmpty()) {
                            repository.mergeRemoteLearnedWords(remoteWords.map { it.toLocalEntity() })
                        }
                    }
                }
            }
        }

        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboardManager?.addPrimaryClipChangedListener(clipListener)

        serviceScope.launch {
            repository.clipboardItems.collect { items ->
                latestClipboardItems = items
            }
        }

        serviceScope.launch {
            MrCapturedTextBridge.insertTextEvents.collect { capturedText ->
                insertRawText(capturedText)
            }
        }

        serviceScope.launch {
            MrCapturedTextBridge.smartReplyScreenCaptureEvents.collect { captureOutcome ->
                aiSmartReplyCaptureWatchdogJob?.cancel()
                aiSmartReplyCaptureWatchdogJob = null
                val capturedVisibleText = pendingSmartReplyVisibleText
                pendingSmartReplyVisibleText = ""
                handleSmartReplyCapturedFrame(
                    outcome = captureOutcome,
                    openOverlayWhenDone = smartReplyOpenOverlayWhenCaptured,
                    visibleScreenText = capturedVisibleText
                )
            }
        }

        serviceScope.launch {
            repository.settingsFlow.collect { settings ->
                val prev = latestSettings
                latestSettings = settings
                if (prev.performanceMode != settings.performanceMode) {
                    DevicePerformanceProfile.updateUserMode(settings.performanceMode)
                }
                if (prev.mrGestureSettings.notificationShortcutEnabled != settings.mrGestureSettings.notificationShortcutEnabled) {
                    com.example.overlay.MrQuickSettingsTileService.requestTileSync(this@MrKeyboardService)
                    if (!settings.mrGestureSettings.notificationShortcutEnabled) {
                        MrFloatingCaptureService.sendAction(this@MrKeyboardService, MrOverlayActions.ACTION_HIDE_NOTIFICATION)
                    }
                }
                if (prev.voiceListeningLevelPercent != settings.voiceListeningLevelPercent) {
                    voiceController.setListeningLevelPercent(settings.voiceListeningLevelPercent)
                }
                if (prev.activeLanguage != settings.activeLanguage ||
                    prev.iraqiDialectEnabled != settings.iraqiDialectEnabled ||
                    prev.predictionsEnabled != settings.predictionsEnabled ||
                    prev.aiSuggestionsEnabled != settings.aiSuggestionsEnabled ||
                    prev.autoCorrectEnabled != settings.autoCorrectEnabled
                ) {
                    if (!settings.aiSuggestionsEnabled) {
                        aiPredictionJob?.cancel()
                        aiThinkingState.value = false
                        aiStatusMessageState.value = null
                    }
                    refreshSuggestions()
                }
            }
        }
        serviceScope.launch {
            combine(
                repository.iraqiWords,
                repository.personalWords,
                repository.learnedWords,
                repository.settingsFlow
                    .map { it.hiddenSuggestions to it.userBigrams }
                    .distinctUntilChanged()
            ) { _, _, _, _ -> Unit }
                .debounce(40L)
                .collect {
                    refreshPredictionSnapshot()
                }
        }
    }

    private fun refreshPredictionSnapshot() {
        snapshotJob?.cancel()
        snapshotJob = serviceScope.launch(Dispatchers.Default) {
            val snapshot = repository.getSnapshotForPrediction()
            predictionEngine.updateSnapshot(snapshot)
            com.example.engine.OfflineSmartSpellEngine.updateUserVocabulary(snapshot)
            hasLoadedSnapshot = true
            withContext(Dispatchers.Main.immediate) {
                refreshSuggestions()
            }
        }
    }

    private fun moveLifecycleTo(event: Lifecycle.Event) {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        val target = when (event) {
            Lifecycle.Event.ON_CREATE -> Lifecycle.State.CREATED
            Lifecycle.Event.ON_START, Lifecycle.Event.ON_PAUSE -> Lifecycle.State.STARTED
            Lifecycle.Event.ON_RESUME -> Lifecycle.State.RESUMED
            Lifecycle.Event.ON_STOP -> Lifecycle.State.CREATED
            Lifecycle.Event.ON_DESTROY -> Lifecycle.State.DESTROYED
            else -> return
        }
        moveLifecycleTo(target)
    }

    private fun moveLifecycleTo(target: Lifecycle.State) {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        if (lifecycleRegistry.currentState != target) {
            try {
                lifecycleRegistry.currentState = target
            } catch (t: Throwable) {
                Log.w("MrKeyboardService", "Lifecycle transition to $target failed", t)
            }
        }
    }

    private fun attachViewTreeOwners(targetView: View? = null) {
        val decorView = window?.window?.decorView
        decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
            it.setViewTreeViewModelStoreOwner(this)
        }
        targetView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
            it.setViewTreeViewModelStoreOwner(this)
        }
    }

    private fun resetInputViewTouchState() {
        val view = cachedInputView ?: return
        try {
            view.cancelPendingInputEvents()
            val now = SystemClock.uptimeMillis()
            val cancelEvent = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            try {
                view.dispatchTouchEvent(cancelEvent)
            } finally {
                cancelEvent.recycle()
            }
        } catch (_: Throwable) {
        }
    }

    private fun clearLocalComposingState() {
        composingWord.clear()
        lastDisplayedComposing = ""
        lastComposingMutationMs = 0L
    }

    private fun resetRecentContext(seed: String? = null) {
        recentContextBuffer.clear()
        if (seed != null) {
            val start = (seed.length - 80).coerceAtLeast(0)
            recentContextBuffer.append(seed, start, seed.length)
            recentContextSynced = true
        } else {
            recentContextSynced = false
        }
    }

    private fun appendToRecentContext(text: String) {
        if (text.isEmpty()) return
        recentContextBuffer.append(text)
        val overflow = recentContextBuffer.length - 80
        if (overflow > 0) {
            recentContextBuffer.delete(0, overflow)
        }
        recentContextSynced = true
    }

    private fun trimRecentContextEnd(count: Int) {
        if (count <= 0) return
        if (count >= recentContextBuffer.length) {
            recentContextBuffer.clear()
            recentContextSynced = false
        } else {
            recentContextBuffer.delete(recentContextBuffer.length - count, recentContextBuffer.length)
        }
    }

    private fun syncEditorInfo(info: EditorInfo?) {
        isPasswordField = detectPasswordField(info)
        resolvedEnterAction = ImeEnterActionResolver.resolve(info)
        currentImeOptions = resolvedEnterAction.effectiveAction
        imeActionLabelState.value = resolvedEnterAction.label
        initialKeyboardLayerState.value = resolveInitialKeyboardLayer(info)
    }

    override fun onCreateInputView(): View {
        attachViewTreeOwners()
        DisplayRefreshRateHelper.requestHighRefreshRate(window?.window, this)

        // Always create a fresh ComposeView when Android requests a new input view
        // (e.g., configuration/window rebuild) so AndroidComposeView never retains a stale
        // Recomposer or stuck pointer state from a torn-down window.
        cachedInputView?.let { oldView ->
            try {
                oldView.disposeComposition()
                (oldView.parent as? ViewGroup)?.removeView(oldView)
            } catch (_: Throwable) {
            }
            cachedInputView = null
        }

        if (lifecycleRegistry.currentState < Lifecycle.State.STARTED) {
            moveLifecycleTo(Lifecycle.State.STARTED)
        }

        val composeView = ComposeView(this).apply {
            attachViewTreeOwners(this)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(this@MrKeyboardService))
            setContent {
                val visualSettingsFlow = remember(repository) {
                    repository.settingsFlow
                        .map { s ->
                            // Strip non-visual learning/stats maps so typing & learning words never recomposes the 40-key grid
                            s.copy(
                                userBigrams = emptyMap(),
                                emojiUsageCounts = emptyMap(),
                                wordEmojiUsage = emptyMap(),
                                hiddenSuggestions = emptySet(),
                                textShortcuts = emptyList()
                            )
                        }
                        .distinctUntilChanged()
                }
                val initialVisualSettings = remember {
                    latestSettings.copy(
                        userBigrams = emptyMap(),
                        emojiUsageCounts = emptyMap(),
                        wordEmojiUsage = emptyMap(),
                        hiddenSuggestions = emptySet(),
                        textShortcuts = emptyList()
                    )
                }
                val settings by visualSettingsFlow.collectAsState(initial = initialVisualSettings)
                val arabicInkState by handwritingEngine.arabicModelState.collectAsState()
                val englishInkState by handwritingEngine.englishModelState.collectAsState()
                val isTranslatorReady by translatorEngine.isModelReady.collectAsState()
                val isTranslatorDownloading by translatorEngine.isDownloading.collectAsState()
                val voiceMode by voiceController.mode.collectAsState()
                val voiceStatusMessage by voiceController.statusMessage.collectAsState()

                val stableCallbacks = remember {
                    ImeActionCallbacks(
                        onKeyText = { text -> handleTextCommit(text) },
                        onBackspace = { playSound -> handleBackspace(playSound) },
                        onDeleteWord = { handleDeletePreviousWord() },
                        onDeleteWordCaptured = { handleDeletePreviousWord() },
                        onDeleteCharCaptured = { handleDeleteSingleCharCaptured() },
                        onDeleteAllText = { handleDeleteAllBeforeCursor() },
                        onRestoreDeletedWord = { handleRestoreDeletedWord() },
                        onRestoreDeletedChar = { handleRestoreDeletedChar() },
                        onRestoreAllDeletedWords = { handleRestoreAllDeletedWords() },
                        onSetSwipeDeleteMode = { mode ->
                            serviceScope.launch { repository.setSwipeDeleteMode(mode) }
                        },
                        onSetShowNumberRow = { visible ->
                            serviceScope.launch { repository.setShowNumberRow(visible) }
                        },
                        onSetShowTopBar = { visible ->
                            serviceScope.launch { repository.setShowTopBar(visible) }
                        },
                        onSpace = { handleSpace() },
                        onKeyTouchDown = { keyType -> performTouchDownFeedback(keyType) },
                        onEnter = { handleEnter(overrideAction = null) },
                        onEnterAction = { action -> handleEnter(overrideAction = action) },
                        onToggleLanguage = { toggleLanguage() },
                        onSelectLanguage = { lang -> selectLanguage(lang) },
                        onPickSuggestion = { item -> acceptSuggestion(item) },
                        onRequestAiSuggestions = { requestOnDemandAiSuggestions() },
                        onAiProofreadTap = { handleAiProofreadTap() },
                        onAiProofreadLongPress = { handleAiProofreadLongPress() },
                        onAiSmartReplyLongPress = { handleAiSmartReplyLongPress() },
                        onSelectAiProofreadAlternative = { alt -> handleSelectAiProofreadAlternative(alt) },
                        onSelectAiProofreadDialect = { dialect -> handleSelectAiProofreadDialect(dialect) },
                        onRetryAiProofreadAlternatives = { handleRetryAiAlternatives() },
                        onRescanAiSmartReplyScreen = { startAiSmartReplyScreenScan(openOverlayWhenDone = true) },
                        onDismissAiProofreadWindow = { dismissAiProofreadAlternativesWindow() },
                        onOpenGeminiChat = { openGeminiChat() },
                        onCloseGeminiChat = { closeGeminiChat() },
                        onToggleGeminiChatExpanded = { toggleGeminiChatExpanded() },
                        onSendGeminiChatMessage = { prompt -> sendGeminiChatMessage(prompt) },
                        onClearGeminiChat = { clearGeminiChat() },
                        onCycleGeminiChatDialect = { cycleGeminiChatDialect() },
                        onInsertGeminiReply = { text -> insertGeminiReplyToEditor(text) },
                        onScanScreenIntoGeminiChat = { scanScreenIntoGeminiChat() },
                        onCopySuggestion = { text ->
                            performFeedback(SoundKeyKind.NORMAL)
                            copyToSystemClipboard(text)
                            saveClipToRepositoryAndCloud(text)
                        },
                        onDeleteSuggestion = { text ->
                            performFeedback(SoundKeyKind.DELETE)
                            serviceScope.launch {
                                repository.deleteAndHideSuggestion(text)
                                val uid = safeCurrentUserId()
                                val norm = ArabicNormalizer.normalize(text)
                                if (!uid.isNullOrBlank() && norm.isNotEmpty()) {
                                    safeCloudRepository()?.deleteLearnedWordByNormalized(uid, norm)
                                }
                                refreshPredictionSnapshot()
                            }
                        },
                        onLearnWord = { word ->
                            if (!isPasswordField && !latestSettings.incognitoModeEnabled) {
                                val prevForBigram = previousWord
                                previousWord = word
                                serviceScope.launch {
                                    val saved = repository.learnWord(word, latestSettings.activeLanguage, prevForBigram)
                                    syncLearnedWordToCloud(saved)
                                }
                            }
                        },
                        onInsertEmoji = { emoji -> insertEmoji(emoji) },
                        onSelectEmojiCategory = { categoryId ->
                            serviceScope.launch { repository.setLastEmojiCategory(categoryId) }
                        },
                        onSelectEmojiSkinTone = { baseEmoji, chosenVariant ->
                            serviceScope.launch { repository.setEmojiSkinTone(baseEmoji, chosenVariant) }
                        },
                        onInsertClipboardItem = { text -> insertRawText(text) },
                        onCopyClipboardAgain = { text -> copyToSystemClipboard(text) },
                        onTogglePinClipboard = { item ->
                            serviceScope.launch {
                                repository.toggleClipPin(item)
                                val uid = safeCurrentUserId()
                                if (!uid.isNullOrBlank()) {
                                    safeCloudRepository()?.upsertClipboardItem(uid, item.text, !item.isPinned, item.timestamp)
                                }
                            }
                        },
                        onDeleteClipboard = { id ->
                            serviceScope.launch {
                                val existing = latestClipboardItems.firstOrNull { it.id == id }
                                repository.deleteClip(id)
                                val uid = safeCurrentUserId()
                                if (!uid.isNullOrBlank() && existing != null) {
                                    safeCloudRepository()?.deleteClipboardItemByText(uid, existing.text)
                                }
                            }
                        },
                        onClearUnpinnedClipboard = {
                            serviceScope.launch {
                                repository.clearUnpinnedClips()
                                val uid = safeCurrentUserId()
                                if (!uid.isNullOrBlank()) {
                                    safeCloudRepository()?.clearUnpinnedCloudClipboard(uid)
                                }
                            }
                        },
                        onRecognizeHandwriting = { strokes, lang ->
                            val result = handwritingEngine.recognize(strokes, lang)
                            result.candidates to result.usedMlKit
                        },
                        onDownloadInkModel = { lang ->
                            handwritingEngine.downloadModel(lang)
                        },
                        onSwitchHandwritingMode = { mode ->
                            serviceScope.launch { repository.setHandwritingMode(mode) }
                        },
                        onTranslateText = { input, dir ->
                            translatorEngine.translate(input, dir)
                        },
                        onTranslateWrittenWord = { dir ->
                            translateWrittenWord(dir)
                        },
                        onTranslateAllText = { dir ->
                            translateAllInputText(dir)
                        },
                        onApplyLiveTranslation = { oldLen, newText ->
                            applyLiveTranslation(oldLen, newText)
                        },
                        onGetTranslationSuggestions = { sourceText, dir ->
                            predictionEngine.getTranslationSuggestions(sourceText, dir)
                        },
                        onDownloadTranslatePack = {
                            translatorEngine.downloadOfflinePack()
                        },
                        onGetBeforeCursorText = {
                            if (isPasswordField) ""
                            else currentInputConnection?.getTextBeforeCursor(200, 0)?.toString().orEmpty()
                        },
                        onReplaceBeforeCursorText = { oldLen, newText ->
                            replaceBeforeCursor(oldLen, newText)
                        },
                        onMoveCursor = { dx, dy -> moveCursor(dx, dy) },
                        onSelectAll = { performEditorContextMenu(android.R.id.selectAll) },
                        onCopySelection = { performEditorContextMenu(android.R.id.copy) },
                        onCut = { performEditorContextMenu(android.R.id.cut) },
                        onPasteFromSystem = { performPasteFromSystem() },
                        onCopyExistingToClipboard = { copyExistingTextToClipboard() },
                        onCutExistingToClipboard = { cutExistingTextToClipboard() },
                        onShowKeyboardPicker = { showKeyboardPicker() },
                        onStartVoiceHold = { voiceController.startHoldToTalk(latestSettings.activeLanguage) },
                        onStartVoiceContinuous = { voiceController.startContinuous(latestSettings.activeLanguage) },
                        onStopVoice = { voiceController.stop() },
                        onSetVoiceListeningLevel = { percent ->
                            val clamped = percent.coerceIn(10, 100)
                            voiceController.setListeningLevelPercent(clamped)
                            serviceScope.launch { repository.setVoiceListeningLevelPercent(clamped) }
                        },
                        onAdjustKeyboardHeight = { delta ->
                            val next = (latestSettings.keyboardHeightDp + delta).coerceIn(
                                com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
                                com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
                            )
                            latestSettings = latestSettings.copy(keyboardHeightDp = next)
                            heightPersistJob?.cancel()
                            heightPersistJob = serviceScope.launch { repository.setKeyboardHeight(next) }
                            cachedInputView?.requestLayout()
                        },
                        onSetKeyboardHeight = { heightDp ->
                            val clamped = heightDp.coerceIn(
                                com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
                                com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
                            )
                            latestSettings = latestSettings.copy(keyboardHeightDp = clamped)
                            heightPersistJob?.cancel()
                            heightPersistJob = serviceScope.launch { repository.setKeyboardHeight(clamped) }
                            cachedInputView?.requestLayout()
                        },
                        onSetOneHandedMode = { enabled ->
                            serviceScope.launch { repository.setOneHandedModeEnabled(enabled) }
                        },
                        onSetOneHandedSide = { side ->
                            serviceScope.launch { repository.setOneHandedSide(side) }
                        },
                        onSetFloatingMode = { enabled ->
                            serviceScope.launch { repository.setFloatingKeyboardEnabled(enabled) }
                        },
                        onSetFloatingOffset = { xFraction, yDp ->
                            serviceScope.launch { repository.setFloatingKeyboardOffset(xFraction, yDp) }
                        },
                        onSetFancyFontStyle = { style ->
                            serviceScope.launch { repository.setFancyFontStyle(style) }
                        },
                        onSetIncognitoMode = { enabled ->
                            serviceScope.launch { repository.setIncognitoModeEnabled(enabled) }
                        },
                        onSelectKeyboardTheme = { themeId ->
                            serviceScope.launch { repository.setKeyboardThemeId(themeId) }
                        },
                        onInsertQuickText = { raw -> insertRawText(raw) },
                        onOpenSettings = { openCompanionApp() },
                        onHideKeyboard = { requestHideSelf(0) },
                        onToggleMrNotificationShortcut = { enabled ->
                            serviceScope.launch { repository.setMrNotificationShortcutEnabled(enabled) }
                            if (enabled) {
                                com.example.overlay.MrQuickSettingsTileService.requestAddToControlCenter(
                                    context = this@MrKeyboardService
                                ) { feedback ->
                                    showTemporaryAiStatus(feedback)
                                }
                            } else {
                                MrFloatingCaptureService.sendAction(
                                    this@MrKeyboardService,
                                    MrOverlayActions.ACTION_HIDE_NOTIFICATION
                                )
                                com.example.overlay.MrQuickSettingsTileService.requestTileSync(this@MrKeyboardService)
                                showTemporaryAiStatus("يمكنك إخفاء زر (ترجمة Mr) من تعديل مركز التحكم")
                            }
                        },
                        onSetMrRowDisplayOptions = { options ->
                            serviceScope.launch { repository.setMrRowDisplayOptions(options) }
                        },
                        onDismissMrFirstUseHint = {
                            serviceScope.launch { repository.dismissMrFirstUseHint() }
                        },
                        onMrRequestOverlayPermissionIfNeeded = {
                            if (!Settings.canDrawOverlays(this@MrKeyboardService)) {
                                runCatching {
                                    startActivity(
                                        MrCapturePermissionActivity.createIntent(
                                            context = this@MrKeyboardService,
                                            requestOverlay = true,
                                            requestMediaProjection = !MrCapturedTextBridge.hasAnyScreenCapturePermission()
                                        )
                                    )
                                }
                            }
                        },
                        onMrExternalDragStart = { sx, sy ->
                            if (Settings.canDrawOverlays(this@MrKeyboardService)) {
                                MrFloatingCaptureService.sendAction(
                                    this@MrKeyboardService,
                                    MrOverlayActions.ACTION_START_EXTERNAL_DRAG
                                ) {
                                    putExtra(MrOverlayActions.EXTRA_SCREEN_X, sx)
                                    putExtra(MrOverlayActions.EXTRA_SCREEN_Y, sy)
                                }
                            }
                        },
                        onMrExternalDragUpdate = { sx, sy ->
                            if (Settings.canDrawOverlays(this@MrKeyboardService)) {
                                MrFloatingCaptureService.sendAction(
                                    this@MrKeyboardService,
                                    MrOverlayActions.ACTION_UPDATE_EXTERNAL_DRAG
                                ) {
                                    putExtra(MrOverlayActions.EXTRA_SCREEN_X, sx)
                                    putExtra(MrOverlayActions.EXTRA_SCREEN_Y, sy)
                                }
                            }
                        },
                        onMrExternalDragFinishCapture = { sx, sy ->
                            MrFloatingCaptureService.sendAction(
                                this@MrKeyboardService,
                                MrOverlayActions.ACTION_FINISH_EXTERNAL_DRAG
                            ) {
                                putExtra(MrOverlayActions.EXTRA_SCREEN_X, sx)
                                putExtra(MrOverlayActions.EXTRA_SCREEN_Y, sy)
                            }
                        },
                        onMrExternalDragCancel = {
                            if (Settings.canDrawOverlays(this@MrKeyboardService)) {
                                MrFloatingCaptureService.sendAction(
                                    this@MrKeyboardService,
                                    MrOverlayActions.ACTION_CANCEL_EXTERNAL_DRAG
                                )
                            }
                        },
                        onMrPinFloatingOrb = {
                            MrFloatingCaptureService.sendAction(
                                this@MrKeyboardService,
                                MrOverlayActions.ACTION_PIN_FLOATING
                            )
                        }
                    )
                }

                val themeSpecIsLight = settings.keyboardThemeId.isLightTheme
                MrKeyboardTheme(
                    darkTheme = !themeSpecIsLight,
                    dynamicColor = settings.dynamicColorEnabled
                ) {
                    ImeKeyboardPanel(
                        settings = if (settings.backspaceSwipeDeleteEnabled) settings else settings.copy(backspaceSwipeDeleteEnabled = true),
                        suggestions = emptyList(),
                        suggestionsFlow = suggestionsState,
                        aiThinkingFlow = aiThinkingState,
                        aiStatusMessageFlow = aiStatusMessageState,
                        aiProofreadUiStateFlow = aiProofreadUiState,
                        geminiChatUiStateFlow = geminiChatUiState,
                        clipboardItems = emptyList(),
                        clipboardItemsFlow = repository.clipboardItems,
                        imeActionLabel = imeActionLabelState.value,
                        arabicInkModelState = arabicInkState,
                        englishInkModelState = englishInkState,
                        hasActiveComposingWord = false,
                        isTranslatorReady = isTranslatorReady,
                        isTranslatorDownloading = isTranslatorDownloading,
                        voiceListeningMode = voiceMode,
                        voiceStatusMessage = voiceStatusMessage,
                        initialKeyboardLayer = initialKeyboardLayerState.value,
                        sessionResetToken = sessionResetTokenState.intValue,
                        translateClearToken = translateClearTokenState.intValue,
                        deletedUndoCountFlow = deletedUndoCountState,
                        callbacks = stableCallbacks
                    )
                }
            }
        }
        cachedInputView = composeView
        val touchHost = UnbufferedTouchHostLayout(this).apply {
            addView(
                composeView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        return touchHost
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        val incomingIdentity = AiProofreadEditorHelper.EditorIdentity.from(attribute)
        val hasActiveProofreadWork = aiProofreadJob?.isActive == true ||
            aiSmartReplyCaptureJob?.isActive == true ||
            aiSmartReplyJob?.isActive == true ||
            activeProofreadSession != null ||
            activeSmartReplySession != null ||
            aiProofreadUiState.value.isProofreading ||
            aiProofreadUiState.value.isScanningScreen ||
            aiProofreadUiState.value.hasActiveProofread ||
            aiProofreadUiState.value.hasActiveSmartReply
        val preserveProofread = AiProofreadEditorHelper.shouldPreserveProofreadStateOnRestart(
            restarting = restarting,
            previousEditor = activeEditorIdentity,
            incomingEditor = incomingIdentity,
            hasActiveJobOrSession = hasActiveProofreadWork,
            isWithinReplaceGuard = SystemClock.uptimeMillis() < proofreadRestartGuardUntilMs
        )
        if (incomingIdentity != null) {
            activeEditorIdentity = incomingIdentity
        }

        liveTranslationIgnoreSelectionUntilMs = 0L
        lastLiveCommittedText = ""
        clearLocalComposingState()
        lastShortcutExpansion = null
        lastAutoCorrection = null
        suppressedAutoCorrectWord = null
        sessionRejectedAutoCorrectWords.clear()
        aiPredictionJob?.cancel()
        val activeScanOrReply = aiSmartReplyCaptureJob?.isActive == true ||
            aiSmartReplyCaptureWatchdogJob?.isActive == true ||
            aiSmartReplyJob?.isActive == true ||
            aiProofreadUiState.value.isScanningScreen
        val samePackage = activeEditorIdentity != null &&
            (incomingIdentity == null || activeEditorIdentity?.packageName == incomingIdentity.packageName)
        if (!preserveProofread && !(activeScanOrReply && samePackage)) {
            aiThinkingState.value = false
            aiProofreadJob?.cancel()
            aiProofreadPrefetchJob?.cancel()
            aiSmartReplyCaptureJob?.cancel()
            aiSmartReplyCaptureWatchdogJob?.cancel()
            aiSmartReplyCaptureWatchdogJob = null
            aiSmartReplyJob?.cancel()
            activeProofreadSession = null
            activeSmartReplySession = null
            aiProofreadUiState.value = AiProofreadUiState(selectedDialect = latestSettings.aiProofreadDialect)
            aiStatusMessageState.value = null
            resetRecentContext(null)
        }
        previousWord = ""
        syncEditorInfo(attribute)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        attachViewTreeOwners(cachedInputView)
        moveLifecycleTo(Lifecycle.State.RESUMED)

        val resolvedInfo = info ?: currentInputEditorInfo
        val incomingIdentity = AiProofreadEditorHelper.EditorIdentity.from(resolvedInfo)
        val hasActiveProofreadWork = aiProofreadJob?.isActive == true ||
            aiSmartReplyCaptureJob?.isActive == true ||
            aiSmartReplyJob?.isActive == true ||
            activeProofreadSession != null ||
            activeSmartReplySession != null ||
            aiProofreadUiState.value.isProofreading ||
            aiProofreadUiState.value.isScanningScreen ||
            aiProofreadUiState.value.hasActiveProofread ||
            aiProofreadUiState.value.hasActiveSmartReply
        val preserveProofread = AiProofreadEditorHelper.shouldPreserveProofreadStateOnRestart(
            restarting = restarting,
            previousEditor = activeEditorIdentity,
            incomingEditor = incomingIdentity,
            hasActiveJobOrSession = hasActiveProofreadWork,
            isWithinReplaceGuard = SystemClock.uptimeMillis() < proofreadRestartGuardUntilMs
        )
        if (incomingIdentity != null) {
            activeEditorIdentity = incomingIdentity
        }

        liveTranslationIgnoreSelectionUntilMs = 0L
        lastLiveCommittedText = ""
        clearLocalComposingState()
        lastShortcutExpansion = null
        lastAutoCorrection = null
        suppressedAutoCorrectWord = null
        sessionRejectedAutoCorrectWords.clear()
        aiPredictionJob?.cancel()
        val activeScanOrReply = aiSmartReplyCaptureJob?.isActive == true ||
            aiSmartReplyCaptureWatchdogJob?.isActive == true ||
            aiSmartReplyJob?.isActive == true ||
            aiProofreadUiState.value.isScanningScreen
        val samePackage = activeEditorIdentity != null &&
            (incomingIdentity == null || activeEditorIdentity?.packageName == incomingIdentity.packageName)
        if (!preserveProofread && !(activeScanOrReply && samePackage)) {
            aiThinkingState.value = false
            aiProofreadJob?.cancel()
            aiProofreadPrefetchJob?.cancel()
            aiSmartReplyCaptureJob?.cancel()
            aiSmartReplyCaptureWatchdogJob?.cancel()
            aiSmartReplyCaptureWatchdogJob = null
            aiSmartReplyJob?.cancel()
            activeProofreadSession = null
            activeSmartReplySession = null
            aiProofreadUiState.value = AiProofreadUiState(selectedDialect = latestSettings.aiProofreadDialect)
            aiStatusMessageState.value = null
            resetRecentContext(null)
        }
        markPendingFreshDeletionSession()
        previousWord = ""
        syncEditorInfo(resolvedInfo)

        if (!restarting || !isWindowCurrentlyShown || needsSessionReset) {
            resetInputViewTouchState()
            sessionResetTokenState.intValue += 1
            needsSessionReset = false
            didResetForCurrentShow = true
        }

        if (!isPasswordField) {
            serviceScope.launch(Dispatchers.IO) {
                captureCurrentPrimaryClip()
            }
        }
        if (!hasLoadedSnapshot) {
            refreshPredictionSnapshot()
        } else {
            refreshSuggestions(immediate = true)
        }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        DisplayRefreshRateHelper.requestHighRefreshRate(window?.window, this)
        idleTrimJob?.cancel()
        idleTrimJob = null
        attachViewTreeOwners(cachedInputView)
        moveLifecycleTo(Lifecycle.State.RESUMED)
        currentInputEditorInfo?.let { syncEditorInfo(it) }
        val wasShown = isWindowCurrentlyShown
        isWindowCurrentlyShown = true
        if ((!wasShown && !didResetForCurrentShow) || needsSessionReset) {
            resetInputViewTouchState()
            sessionResetTokenState.intValue += 1
            needsSessionReset = false
        }
        didResetForCurrentShow = false
        if (!wasShown) {
            cachedInputView?.requestLayout()
        }
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        isWindowCurrentlyShown = false
        needsSessionReset = true
        didResetForCurrentShow = false
        SmartReplyScanFlashOverlay.stopWithFadeOut()
        resetInputViewTouchState()
        translateClearTokenState.intValue += 1
        MrCapturedTextBridge.updateMrDockSlotScreenRect(null)
        if (MrCapturedTextBridge.floatingPinned.value) {
            MrFloatingCaptureService.sendAction(this, MrOverlayActions.ACTION_KEYBOARD_HIDDEN)
        }
        if (DevicePerformanceProfile.shouldTrimHeavyBitmapsWhenHidden(latestSettings.performanceMode)) {
            idleTrimJob?.cancel()
            idleTrimJob = serviceScope.launch(Dispatchers.Default) {
                delay(12_000L)
                if (!isWindowCurrentlyShown) {
                    BackgroundRenderHelper.trimMemory(aggressive = false)
                    IosEmojiAtlas.trimSheetBitmaps()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                BackgroundRenderHelper.trimMemory(aggressive = true)
                IosEmojiAtlas.trimSheetBitmaps()
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                BackgroundRenderHelper.trimMemory(aggressive = false)
                if (!isWindowCurrentlyShown &&
                    DevicePerformanceProfile.shouldTrimHeavyBitmapsWhenHidden(latestSettings.performanceMode)
                ) {
                    IosEmojiAtlas.trimSheetBitmaps()
                }
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        BackgroundRenderHelper.trimMemory(aggressive = true)
        IosEmojiAtlas.trimSheetBitmaps()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (::voiceController.isInitialized) {
            voiceController.stop()
        }
        try {
            currentInputConnection?.finishComposingText()
        } catch (_: Throwable) {
        }
        flushPendingDeletedUndoPersist()
        liveTranslationIgnoreSelectionUntilMs = 0L
        lastLiveCommittedText = ""
        clearLocalComposingState()
        lastShortcutExpansion = null
        lastAutoCorrection = null
        resetRecentContext(null)
        markPendingFreshDeletionSession()
        needsSessionReset = true
        didResetForCurrentShow = false
        resetInputViewTouchState()
        translateClearTokenState.intValue += 1
        // Keep STARTED (not STOPPED) while IME stays alive so Compose's frame clock stays responsive on reopen.
        moveLifecycleTo(Lifecycle.State.STARTED)
    }

    override fun onFinishInput() {
        super.onFinishInput()
        liveTranslationIgnoreSelectionUntilMs = 0L
        lastLiveCommittedText = ""
        clearLocalComposingState()
        lastShortcutExpansion = null
        lastAutoCorrection = null
        suppressedAutoCorrectWord = null
        sessionRejectedAutoCorrectWords.clear()
        resetRecentContext(null)
        previousWord = ""
        needsSessionReset = true
        didResetForCurrentShow = false
        resetInputViewTouchState()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(
            oldSelStart,
            oldSelEnd,
            newSelStart,
            newSelEnd,
            candidatesStart,
            candidatesEnd
        )
        if (SystemClock.uptimeMillis() < liveTranslationIgnoreSelectionUntilMs) return

        val ic = currentInputConnection ?: return

        // 1. Keep composing buffer strictly synced when the user moves the cursor (e.g., taps
        //    the end of the text after editing the middle) or selects a text range.
        //    Fast path: during normal typing, host confirms exact composing span length & cursor at candidatesEnd
        //    so we avoid an extra synchronous Main-Thread Binder IPC call on every keystroke.
        val hasLocalComposing = composingWord.isNotEmpty()
        val isExactExpectedComposingSpan = hasLocalComposing &&
            candidatesStart >= 0 &&
            candidatesEnd >= 0 &&
            newSelStart == candidatesEnd &&
            newSelEnd == candidatesEnd &&
            (candidatesEnd - candidatesStart) == lastDisplayedComposing.length

        val beforeSample = if (hasLocalComposing && lastDisplayedComposing.isNotEmpty() && !isExactExpectedComposingSpan) {
            try {
                ic.getTextBeforeCursor(lastDisplayedComposing.length + 4, 0)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        val composingAction = ComposingSyncHelper.evaluateSelectionUpdate(
            hasLocalComposing = hasLocalComposing,
            newSelStart = newSelStart,
            newSelEnd = newSelEnd,
            candidatesStart = candidatesStart,
            candidatesEnd = candidatesEnd,
            textBeforeCursor = beforeSample,
            expectedDisplayComposing = lastDisplayedComposing
        )

        if (composingAction == ComposingSyncHelper.SelectionComposingAction.FINISH_AND_CLEAR) {
            try {
                ic.finishComposingText()
            } catch (_: Throwable) {
            }
            clearLocalComposingState()
            val rawBeforeCursor = try {
                ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
            } catch (_: Throwable) {
                ""
            }
            updateShortcutExpansionStateForCursor(rawBeforeCursor)
            updateAutoCorrectionStateForCursor(rawBeforeCursor)
            resetRecentContext(rawBeforeCursor)
            previousWord = ComposingSyncHelper.extractCursorWordContext(rawBeforeCursor, "").previousWord
            refreshSuggestions(immediate = true)
        } else if (!hasLocalComposing && (newSelStart != oldSelStart || newSelEnd != oldSelEnd)) {
            val rawBeforeCursor = try {
                ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
            } catch (_: Throwable) {
                ""
            }
            updateShortcutExpansionStateForCursor(rawBeforeCursor)
            updateAutoCorrectionStateForCursor(rawBeforeCursor)
            resetRecentContext(rawBeforeCursor)
            previousWord = ComposingSyncHelper.extractCursorWordContext(rawBeforeCursor, "").previousWord
            refreshSuggestions(immediate = true)
        }

        // 2. Detect host app clearing the input field (e.g., user tapped Send inside WhatsApp/Telegram)
        if ((oldSelStart > 0 || oldSelEnd > 0) && newSelStart == 0 && newSelEnd == 0) {
            val before = try { ic.getTextBeforeCursor(1, 0) } catch (_: Throwable) { null }
            val after = try { ic.getTextAfterCursor(1, 0) } catch (_: Throwable) { null }
            if (before.isNullOrEmpty() && after.isNullOrEmpty()) {
                clearLocalComposingState()
                lastShortcutExpansion = null
                lastAutoCorrection = null
                suppressedAutoCorrectWord = null
                sessionRejectedAutoCorrectWords.clear()
                resetRecentContext("")
                previousWord = ""
                translateClearTokenState.intValue += 1
            }
        }
    }

    private fun updateShortcutExpansionStateForCursor(rawBeforeCursor: String) {
        val pending = lastShortcutExpansion ?: return
        val stillAtEnd = ComposingSyncHelper.computeShortcutBackspaceDeleteLength(
            textBeforeCursor = rawBeforeCursor,
            lastInsertedText = pending.insertedText,
            lastExpansionCore = pending.expansionCore
        ) > 0
        if (!stillAtEnd) {
            lastShortcutExpansion = null
        }
    }

    private fun updateAutoCorrectionStateForCursor(rawBeforeCursor: String) {
        val pending = lastAutoCorrection ?: return
        val stillAtEnd = ComposingSyncHelper.computeAutoCorrectUndoDeleteLength(
            textBeforeCursor = rawBeforeCursor,
            correctedDisplay = pending.correctedDisplay,
            separator = pending.separator
        ) > 0
        if (!stillAtEnd) {
            lastAutoCorrection = null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        SmartReplyScanFlashOverlay.dismiss()
        flushPendingDeletedUndoPersist()
        clipboardManager?.removePrimaryClipChangedListener(clipListener)
        feedbackExecutor.shutdownNow()
        cachedInputView?.let {
            try { it.disposeComposition() } catch (_: Throwable) {}
        }
        cachedInputView = null
        if (::voiceController.isInitialized) {
            voiceController.release()
        }
        if (::soundPlayer.isInitialized) {
            soundPlayer.release()
        }
        runCatching { aiProofreadEngine.close() }
        moveLifecycleTo(Lifecycle.State.DESTROYED)
        store.clear()
        serviceScope.cancel()
    }

    private fun markPendingFreshDeletionSession() {
        if (!deletedWordsStack.isEmpty) {
            pendingFreshDeletionSession = true
        }
    }

    private fun prepareForNewDeletionIfNeeded() {
        if (pendingFreshDeletionSession) {
            deletedWordsStack.clear()
            pendingFreshDeletionSession = false
        }
    }

    private fun persistDeletedUndoStack(immediate: Boolean = false) {
        deletedUndoCountState.value = deletedWordsStack.size
        val snapshot = deletedWordsStack.exportChunks()
        persistUndoJob?.cancel()
        persistUndoJob = serviceScope.launch(Dispatchers.IO) {
            if (!immediate) {
                delay(350L)
            }
            repository.setSavedDeletedUndoChunks(snapshot)
        }
    }

    private fun flushPendingDeletedUndoPersist() {
        if (persistUndoJob?.isActive == true) {
            persistDeletedUndoStack(immediate = true)
        }
    }

    private fun formatDisplayComposing(raw: String): String {
        return if (!isPasswordField && latestSettings.fancyFontStyle != FancyFontStyle.OFF) {
            FancyFontTransformer.transformText(raw, latestSettings.fancyFontStyle)
        } else {
            raw
        }
    }

    private fun ensureComposingAlignedWithCursor(
        ic: android.view.inputmethod.InputConnection,
        forceCheck: Boolean = false
    ) {
        if (composingWord.isEmpty() || lastDisplayedComposing.isEmpty()) return
        // During rapid continuous typing, onUpdateSelection already catches cursor jumps immediately.
        // Skip redundant synchronous Binder IPC when the previous composing edit was < 250ms ago.
        if (!forceCheck && lastComposingMutationMs > 0L) {
            val elapsed = SystemClock.uptimeMillis() - lastComposingMutationMs
            if (elapsed in 0L until 250L) return
        }
        val before = try {
            ic.getTextBeforeCursor(lastDisplayedComposing.length, 0)
        } catch (_: Throwable) {
            null
        }
        if (ComposingSyncHelper.isComposingDesyncedBeforeEdit(lastDisplayedComposing, before)) {
            try {
                ic.finishComposingText()
            } catch (_: Throwable) {
            }
            clearLocalComposingState()
            resetRecentContext(null)
        }
    }

    private fun invalidateProofreadSessionIfActive() {
        if (activeProofreadSession != null || aiProofreadUiState.value.hasActiveProofread) {
            aiProofreadPrefetchJob?.cancel()
            activeProofreadSession = null
            aiProofreadUiState.value = AiProofreadUiState(selectedDialect = latestSettings.aiProofreadDialect)
        }
    }

    private fun handleTextCommit(text: String) {
        performFeedback(SoundKeyKind.NORMAL)
        invalidateProofreadSessionIfActive()
        markPendingFreshDeletionSession()
        lastShortcutExpansion = null
        lastAutoCorrection = null
        val ic = currentInputConnection ?: return

        if (isPasswordField) {
            ic.commitText(text, 1)
            return
        }

        ensureComposingAlignedWithCursor(ic, forceCheck = false)

        val nowTapMs = SystemClock.uptimeMillis()
        lastInterKeyDeltaMs = if (lastKeyTapUptimeMs > 0L) {
            (nowTapMs - lastKeyTapUptimeMs).coerceAtLeast(1L)
        } else {
            Long.MAX_VALUE
        }
        lastKeyTapUptimeMs = nowTapMs

        val isWordChar = text.length == 1 && (text[0].isLetter() || text[0] in '\u064B'..'\u065F')
        if (isWordChar) {
            composingWord.append(text)
            val displayComposing = formatDisplayComposing(composingWord.toString())
            lastDisplayedComposing = displayComposing
            lastComposingMutationMs = nowTapMs
            ic.setComposingText(displayComposing, 1)
            refreshSuggestions(immediate = false)
        } else {
            val decorated = if (latestSettings.fancyFontStyle != FancyFontStyle.OFF) {
                FancyFontTransformer.transformText(text, latestSettings.fancyFontStyle)
            } else text
            val isAutoCorrectPunct = text in listOf(".", "،", "؟", "!", ",", "?")
            val autoCorrected = commitComposingBuffer(
                applyAutoCorrect = isAutoCorrectPunct,
                trailingSeparator = decorated
            )
            ic.commitText(decorated, 1)
            appendToRecentContext(decorated)
            lastAutoCorrection = autoCorrected
            refreshSuggestions(immediate = true)
        }
    }

    private fun handleSpace() {
        performFeedback(SoundKeyKind.SPACE)
        invalidateProofreadSessionIfActive()
        markPendingFreshDeletionSession()
        val ic = currentInputConnection ?: return
        if (isPasswordField) {
            lastShortcutExpansion = null
            lastAutoCorrection = null
            ic.commitText(" ", 1)
            return
        }
        if (tryExpandShortcutBeforeCursor(ic, appendSpace = true) != null) {
            lastAutoCorrection = null
            refreshSuggestions(immediate = true)
            return
        }
        lastShortcutExpansion = null
        val autoCorrected = commitComposingBuffer(
            applyAutoCorrect = true,
            trailingSeparator = " "
        )
        ic.commitText(" ", 1)
        appendToRecentContext(" ")
        lastAutoCorrection = autoCorrected
        refreshSuggestions(immediate = true)
    }

    private fun tryExpandShortcutBeforeCursor(
        ic: android.view.inputmethod.InputConnection,
        appendSpace: Boolean
    ): LastShortcutExpansion? {
        val settingsSnap = latestSettings
        if (isPasswordField || !settingsSnap.shortcutsEnabled || !settingsSnap.shortcutsAutoExpandOnSpaceOrEnter) {
            return null
        }
        if (settingsSnap.textShortcuts.isEmpty()) return null

        val composingSnap = composingWord.toString()
        val effectiveBefore = if (recentContextSynced) {
            recentContextBuffer.toString() + composingSnap
        } else {
            val rawBefore = ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
            val committedPrefix = if (lastDisplayedComposing.isNotEmpty() && rawBefore.endsWith(lastDisplayedComposing)) {
                rawBefore.dropLast(lastDisplayedComposing.length)
            } else {
                rawBefore
            }
            resetRecentContext(committedPrefix)
            if (composingSnap.isNotEmpty() && !rawBefore.endsWith(composingSnap)) {
                committedPrefix + composingSnap
            } else {
                rawBefore
            }
        }
        val match = TextShortcutEngine.findExactMatch(effectiveBefore, settingsSnap.textShortcuts)
            ?: return null

        val hadComposing = composingWord.isNotEmpty()
        val composingLen = composingSnap.length
        clearLocalComposingState()
        val expanded = if (settingsSnap.fancyFontStyle != FancyFontStyle.OFF) {
            FancyFontTransformer.transformText(match.shortcut.expansion, settingsSnap.fancyFontStyle)
        } else {
            match.shortcut.expansion
        }
        val committedText = if (appendSpace) "$expanded " else expanded
        ic.beginBatchEdit()
        try {
            if (hadComposing) {
                ic.finishComposingText()
            }
            ic.deleteSurroundingText(match.matchedLength, 0)
            ic.commitText(committedText, 1)
        } finally {
            ic.endBatchEdit()
        }
        val committedDeleted = (match.matchedLength - composingLen).coerceAtLeast(0)
        trimRecentContextEnd(committedDeleted)
        appendToRecentContext(if (appendSpace) "${match.shortcut.expansion} " else match.shortcut.expansion)
        previousWord = match.shortcut.expansion.trim().substringAfterLast(' ')
        val expansionRecord = LastShortcutExpansion(
            insertedText = committedText,
            expansionCore = expanded
        )
        lastShortcutExpansion = expansionRecord
        return expansionRecord
    }

    private fun handleBackspace(playSound: Boolean) {
        // Sound + haptic fires ONLY on initial press down (playSound = true), never on continuous repeat ticks!
        if (playSound) {
            performFeedback(SoundKeyKind.DELETE)
        }
        invalidateProofreadSessionIfActive()
        val ic = currentInputConnection ?: return
        ensureComposingAlignedWithCursor(ic, forceCheck = playSound)
        if (composingWord.isNotEmpty()) {
            lastShortcutExpansion = null
            lastAutoCorrection = null
            val deleteCount = TextDeletionHelper.trailingGraphemeLength(composingWord)
                .coerceAtMost(composingWord.length)
            val removed = composingWord.substring(composingWord.length - deleteCount)
            composingWord.delete(composingWord.length - deleteCount, composingWord.length)
            if (composingWord.isNotEmpty()) {
                val displayComposing = formatDisplayComposing(composingWord.toString())
                lastDisplayedComposing = displayComposing
                lastComposingMutationMs = SystemClock.uptimeMillis()
                ic.setComposingText(displayComposing, 1)
            } else {
                lastDisplayedComposing = ""
                lastComposingMutationMs = 0L
                ic.commitText("", 1)
            }
            if (!isPasswordField && removed.isNotEmpty()) {
                prepareForNewDeletionIfNeeded()
                deletedWordsStack.recordDeletedChar(removed)
                persistDeletedUndoStack()
            }
            refreshSuggestions(immediate = false)
        } else {
            val selected = if (playSound) ic.getSelectedText(0)?.toString() else null
            if (!selected.isNullOrEmpty()) {
                lastShortcutExpansion = null
                lastAutoCorrection = null
                ic.commitText("", 1)
                resetRecentContext(null)
                if (!isPasswordField) {
                    prepareForNewDeletionIfNeeded()
                    deletedWordsStack.recordDeletedAll(selected)
                    persistDeletedUndoStack()
                }
                val before = ic.getTextBeforeCursor(60, 0)?.toString().orEmpty()
                resetRecentContext(before)
                previousWord = ComposingSyncHelper.extractCursorWordContext(before, "").previousWord
            } else {
                val pendingAutoCorrect = if (playSound) lastAutoCorrection else null
                lastAutoCorrection = null
                val pendingShortcut = lastShortcutExpansion
                lastShortcutExpansion = null
                val readLen = maxOf(
                    64,
                    if (pendingShortcut != null) pendingShortcut.insertedText.length + 16 else 0,
                    if (pendingAutoCorrect != null) {
                        pendingAutoCorrect.correctedDisplay.length + pendingAutoCorrect.separator.length + 16
                    } else 0
                )
                // Single IPC read for autocorrect undo, shortcut detection, grapheme detection & previousWord update
                val beforeCursor = ic.getTextBeforeCursor(readLen, 0)?.toString().orEmpty()
                val autoCorrectUndoLen = if (pendingAutoCorrect != null) {
                    ComposingSyncHelper.computeAutoCorrectUndoDeleteLength(
                        textBeforeCursor = beforeCursor,
                        correctedDisplay = pendingAutoCorrect.correctedDisplay,
                        separator = pendingAutoCorrect.separator
                    )
                } else {
                    0
                }
                val shortcutDeleteLen = if (autoCorrectUndoLen == 0 && pendingShortcut != null) {
                    ComposingSyncHelper.computeShortcutBackspaceDeleteLength(
                        textBeforeCursor = beforeCursor,
                        lastInsertedText = pendingShortcut.insertedText,
                        lastExpansionCore = pendingShortcut.expansionCore
                    )
                } else {
                    0
                }
                if (autoCorrectUndoLen > 0 && pendingAutoCorrect != null) {
                    ic.beginBatchEdit()
                    try {
                        ic.deleteSurroundingText(autoCorrectUndoLen, 0)
                        composingWord.setLength(0)
                        composingWord.append(pendingAutoCorrect.originalWord)
                        lastDisplayedComposing = pendingAutoCorrect.originalDisplay
                        lastComposingMutationMs = SystemClock.uptimeMillis()
                        ic.setComposingText(pendingAutoCorrect.originalDisplay, 1)
                    } finally {
                        ic.endBatchEdit()
                    }
                    val normOriginal = ArabicNormalizer.normalize(pendingAutoCorrect.originalWord)
                    suppressedAutoCorrectWord = normOriginal
                    if (normOriginal.isNotEmpty()) {
                        sessionRejectedAutoCorrectWords.add(normOriginal)
                    }
                    val remaining = beforeCursor.substring(0, beforeCursor.length - autoCorrectUndoLen)
                    resetRecentContext(remaining)
                    previousWord = pendingAutoCorrect.previousWordBeforeCorrection
                    refreshSuggestions(immediate = true)
                    return
                } else if (shortcutDeleteLen > 0) {
                    val removed = beforeCursor.substring(beforeCursor.length - shortcutDeleteLen)
                    ic.deleteSurroundingText(shortcutDeleteLen, 0)
                    val remaining = beforeCursor.substring(0, beforeCursor.length - shortcutDeleteLen)
                    resetRecentContext(remaining)
                    previousWord = ComposingSyncHelper.extractCursorWordContext(remaining, "").previousWord
                    if (!isPasswordField && removed.isNotEmpty()) {
                        prepareForNewDeletionIfNeeded()
                        deletedWordsStack.recordDeletedWord(removed)
                        persistDeletedUndoStack()
                    }
                } else if (beforeCursor.isEmpty()) {
                    ic.deleteSurroundingText(1, 0)
                    resetRecentContext("")
                    previousWord = ""
                } else {
                    val deleteCount = TextDeletionHelper.trailingGraphemeLength(beforeCursor)
                        .coerceIn(1, beforeCursor.length)
                    val removed = beforeCursor.substring(beforeCursor.length - deleteCount)
                    ic.deleteSurroundingText(deleteCount, 0)
                    val remaining = beforeCursor.substring(0, beforeCursor.length - deleteCount)
                    resetRecentContext(remaining)
                    previousWord = ComposingSyncHelper.extractCursorWordContext(remaining, "").previousWord
                    if (!isPasswordField && removed.isNotEmpty()) {
                        prepareForNewDeletionIfNeeded()
                        deletedWordsStack.recordDeletedChar(removed)
                        persistDeletedUndoStack()
                    }
                }
            }
            refreshSuggestions(immediate = false)
        }
    }

    private fun handleDeleteSingleCharCaptured(): String? {
        val ic = currentInputConnection ?: return null
        ensureComposingAlignedWithCursor(ic, forceCheck = false)
        if (composingWord.isNotEmpty()) {
            performFeedback(SoundKeyKind.DELETE)
            val deleteCount = TextDeletionHelper.trailingGraphemeLength(composingWord)
                .coerceAtMost(composingWord.length)
            val removed = composingWord.substring(composingWord.length - deleteCount)
            composingWord.delete(composingWord.length - deleteCount, composingWord.length)
            if (composingWord.isNotEmpty()) {
                val displayComposing = formatDisplayComposing(composingWord.toString())
                lastDisplayedComposing = displayComposing
                lastComposingMutationMs = SystemClock.uptimeMillis()
                ic.setComposingText(displayComposing, 1)
            } else {
                lastDisplayedComposing = ""
                lastComposingMutationMs = 0L
                ic.commitText("", 1)
            }
            if (!isPasswordField && removed.isNotEmpty()) {
                prepareForNewDeletionIfNeeded()
                deletedWordsStack.recordDeletedChar(removed)
                persistDeletedUndoStack()
            }
            refreshSuggestions(immediate = false)
            return removed.ifEmpty { null }
        }
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrEmpty()) {
            performFeedback(SoundKeyKind.DELETE)
            ic.commitText("", 1)
            resetRecentContext(null)
            if (!isPasswordField) {
                prepareForNewDeletionIfNeeded()
                deletedWordsStack.recordDeletedAll(selected)
                persistDeletedUndoStack()
            }
            refreshSuggestions(immediate = false)
            return selected
        }
        val beforeCursor = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        if (beforeCursor.isEmpty()) return null
        val deleteCount = TextDeletionHelper.trailingGraphemeLength(beforeCursor)
            .coerceIn(1, beforeCursor.length)
        val removed = beforeCursor.substring(beforeCursor.length - deleteCount)
        performFeedback(SoundKeyKind.DELETE)
        ic.deleteSurroundingText(deleteCount, 0)
        if (!isPasswordField && removed.isNotEmpty()) {
            prepareForNewDeletionIfNeeded()
            deletedWordsStack.recordDeletedChar(removed)
            persistDeletedUndoStack()
        }
        val remaining = beforeCursor.substring(0, beforeCursor.length - deleteCount)
        resetRecentContext(remaining)
        previousWord = remaining.trim().substringAfterLast(' ').substringAfterLast('\n').trim()
        refreshSuggestions(immediate = false)
        return removed.ifEmpty { null }
    }

    private fun handleDeletePreviousWord(): String? {
        val ic = currentInputConnection ?: return null
        ensureComposingAlignedWithCursor(ic, forceCheck = true)
        if (composingWord.isNotEmpty()) {
            performFeedback(SoundKeyKind.DELETE)
            val deleted = composingWord.toString()
            clearLocalComposingState()
            ic.commitText("", 1)
            if (!isPasswordField && deleted.isNotEmpty()) {
                prepareForNewDeletionIfNeeded()
                deletedWordsStack.recordDeletedWord(deleted)
                persistDeletedUndoStack()
            }
            refreshSuggestions(immediate = true)
            return deleted
        }
        val selected = ic.getSelectedText(0)?.toString()
        val remainingBefore: String
        val deletedChunk: String? = if (!selected.isNullOrEmpty()) {
            performFeedback(SoundKeyKind.DELETE)
            ic.commitText("", 1)
            remainingBefore = ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
            selected
        } else {
            val beforeCursor = ic.getTextBeforeCursor(200, 0)?.toString()
            if (!beforeCursor.isNullOrEmpty()) {
                val deleteCount = TextDeletionHelper.trailingWordLength(beforeCursor)
                    .coerceIn(1, beforeCursor.length)
                val removed = beforeCursor.substring(beforeCursor.length - deleteCount)
                performFeedback(SoundKeyKind.DELETE)
                ic.deleteSurroundingText(deleteCount, 0)
                remainingBefore = beforeCursor.substring(0, beforeCursor.length - deleteCount)
                removed
            } else {
                remainingBefore = ""
                null
            }
        }
        if (!isPasswordField && !deletedChunk.isNullOrEmpty()) {
            prepareForNewDeletionIfNeeded()
            deletedWordsStack.recordDeletedWord(deletedChunk)
            persistDeletedUndoStack()
        }
        resetRecentContext(remainingBefore)
        previousWord = remainingBefore.trim().substringAfterLast(' ').substringAfterLast('\n').trim()
        refreshSuggestions(immediate = true)
        return deletedChunk
    }

    private fun handleDeleteAllBeforeCursor(): Int {
        val ic = currentInputConnection ?: return 0
        ensureComposingAlignedWithCursor(ic, forceCheck = true)
        var composingCaptured = ""
        if (composingWord.isNotEmpty()) {
            composingCaptured = composingWord.toString()
            clearLocalComposingState()
            ic.commitText("", 1)
        }
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotEmpty()) {
            ic.commitText("", 1)
        }
        val beforeCursor = ic.getTextBeforeCursor(4000, 0)?.toString().orEmpty()
        val afterCursor = ic.getTextAfterCursor(4000, 0)?.toString().orEmpty()
        if (beforeCursor.isNotEmpty() || afterCursor.isNotEmpty()) {
            ic.deleteSurroundingText(beforeCursor.length, afterCursor.length)
        }
        var totalDeleted = beforeCursor + selected + composingCaptured + afterCursor
        if (totalDeleted.isEmpty()) {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString().orEmpty()
            if (extracted.isNotEmpty()) {
                ic.performContextMenuAction(android.R.id.selectAll)
                ic.commitText("", 1)
                totalDeleted = extracted
            }
        }
        if (totalDeleted.isEmpty()) return 0

        performFeedback(SoundKeyKind.DELETE)
        val wordCount = if (!isPasswordField) {
            prepareForNewDeletionIfNeeded()
            val added = deletedWordsStack.recordDeletedAll(totalDeleted)
            persistDeletedUndoStack()
            added
        } else {
            SmartDeletedWordsStack.splitIntoWordChunks(totalDeleted).size
        }
        resetRecentContext("")
        previousWord = ""
        refreshSuggestions(immediate = true)
        return wordCount
    }

    private fun handleRestoreDeletedWord(): String? {
        if (isPasswordField) return null
        val ic = currentInputConnection ?: return null
        val restored = deletedWordsStack.popWord() ?: return null
        persistDeletedUndoStack()
        performFeedback(SoundKeyKind.NORMAL)
        commitComposingBuffer(applyAutoCorrect = false)
        ic.commitText(restored, 1)
        appendToRecentContext(restored)
        val before = ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        resetRecentContext(before)
        previousWord = before.trim().substringAfterLast(' ').substringAfterLast('\n').trim()
        refreshSuggestions(immediate = true)
        return restored
    }

    private fun handleRestoreDeletedChar(): String? {
        if (isPasswordField) return null
        val ic = currentInputConnection ?: return null
        val restored = deletedWordsStack.popChar() ?: return null
        persistDeletedUndoStack()
        performFeedback(SoundKeyKind.NORMAL)
        commitComposingBuffer(applyAutoCorrect = false)
        ic.commitText(restored, 1)
        appendToRecentContext(restored)
        val before = ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        resetRecentContext(before)
        previousWord = before.trim().substringAfterLast(' ').substringAfterLast('\n').trim()
        refreshSuggestions(immediate = true)
        return restored
    }

    private fun handleRestoreAllDeletedWords(): Int {
        if (isPasswordField) return 0
        val ic = currentInputConnection ?: return 0
        val (restoredText, count) = deletedWordsStack.popAll()
        persistDeletedUndoStack()
        if (count == 0 || restoredText.isEmpty()) return 0
        performFeedback(SoundKeyKind.NORMAL)
        commitComposingBuffer(applyAutoCorrect = false)
        ic.commitText(restoredText, 1)
        val before = ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        resetRecentContext(before)
        previousWord = before.trim().substringAfterLast(' ').substringAfterLast('\n').trim()
        refreshSuggestions(immediate = true)
        return count
    }

    private fun sendEnterKeyEvents(ic: android.view.inputmethod.InputConnection) {
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    }

    private fun handleEnter(overrideAction: EnterQuickAction? = null) {
        performFeedback(SoundKeyKind.NORMAL)
        invalidateProofreadSessionIfActive()
        val ic = currentInputConnection ?: return
        currentInputEditorInfo?.let { latestInfo ->
            val fresh = ImeEnterActionResolver.resolve(latestInfo)
            resolvedEnterAction = fresh
            currentImeOptions = fresh.effectiveAction
            imeActionLabelState.value = fresh.label
        }
        ensureComposingAlignedWithCursor(ic, forceCheck = true)
        val expandedShortcut = tryExpandShortcutBeforeCursor(ic, appendSpace = false)
        if (expandedShortcut == null) {
            lastShortcutExpansion = null
            commitComposingBuffer(applyAutoCorrect = false)
        }

        when (overrideAction) {
            EnterQuickAction.NEWLINE -> {
                // Explicitly insert a newline regardless of host field's Send/Action configuration
                ic.commitText("\n", 1)
                appendToRecentContext("\n")
                if (expandedShortcut != null) {
                    lastShortcutExpansion = LastShortcutExpansion(
                        insertedText = "${expandedShortcut.expansionCore}\n",
                        expansionCore = expandedShortcut.expansionCore
                    )
                }
            }
            EnterQuickAction.SEND -> {
                lastShortcutExpansion = null
                val targetAction = ImeEnterActionResolver.fallbackSendAction(resolvedEnterAction)
                val handled = ic.performEditorAction(targetAction)
                if (!handled && !sendDefaultEditorAction(false)) {
                    sendEnterKeyEvents(ic)
                }
                resetRecentContext(null)
            }
            null -> {
                if (resolvedEnterAction.isActionButton) {
                    lastShortcutExpansion = null
                    val handled = ic.performEditorAction(resolvedEnterAction.effectiveAction)
                    if (!handled && !sendDefaultEditorAction(false)) {
                        sendEnterKeyEvents(ic)
                    }
                    resetRecentContext(null)
                } else if (resolvedEnterAction.isMultiLine || resolvedEnterAction.noEnterAction) {
                    ic.commitText("\n", 1)
                    appendToRecentContext("\n")
                    if (expandedShortcut != null) {
                        lastShortcutExpansion = LastShortcutExpansion(
                            insertedText = "${expandedShortcut.expansionCore}\n",
                            expansionCore = expandedShortcut.expansionCore
                        )
                    }
                } else {
                    lastShortcutExpansion = null
                    sendEnterKeyEvents(ic)
                    resetRecentContext(null)
                }
            }
        }
        previousWord = ""
        translateClearTokenState.intValue += 1
        refreshSuggestions(immediate = true)
    }

    private fun acceptSuggestion(item: SuggestionItem) {
        performFeedback(SoundKeyKind.NORMAL)
        lastAutoCorrection = null
        val ic = currentInputConnection ?: return
        ensureComposingAlignedWithCursor(ic, forceCheck = true)
        val composingSnap = composingWord.toString()
        val displayedSnap = lastDisplayedComposing
        val rawBefore = try {
            ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        val rawAfter = try {
            ic.getTextAfterCursor(40, 0)?.toString().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (item.source == SuggestionSource.AI_SMART_REPLY) {
            applySmartReplyTextToEditor(
                replyText = item.text,
                title = item.badgeLabel
            )
            return
        }
        val isAiSuggestion = item.source == SuggestionSource.AI
        val isEmojiWordSuggestion = item.source == SuggestionSource.EMOJI_WORD
        val plan = ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = rawBefore,
            textAfterCursor = rawAfter,
            composingWord = composingSnap,
            lastDisplayedComposing = displayedSnap,
            replaceBeforeComposingChars = item.replaceBeforeComposingChars,
            preserveCurrentWord = isAiSuggestion
        )
        val outputText = if (!isPasswordField && latestSettings.fancyFontStyle != FancyFontStyle.OFF) {
            if (isEmojiWordSuggestion && item.baseWord.isNotBlank() && item.associatedEmoji.isNotBlank()) {
                "${FancyFontTransformer.transformText(item.baseWord, latestSettings.fancyFontStyle)} ${item.associatedEmoji}"
            } else {
                FancyFontTransformer.transformText(item.text, latestSettings.fancyFontStyle)
            }
        } else {
            item.text
        }
        val commitStr = buildString {
            if (plan.prependLeadingSpace) append(' ')
            append(outputText)
            if (plan.appendTrailingSpace) append(' ')
        }

        clearLocalComposingState()
        ic.beginBatchEdit()
        try {
            ic.finishComposingText()
            if (plan.deleteBefore > 0 || plan.deleteAfter > 0) {
                ic.deleteSurroundingText(plan.deleteBefore, plan.deleteAfter)
            }
            ic.commitText(commitStr, 1)
        } finally {
            ic.endBatchEdit()
        }

        val insertedPlain = buildString {
            if (plan.prependLeadingSpace) append(' ')
            append(item.text)
            if (plan.appendTrailingSpace) append(' ')
        }
        val updatedBefore = if (rawBefore.length >= plan.deleteBefore) {
            rawBefore.dropLast(plan.deleteBefore) + insertedPlain
        } else {
            insertedPlain
        }
        resetRecentContext(updatedBefore)
        lastShortcutExpansion = if (item.source == SuggestionSource.SHORTCUT) {
            LastShortcutExpansion(
                insertedText = commitStr,
                expansionCore = outputText
            )
        } else {
            null
        }
        markPendingFreshDeletionSession()
        if (isAiSuggestion && composingSnap.isNotEmpty()) {
            learnCommittedTokens(composingSnap)
        }
        if (isEmojiWordSuggestion && item.baseWord.isNotBlank()) {
            learnCommittedTokens(item.baseWord)
            if (!isPasswordField && !latestSettings.incognitoModeEnabled && item.associatedEmoji.isNotBlank()) {
                serviceScope.launch {
                    repository.recordWordEmojiUsage(item.baseWord, item.associatedEmoji)
                }
            }
        } else {
            learnCommittedTokens(item.text)
        }
        refreshSuggestions(immediate = true)
    }

    private fun commitComposingBuffer(
        applyAutoCorrect: Boolean,
        trailingSeparator: String = ""
    ): LastAutoCorrection? {
        val ic = currentInputConnection ?: return null
        ensureComposingAlignedWithCursor(ic, forceCheck = true)
        if (composingWord.isEmpty()) {
            clearLocalComposingState()
            return null
        }

        val raw = composingWord.toString()
        val normRaw = ArabicNormalizer.normalize(raw)
        val isSuppressed = normRaw.isNotEmpty() && (
            normRaw == suppressedAutoCorrectWord ||
                sessionRejectedAutoCorrectWords.contains(normRaw)
            )
        val afterCursor = if (applyAutoCorrect && !isPasswordField && !isSuppressed && latestSettings.autoCorrectEnabled) {
            try {
                ic.getTextAfterCursor(1, 0)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
        val allowAutoCorrect = applyAutoCorrect &&
            !isPasswordField &&
            !isSuppressed &&
            !ComposingSyncHelper.isMidWordEdit(afterCursor)

        val prevBeforeCommit = previousWord
        val finalWord = if (allowAutoCorrect) {
            predictionEngine.resolveAutoCorrect(
                typedWord = raw,
                language = latestSettings.activeLanguage,
                iraqiDialectEnabled = latestSettings.iraqiDialectEnabled,
                autoCorrectEnabled = latestSettings.autoCorrectEnabled,
                previousWord = prevBeforeCommit
            ) ?: raw
        } else raw

        val outputWord = formatDisplayComposing(finalWord)
        if (outputWord == lastDisplayedComposing && lastDisplayedComposing.isNotEmpty()) {
            ic.finishComposingText()
        } else {
            ic.commitText(outputWord, 1)
        }
        clearLocalComposingState()
        suppressedAutoCorrectWord = null
        appendToRecentContext(finalWord)
        learnCommittedTokens(finalWord)

        return if (allowAutoCorrect && finalWord != raw) {
            LastAutoCorrection(
                originalWord = raw,
                originalDisplay = formatDisplayComposing(raw),
                correctedDisplay = outputWord,
                separator = trailingSeparator,
                previousWordBeforeCorrection = prevBeforeCommit
            )
        } else {
            null
        }
    }

    private fun syncLearnedWordToCloud(entity: LearnedWordEntity?) {
        if (entity == null || latestSettings.incognitoModeEnabled) return
        val uid = safeCurrentUserId()
        if (uid.isNullOrBlank()) return
        serviceScope.launch(Dispatchers.IO) {
            safeCloudRepository()?.upsertLearnedWord(uid, entity)
        }
    }

    private fun learnCommittedTokens(committedText: String) {
        val tokens = committedText.trim().split(' ').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return
        val prevForChain = previousWord
        previousWord = tokens.last()
        if (!isPasswordField && !latestSettings.incognitoModeEnabled) {
            serviceScope.launch {
                var prev = prevForChain
                tokens.forEach { token ->
                    if (token.length >= 2) {
                        val saved = repository.learnWord(token, latestSettings.activeLanguage, prev)
                        syncLearnedWordToCloud(saved)
                    }
                    prev = token
                }
            }
        }
    }

    private fun insertEmoji(emoji: String) {
        performFeedback(SoundKeyKind.NORMAL)
        markPendingFreshDeletionSession()
        lastShortcutExpansion = null
        val ic = currentInputConnection ?: return
        val contextWord = composingWord.toString().trim().ifEmpty { previousWord.trim() }
        commitComposingBuffer(applyAutoCorrect = false)
        ic.commitText(emoji, 1)
        appendToRecentContext(emoji)
        if (!isPasswordField &&
            !latestSettings.incognitoModeEnabled &&
            contextWord.length >= 2 &&
            contextWord.any { it.isLetter() }
        ) {
            serviceScope.launch { repository.recordWordEmojiUsage(contextWord, emoji) }
        } else {
            serviceScope.launch { repository.recordRecentEmoji(emoji) }
        }
    }

    private fun insertRawText(text: String) {
        performFeedback(SoundKeyKind.NORMAL)
        markPendingFreshDeletionSession()
        lastShortcutExpansion = null
        val ic = currentInputConnection ?: return
        commitComposingBuffer(applyAutoCorrect = false)
        ic.commitText(text, 1)
        appendToRecentContext(text)
    }

    private fun replaceBeforeCursor(oldLen: Int, newText: String) {
        performFeedback(SoundKeyKind.NORMAL)
        lastShortcutExpansion = null
        val ic = currentInputConnection ?: return
        clearLocalComposingState()
        ic.beginBatchEdit()
        try {
            ic.finishComposingText()
            if (oldLen > 0) {
                ic.deleteSurroundingText(oldLen, 0)
            }
            ic.commitText(newText, 1)
        } finally {
            ic.endBatchEdit()
        }
        resetRecentContext(null)
    }

    private suspend fun translateWrittenWord(direction: TranslationDirection): String? {
        if (isPasswordField) return null
        val ic = currentInputConnection ?: return null
        val beforeCursor = ic.getTextBeforeCursor(160, 0)?.toString().orEmpty()
        val target = TranslationTextHelper.extractWrittenWord(composingWord.toString(), beforeCursor)
            ?: return "اكتب كلمة أولاً لترجمتها"

        val effectiveDir = TranslatorEngine.resolveEffectiveDirection(target.word, direction)
        val result = translatorEngine.translate(target.word, effectiveDir)
        val translated = result.translatedText.trim()
        if (translated.isBlank() || translated == target.word) {
            if (!translatorEngine.isModelReady.value) {
                translatorEngine.downloadOfflinePack()
                return "جارٍ تجهيز الترجمة الكاملة للكلمة..."
            }
            return "${target.word} → $translated"
        }

        performFeedback(SoundKeyKind.NORMAL)
        if (target.fromComposing) {
            clearLocalComposingState()
            ic.commitText(translated, 1)
        } else {
            clearLocalComposingState()
            ic.finishComposingText()
            if (target.deleteLengthBeforeCursor > 0) {
                ic.deleteSurroundingText(target.deleteLengthBeforeCursor, 0)
            }
            ic.commitText(translated + target.trailingSpace, 1)
        }
        refreshSuggestions()
        return "✓ ${target.word} ← $translated"
    }

    private fun applyLiveTranslation(oldLen: Int, newText: String) {
        if (isPasswordField) return
        lastShortcutExpansion = null
        val ic = currentInputConnection ?: return
        // Suppress asynchronous Binder onUpdateSelection callbacks triggered by this batch edit
        // so the live translation buffer is never falsely cleared mid-typing.
        liveTranslationIgnoreSelectionUntilMs = SystemClock.uptimeMillis() + 320L
        ic.beginBatchEdit()
        try {
            clearLocalComposingState()
            ic.finishComposingText()
            if (oldLen > 0) {
                val safeDeleteLen = if (lastLiveCommittedText.isNotEmpty() && lastLiveCommittedText.length == oldLen) {
                    val before = try {
                        ic.getTextBeforeCursor(oldLen, 0)?.toString().orEmpty()
                    } catch (_: Throwable) {
                        lastLiveCommittedText
                    }
                    if (before == lastLiveCommittedText) oldLen
                    else if (before.endsWith(lastLiveCommittedText)) lastLiveCommittedText.length
                    else minOf(oldLen, before.length)
                } else {
                    oldLen
                }
                if (safeDeleteLen > 0) {
                    ic.deleteSurroundingText(safeDeleteLen, 0)
                }
            }
            if (newText.isNotEmpty()) {
                ic.commitText(newText, 1)
            }
            lastLiveCommittedText = newText
            refreshSuggestions()
        } finally {
            ic.endBatchEdit()
            liveTranslationIgnoreSelectionUntilMs = SystemClock.uptimeMillis() + 320L
        }
    }

    private suspend fun translateAllInputText(direction: TranslationDirection): String? {
        if (isPasswordField) return null
        val ic = currentInputConnection ?: return null
        commitComposingBuffer(applyAutoCorrect = false)

        val before = ic.getTextBeforeCursor(4000, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(4000, 0)?.toString().orEmpty()
        val fullText = if (before.isNotEmpty() || after.isNotEmpty()) {
            before + after
        } else {
            ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString().orEmpty()
        }
        if (fullText.isBlank()) return "اكتب نصاً أولاً لترجمته"

        val effectiveDir = TranslatorEngine.resolveEffectiveDirection(fullText, direction)
        val result = translatorEngine.translate(fullText, effectiveDir)
        val translated = result.translatedText.trim()
        if (translated.isBlank() || translated.equals(fullText.trim(), ignoreCase = true)) {
            return if (!translatorEngine.isModelReady.value) {
                "تعذرت الترجمة حالياً — تحقق من الإنترنت أو نزّل حزمة الترجمة"
            } else {
                "النص مترجم بالفعل أو لا يحتاج ترجمة"
            }
        }

        performFeedback(SoundKeyKind.NORMAL)
        liveTranslationIgnoreSelectionUntilMs = SystemClock.uptimeMillis() + 320L
        lastLiveCommittedText = ""
        if (before.isNotEmpty() || after.isNotEmpty()) {
            ic.deleteSurroundingText(before.length, after.length)
        } else {
            ic.performContextMenuAction(android.R.id.selectAll)
        }
        ic.commitText(translated, 1)
        refreshSuggestions()
        return "✓ تمت ترجمة النص بالكامل"
    }

    private fun moveCursor(dx: Int, dy: Int) {
        performFeedback(SoundKeyKind.NORMAL)
        lastShortcutExpansion = null
        val ic = currentInputConnection ?: return
        commitComposingBuffer(applyAutoCorrect = false)
        val keyCode = when {
            dx < 0 -> KeyEvent.KEYCODE_DPAD_LEFT
            dx > 0 -> KeyEvent.KEYCODE_DPAD_RIGHT
            dy < 0 -> KeyEvent.KEYCODE_DPAD_UP
            dy > 0 -> KeyEvent.KEYCODE_DPAD_DOWN
            else -> return
        }
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        resetRecentContext(null)
    }

    private fun performEditorContextMenu(actionId: Int) {
        performFeedback(SoundKeyKind.NORMAL)
        lastShortcutExpansion = null
        val ic = currentInputConnection ?: return
        commitComposingBuffer(applyAutoCorrect = false)
        if (actionId == android.R.id.cut && !isPasswordField) {
            val selected = ic.getSelectedText(0)?.toString().orEmpty()
            if (selected.isNotEmpty()) {
                prepareForNewDeletionIfNeeded()
                deletedWordsStack.recordDeletedAll(selected)
                persistDeletedUndoStack()
            }
        }
        ic.performContextMenuAction(actionId)
        resetRecentContext(null)
    }

    private fun performPasteFromSystem() {
        performFeedback(SoundKeyKind.NORMAL)
        markPendingFreshDeletionSession()
        lastShortcutExpansion = null
        val ic = currentInputConnection ?: return
        commitComposingBuffer(applyAutoCorrect = false)
        val handled = ic.performContextMenuAction(android.R.id.paste)
        if (!handled) {
            val clipText = clipboardManager?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(this)
                ?.toString()
            if (!clipText.isNullOrEmpty()) {
                ic.commitText(clipText, 1)
            }
        }
        resetRecentContext(null)
    }

    private fun copyToSystemClipboard(text: String) {
        clipboardManager?.setPrimaryClip(ClipData.newPlainText("Mr. Keyboard", text))
    }

    private fun copyExistingTextToClipboard(): Boolean {
        if (isPasswordField) return false
        val ic = currentInputConnection ?: return false
        performFeedback(SoundKeyKind.NORMAL)
        commitComposingBuffer(applyAutoCorrect = false)

        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val textToCopy = if (selected.isNotEmpty()) {
            selected
        } else {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString().orEmpty()
            extracted.ifEmpty {
                val before = ic.getTextBeforeCursor(2000, 0)?.toString().orEmpty()
                val after = ic.getTextAfterCursor(2000, 0)?.toString().orEmpty()
                before + after
            }
        }
        if (textToCopy.isBlank()) return false

        copyToSystemClipboard(textToCopy)
        saveClipToRepositoryAndCloud(textToCopy)
        return true
    }

    private fun cutExistingTextToClipboard(): Boolean {
        if (isPasswordField) return false
        val ic = currentInputConnection ?: return false
        lastShortcutExpansion = null
        performFeedback(SoundKeyKind.NORMAL)
        commitComposingBuffer(applyAutoCorrect = false)

        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotEmpty()) {
            copyToSystemClipboard(selected)
            saveClipToRepositoryAndCloud(selected)
            prepareForNewDeletionIfNeeded()
            deletedWordsStack.recordDeletedAll(selected)
            persistDeletedUndoStack()
            ic.commitText("", 1)
            return true
        }

        val before = ic.getTextBeforeCursor(2000, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(2000, 0)?.toString().orEmpty()
        val full = before + after
        if (full.isBlank()) return false

        copyToSystemClipboard(full)
        saveClipToRepositoryAndCloud(full)
        prepareForNewDeletionIfNeeded()
        deletedWordsStack.recordDeletedAll(full)
        persistDeletedUndoStack()
        ic.deleteSurroundingText(before.length, after.length)
        return true
    }

    private fun saveClipToRepositoryAndCloud(text: String) {
        if (latestSettings.incognitoModeEnabled) return
        if (text.isBlank() || text.length > 4000) return
        serviceScope.launch {
            repository.saveClipText(text)
            val uid = safeCurrentUserId()
            if (!uid.isNullOrBlank()) {
                safeCloudRepository()?.upsertClipboardItem(uid, text, pinned = false, timestampMs = System.currentTimeMillis())
            }
        }
    }

    private fun showKeyboardPicker() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun openMicPermissionPrompt() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("request_mic_permission", true)
        }
        startActivity(intent)
    }

    private fun toggleLanguage() {
        val next = if (latestSettings.activeLanguage == KeyboardLanguage.ARABIC) {
            KeyboardLanguage.ENGLISH
        } else {
            KeyboardLanguage.ARABIC
        }
        selectLanguage(next)
    }

    private fun selectLanguage(language: KeyboardLanguage) {
        performFeedback(SoundKeyKind.SPACE)
        commitComposingBuffer(applyAutoCorrect = false)
        serviceScope.launch { repository.setLanguage(language) }
    }

    private fun refreshSuggestions(immediate: Boolean = true) {
        val settingsSnap = latestSettings
        val reqVersion = ++suggestionRequestVersion
        aiPredictionJob?.cancel()
        aiThinkingState.value = false

        if (isPasswordField || (!settingsSnap.predictionsEnabled && !settingsSnap.shortcutsEnabled)) {
            predictionJob?.cancel()
            suggestionsState.value = emptyList()
            aiStatusMessageState.value = null
            return
        }
        val composingSnap = composingWord.toString()
        val displayedSnap = lastDisplayedComposing
        val effectiveBeforeCursor = if (recentContextSynced) {
            recentContextBuffer.toString() + composingSnap
        } else {
            val rawBefore = try {
                currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
            } catch (_: Throwable) {
                ""
            }
            val committedPrefix = if (displayedSnap.isNotEmpty() && rawBefore.endsWith(displayedSnap)) {
                rawBefore.dropLast(displayedSnap.length)
            } else {
                rawBefore
            }
            resetRecentContext(committedPrefix)
            if (composingSnap.isNotEmpty() && !rawBefore.endsWith(composingSnap)) {
                committedPrefix + composingSnap
            } else {
                rawBefore
            }
        }
        val cursorCtx = ComposingSyncHelper.extractCursorWordContext(
            textBeforeCursor = effectiveBeforeCursor,
            composingWord = composingSnap,
            lastDisplayedComposing = displayedSnap
        )
        val currentWordSnap = cursorCtx.currentWord
        val previousWordSnap = cursorCtx.previousWord.ifEmpty { previousWord }
        if (activeSmartReplySession != null &&
            currentWordSnap.isEmpty() &&
            composingSnap.isEmpty() &&
            suggestionsState.value.any { it.source == SuggestionSource.AI_SMART_REPLY }
        ) {
            return
        }
        val interKeyDeltaSnap = lastInterKeyDeltaMs
        val perfMode = settingsSnap.performanceMode
        predictionJob?.cancel()
        predictionJob = serviceScope.launch(Dispatchers.Default) {
            if (!immediate) {
                val debounceMs = DevicePerformanceProfile.predictionDebounceMs(
                    mode = perfMode,
                    interKeyDeltaMs = interKeyDeltaSnap
                )
                delay(debounceMs)
            }
            val shortcutSuggestion = if (settingsSnap.shortcutsEnabled && settingsSnap.textShortcuts.isNotEmpty()) {
                TextShortcutEngine.findLiveSuggestion(
                    textBeforeCursor = effectiveBeforeCursor,
                    composingWord = currentWordSnap,
                    shortcuts = settingsSnap.textShortcuts
                )
            } else {
                null
            }
            val computed = if (settingsSnap.predictionsEnabled) {
                predictionEngine.getSuggestions(
                    currentWord = currentWordSnap,
                    previousWord = previousWordSnap,
                    language = settingsSnap.activeLanguage,
                    iraqiDialectEnabled = settingsSnap.iraqiDialectEnabled,
                    predictionsEnabled = settingsSnap.predictionsEnabled,
                    autoCorrectEnabled = settingsSnap.autoCorrectEnabled,
                    recentContext = effectiveBeforeCursor
                )
            } else {
                emptyList()
            }
            val skipEmojiBurst = !immediate && DevicePerformanceProfile.shouldSkipEmojiScanOnRapidChar(
                mode = perfMode,
                interKeyDeltaMs = interKeyDeltaSnap,
                currentWordLength = currentWordSnap.length
            )
            val emojiWordPairs = if (!skipEmojiBurst && settingsSnap.predictionsEnabled && !settingsSnap.disableEmojiSuggestions) {
                SmartEmojiSuggestionEngine.suggestWordWithEmojis(
                    currentWord = currentWordSnap,
                    previousWord = previousWordSnap,
                    recentContext = effectiveBeforeCursor,
                    localSuggestions = computed,
                    recentEmojis = settingsSnap.recentEmojis,
                    emojiUsageCounts = settingsSnap.emojiUsageCounts,
                    wordEmojiUsage = settingsSnap.wordEmojiUsage,
                    emojiSkinTones = settingsSnap.emojiSkinTones,
                    hiddenNormalized = settingsSnap.hiddenSuggestions,
                    maxPairs = 2
                )
            } else {
                emptyList()
            }
            val baseLocal = if (shortcutSuggestion != null) {
                listOf(shortcutSuggestion) + computed.filterNot { it.text == shortcutSuggestion.text }
            } else {
                computed
            }
            val localMerged = if (emojiWordPairs.isEmpty()) {
                baseLocal
            } else {
                SmartEmojiSuggestionEngine.mergeEmojiPairsAtFront(
                    emojiWordSuggestions = emojiWordPairs,
                    otherSuggestions = baseLocal
                )
            }
            if (reqVersion == suggestionRequestVersion) {
                suggestionsState.value = localMerged
            }
        }

        // Schedule Google-Search-style context-understanding AI suggestions only after a genuine typing pause
        val trimmedContext = effectiveBeforeCursor.trim()
        val aiContextKey = "${settingsSnap.activeLanguage.code}|${settingsSnap.iraqiDialectEnabled}|$trimmedContext"
        val canRunAi = !isPasswordField &&
            !settingsSnap.incognitoModeEnabled &&
            settingsSnap.predictionsEnabled &&
            settingsSnap.aiSuggestionsEnabled &&
            trimmedContext.length >= 3 &&
            aiContextKey != lastLiveAiContextKey

        if (canRunAi) {
            val aiPauseMs = DevicePerformanceProfile.aiSuggestionPauseMs(perfMode)
            aiPredictionJob = serviceScope.launch(Dispatchers.IO) {
                delay(aiPauseMs)
                if (reqVersion != suggestionRequestVersion) return@launch
                val fullBefore = withContext(Dispatchers.Main.immediate) {
                    if (isPasswordField) ""
                    else {
                        val raw = try {
                            currentInputConnection?.getTextBeforeCursor(200, 0)?.toString().orEmpty()
                        } catch (_: Throwable) {
                            ""
                        }
                        if (raw.isNotBlank()) raw else effectiveBeforeCursor
                    }
                }
                if (fullBefore.trim().length < 3 || reqVersion != suggestionRequestVersion) return@launch
                lastLiveAiContextKey = aiContextKey

                aiThinkingState.value = true
                try {
                    val aiResult = aiSuggestionEngine.suggestForContext(
                        textBeforeCursor = fullBefore,
                        currentWord = currentWordSnap,
                        language = settingsSnap.activeLanguage,
                        iraqiDialectEnabled = settingsSnap.iraqiDialectEnabled,
                        hiddenNormalized = settingsSnap.hiddenSuggestions,
                        deepMode = false
                    )
                    if (reqVersion != suggestionRequestVersion) return@launch
                    when (aiResult) {
                        is AiSuggestionResult.Success -> {
                            aiStatusMessageState.value = null
                            if (aiResult.suggestions.isNotEmpty()) {
                                suggestionsState.value = AiSuggestionEngine.mergeAiWithLocalSuggestions(
                                    localSuggestions = suggestionsState.value,
                                    aiSuggestions = aiResult.suggestions
                                )
                            }
                        }
                        is AiSuggestionResult.Error -> {
                            Log.w("MrKeyboardService", "Live AI suggestion error: ${aiResult.message}")
                        }
                    }
                } finally {
                    if (reqVersion == suggestionRequestVersion) {
                        aiThinkingState.value = false
                    }
                }
            }
        }
    }

    private fun showTemporaryAiStatus(message: String) {
        aiStatusClearJob?.cancel()
        aiStatusMessageState.value = message
        aiStatusClearJob = serviceScope.launch {
            delay(4500L)
            if (aiStatusMessageState.value == message) {
                aiStatusMessageState.value = null
            }
        }
    }

    private fun requestOnDemandAiSuggestions() {
        performFeedback(SoundKeyKind.NORMAL)
        val settingsSnap = latestSettings
        if (isPasswordField || settingsSnap.incognitoModeEnabled) {
            showTemporaryAiStatus("الذكاء الاصطناعي متوقف في وضع الخصوصية")
            return
        }
        if (!settingsSnap.aiSuggestionsEnabled || !settingsSnap.predictionsEnabled) {
            showTemporaryAiStatus("فعّل اقتراحات الذكاء الاصطناعي من الإعدادات")
            return
        }

        val ic = currentInputConnection
        val rawBefore = try {
            ic?.getTextBeforeCursor(240, 0)?.toString().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        val composingSnap = composingWord.toString()
        val displayedSnap = lastDisplayedComposing
        val effectiveBefore = rawBefore.ifBlank { recentContextBuffer.toString() + composingSnap }
        if (effectiveBefore.trim().isEmpty()) {
            showTemporaryAiStatus("اكتب بضع كلمات ليفهمها الذكاء الاصطناعي")
            return
        }

        val cursorCtx = ComposingSyncHelper.extractCursorWordContext(
            textBeforeCursor = effectiveBefore,
            composingWord = composingSnap,
            lastDisplayedComposing = displayedSnap
        )
        val reqVersion = ++suggestionRequestVersion
        aiPredictionJob?.cancel()
        aiStatusClearJob?.cancel()
        aiStatusMessageState.value = null
        aiThinkingState.value = true

        aiPredictionJob = serviceScope.launch(Dispatchers.IO) {
            try {
                val aiResult = aiSuggestionEngine.suggestForContext(
                    textBeforeCursor = effectiveBefore,
                    currentWord = cursorCtx.currentWord,
                    language = settingsSnap.activeLanguage,
                    iraqiDialectEnabled = settingsSnap.iraqiDialectEnabled,
                    hiddenNormalized = settingsSnap.hiddenSuggestions,
                    deepMode = true,
                    bypassCache = true
                )
                if (reqVersion != suggestionRequestVersion) return@launch
                when (aiResult) {
                    is AiSuggestionResult.Success -> {
                        if (aiResult.suggestions.isNotEmpty()) {
                            suggestionsState.value = AiSuggestionEngine.mergeAiWithLocalSuggestions(
                                localSuggestions = suggestionsState.value,
                                aiSuggestions = aiResult.suggestions
                            )
                        } else {
                            showTemporaryAiStatus("لا توجد اقتراحات إضافية لهذا السياق")
                        }
                    }
                    is AiSuggestionResult.Error -> {
                        showTemporaryAiStatus(aiResult.message)
                    }
                }
            } finally {
                if (reqVersion == suggestionRequestVersion) {
                    aiThinkingState.value = false
                }
            }
        }
    }

    private fun readAllEditorText(ic: android.view.inputmethod.InputConnection): String {
        return AiProofreadEditorHelper.readAllEditorText(
            ic = ic,
            fallbackRecentContext = recentContextBuffer.toString()
        )
    }

    private fun replaceAllEditorText(newText: String): Boolean {
        val ic = currentInputConnection ?: return false
        clearLocalComposingState()
        lastShortcutExpansion = null
        val nowMs = SystemClock.uptimeMillis()
        proofreadRestartGuardUntilMs = maxOf(proofreadRestartGuardUntilMs, nowMs + 2200L)
        liveTranslationIgnoreSelectionUntilMs = maxOf(liveTranslationIgnoreSelectionUntilMs, nowMs + 600L)
        val ok = AiProofreadEditorHelper.replaceAllEditorText(ic, newText)
        if (ok) {
            resetRecentContext(newText.takeLast(80))
            previousWord = ComposingSyncHelper.extractCursorWordContext(newText, "").previousWord
        } else {
            Log.w("MrKeyboardService", "replaceAllEditorText failed")
        }
        return ok
    }

    /**
     * Single tap on (Ai) key:
     * - First tap: immediately selects & proofreads the full editor text via Gemini (or offline pack).
     * - Second tap (when a proofread session is active): immediately reverts & restores original text.
     */
    private fun handleAiProofreadTap() {
        val session = activeProofreadSession
        if (session != null) {
            performFeedback(SoundKeyKind.NORMAL)
            aiProofreadJob?.cancel()
            aiProofreadPrefetchJob?.cancel()
            replaceAllEditorText(session.originalText)
            activeProofreadSession = null
            aiProofreadUiState.value = AiProofreadUiState(selectedDialect = latestSettings.aiProofreadDialect)
            showTemporaryAiStatus("↩ تم التراجع وإعادة النص الأصلي")
            refreshSuggestions(immediate = false)
            return
        }
        if (aiProofreadUiState.value.isProofreading) {
            showTemporaryAiStatus("جارٍ تصحيح النص بالذكاء الاصطناعي...")
            return
        }
        startAiProofreadSession()
    }

    /**
     * Long-press on (Ai) key AFTER proofreading:
     * - Opens the scrollable alternatives & 4-dialect chooser window.
     * (When NOT right after proofreading, the keyboard UI opens the 3-tool semicircular arc popup above Ai.)
     */
    private fun handleAiProofreadLongPress() {
        performFeedback(SoundKeyKind.NORMAL)
        val existingSession = activeProofreadSession
        if (existingSession == null) {
            return
        }
        val ic = currentInputConnection
        val currentFullText = if (ic != null) readAllEditorText(ic) else existingSession.appliedText
        if (currentFullText.isNotBlank() && currentFullText.trim() == existingSession.appliedText.trim()) {
            openAiProofreadAlternativesWindow(forceRefresh = false)
        } else {
            openAiProofreadAlternativesWindow(forceRefresh = false)
        }
    }

    private fun startAiProofreadSession() {
        performFeedback(SoundKeyKind.NORMAL)
        val settingsSnap = latestSettings
        if (isPasswordField) {
            showTemporaryAiStatus("التصحيح بالذكاء الاصطناعي متوقف في حقول كلمات المرور")
            return
        }
        if (aiProofreadJob?.isActive == true) {
            return
        }
        val ic = currentInputConnection ?: return
        commitComposingBuffer(applyAutoCorrect = false)

        val currentFullText = readAllEditorText(ic)
        if (currentFullText.isBlank()) {
            showTemporaryAiStatus("اكتب نصاً أولاً لتصحيحه بالذكاء الاصطناعي")
            return
        }

        // Cancel any competing background live-AI suggestion request so proofreading gets immediate priority
        aiPredictionJob?.cancel()
        aiProofreadPrefetchJob?.cancel()
        aiThinkingState.value = false

        // Guard against OEM/host onStartInput(restarting = true) ticks during proofreading.
        // Do NOT call selectAll here — on Samsung One UI, MIUI/HyperOS, ColorOS, and WebViews,
        // selectAll spawns an ActionMode toolbar that restarts input and cancels the AI job.
        proofreadRestartGuardUntilMs = SystemClock.uptimeMillis() + 3000L

        val selectedDialect = settingsSnap.aiProofreadDialect
        aiSmartReplyCaptureJob?.cancel()
        aiSmartReplyJob?.cancel()
        activeSmartReplySession = null
        activeProofreadSession = null
        aiProofreadUiState.value = AiProofreadUiState(
            mode = AiOverlayMode.PROOFREAD,
            isProofreading = true,
            hasActiveProofread = false,
            selectedDialect = selectedDialect,
            originalText = currentFullText
        )
        showTemporaryAiStatus("جارٍ التصحيح السريع (${selectedDialect.labelAr})...")

        aiProofreadJob = serviceScope.launch(Dispatchers.IO) {
            try {
                val result = aiProofreadEngine.proofreadFullText(
                    originalText = currentFullText,
                    language = settingsSnap.activeLanguage,
                    iraqiDialectEnabled = settingsSnap.iraqiDialectEnabled,
                    dialect = selectedDialect
                )
                withContext(Dispatchers.Main.immediate) {
                    when (result) {
                        is AiProofreadResult.Success -> {
                            val corrected = result.correctedText
                            val changed = corrected != currentFullText
                            val replacedOk = if (changed) replaceAllEditorText(corrected) else true
                            val newSession = AiProofreadSession(
                                originalText = currentFullText,
                                appliedText = corrected,
                                dialect = selectedDialect,
                                usedOfflinePack = result.usedOfflinePack,
                                tier = result.tier
                            )
                            activeProofreadSession = newSession
                            aiProofreadUiState.value = AiProofreadUiState(
                                isProofreading = false,
                                hasActiveProofread = true,
                                showAlternativesWindow = false,
                                selectedDialect = selectedDialect,
                                usedOfflinePack = result.usedOfflinePack,
                                tier = result.tier,
                                originalText = currentFullText,
                                appliedText = corrected
                            )
                            val modeTag = if (result.usedOfflinePack) "${result.tier.badgeAr} • " else ""
                            val statusText = when {
                                !replacedOk -> "تعذّر استبدال النص في هذا الحقل • اضغط مطوّلاً على Ai للبدائل"
                                !changed -> "✓ النص سليم ولا يحتاج تعديلاً ($modeTag${selectedDialect.shortLabelAr}) • ضغط مطوّل للبدائل"
                                else -> "✓ تم التصحيح ($modeTag${selectedDialect.shortLabelAr}) • نقرة للرجوع • ضغط مطوّل للبدائل واللهجات"
                            }
                            showTemporaryAiStatus(statusText)
                            prefetchAiProofreadAlternatives(
                                session = newSession,
                                language = settingsSnap.activeLanguage,
                                dialect = selectedDialect
                            )
                        }
                        is AiProofreadResult.Error -> {
                            aiProofreadUiState.value = AiProofreadUiState(selectedDialect = selectedDialect)
                            showTemporaryAiStatus(result.message)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MrKeyboardService", "Unexpected error during AI proofread", t)
                withContext(Dispatchers.Main.immediate) {
                    aiProofreadUiState.value = AiProofreadUiState(selectedDialect = selectedDialect)
                    showTemporaryAiStatus(t.localizedMessage ?: "تعذّر تصحيح النص بالذكاء الاصطناعي.")
                }
            }
        }
    }

    private fun prefetchAiProofreadAlternatives(
        session: AiProofreadSession,
        language: KeyboardLanguage,
        dialect: com.example.data.preferences.AiProofreadDialect
    ) {
        aiProofreadPrefetchJob?.cancel()
        aiProofreadPrefetchJob = serviceScope.launch(Dispatchers.IO) {
            try {
                val result = aiProofreadEngine.generateAlternatives(
                    originalText = session.originalText,
                    currentCorrection = session.appliedText,
                    language = language,
                    dialect = dialect,
                    silent = true
                )
                if (result is AiAlternativesResult.Success && result.alternatives.isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) {
                        val currentSession = activeProofreadSession
                        if (currentSession != null &&
                            currentSession.originalText == session.originalText &&
                            currentSession.appliedText == session.appliedText &&
                            currentSession.dialect == dialect
                        ) {
                            val updatedSession = currentSession.copy(
                                alternatives = result.alternatives,
                                usedOfflinePack = result.usedOfflinePack
                            )
                            activeProofreadSession = updatedSession
                            val ui = aiProofreadUiState.value
                            if (ui.showAlternativesWindow && ui.isLoadingAlternatives && ui.selectedDialect == dialect) {
                                aiProofreadUiState.value = ui.copy(
                                    isLoadingAlternatives = false,
                                    selectedDialect = dialect,
                                    usedOfflinePack = result.usedOfflinePack,
                                    alternatives = result.alternatives,
                                    alternativesError = null
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Silent background prefetch; explicit open will retry and surface any error.
            }
        }
    }

    private fun handleSelectAiProofreadDialect(dialect: com.example.data.preferences.AiProofreadDialect) {
        performFeedback(SoundKeyKind.NORMAL)
        // Always persist selected dialect permanently so the keyboard remembers it across sessions
        latestSettings = latestSettings.copy(aiProofreadDialect = dialect)
        serviceScope.launch(Dispatchers.IO) {
            repository.setAiProofreadDialect(dialect)
        }
        if (aiProofreadUiState.value.mode == AiOverlayMode.SMART_REPLY && activeSmartReplySession != null) {
            lastSmartReplyDialect = dialect
            regenerateSmartRepliesForDialect(dialect = dialect, forceRefresh = false)
            return
        }
        val session = activeProofreadSession
        if (session == null) {
            aiProofreadUiState.value = aiProofreadUiState.value.copy(selectedDialect = dialect)
            return
        }
        val updatedSession = session.copy(dialect = dialect, alternatives = emptyList())
        activeProofreadSession = updatedSession
        openAiProofreadAlternativesWindow(forceRefresh = false, dialectOverride = dialect)
    }

    private fun handleRetryAiAlternatives() {
        if (aiProofreadUiState.value.mode == AiOverlayMode.SMART_REPLY) {
            val smartSession = activeSmartReplySession
            if (smartSession != null) {
                regenerateSmartRepliesForDialect(
                    dialect = aiProofreadUiState.value.selectedDialect,
                    forceRefresh = true
                )
            } else {
                startAiSmartReplyScreenScan(openOverlayWhenDone = true)
            }
        } else {
            openAiProofreadAlternativesWindow(forceRefresh = true)
        }
    }

    private fun openAiProofreadAlternativesWindow(
        forceRefresh: Boolean,
        dialectOverride: com.example.data.preferences.AiProofreadDialect? = null
    ) {
        val session = activeProofreadSession ?: return
        val settingsSnap = latestSettings
        val targetDialect = dialectOverride ?: settingsSnap.aiProofreadDialect
        val dialectMatchesSession = session.dialect == targetDialect
        if (!forceRefresh && dialectMatchesSession && session.alternatives.size >= 2) {
            aiProofreadUiState.value = AiProofreadUiState(
                isProofreading = false,
                hasActiveProofread = true,
                showAlternativesWindow = true,
                isLoadingAlternatives = false,
                selectedDialect = targetDialect,
                usedOfflinePack = session.usedOfflinePack,
                alternatives = session.alternatives,
                appliedText = session.appliedText,
                originalText = session.originalText,
                alternativesError = null
            )
            return
        }

        // Cancel competing live suggestion requests before fetching alternatives
        aiPredictionJob?.cancel()
        aiThinkingState.value = false
        if (forceRefresh || !dialectMatchesSession) {
            aiProofreadPrefetchJob?.cancel()
        }

        aiProofreadJob?.cancel()
        aiProofreadUiState.value = AiProofreadUiState(
            isProofreading = false,
            hasActiveProofread = true,
            showAlternativesWindow = true,
            isLoadingAlternatives = true,
            selectedDialect = targetDialect,
            usedOfflinePack = session.usedOfflinePack,
            alternatives = if (forceRefresh || !dialectMatchesSession) emptyList() else session.alternatives,
            appliedText = session.appliedText,
            originalText = session.originalText,
            alternativesError = null
        )

        val inFlightPrefetch = if (!forceRefresh && dialectMatchesSession) aiProofreadPrefetchJob else null
        aiProofreadJob = serviceScope.launch(Dispatchers.IO) {
            try {
                // If background prefetch is already running for this exact dialect, wait for it
                if (inFlightPrefetch?.isActive == true) {
                    inFlightPrefetch.join()
                    val latestAfterPrefetch = withContext(Dispatchers.Main.immediate) { activeProofreadSession }
                    if (latestAfterPrefetch != null &&
                        latestAfterPrefetch.dialect == targetDialect &&
                        latestAfterPrefetch.alternatives.size >= 2
                    ) {
                        withContext(Dispatchers.Main.immediate) {
                            aiProofreadUiState.value = AiProofreadUiState(
                                isProofreading = false,
                                hasActiveProofread = true,
                                showAlternativesWindow = true,
                                isLoadingAlternatives = false,
                                selectedDialect = targetDialect,
                                usedOfflinePack = latestAfterPrefetch.usedOfflinePack,
                                alternatives = latestAfterPrefetch.alternatives,
                                appliedText = latestAfterPrefetch.appliedText,
                                originalText = latestAfterPrefetch.originalText,
                                alternativesError = null
                            )
                        }
                        return@launch
                    }
                }

                val result = aiProofreadEngine.generateAlternatives(
                    originalText = session.originalText,
                    currentCorrection = session.appliedText,
                    language = settingsSnap.activeLanguage,
                    dialect = targetDialect,
                    bypassCache = forceRefresh
                )
                withContext(Dispatchers.Main.immediate) {
                    val latestSession = activeProofreadSession ?: return@withContext
                    when (result) {
                        is AiAlternativesResult.Success -> {
                            val updatedSession = latestSession.copy(
                                dialect = targetDialect,
                                usedOfflinePack = result.usedOfflinePack,
                                alternatives = result.alternatives
                            )
                            activeProofreadSession = updatedSession
                            aiProofreadUiState.value = AiProofreadUiState(
                                isProofreading = false,
                                hasActiveProofread = true,
                                showAlternativesWindow = true,
                                isLoadingAlternatives = false,
                                selectedDialect = targetDialect,
                                usedOfflinePack = result.usedOfflinePack,
                                alternatives = result.alternatives,
                                appliedText = updatedSession.appliedText,
                                originalText = updatedSession.originalText,
                                alternativesError = null
                            )
                        }
                        is AiAlternativesResult.Error -> {
                            aiProofreadUiState.value = AiProofreadUiState(
                                isProofreading = false,
                                hasActiveProofread = true,
                                showAlternativesWindow = true,
                                isLoadingAlternatives = false,
                                selectedDialect = targetDialect,
                                usedOfflinePack = latestSession.usedOfflinePack,
                                alternatives = latestSession.alternatives,
                                appliedText = latestSession.appliedText,
                                originalText = latestSession.originalText,
                                alternativesError = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MrKeyboardService", "Unexpected error generating AI alternatives", t)
                withContext(Dispatchers.Main.immediate) {
                    val latestSession = activeProofreadSession ?: return@withContext
                    aiProofreadUiState.value = AiProofreadUiState(
                        isProofreading = false,
                        hasActiveProofread = true,
                        showAlternativesWindow = true,
                        isLoadingAlternatives = false,
                        selectedDialect = targetDialect,
                        usedOfflinePack = latestSession.usedOfflinePack,
                        alternatives = latestSession.alternatives,
                        appliedText = latestSession.appliedText,
                        originalText = latestSession.originalText,
                        alternativesError = t.localizedMessage ?: "تعذّر توليد اقتراحات التعديل."
                    )
                }
            }
        }
    }

    private fun handleSelectAiProofreadAlternative(alternative: AiProofreadAlternative) {
        if (aiProofreadUiState.value.mode == AiOverlayMode.SMART_REPLY && activeSmartReplySession != null) {
            performFeedback(SoundKeyKind.NORMAL)
            applySmartReplyTextToEditor(
                replyText = alternative.text,
                title = alternative.title,
                closeOverlay = true
            )
            return
        }
        val session = activeProofreadSession ?: return
        performFeedback(SoundKeyKind.NORMAL)
        replaceAllEditorText(alternative.text)
        val updatedSession = session.copy(appliedText = alternative.text)
        activeProofreadSession = updatedSession
        aiProofreadUiState.value = AiProofreadUiState(
            mode = AiOverlayMode.PROOFREAD,
            isProofreading = false,
            hasActiveProofread = true,
            showAlternativesWindow = false,
            isLoadingAlternatives = false,
            selectedDialect = updatedSession.dialect,
            usedOfflinePack = updatedSession.usedOfflinePack,
            alternatives = updatedSession.alternatives,
            appliedText = updatedSession.appliedText,
            originalText = updatedSession.originalText,
            alternativesError = null
        )
        showTemporaryAiStatus("✓ تم تطبيق: ${alternative.title}")
        refreshSuggestions(immediate = false)
    }

    private fun dismissAiProofreadAlternativesWindow() {
        if (aiProofreadUiState.value.isScanningScreen ||
            aiSmartReplyCaptureJob?.isActive == true ||
            aiSmartReplyCaptureWatchdogJob?.isActive == true ||
            aiSmartReplyJob?.isActive == true
        ) {
            cancelActiveSmartReplyScan()
        }
        val proofSession = activeProofreadSession
        val smartSession = activeSmartReplySession
        aiProofreadUiState.value = aiProofreadUiState.value.copy(
            showAlternativesWindow = false,
            isLoadingAlternatives = false,
            hasActiveProofread = proofSession != null,
            hasActiveSmartReply = smartSession != null
        )
    }

    /**
     * Long-press on (Ai) key when NOT in an active proofread session:
     * - First long-press: scans the entire visible screen, understands the conversation via Gemini,
     *   and fills the keyboard suggestion strip with ready-to-send replies (with deep Iraqi Arabic focus).
     * - Second long-press (while smart-reply session is active): opens the scrollable 5-dialect
     *   smart-reply window (العراقية / الفصحى / الخليجية / المصرية / السورية).
     */
    private fun handleAiSmartReplyLongPress() {
        performFeedback(SoundKeyKind.NORMAL)
        if (aiProofreadUiState.value.isScanningScreen ||
            aiSmartReplyCaptureJob?.isActive == true ||
            aiSmartReplyCaptureWatchdogJob?.isActive == true ||
            aiSmartReplyJob?.isActive == true
        ) {
            cancelActiveSmartReplyScan("تم إلغاء مسح الشاشة — اضغط مطولاً لإعادة المحاولة")
            return
        }
        val existingSmartSession = activeSmartReplySession
        if (existingSmartSession != null && existingSmartSession.replies.isNotEmpty()) {
            aiProofreadUiState.value = AiProofreadUiState(
                mode = AiOverlayMode.SMART_REPLY,
                isProofreading = false,
                isScanningScreen = false,
                hasActiveProofread = false,
                hasActiveSmartReply = true,
                showAlternativesWindow = true,
                isLoadingAlternatives = false,
                selectedDialect = existingSmartSession.dialect,
                usedOfflinePack = existingSmartSession.usedOfflinePack,
                tier = existingSmartSession.tier,
                alternatives = existingSmartSession.replies,
                appliedText = existingSmartSession.appliedReplyText,
                originalText = "",
                conversationSummary = existingSmartSession.conversationSummary,
                alternativesError = null
            )
            return
        }
        startAiSmartReplyScreenScan(openOverlayWhenDone = false)
    }

    private fun cancelActiveSmartReplyScan(statusMsg: String? = null) {
        aiSmartReplyCaptureJob?.cancel()
        aiSmartReplyCaptureJob = null
        aiSmartReplyCaptureWatchdogJob?.cancel()
        aiSmartReplyCaptureWatchdogJob = null
        aiSmartReplyJob?.cancel()
        aiSmartReplyJob = null
        pendingSmartReplyVisibleText = ""
        smartReplyOpenGeminiWhenCaptured = false
        SmartReplyScanFlashOverlay.stopWithFadeOut()
        aiThinkingState.value = false
        aiProofreadUiState.value = aiProofreadUiState.value.copy(
            isScanningScreen = false,
            isLoadingAlternatives = false,
            hasActiveSmartReply = activeSmartReplySession != null
        )
        if (!statusMsg.isNullOrBlank()) {
            showTemporaryAiStatus(statusMsg)
        }
    }

    private fun resolvePreferredSmartReplyDialect(settingsSnap: KeyboardSettings): com.example.data.preferences.AiProofreadDialect {
        lastSmartReplyDialect?.let { return it }
        activeSmartReplySession?.dialect?.let { return it }
        // Emphasize authentic Iraqi Arabic by default whenever Iraqi dialect is enabled,
        // unless the user explicitly chose Gulf/Egyptian/Syrian.
        return when {
            settingsSnap.aiProofreadDialect != com.example.data.preferences.AiProofreadDialect.MSA ->
                settingsSnap.aiProofreadDialect
            settingsSnap.iraqiDialectEnabled ->
                com.example.data.preferences.AiProofreadDialect.IRAQI
            else -> com.example.data.preferences.AiProofreadDialect.MSA
        }
    }

    private fun computeSmartReplyCropRect(): Rect? {
        if (latestSettings.floatingKeyboardEnabled) return null
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return null
        val (screenW, screenH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
        val inputView = cachedInputView ?: return null
        if (inputView.height <= 0) return null
        val loc = IntArray(2)
        inputView.getLocationOnScreen(loc)
        val keyboardTopY = loc[1].takeIf { it > 0 } ?: (screenH - inputView.height)
        return AiSmartReplyEngine.computeChatViewportCropRect(
            screenWidthPx = screenW,
            screenHeightPx = screenH,
            keyboardTopYOnScreenPx = keyboardTopY
        )
    }

    private fun startAiSmartReplyScreenScan(
        openOverlayWhenDone: Boolean,
        openGeminiWhenDone: Boolean = false
    ) {
        val settingsSnap = latestSettings
        if (isPasswordField) {
            showTemporaryAiStatus("مسح الشاشة للردود الذكية متوقف في حقول كلمات المرور")
            return
        }
        if (aiSmartReplyCaptureJob?.isActive == true ||
            aiSmartReplyCaptureWatchdogJob?.isActive == true ||
            aiSmartReplyJob?.isActive == true
        ) {
            cancelActiveSmartReplyScan("تم إلغاء المسح السابق — اضغط مطولاً للبدء مجدداً")
            return
        }

        val targetDialect = resolvePreferredSmartReplyDialect(settingsSnap)
        smartReplyOpenOverlayWhenCaptured = openOverlayWhenDone
        smartReplyOpenGeminiWhenCaptured = openGeminiWhenDone
        proofreadRestartGuardUntilMs = SystemClock.uptimeMillis() + 60_000L

        val executionMode = com.example.engine.LocalLlmModelManager.getInstance(applicationContext).getExecutionMode()
        if (executionMode == com.example.data.preferences.AiExecutionMode.LOCAL_ONLY &&
            !MrScreenCaptureAccessibilityService.isReady()
        ) {
            val enabledButDisconnected = MrScreenCaptureAccessibilityService.isEnabledInSettings(applicationContext)
            val msg = if (enabledButDisconnected) {
                "خدمة «Mr. Keyboard — قراءة الشاشة والترجمة» مفعّلة لكن غير متصلة — أطفئها ثم أعد تشغيلها من إمكانية الوصول."
            } else {
                "الوضع المحلي يحتاج تفعيل «Mr. Keyboard — قراءة الشاشة والترجمة (إذن دائم)» من إمكانية الوصول."
            }
            aiProofreadUiState.value = aiProofreadUiState.value.copy(
                mode = AiOverlayMode.SMART_REPLY,
                isScanningScreen = false,
                isLoadingAlternatives = false,
                showAlternativesWindow = true,
                alternativesError = msg
            )
            showTemporaryAiStatus(msg)
            return
        }

        if (!MrCapturedTextBridge.hasAnyScreenCapturePermission()) {
            showTemporaryAiStatus("يرجى منح إذن قراءة الشاشة لمرة واحدة لاقتراح الردود")
            launchSmartReplyCapturePermission()
            return
        }

        aiPredictionJob?.cancel()
        aiThinkingState.value = true
        aiProofreadUiState.value = AiProofreadUiState(
            mode = AiOverlayMode.SMART_REPLY,
            isProofreading = false,
            isScanningScreen = true,
            hasActiveProofread = false,
            hasActiveSmartReply = activeSmartReplySession != null,
            showAlternativesWindow = openOverlayWhenDone,
            isLoadingAlternatives = openOverlayWhenDone,
            selectedDialect = targetDialect,
            alternatives = if (openOverlayWhenDone) emptyList() else activeSmartReplySession?.replies.orEmpty(),
            conversationSummary = activeSmartReplySession?.conversationSummary.orEmpty(),
            alternativesError = null
        )
        showTemporaryAiStatus(
            if (executionMode == com.example.data.preferences.AiExecutionMode.LOCAL_ONLY) {
                "جارٍ قراءة نص المحادثة وتوليد الردود محلياً..."
            } else {
                "جارٍ قراءة المحادثة واقتراح الردود..."
            }
        )

        val cropRect = computeSmartReplyCropRect()

        if (MrScreenCaptureAccessibilityService.isReady()) {
            aiSmartReplyCaptureJob?.cancel()
            aiSmartReplyCaptureWatchdogJob?.cancel()
            aiSmartReplyCaptureJob = serviceScope.launch(Dispatchers.Default) {
                // Read window text off the main thread so heavy chat apps never stutter on long-press.
                val visibleTextSnapshot = MrScreenCaptureAccessibilityService.readVisibleChatTextSnapshot(
                    maxBottomPx = cropRect?.bottom
                )
                val outcome = withContext(Dispatchers.IO) {
                    MrScreenCaptureAccessibilityService.captureRegionBitmapResult(cropRectPx = cropRect)
                }
                if (outcome is FrameCaptureResult.Success || visibleTextSnapshot.isNotBlank()) {
                    SmartReplyScanFlashOverlay.startContinuous(this@MrKeyboardService)
                }
                withContext(Dispatchers.Main.immediate) {
                    pendingSmartReplyVisibleText = ""
                    handleSmartReplyCapturedFrame(
                        outcome = outcome,
                        openOverlayWhenDone = openOverlayWhenDone,
                        visibleScreenText = visibleTextSnapshot
                    )
                }
            }
        } else {
            pendingSmartReplyVisibleText = ""
            aiSmartReplyCaptureWatchdogJob?.cancel()
            aiSmartReplyCaptureWatchdogJob = serviceScope.launch(Dispatchers.Main.immediate) {
                delay(6_000L)
                if (aiProofreadUiState.value.isScanningScreen && aiSmartReplyJob?.isActive != true) {
                    val savedText = pendingSmartReplyVisibleText
                    pendingSmartReplyVisibleText = ""
                    if (savedText.isNotBlank()) {
                        handleSmartReplyCapturedFrame(
                            outcome = FrameCaptureResult.Failed,
                            openOverlayWhenDone = openOverlayWhenDone,
                            visibleScreenText = savedText
                        )
                    } else {
                        SmartReplyScanFlashOverlay.stopWithFadeOut()
                        aiThinkingState.value = false
                        val timeoutMsg = "لم تستجب خدمة تصوير الشاشة — فعّل «Mr. Keyboard — قراءة الشاشة والترجمة (إذن دائم)» من إمكانية الوصول أو حاول مجدداً."
                        aiProofreadUiState.value = aiProofreadUiState.value.copy(
                            isScanningScreen = false,
                            isLoadingAlternatives = false,
                            showAlternativesWindow = true,
                            alternativesError = timeoutMsg
                        )
                        showTemporaryAiStatus(timeoutMsg)
                    }
                }
            }
            MrFloatingCaptureService.sendAction(this, MrOverlayActions.ACTION_CAPTURE_SMART_REPLY_SCREEN) {
                if (cropRect != null) {
                    putExtra(MrOverlayActions.EXTRA_RECT_LEFT, cropRect.left)
                    putExtra(MrOverlayActions.EXTRA_RECT_TOP, cropRect.top)
                    putExtra(MrOverlayActions.EXTRA_RECT_RIGHT, cropRect.right)
                    putExtra(MrOverlayActions.EXTRA_RECT_BOTTOM, cropRect.bottom)
                }
            }
        }
    }

    private fun launchSmartReplyCapturePermission() {
        if (MrCapturedTextBridge.isPermissionPromptInFlight()) return
        MrCapturedTextBridge.markPermissionPromptInFlight(true)
        val intent = MrCapturePermissionActivity.createIntent(
            context = this,
            requestOverlay = false,
            requestMediaProjection = true,
            requestNotifications = false,
            followupAction = MrOverlayActions.ACTION_CAPTURE_SMART_REPLY_SCREEN
        )
        runCatching { startActivity(intent) }.onFailure {
            MrCapturedTextBridge.markPermissionPromptInFlight(false)
            showTemporaryAiStatus("تعذّر فتح شاشة إذن مسح الشاشة")
        }
    }

    private fun handleSmartReplyCapturedFrame(
        outcome: FrameCaptureResult,
        openOverlayWhenDone: Boolean,
        visibleScreenText: String = ""
    ) {
        val settingsSnap = latestSettings
        val targetDialect = resolvePreferredSmartReplyDialect(settingsSnap)
        when (outcome) {
            is FrameCaptureResult.Success -> {
                analyzeCapturedScreenForSmartReplies(
                    bitmap = outcome.bitmap,
                    dialect = targetDialect,
                    language = settingsSnap.activeLanguage,
                    openOverlayWhenDone = openOverlayWhenDone,
                    visibleScreenText = visibleScreenText
                )
            }

            is FrameCaptureResult.ProjectionRevoked -> {
                if (visibleScreenText.isNotBlank()) {
                    analyzeCapturedScreenForSmartReplies(
                        bitmap = null,
                        dialect = targetDialect,
                        language = settingsSnap.activeLanguage,
                        openOverlayWhenDone = openOverlayWhenDone,
                        visibleScreenText = visibleScreenText
                    )
                    return
                }
                SmartReplyScanFlashOverlay.stopWithFadeOut()
                aiThinkingState.value = false
                aiProofreadUiState.value = aiProofreadUiState.value.copy(
                    isScanningScreen = false,
                    isLoadingAlternatives = false,
                    alternativesError = "انتهى إذن مسح الشاشة، يرجى منحه مجدداً."
                )
                showTemporaryAiStatus("يرجى إعادة منح إذن مسح الشاشة")
                launchSmartReplyCapturePermission()
            }

            is FrameCaptureResult.Failed -> {
                if (visibleScreenText.isNotBlank()) {
                    analyzeCapturedScreenForSmartReplies(
                        bitmap = null,
                        dialect = targetDialect,
                        language = settingsSnap.activeLanguage,
                        openOverlayWhenDone = openOverlayWhenDone,
                        visibleScreenText = visibleScreenText
                    )
                    return
                }
                SmartReplyScanFlashOverlay.stopWithFadeOut()
                aiThinkingState.value = false
                aiProofreadUiState.value = aiProofreadUiState.value.copy(
                    isScanningScreen = false,
                    isLoadingAlternatives = false,
                    alternativesError = "تعذّر التقاط الشاشة، حاول مجدداً."
                )
                showTemporaryAiStatus("تعذّر التقاط الشاشة، حاول مجدداً")
            }
        }
    }

    private fun analyzeCapturedScreenForSmartReplies(
        bitmap: android.graphics.Bitmap?,
        dialect: com.example.data.preferences.AiProofreadDialect,
        language: KeyboardLanguage,
        openOverlayWhenDone: Boolean,
        visibleScreenText: String = ""
    ) {
        aiSmartReplyJob?.cancel()
        aiThinkingState.value = true
        aiProofreadUiState.value = aiProofreadUiState.value.copy(
            mode = AiOverlayMode.SMART_REPLY,
            isScanningScreen = true,
            showAlternativesWindow = openOverlayWhenDone,
            isLoadingAlternatives = openOverlayWhenDone,
            selectedDialect = dialect,
            alternativesError = null
        )

        aiSmartReplyJob = serviceScope.launch(Dispatchers.IO) {
            try {
                val result = try {
                    aiSmartReplyEngine.analyzeScreenAndSuggestReplies(
                        screenBitmap = bitmap,
                        dialect = dialect,
                        keyboardLanguage = language,
                        visibleScreenText = visibleScreenText
                    )
                } finally {
                    if (bitmap != null) {
                        runCatching { bitmap.recycle() }
                    }
                }

                withContext(Dispatchers.Main.immediate) {
                    aiThinkingState.value = false
                    when (result) {
                        is AiSmartReplyResult.Success -> {
                            val newSession = AiSmartReplySession(
                                conversationSummary = result.conversationSummary,
                                lastIncomingMessage = result.lastIncomingMessage,
                                detectedLanguage = result.detectedLanguage,
                                dialect = dialect,
                                replies = result.replies,
                                conversationTranscript = result.conversationTranscript,
                                usedOfflinePack = result.usedOfflinePack,
                                tier = result.tier
                            )
                            activeSmartReplySession = newSession
                            lastSmartReplyDialect = dialect
                            syncGeminiContextFromSession(newSession)
                            aiStatusClearJob?.cancel()
                            aiStatusMessageState.value = null
                            publishSmartRepliesToSuggestionStrip(result.replies)
                            val shouldOpenGemini = smartReplyOpenGeminiWhenCaptured
                            smartReplyOpenGeminiWhenCaptured = false
                            aiProofreadUiState.value = AiProofreadUiState(
                                mode = AiOverlayMode.SMART_REPLY,
                                isProofreading = false,
                                isScanningScreen = false,
                                hasActiveProofread = false,
                                hasActiveSmartReply = true,
                                showAlternativesWindow = openOverlayWhenDone && !shouldOpenGemini,
                                isLoadingAlternatives = false,
                                selectedDialect = dialect,
                                usedOfflinePack = result.usedOfflinePack,
                                tier = result.tier,
                                alternatives = result.replies,
                                appliedText = "",
                                originalText = "",
                                conversationSummary = result.conversationSummary,
                                alternativesError = null
                            )
                            if (shouldOpenGemini) {
                                openGeminiChat()
                            }
                        }

                        is AiSmartReplyResult.NoConversationFound -> {
                            smartReplyOpenGeminiWhenCaptured = false
                            aiProofreadUiState.value = aiProofreadUiState.value.copy(
                                isScanningScreen = false,
                                isLoadingAlternatives = false,
                                hasActiveSmartReply = activeSmartReplySession != null,
                                alternativesError = "لم يتم العثور على محادثة واضحة على الشاشة."
                            )
                            showTemporaryAiStatus("لم يتم العثور على محادثة واضحة على الشاشة")
                        }

                        is AiSmartReplyResult.Error -> {
                            smartReplyOpenGeminiWhenCaptured = false
                            aiProofreadUiState.value = aiProofreadUiState.value.copy(
                                isScanningScreen = false,
                                isLoadingAlternatives = false,
                                hasActiveSmartReply = activeSmartReplySession != null,
                                alternativesError = result.message
                            )
                            showTemporaryAiStatus(result.message)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MrKeyboardService", "Unexpected error during AI smart reply scan", t)
                withContext(Dispatchers.Main.immediate) {
                    aiThinkingState.value = false
                    smartReplyOpenGeminiWhenCaptured = false
                    val msg = t.localizedMessage ?: "تعذّر تحليل المحادثة بالذكاء الاصطناعي."
                    aiProofreadUiState.value = aiProofreadUiState.value.copy(
                        isScanningScreen = false,
                        isLoadingAlternatives = false,
                        hasActiveSmartReply = activeSmartReplySession != null,
                        alternativesError = msg
                    )
                    showTemporaryAiStatus(msg)
                }
            } finally {
                SmartReplyScanFlashOverlay.stopWithFadeOut()
            }
        }
    }

    private fun regenerateSmartRepliesForDialect(
        dialect: com.example.data.preferences.AiProofreadDialect,
        forceRefresh: Boolean
    ) {
        val session = activeSmartReplySession ?: return
        val settingsSnap = latestSettings
        aiSmartReplyJob?.cancel()
        aiThinkingState.value = true
        aiProofreadUiState.value = AiProofreadUiState(
            mode = AiOverlayMode.SMART_REPLY,
            isProofreading = false,
            isScanningScreen = false,
            hasActiveProofread = false,
            hasActiveSmartReply = true,
            showAlternativesWindow = true,
            isLoadingAlternatives = true,
            selectedDialect = dialect,
            usedOfflinePack = false,
            tier = AiProofreadTier.CLOUD,
            alternatives = if (forceRefresh || session.dialect != dialect) emptyList() else session.replies,
            appliedText = session.appliedReplyText,
            originalText = "",
            conversationSummary = session.conversationSummary,
            alternativesError = null
        )

        aiSmartReplyJob = serviceScope.launch(Dispatchers.IO) {
            try {
                val result = aiSmartReplyEngine.regenerateRepliesForDialect(
                    conversationSummary = session.conversationSummary,
                    lastIncomingMessage = session.lastIncomingMessage,
                    detectedLanguage = session.detectedLanguage,
                    dialect = dialect,
                    keyboardLanguage = settingsSnap.activeLanguage,
                    bypassCache = forceRefresh,
                    conversationTranscript = session.conversationTranscript
                )
                withContext(Dispatchers.Main.immediate) {
                    aiThinkingState.value = false
                    val latest = activeSmartReplySession ?: return@withContext
                    when (result) {
                        is AiAlternativesResult.Success -> {
                            val updated = latest.copy(
                                dialect = dialect,
                                replies = result.alternatives,
                                usedOfflinePack = result.usedOfflinePack,
                                tier = result.tier
                            )
                            activeSmartReplySession = updated
                            lastSmartReplyDialect = dialect
                            publishSmartRepliesToSuggestionStrip(result.alternatives)
                            aiProofreadUiState.value = AiProofreadUiState(
                                mode = AiOverlayMode.SMART_REPLY,
                                isProofreading = false,
                                isScanningScreen = false,
                                hasActiveProofread = false,
                                hasActiveSmartReply = true,
                                showAlternativesWindow = true,
                                isLoadingAlternatives = false,
                                selectedDialect = dialect,
                                usedOfflinePack = result.usedOfflinePack,
                                tier = result.tier,
                                alternatives = result.alternatives,
                                appliedText = updated.appliedReplyText,
                                originalText = "",
                                conversationSummary = updated.conversationSummary,
                                alternativesError = null
                            )
                        }

                        is AiAlternativesResult.Error -> {
                            aiProofreadUiState.value = AiProofreadUiState(
                                mode = AiOverlayMode.SMART_REPLY,
                                isProofreading = false,
                                isScanningScreen = false,
                                hasActiveProofread = false,
                                hasActiveSmartReply = true,
                                showAlternativesWindow = true,
                                isLoadingAlternatives = false,
                                selectedDialect = dialect,
                                usedOfflinePack = latest.usedOfflinePack,
                                tier = latest.tier,
                                alternatives = latest.replies,
                                appliedText = latest.appliedReplyText,
                                originalText = "",
                                conversationSummary = latest.conversationSummary,
                                alternativesError = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MrKeyboardService", "Unexpected error regenerating smart replies", t)
                withContext(Dispatchers.Main.immediate) {
                    aiThinkingState.value = false
                    val latest = activeSmartReplySession ?: return@withContext
                    aiProofreadUiState.value = aiProofreadUiState.value.copy(
                        isLoadingAlternatives = false,
                        alternatives = latest.replies,
                        alternativesError = t.localizedMessage ?: "تعذّر توليد الردود لهذه اللهجة."
                    )
                }
            }
        }
    }

    private fun publishSmartRepliesToSuggestionStrip(replies: List<AiProofreadAlternative>) {
        suggestionsState.value = replies.map { reply ->
            SuggestionItem(
                text = reply.text,
                source = SuggestionSource.AI_SMART_REPLY,
                badgeLabel = reply.title
            )
        }
    }

    private fun applySmartReplyTextToEditor(
        replyText: String,
        title: String = "",
        closeOverlay: Boolean = false
    ) {
        val ic = currentInputConnection ?: return
        val outputText = if (!isPasswordField && latestSettings.fancyFontStyle != FancyFontStyle.OFF) {
            FancyFontTransformer.transformText(replyText, latestSettings.fancyFontStyle)
        } else {
            replyText
        }
        val session = activeSmartReplySession
        val currentFull = readAllEditorText(ic).trim()
        val prevApplied = session?.appliedReplyText?.trim().orEmpty()
        val shouldReplaceAll = currentFull.isEmpty() ||
            (prevApplied.isNotEmpty() && currentFull == prevApplied)

        if (shouldReplaceAll) {
            replaceAllEditorText(outputText)
        } else {
            clearLocalComposingState()
            val rawBefore = try {
                ic.getTextBeforeCursor(4, 0)?.toString().orEmpty()
            } catch (_: Throwable) {
                ""
            }
            val needsSpace = rawBefore.isNotEmpty() && !rawBefore.last().isWhitespace()
            val toCommit = if (needsSpace) " $outputText" else outputText
            ic.beginBatchEdit()
            try {
                ic.finishComposingText()
                ic.commitText(toCommit, 1)
            } finally {
                ic.endBatchEdit()
            }
            resetRecentContext(outputText.takeLast(80))
        }

        if (session != null) {
            val updated = session.copy(appliedReplyText = outputText)
            activeSmartReplySession = updated
            aiProofreadUiState.value = aiProofreadUiState.value.copy(
                mode = AiOverlayMode.SMART_REPLY,
                hasActiveSmartReply = true,
                showAlternativesWindow = if (closeOverlay) false else aiProofreadUiState.value.showAlternativesWindow,
                appliedText = outputText
            )
        }
        val labelSuffix = if (title.isNotBlank()) " ($title)" else ""
        showTemporaryAiStatus("✓ تم إدراج الرد$labelSuffix")
    }

    private fun syncGeminiContextFromSession(session: AiSmartReplySession) {
        val context = GeminiChatScreenContext(
            summary = session.conversationSummary,
            lastIncomingMessage = session.lastIncomingMessage,
            transcript = session.conversationTranscript
        )
        geminiChatEngine.clearConversation()
        geminiChatUiState.value = geminiChatUiState.value.copy(
            screenContext = context,
            selectedDialect = session.dialect,
            errorMessage = null
        )
    }

    private fun openGeminiChat() {
        val session = activeSmartReplySession
        val dialect = lastSmartReplyDialect ?: resolvePreferredSmartReplyDialect(latestSettings)
        val screenCtx = if (session != null) {
            GeminiChatScreenContext(
                summary = session.conversationSummary,
                lastIncomingMessage = session.lastIncomingMessage,
                transcript = session.conversationTranscript
            )
        } else {
            geminiChatUiState.value.screenContext
        }
        aiProofreadUiState.value = aiProofreadUiState.value.copy(showAlternativesWindow = false)
        geminiChatUiState.value = geminiChatUiState.value.copy(
            isOpen = true,
            screenContext = screenCtx,
            selectedDialect = dialect,
            errorMessage = null
        )
    }

    private fun closeGeminiChat() {
        geminiChatJob?.cancel()
        geminiChatUiState.value = geminiChatUiState.value.copy(
            isOpen = false,
            isResponding = false
        )
    }

    private fun toggleGeminiChatExpanded() {
        geminiChatUiState.value = geminiChatUiState.value.copy(
            isExpanded = !geminiChatUiState.value.isExpanded
        )
    }

    private fun clearGeminiChat() {
        geminiChatJob?.cancel()
        geminiChatEngine.clearConversation()
        geminiChatUiState.value = geminiChatUiState.value.copy(
            messages = emptyList(),
            isResponding = false,
            errorMessage = null
        )
    }

    private fun cycleGeminiChatDialect() {
        val entries = com.example.data.preferences.AiProofreadDialect.entries
        val currentIdx = entries.indexOf(geminiChatUiState.value.selectedDialect).coerceAtLeast(0)
        val next = entries[(currentIdx + 1) % entries.size]
        lastSmartReplyDialect = next
        geminiChatUiState.value = geminiChatUiState.value.copy(selectedDialect = next)
    }

    private fun scanScreenIntoGeminiChat() {
        startAiSmartReplyScreenScan(openOverlayWhenDone = false, openGeminiWhenDone = true)
    }

    private fun sendGeminiChatMessage(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return
        geminiChatJob?.cancel()

        val userMsgId = geminiNextMessageId++
        val assistantMsgId = geminiNextMessageId++
        val currentState = geminiChatUiState.value
        val dialect = currentState.selectedDialect
        val language = latestSettings.activeLanguage
        val screenContext = currentState.screenContext

        val initialMessages = currentState.messages + listOf(
            GeminiChatMessage(id = userMsgId, isUser = true, text = cleanPrompt),
            GeminiChatMessage(id = assistantMsgId, isUser = false, text = "", isStreaming = true)
        )
        geminiChatUiState.value = currentState.copy(
            isOpen = true,
            messages = initialMessages,
            isResponding = true,
            errorMessage = null
        )

        geminiChatJob = serviceScope.launch(Dispatchers.IO) {
            try {
                val result = geminiChatEngine.sendMessageStream(
                    userMessage = cleanPrompt,
                    dialect = dialect,
                    keyboardLanguage = language,
                    screenContext = screenContext,
                    onPartialText = { partial ->
                        serviceScope.launch(Dispatchers.Main.immediate) {
                            updateGeminiAssistantMessage(
                                messageId = assistantMsgId,
                                text = partial,
                                isStreaming = true,
                                isError = false
                            )
                        }
                    }
                )
                withContext(Dispatchers.Main.immediate) {
                    when (result) {
                        is GeminiChatTurnResult.Success -> {
                            updateGeminiAssistantMessage(
                                messageId = assistantMsgId,
                                text = result.replyText,
                                isStreaming = false,
                                isError = false
                            )
                            geminiChatUiState.value = geminiChatUiState.value.copy(
                                isResponding = false,
                                errorMessage = null
                            )
                        }
                        is GeminiChatTurnResult.Error -> {
                            updateGeminiAssistantMessage(
                                messageId = assistantMsgId,
                                text = result.message,
                                isStreaming = false,
                                isError = true
                            )
                            geminiChatUiState.value = geminiChatUiState.value.copy(
                                isResponding = false,
                                errorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MrKeyboardService", "Gemini chat error", t)
                withContext(Dispatchers.Main.immediate) {
                    val msg = t.localizedMessage ?: "تعذّر الحصول على رد من جيمناي."
                    updateGeminiAssistantMessage(
                        messageId = assistantMsgId,
                        text = msg,
                        isStreaming = false,
                        isError = true
                    )
                    geminiChatUiState.value = geminiChatUiState.value.copy(
                        isResponding = false,
                        errorMessage = msg
                    )
                }
            }
        }
    }

    private fun updateGeminiAssistantMessage(
        messageId: Long,
        text: String,
        isStreaming: Boolean,
        isError: Boolean
    ) {
        val current = geminiChatUiState.value
        val updatedList = current.messages.map { msg ->
            if (msg.id == messageId) {
                msg.copy(text = text, isStreaming = isStreaming, isError = isError)
            } else {
                msg
            }
        }
        geminiChatUiState.value = current.copy(messages = updatedList)
    }

    private fun insertGeminiReplyToEditor(replyText: String) {
        val clean = replyText.trim()
        if (clean.isEmpty()) return
        performFeedback(SoundKeyKind.NORMAL)
        applySmartReplyTextToEditor(replyText = clean, title = "جيمناي", closeOverlay = false)
    }

    private fun captureCurrentPrimaryClip() {
        if (isPasswordField) return
        try {
            val cm = clipboardManager ?: return
            val clip = cm.primaryClip ?: return
            if (clip.itemCount == 0) return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val isSensitive = clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
                if (isSensitive) return
            }
            val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: return
            if (text.isNotBlank() && text.length <= 4000) {
                saveClipToRepositoryAndCloud(text)
            }
        } catch (_: Throwable) {
        }
    }

    private fun detectPasswordField(info: EditorInfo?): Boolean {
        val inputType = info?.inputType ?: return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val cls = inputType and InputType.TYPE_MASK_CLASS
        return (cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun performTouchDownFeedback(keyType: KeyType) {
        val kind = TouchDownFeedbackDeduplicator.soundKindForKeyType(keyType)
        touchDownFeedbackDeduplicator.recordTouchDown(kind)
        dispatchFeedbackNow(kind)
    }

    private fun performFeedback(kind: SoundKeyKind = SoundKeyKind.NORMAL) {
        if (touchDownFeedbackDeduplicator.consumeIfAlreadyPlayedOnTouchDown(kind)) return
        dispatchFeedbackNow(kind)
    }

    private fun dispatchFeedbackNow(kind: SoundKeyKind) {
        val settingsSnap = latestSettings
        if (!settingsSnap.vibrationEnabled && !settingsSnap.soundEnabled) return
        if (feedbackExecutor.isShutdown) return
        feedbackExecutor.execute {
            if (settingsSnap.vibrationEnabled) {
                try {
                    val vibrator = cachedVibrator
                    if (vibrator != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            vibrator.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            vibrator.vibrate(18L)
                        }
                    }
                } catch (_: Exception) {
                }
            }
            if (settingsSnap.soundEnabled && ::soundPlayer.isInitialized) {
                soundPlayer.playKeySound(kind, settingsSnap)
            }
        }
    }

    private fun openCompanionApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("open_route", "settings")
        }
        startActivity(intent)
    }

    companion object {
        internal fun resolveInitialKeyboardLayer(info: EditorInfo?): KeyboardLayer {
            val inputType = info?.inputType ?: return KeyboardLayer.LETTERS
            val cls = inputType and InputType.TYPE_MASK_CLASS
            return if (
                cls == InputType.TYPE_CLASS_NUMBER ||
                cls == InputType.TYPE_CLASS_PHONE ||
                cls == InputType.TYPE_CLASS_DATETIME
            ) {
                KeyboardLayer.NUMBERS
            } else {
                KeyboardLayer.LETTERS
            }
        }
    }
}
