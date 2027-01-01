package com.example.ime

import com.example.ui.theme.AppIcons

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.local.ClipboardEntity
import com.example.data.preferences.AiButtonPosition
import com.example.data.preferences.BackgroundPreset
import com.example.data.preferences.HandwritingMode
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.KeyboardThemeId
import com.example.data.preferences.MrRowDisplayOption
import com.example.data.preferences.OneHandedSide
import com.example.data.preferences.SwipeDeleteMode
import com.example.data.preferences.ToolbarToolId
import com.example.data.repository.ArabicNormalizer
import com.example.engine.AiProofreadAlternative
import com.example.engine.AiProofreadUiState
import com.example.engine.DateTimeQuickInserter
import com.example.engine.FancyFontStyle
import com.example.engine.GeminiChatUiState
import com.example.engine.InkModelState
import com.example.engine.InkPoint
import com.example.engine.SuggestionItem
import com.example.engine.SuggestionSource
import com.example.engine.TranslationDirection
import com.example.engine.TranslationResult
import com.example.engine.TranslationSuggestion
import com.example.engine.TranslationSuggestionEngine
import com.example.engine.TranslationSuggestionKind
import com.example.engine.VoiceListeningMode
import com.example.ui.theme.CairoFontFamily
import com.example.ui.theme.DeepAzure
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.KeyboardArabicFontFamily
import com.example.ui.theme.KeyboardLatinFontFamily
import com.example.ui.theme.OrnamentalKeyboardArabicFontFamily
import com.example.ui.theme.OrnamentalKeyboardLatinFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val KeyRoundedShape = RoundedCornerShape(8.dp)
private val CleanKeyTextStyle = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false)
)

enum class ImePanelMode {
    KEYS,
    EMOJI,
    CLIPBOARD,
    HANDWRITING_PAD,
    TRANSLATE,
    CALCULATOR,
    FORMAT,
    TOOLS_GRID,
    THEMES
}

@Immutable
data class ImeActionCallbacks(
    val onKeyText: (String) -> Unit,
    val onBackspace: (playSound: Boolean) -> Unit,
    val onDeleteWord: () -> Unit = {},
    val onDeleteWordCaptured: () -> String? = {
        onDeleteWord()
        null
    },
    val onDeleteCharCaptured: () -> String? = {
        onBackspace(true)
        null
    },
    val onDeleteAllText: () -> Int = { 0 },
    val onRestoreDeletedWord: () -> String? = { null },
    val onRestoreDeletedChar: () -> String? = { onRestoreDeletedWord() },
    val onRestoreAllDeletedWords: () -> Int = { 0 },
    val onSetSwipeDeleteMode: (SwipeDeleteMode) -> Unit = {},
    val onSetShowNumberRow: (Boolean) -> Unit = {},
    val onSetShowTopBar: (Boolean) -> Unit = {},
    val onSpace: () -> Unit,
    val onEnter: () -> Unit,
    val onEnterAction: (EnterQuickAction) -> Unit = { onEnter() },
    val onToggleLanguage: () -> Unit,
    val onSelectLanguage: (KeyboardLanguage) -> Unit = {},
    val onPickSuggestion: (SuggestionItem) -> Unit,
    val onRequestAiSuggestions: () -> Unit = {},
    val onAiProofreadTap: () -> Unit = {},
    val onAiProofreadLongPress: () -> Unit = {},
    val onAiSmartReplyLongPress: () -> Unit = {},
    val onSelectAiProofreadAlternative: (AiProofreadAlternative) -> Unit = {},
    val onSelectAiProofreadDialect: (com.example.data.preferences.AiProofreadDialect) -> Unit = {},
    val onRetryAiProofreadAlternatives: () -> Unit = {},
    val onRescanAiSmartReplyScreen: () -> Unit = {},
    val onDismissAiProofreadWindow: () -> Unit = {},
    val onOpenGeminiChat: () -> Unit = {},
    val onCloseGeminiChat: () -> Unit = {},
    val onToggleGeminiChatExpanded: () -> Unit = {},
    val onSendGeminiChatMessage: (String) -> Unit = {},
    val onClearGeminiChat: () -> Unit = {},
    val onCycleGeminiChatDialect: () -> Unit = {},
    val onInsertGeminiReply: (String) -> Unit = {},
    val onScanScreenIntoGeminiChat: () -> Unit = {},
    val onCopySuggestion: (String) -> Unit = {},
    val onDeleteSuggestion: (String) -> Unit = {},
    val onLearnWord: (String) -> Unit = {},
    val onInsertEmoji: (String) -> Unit,
    val onSelectEmojiCategory: (String) -> Unit = {},
    val onSelectEmojiSkinTone: (baseEmoji: String, chosenVariant: String) -> Unit = { _, _ -> },
    val onInsertClipboardItem: (String) -> Unit,
    val onCopyClipboardAgain: (String) -> Unit,
    val onTogglePinClipboard: (ClipboardEntity) -> Unit,
    val onDeleteClipboard: (Long) -> Unit,
    val onClearUnpinnedClipboard: () -> Unit,
    val onRecognizeHandwriting: suspend (List<List<InkPoint>>, KeyboardLanguage) -> Pair<List<String>, Boolean>,
    val onDownloadInkModel: (KeyboardLanguage) -> Unit,
    val onSwitchHandwritingMode: (HandwritingMode) -> Unit,
    val onTranslateText: suspend (String, TranslationDirection) -> TranslationResult = { txt, _ ->
        TranslationResult(txt, false)
    },
    val onTranslateWrittenWord: suspend (TranslationDirection) -> String? = { null },
    val onTranslateAllText: suspend (TranslationDirection) -> String? = { onTranslateWrittenWord(it) },
    val onDownloadTranslatePack: () -> Unit = {},
    val onGetBeforeCursorText: () -> String = { "" },
    val onReplaceBeforeCursorText: (Int, String) -> Unit = { _, _ -> },
    val onApplyLiveTranslation: (previousLength: Int, newText: String) -> Unit = { oldLen, newText ->
        onReplaceBeforeCursorText(oldLen, newText)
    },
    val onGetTranslationSuggestions: (String, TranslationDirection) -> List<TranslationSuggestion> = { text, dir ->
        TranslationSuggestionEngine.suggest(text, dir)
    },
    val onMoveCursor: (Int, Int) -> Unit = { _, _ -> },
    val onSelectAll: () -> Unit = {},
    val onCopySelection: () -> Unit = {},
    val onCut: () -> Unit = {},
    val onPasteFromSystem: () -> Unit = {},
    val onCopyExistingToClipboard: () -> Boolean = { false },
    val onCutExistingToClipboard: () -> Boolean = { false },
    val onShowKeyboardPicker: () -> Unit = {},
    val onStartVoiceHold: () -> Unit = {},
    val onStartVoiceContinuous: () -> Unit = {},
    val onStopVoice: () -> Unit = {},
    val onSetVoiceListeningLevel: (Int) -> Unit = {},
    val onAdjustKeyboardHeight: (Float) -> Unit = {},
    val onSetKeyboardHeight: (Float) -> Unit = {},
    val onSetOneHandedMode: (Boolean) -> Unit = {},
    val onSetOneHandedSide: (OneHandedSide) -> Unit = {},
    val onSetFloatingMode: (Boolean) -> Unit = {},
    val onSetFloatingOffset: (Float, Float) -> Unit = { _, _ -> },
    val onSetFancyFontStyle: (FancyFontStyle) -> Unit = {},
    val onSetIncognitoMode: (Boolean) -> Unit = {},
    val onSelectKeyboardTheme: (KeyboardThemeId) -> Unit = {},
    val onInsertQuickText: (String) -> Unit = { txt -> onKeyText(txt) },
    val onOpenSettings: () -> Unit,
    val onHideKeyboard: () -> Unit = {},
    val onToggleMrNotificationShortcut: (Boolean) -> Unit = {},
    val onSetMrRowDisplayOptions: (List<MrRowDisplayOption>) -> Unit = {},
    val onDismissMrFirstUseHint: () -> Unit = {},
    val onMrExternalDragStart: (screenX: Float, screenY: Float) -> Unit = { _, _ -> },
    val onMrExternalDragUpdate: (screenX: Float, screenY: Float) -> Unit = { _, _ -> },
    val onMrExternalDragFinishCapture: (screenX: Float, screenY: Float) -> Unit = { _, _ -> },
    val onMrExternalDragCancel: () -> Unit = {},
    val onMrPinFloatingOrb: () -> Unit = {},
    val onMrRequestOverlayPermissionIfNeeded: () -> Unit = {},
    val onKeyTouchDown: (KeyType) -> Unit = {}
)

@Composable
fun ImeKeyboardPanel(
    settings: KeyboardSettings,
    suggestions: List<SuggestionItem>,
    clipboardItems: List<ClipboardEntity>,
    imeActionLabel: String,
    arabicInkModelState: InkModelState,
    englishInkModelState: InkModelState,
    hasActiveComposingWord: Boolean = false,
    isTranslatorReady: Boolean = false,
    isTranslatorDownloading: Boolean = false,
    voiceListeningMode: VoiceListeningMode = VoiceListeningMode.IDLE,
    voiceStatusMessage: String? = null,
    callbacks: ImeActionCallbacks,
    isPreviewMode: Boolean = false,
    initialKeyboardLayer: KeyboardLayer = KeyboardLayer.LETTERS,
    sessionResetToken: Int = 0,
    translateClearToken: Int = 0,
    modifier: Modifier = Modifier,
    suggestionsFlow: StateFlow<List<SuggestionItem>>? = null,
    aiThinkingFlow: StateFlow<Boolean>? = null,
    aiStatusMessageFlow: StateFlow<String?>? = null,
    aiProofreadUiStateFlow: StateFlow<AiProofreadUiState>? = null,
    geminiChatUiStateFlow: StateFlow<GeminiChatUiState>? = null,
    clipboardItemsFlow: Flow<List<ClipboardEntity>>? = null,
    deletedUndoCountFlow: StateFlow<Int>? = null
) {
    val context = LocalContext.current
    val dynamicScheme = MaterialTheme.colorScheme
    val basePalette = if (settings.dynamicColorEnabled) {
        KeyboardThemeStore.paletteFromDynamicScheme(dynamicScheme, settings.keyboardThemeId)
    } else {
        KeyboardThemeStore.paletteFor(settings.keyboardThemeId)
    }

    val scope = rememberCoroutineScope()
    var panelMode by remember(sessionResetToken) { mutableStateOf(ImePanelMode.KEYS) }
    var keyboardLayer by remember(sessionResetToken, initialKeyboardLayer) {
        mutableStateOf(initialKeyboardLayer)
    }
    var shiftState by remember(sessionResetToken) {
        mutableStateOf(
            if (settings.activeLanguage == KeyboardLanguage.ENGLISH) ShiftState.ONCE
            else ShiftState.OFF
        )
    }
    LaunchedEffect(settings.activeLanguage) {
        shiftState = if (settings.activeLanguage == KeyboardLanguage.ENGLISH) {
            ShiftState.ONCE
        } else {
            ShiftState.OFF
        }
    }
    var overlayDrawingActive by remember(sessionResetToken) { mutableStateOf(false) }
    var forceToolsBar by remember(sessionResetToken) { mutableStateOf(false) }
    var numberRowMode by remember(sessionResetToken) { mutableStateOf(NumberRowContentMode.NUMBERS) }
    val isNumberRowShowingSuggestions = numberRowMode == NumberRowContentMode.SUGGESTIONS
    var hasActiveSmartReplyOrScan by remember(sessionResetToken) { mutableStateOf(false) }
    LaunchedEffect(aiProofreadUiStateFlow) {
        if (aiProofreadUiStateFlow != null) {
            var prevScanning = false
            var prevActive = false
            var prevAlternatives: List<AiProofreadAlternative> = emptyList()
            aiProofreadUiStateFlow.collect { state ->
                val nowScanning = state.isScanningScreen
                val nowActive = state.hasActiveSmartReply && state.alternatives.isNotEmpty()
                hasActiveSmartReplyOrScan = nowScanning || nowActive
                val repliesUpdated = nowActive && (!prevActive || state.alternatives != prevAlternatives)
                if ((nowScanning && !prevScanning) || repliesUpdated) {
                    numberRowMode = NumberRowContentMode.SUGGESTIONS
                    forceToolsBar = false
                    if (panelMode != ImePanelMode.KEYS) {
                        panelMode = ImePanelMode.KEYS
                    }
                }
                prevScanning = nowScanning
                prevActive = nowActive
                prevAlternatives = state.alternatives
            }
        }
    }
    var localMrRowDisplayOptions by remember {
        mutableStateOf(settings.mrRowDisplayOptions.distinct().take(MrRowDisplayOption.MAX_SELECTED).ifEmpty { MrRowDisplayOption.defaultSelection })
    }
    LaunchedEffect(settings.mrRowDisplayOptions) {
        localMrRowDisplayOptions = settings.mrRowDisplayOptions
            .distinct()
            .take(MrRowDisplayOption.MAX_SELECTED)
            .ifEmpty { MrRowDisplayOption.defaultSelection }
    }
    var mrRowCycleIndex by remember(sessionResetToken) { mutableIntStateOf(0) }
    var showMrRowCustomizeDialog by remember(sessionResetToken) { mutableStateOf(false) }
    var locallyDismissedMrHint by remember { mutableStateOf(false) }
    var isResizeDragging by remember(sessionResetToken) { mutableStateOf(false) }
    var localKeyboardHeightDp by remember { mutableFloatStateOf(settings.keyboardHeightDp) }
    var dragHeightDp by remember { mutableFloatStateOf(settings.keyboardHeightDp) }
    var lastPersistedTargetHeightDp by remember { mutableFloatStateOf(settings.keyboardHeightDp) }
    var awaitingHeightSync by remember { mutableStateOf(false) }
    LaunchedEffect(settings.keyboardHeightDp) {
        if (!isResizeDragging) {
            if (!awaitingHeightSync || kotlin.math.abs(settings.keyboardHeightDp - lastPersistedTargetHeightDp) < 0.5f) {
                localKeyboardHeightDp = settings.keyboardHeightDp
                dragHeightDp = settings.keyboardHeightDp
                awaitingHeightSync = false
            }
        }
    }
    LaunchedEffect(awaitingHeightSync, lastPersistedTargetHeightDp) {
        if (awaitingHeightSync) {
            delay(380L)
            awaitingHeightSync = false
        }
    }
    fun applyUnifiedKeyboardHeight(rawHeightDp: Float) {
        val clamped = rawHeightDp.coerceIn(
            com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
            com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
        )
        localKeyboardHeightDp = clamped
        dragHeightDp = clamped
        lastPersistedTargetHeightDp = clamped
        awaitingHeightSync = true
        callbacks.onSetKeyboardHeight(clamped)
    }
    var showResizeHint by remember(sessionResetToken) { mutableStateOf(false) }
    var showVoiceHint by remember(sessionResetToken) { mutableStateOf(false) }
    var isVoiceLevelDragging by remember(sessionResetToken) { mutableStateOf(false) }
    var voiceLevelDragPercent by remember(settings.voiceListeningLevelPercent, sessionResetToken) {
        mutableFloatStateOf(settings.voiceListeningLevelPercent.toFloat())
    }
    var voiceLevelFeedback by remember(sessionResetToken) { mutableStateOf<String?>(null) }

    var isTranslateBarOpen by remember(sessionResetToken) { mutableStateOf(false) }
    var isLiveTranslateEnabled by remember(sessionResetToken) { mutableStateOf(false) }
    var isFancyFontBarOpen by remember(sessionResetToken) { mutableStateOf(false) }
    var isDateTimeBarOpen by remember(sessionResetToken) { mutableStateOf(false) }
    var translateDirection by remember(settings.activeLanguage, sessionResetToken) {
        mutableStateOf(
            if (settings.activeLanguage == KeyboardLanguage.ARABIC) TranslationDirection.AR_TO_EN
            else TranslationDirection.EN_TO_AR
        )
    }
    var translateFeedback by remember(sessionResetToken) { mutableStateOf<String?>(null) }
    var liveTranslateSourceText by remember(sessionResetToken) { mutableStateOf("") }
    var liveCommittedLength by remember(sessionResetToken) { mutableIntStateOf(0) }
    var isLiveTranslating by remember(sessionResetToken) { mutableStateOf(false) }
    var pendingSuggestionAction by remember(sessionResetToken) { mutableStateOf<PendingSuggestionAction?>(null) }
    var suggestionConfirmationMessage by remember(sessionResetToken) { mutableStateOf<String?>(null) }
    var activeEmojiCategory by remember {
        mutableStateOf(
            com.example.engine.EmojiCategory.entries.firstOrNull { it.id == settings.lastEmojiCategoryId }
                ?: com.example.engine.EmojiCategory.SMILEYS
        )
    }
    LaunchedEffect(settings.lastEmojiCategoryId) {
        val persisted = com.example.engine.EmojiCategory.entries.firstOrNull { it.id == settings.lastEmojiCategoryId }
        if (persisted != null) {
            activeEmojiCategory = persisted
        }
    }
    val locallyHiddenSuggestions = remember { mutableStateListOf<String>() }

    val geminiChatState = geminiChatUiStateFlow?.collectAsState()?.value ?: GeminiChatUiState()
    var geminiPromptDraft by remember(sessionResetToken) { mutableStateOf("") }
    LaunchedEffect(geminiChatState.isOpen) {
        if (geminiChatState.isOpen) {
            isTranslateBarOpen = false
            isLiveTranslateEnabled = false
            isFancyFontBarOpen = false
            isDateTimeBarOpen = false
            overlayDrawingActive = false
            panelMode = ImePanelMode.KEYS
        } else {
            geminiPromptDraft = ""
        }
    }
    val isGeminiChatTypingActive = geminiChatState.isOpen && panelMode == ImePanelMode.KEYS
    val isLiveTranslationActive = !isGeminiChatTypingActive && isTranslateBarOpen && isLiveTranslateEnabled

    // Unified Smart Swipe-Delete & Reverse-Restore state (supports normal IME, Live Translate, and Preview/Test mode).
    // Note: deletedUndoCountFlow is intentionally NOT collected at the root panel level so Backspace taps/repeats
    // never trigger full-keyboard recomposition; only the single Delete key visual subscribes to it.
    val liveTranslateDeletedStack = remember(sessionResetToken) { SmartDeletedWordsStack() }
    var liveTranslatePendingFreshDelete by remember(sessionResetToken) { mutableStateOf(false) }
    var liveTranslateUndoCount by remember(sessionResetToken) { mutableIntStateOf(0) }
    var fallbackPreviewUndoCount by remember(sessionResetToken) { mutableIntStateOf(0) }
    fun currentSmartUndoCount(): Int = when {
        isLiveTranslationActive -> liveTranslateUndoCount
        deletedUndoCountFlow != null -> deletedUndoCountFlow.value
        else -> fallbackPreviewUndoCount
    }
    var smartDeleteHudState by remember(sessionResetToken) { mutableStateOf(SmartDeleteHudState()) }
    var smartDeleteGestureActive by remember(sessionResetToken) { mutableStateOf(false) }
    var smartDeleteHudDismissSeq by remember(sessionResetToken) { mutableIntStateOf(0) }

    val imeDensityVal = LocalDensity.current.density
    val imeContentCoordsRef = remember { LayoutCoordsRef() }
    var showClipboardQuickPopup by remember(sessionResetToken) { mutableStateOf(false) }
    var clipboardQuickAnchorBounds by remember(sessionResetToken) { mutableStateOf<Rect?>(null) }
    var clipboardQuickPlaceBelow by remember(sessionResetToken) { mutableStateOf(false) }
    var clipboardQuickSelectedAction by remember(sessionResetToken) { mutableStateOf(ClipboardQuickAction.SELECT_ALL) }

    var showEmojiQuickPopup by remember(sessionResetToken) { mutableStateOf(false) }
    var emojiQuickAnchorBounds by remember(sessionResetToken) { mutableStateOf<Rect?>(null) }
    var emojiQuickItems by remember(sessionResetToken) { mutableStateOf<List<String>>(emptyList()) }
    var emojiQuickSelectedIndex by remember(sessionResetToken) { mutableIntStateOf(0) }

    var showSwipeDeleteModePopup by remember(sessionResetToken) { mutableStateOf(false) }
    var swipeDeleteModeAnchorBounds by remember(sessionResetToken) { mutableStateOf<Rect?>(null) }
    var swipeDeleteModeSelectedIndex by remember(sessionResetToken) { mutableIntStateOf(1) }

    var showSymbolsQuickPopup by remember(sessionResetToken) { mutableStateOf(false) }
    var symbolsQuickAnchorBounds by remember(sessionResetToken) { mutableStateOf<Rect?>(null) }
    var symbolsQuickSelectedIndex by remember(sessionResetToken) { mutableIntStateOf(0) }

    var showEnterQuickPopup by remember(sessionResetToken) { mutableStateOf(false) }
    var enterQuickAnchorBounds by remember(sessionResetToken) { mutableStateOf<Rect?>(null) }
    var enterQuickSelectedIndex by remember(sessionResetToken) { mutableIntStateOf(1) }

    var showAiArcQuickPopup by remember(sessionResetToken) { mutableStateOf(false) }
    var aiArcQuickAnchorBounds by remember(sessionResetToken) { mutableStateOf<Rect?>(null) }
    var aiArcHoveredAction by remember(sessionResetToken) { mutableStateOf<AiArcQuickAction?>(null) }

    var showMrArcToolsPopup by remember(sessionResetToken) { mutableStateOf(false) }
    var mrArcAnchorBounds by remember(sessionResetToken) { mutableStateOf<Rect?>(null) }
    var mrArcHoveredNode by remember(sessionResetToken) { mutableStateOf<MrArcNode?>(null) }
    val toolsDispatchRef = remember { ToolsDispatchHolder() }

    fun dismissAllFloatingPopups() {
        showClipboardQuickPopup = false
        clipboardQuickAnchorBounds = null
        showEmojiQuickPopup = false
        emojiQuickAnchorBounds = null
        showSwipeDeleteModePopup = false
        swipeDeleteModeAnchorBounds = null
        showSymbolsQuickPopup = false
        symbolsQuickAnchorBounds = null
        showEnterQuickPopup = false
        enterQuickAnchorBounds = null
        showAiArcQuickPopup = false
        aiArcQuickAnchorBounds = null
        aiArcHoveredAction = null
        showMrArcToolsPopup = false
        mrArcAnchorBounds = null
        mrArcHoveredNode = null
        showMrRowCustomizeDialog = false
    }

    fun showTransientHudFeedback(message: String) {
        smartDeleteHudState = SmartDeleteHudState(
            isActive = true,
            direction = 2,
            speedTier = SwipeSpeedTier.MEDIUM,
            wordsAffectedInGesture = 1,
            undoAvailableCount = currentSmartUndoCount(),
            didFullSweep = true,
            customMessage = message
        )
        smartDeleteHudDismissSeq += 1
    }

    fun resolveAnchorInRoot(anchorCoords: LayoutCoordinates?): Rect? {
        val root = imeContentCoordsRef.value ?: return null
        if (!root.isAttached || anchorCoords == null || !anchorCoords.isAttached) return null
        return root.localBoundingBoxOf(anchorCoords, clipBounds = false)
    }

    fun startClipboardQuickPopup(anchorCoords: LayoutCoordinates?, placeBelow: Boolean) {
        dismissAllFloatingPopups()
        val bounds = resolveAnchorInRoot(anchorCoords)
        clipboardQuickAnchorBounds = bounds
        clipboardQuickPlaceBelow = placeBelow
        clipboardQuickSelectedAction = ClipboardQuickPopupMetrics.resolveSelectedAction(
            anchorBounds = bounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = 0f,
            totalDyPx = 0f,
            density = imeDensityVal
        )
        showClipboardQuickPopup = true
    }

    fun dragClipboardQuickPopup(totalDxPx: Float, totalDyPx: Float) {
        if (!showClipboardQuickPopup) return
        clipboardQuickSelectedAction = ClipboardQuickPopupMetrics.resolveSelectedAction(
            anchorBounds = clipboardQuickAnchorBounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = totalDxPx,
            totalDyPx = totalDyPx,
            density = imeDensityVal
        )
    }

    fun executeClipboardQuickAction(action: ClipboardQuickAction) {
        showClipboardQuickPopup = false
        clipboardQuickAnchorBounds = null
        if (action == ClipboardQuickAction.CANCEL) {
            return
        }
        when (action) {
            ClipboardQuickAction.COPY -> {
                if (!callbacks.onCopyExistingToClipboard()) {
                    callbacks.onCopySelection()
                }
            }
            ClipboardQuickAction.CUT -> {
                if (!callbacks.onCutExistingToClipboard()) {
                    callbacks.onCut()
                }
            }
            ClipboardQuickAction.PASTE -> {
                callbacks.onPasteFromSystem()
            }
            ClipboardQuickAction.SELECT_ALL -> {
                callbacks.onSelectAll()
            }
            ClipboardQuickAction.CANCEL -> Unit
        }
        showTransientHudFeedback(action.feedbackAr)
    }

    fun releaseClipboardQuickPopup(commit: Boolean) {
        if (commit && showClipboardQuickPopup) {
            executeClipboardQuickAction(clipboardQuickSelectedAction)
        } else {
            showClipboardQuickPopup = false
            clipboardQuickAnchorBounds = null
        }
    }

    fun startEmojiQuickPopup(anchorCoords: LayoutCoordinates?) {
        dismissAllFloatingPopups()
        val items = EmojiQuickPopupMetrics.buildDisplayEmojis(
            recentEmojis = settings.recentEmojis,
            skinTonePreferences = settings.emojiSkinTones
        )
        val bounds = resolveAnchorInRoot(anchorCoords)
        emojiQuickItems = items
        emojiQuickAnchorBounds = bounds
        emojiQuickSelectedIndex = EmojiQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = bounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = 0f,
            density = imeDensityVal,
            count = items.size
        )
        showEmojiQuickPopup = items.isNotEmpty()
    }

    fun dragEmojiQuickPopup(totalDxPx: Float) {
        if (!showEmojiQuickPopup || emojiQuickItems.isEmpty()) return
        emojiQuickSelectedIndex = EmojiQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = emojiQuickAnchorBounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = totalDxPx,
            density = imeDensityVal,
            count = emojiQuickItems.size
        )
    }

    fun executeEmojiQuickInsert(emoji: String) {
        showEmojiQuickPopup = false
        emojiQuickAnchorBounds = null
        callbacks.onInsertEmoji(emoji)
    }

    fun releaseEmojiQuickPopup(commit: Boolean) {
        if (commit && showEmojiQuickPopup && emojiQuickItems.isNotEmpty()) {
            val chosen = emojiQuickItems.getOrElse(emojiQuickSelectedIndex) {
                emojiQuickItems.last()
            }
            executeEmojiQuickInsert(chosen)
        } else {
            showEmojiQuickPopup = false
            emojiQuickAnchorBounds = null
        }
    }

    fun startSwipeDeleteModePopup(anchorCoords: LayoutCoordinates?) {
        dismissAllFloatingPopups()
        val bounds = resolveAnchorInRoot(anchorCoords)
        swipeDeleteModeAnchorBounds = bounds
        swipeDeleteModeSelectedIndex = SwipeDeleteModePopupMetrics.orderedModes
            .indexOf(settings.swipeDeleteMode)
            .coerceAtLeast(0)
        showSwipeDeleteModePopup = true
    }

    fun dragSwipeDeleteModePopup(totalDxPx: Float) {
        if (!showSwipeDeleteModePopup) return
        swipeDeleteModeSelectedIndex = SwipeDeleteModePopupMetrics.resolveSelectedIndex(
            anchorBounds = swipeDeleteModeAnchorBounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = totalDxPx,
            density = imeDensityVal
        )
    }

    fun executeSwipeDeleteModeSelect(mode: SwipeDeleteMode) {
        showSwipeDeleteModePopup = false
        swipeDeleteModeAnchorBounds = null
        callbacks.onSetSwipeDeleteMode(mode)
        showTransientHudFeedback("✓ وضع الحذف بالسحب: ${mode.labelAr}")
    }

    fun releaseSwipeDeleteModePopup(commit: Boolean) {
        if (commit && showSwipeDeleteModePopup) {
            val chosen = SwipeDeleteModePopupMetrics.orderedModes.getOrElse(swipeDeleteModeSelectedIndex) {
                settings.swipeDeleteMode
            }
            executeSwipeDeleteModeSelect(chosen)
        } else {
            showSwipeDeleteModePopup = false
            swipeDeleteModeAnchorBounds = null
        }
    }

    fun startSymbolsQuickPopup(anchorCoords: LayoutCoordinates?) {
        dismissAllFloatingPopups()
        val bounds = resolveAnchorInRoot(anchorCoords)
        symbolsQuickAnchorBounds = bounds
        symbolsQuickSelectedIndex = SymbolsQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = bounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = 0f,
            density = imeDensityVal
        )
        showSymbolsQuickPopup = true
    }

    fun dragSymbolsQuickPopup(totalDxPx: Float, totalDyPx: Float) {
        if (!showSymbolsQuickPopup) return
        symbolsQuickSelectedIndex = SymbolsQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = symbolsQuickAnchorBounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = totalDxPx,
            density = imeDensityVal,
            totalDyPx = totalDyPx
        )
    }

    fun executeSymbolsQuickAction(action: SymbolsQuickAction) {
        showSymbolsQuickPopup = false
        symbolsQuickAnchorBounds = null
        when (action) {
            SymbolsQuickAction.KEYBOARD_PICKER -> {
                callbacks.onShowKeyboardPicker()
            }
            SymbolsQuickAction.SETTINGS -> {
                callbacks.onOpenSettings()
            }
            SymbolsQuickAction.TOGGLE_TOOLBAR -> {
                val next = !settings.showTopBar
                callbacks.onSetShowTopBar(next)
                showTransientHudFeedback(if (next) "✓ تم إظهار شريط الأدوات" else "✓ تم إخفاء شريط الأدوات")
            }
            SymbolsQuickAction.TOGGLE_NUMBERS -> {
                val next = !settings.showNumberRow
                callbacks.onSetShowNumberRow(next)
                showTransientHudFeedback(if (next) "✓ تم إظهار صف الأرقام" else "✓ تم إخفاء صف الأرقام")
            }
            SymbolsQuickAction.TOGGLE_ALL -> {
                val hideAll = settings.showTopBar || settings.showNumberRow
                val nextVisible = !hideAll
                callbacks.onSetShowTopBar(nextVisible)
                callbacks.onSetShowNumberRow(nextVisible)
                showTransientHudFeedback(
                    if (nextVisible) "✓ تم إظهار الشريط وصف الأرقام"
                    else "✓ تم إخفاء الشريط وصف الأرقام"
                )
            }
        }
    }

    fun releaseSymbolsQuickPopup(commit: Boolean) {
        if (commit && showSymbolsQuickPopup) {
            if (symbolsQuickSelectedIndex < 0) {
                showSymbolsQuickPopup = false
                symbolsQuickAnchorBounds = null
            } else {
                val chosen = SymbolsQuickPopupMetrics.orderedActions.getOrElse(symbolsQuickSelectedIndex) {
                    SymbolsQuickAction.KEYBOARD_PICKER
                }
                executeSymbolsQuickAction(chosen)
            }
        } else {
            showSymbolsQuickPopup = false
            symbolsQuickAnchorBounds = null
        }
    }

    fun startEnterQuickPopup(anchorCoords: LayoutCoordinates?) {
        dismissAllFloatingPopups()
        val bounds = resolveAnchorInRoot(anchorCoords)
        enterQuickAnchorBounds = bounds
        enterQuickSelectedIndex = EnterQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = bounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = 0f,
            density = imeDensityVal
        )
        showEnterQuickPopup = true
    }

    fun dragEnterQuickPopup(totalDxPx: Float) {
        if (!showEnterQuickPopup) return
        enterQuickSelectedIndex = EnterQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = enterQuickAnchorBounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            totalDxPx = totalDxPx,
            density = imeDensityVal
        )
    }

    fun executeEnterQuickAction(action: EnterQuickAction) {
        showEnterQuickPopup = false
        enterQuickAnchorBounds = null
        if (isLiveTranslationActive && liveTranslateSourceText.isNotEmpty()) {
            val pending = liveTranslateSourceText.trim()
            val lastTyped = pending.substringAfterLast(' ').trim()
            if (lastTyped.length >= 2) {
                callbacks.onLearnWord(lastTyped)
            }
            val prevLen = liveCommittedLength
            val alreadyCommitted = !isLiveTranslating && prevLen > 0
            liveTranslateSourceText = ""
            liveCommittedLength = 0
            isLiveTranslating = false
            if (alreadyCommitted || pending.isEmpty()) {
                callbacks.onEnterAction(action)
            } else {
                scope.launch {
                    val res = callbacks.onTranslateText(pending, translateDirection)
                    val translated = res.translatedText.trim().ifEmpty { pending }
                    callbacks.onApplyLiveTranslation(prevLen, translated)
                    callbacks.onEnterAction(action)
                }
            }
        } else {
            liveTranslateSourceText = ""
            liveCommittedLength = 0
            isLiveTranslating = false
            callbacks.onEnterAction(action)
        }
    }

    fun releaseEnterQuickPopup(commit: Boolean) {
        if (commit && showEnterQuickPopup) {
            val ordered = EnterQuickPopupMetrics.orderedActions(imeActionLabel.isNotBlank())
            val chosen = ordered.getOrElse(enterQuickSelectedIndex) { ordered.last() }
            executeEnterQuickAction(chosen)
        } else {
            showEnterQuickPopup = false
            enterQuickAnchorBounds = null
        }
    }

    fun toggleLiveTranslateBar() {
        overlayDrawingActive = false
        isFancyFontBarOpen = false
        isDateTimeBarOpen = false
        panelMode = ImePanelMode.KEYS
        if (isTranslateBarOpen) {
            isTranslateBarOpen = false
            isLiveTranslateEnabled = false
            liveTranslateSourceText = ""
            liveCommittedLength = 0
            isLiveTranslating = false
        } else {
            isTranslateBarOpen = true
            isLiveTranslateEnabled = true
            liveTranslateSourceText = ""
            liveCommittedLength = 0
            isLiveTranslating = false
        }
    }

    fun startAiArcOrProofreadAlternatives(anchorCoords: LayoutCoordinates?) {
        dismissAllFloatingPopups()
        val hasActiveProofread = aiProofreadUiStateFlow?.value?.hasActiveProofread == true
        if (hasActiveProofread) {
            callbacks.onAiProofreadLongPress()
        } else {
            callbacks.onAiSmartReplyLongPress()
        }
    }

    fun dragAiArcQuickPopup(totalDxPx: Float, totalDyPx: Float) {
        if (!showAiArcQuickPopup) return
        aiArcHoveredAction = AiArcQuickPopupMetrics.resolveHoveredAction(
            anchorBounds = aiArcQuickAnchorBounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            containerHeightPx = imeContentCoordsRef.value?.size?.height ?: 0,
            totalDxPx = totalDxPx,
            totalDyPx = totalDyPx,
            density = imeDensityVal
        )
    }

    fun executeAiArcQuickAction(action: AiArcQuickAction) {
        showAiArcQuickPopup = false
        aiArcQuickAnchorBounds = null
        aiArcHoveredAction = null
        when (action) {
            AiArcQuickAction.SETTINGS -> callbacks.onOpenSettings()
            AiArcQuickAction.SYMBOLS -> {
                overlayDrawingActive = false
                isTranslateBarOpen = false
                isFancyFontBarOpen = false
                isDateTimeBarOpen = false
                panelMode = ImePanelMode.KEYS
                keyboardLayer = if (keyboardLayer == KeyboardLayer.SYMBOLS_2) {
                    KeyboardLayer.LETTERS
                } else {
                    KeyboardLayer.SYMBOLS_2
                }
            }
        }
    }

    fun releaseAiArcQuickPopup(commit: Boolean) {
        if (!showAiArcQuickPopup) return
        if (!commit) {
            showAiArcQuickPopup = false
            aiArcQuickAnchorBounds = null
            aiArcHoveredAction = null
            return
        }
        val hovered = aiArcHoveredAction
        if (hovered != null) {
            executeAiArcQuickAction(hovered)
        }
        // If hovered == null (stationary long-press release), keep the 2-button popup visible
        // so the user can tap Settings or Symbols directly or tap outside to dismiss.
    }

    fun startMrArcToolsPopup(anchorCoords: LayoutCoordinates?) {
        dismissAllFloatingPopups()
        mrArcAnchorBounds = resolveAnchorInRoot(anchorCoords)
        mrArcHoveredNode = null
        showMrArcToolsPopup = true
    }

    fun dragMrArcToolsPopup(totalDxPx: Float, totalDyPx: Float) {
        if (!showMrArcToolsPopup) return
        val nodes = MrArcToolsMetrics.buildArcNodes(settings.toolbarOrder)
        mrArcHoveredNode = MrArcToolsMetrics.resolveHoveredNode(
            nodes = nodes,
            anchorBounds = mrArcAnchorBounds,
            containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
            containerHeightPx = imeContentCoordsRef.value?.size?.height ?: 0,
            totalDxPx = totalDxPx,
            totalDyPx = totalDyPx,
            density = imeDensityVal
        )
    }

    fun executeMrArcNode(node: MrArcNode) {
        showMrArcToolsPopup = false
        mrArcAnchorBounds = null
        mrArcHoveredNode = null
        when (node) {
            is MrArcNode.Tool -> toolsDispatchRef.onClickTool(node.tool)
            MrArcNode.CustomizeMrRow -> {
                showMrRowCustomizeDialog = true
            }
            MrArcNode.Cancel -> Unit
        }
    }

    fun cycleMrNumberRowDisplay() {
        val options = localMrRowDisplayOptions
            .distinct()
            .take(MrRowDisplayOption.MAX_SELECTED)
            .ifEmpty { MrRowDisplayOption.defaultSelection }
        val nextIdx = if (options.size <= 1) 0 else (mrRowCycleIndex + 1) % options.size
        mrRowCycleIndex = nextIdx
        when (val chosen = options[nextIdx]) {
            MrRowDisplayOption.NUMBERS -> {
                isTranslateBarOpen = false
                isLiveTranslateEnabled = false
                isFancyFontBarOpen = false
                isDateTimeBarOpen = false
                panelMode = ImePanelMode.KEYS
                numberRowMode = NumberRowContentMode.NUMBERS
            }
            MrRowDisplayOption.SUGGESTIONS -> {
                isTranslateBarOpen = false
                isLiveTranslateEnabled = false
                isFancyFontBarOpen = false
                isDateTimeBarOpen = false
                panelMode = ImePanelMode.KEYS
                numberRowMode = NumberRowContentMode.SUGGESTIONS
            }
            MrRowDisplayOption.FORMAT -> {
                isTranslateBarOpen = false
                isLiveTranslateEnabled = false
                isFancyFontBarOpen = false
                isDateTimeBarOpen = false
                panelMode = ImePanelMode.KEYS
                numberRowMode = NumberRowContentMode.FORMAT
            }
            else -> {
                val tool = chosen.toToolbarToolOrNull()
                if (tool != null) {
                    toolsDispatchRef.onClickTool(tool)
                }
            }
        }
    }

    fun releaseMrArcToolsPopup(commit: Boolean) {
        if (!showMrArcToolsPopup) return
        if (!commit) {
            showMrArcToolsPopup = false
            mrArcAnchorBounds = null
            mrArcHoveredNode = null
            return
        }
        val hovered = mrArcHoveredNode
        if (hovered != null) {
            executeMrArcNode(hovered)
        }
        // If hovered == null (stationary long-press release), keep the scrollable left semicircle open
        // so the user can scroll through all tools, tap any tool, or tap the interior X cancel button.
    }

    fun applyNumberRowSwipeVisibility(visible: Boolean) {
        if (settings.showNumberRow != visible) {
            callbacks.onSetShowNumberRow(visible)
        }
        showTransientHudFeedback(if (visible) "✓ تم إظهار صف الأرقام" else "✓ تم إخفاء صف الأرقام")
    }

    fun markLocalSmartDeletePendingFreshSession() {
        if (!liveTranslateDeletedStack.isEmpty) {
            liveTranslatePendingFreshDelete = true
        }
    }

    fun prepareLiveTranslateDeleteIfNeeded() {
        if (liveTranslatePendingFreshDelete) {
            liveTranslateDeletedStack.clear()
            liveTranslatePendingFreshDelete = false
        }
    }

    fun handleSmartDeleteGestureStart() {
        smartDeleteGestureActive = true
        smartDeleteHudState = SmartDeleteHudState(
            isActive = true,
            direction = 0,
            speedTier = SwipeSpeedTier.SLOW,
            wordsAffectedInGesture = 0,
            undoAvailableCount = currentSmartUndoCount(),
            lastWordPreview = "",
            didFullSweep = false
        )
    }

    fun handleSmartDeleteGestureEnd() {
        smartDeleteGestureActive = false
        if (smartDeleteHudState.didFullSweep || smartDeleteHudState.wordsAffectedInGesture > 0) {
            smartDeleteHudDismissSeq += 1
        } else {
            smartDeleteHudState = smartDeleteHudState.copy(isActive = false, direction = 0)
        }
    }

    fun executeSmartDeleteAction(
        action: SmartDeleteAction,
        speedTier: SwipeSpeedTier,
        fromTap: Boolean = false
    ) {
        val isCharMode = settings.swipeDeleteMode == SwipeDeleteMode.CHARACTERS
        when (action) {
            SmartDeleteAction.DeleteWord -> {
                if (isGeminiChatTypingActive) {
                    if (geminiPromptDraft.isNotEmpty()) {
                        geminiPromptDraft = if (isCharMode) {
                            TextDeletionHelper.dropLastGrapheme(geminiPromptDraft)
                        } else {
                            val len = TextDeletionHelper.trailingWordLength(geminiPromptDraft)
                            geminiPromptDraft.dropLast(len)
                        }
                    }
                    return
                }
                if (isLiveTranslationActive) {
                    if (liveTranslateSourceText.isNotEmpty()) {
                        prepareLiveTranslateDeleteIfNeeded()
                        val removed = if (isCharMode) {
                            val nextText = TextDeletionHelper.dropLastGrapheme(liveTranslateSourceText)
                            val ch = liveTranslateSourceText.substring(nextText.length)
                            liveTranslateSourceText = nextText
                            if (ch.isNotEmpty()) liveTranslateDeletedStack.recordDeletedChar(ch)
                            ch
                        } else {
                            val len = TextDeletionHelper.trailingWordLength(liveTranslateSourceText)
                            val word = liveTranslateSourceText.substring(liveTranslateSourceText.length - len)
                            liveTranslateSourceText = liveTranslateSourceText.dropLast(len)
                            liveTranslateDeletedStack.recordDeletedWord(word)
                            word
                        }
                        liveTranslateUndoCount = liveTranslateDeletedStack.size
                        if (liveTranslateSourceText.isEmpty()) {
                            callbacks.onApplyLiveTranslation(liveCommittedLength, "")
                            liveCommittedLength = 0
                        }
                        val nextCount = if (!fromTap && smartDeleteHudState.direction == -1 && !smartDeleteHudState.didFullSweep) {
                            smartDeleteHudState.wordsAffectedInGesture + 1
                        } else 1
                        smartDeleteHudState = SmartDeleteHudState(
                            isActive = true,
                            direction = -1,
                            speedTier = speedTier,
                            wordsAffectedInGesture = nextCount,
                            undoAvailableCount = liveTranslateUndoCount,
                            lastWordPreview = removed,
                            didFullSweep = false
                        )
                    }
                } else {
                    val deleted = if (isCharMode) {
                        callbacks.onDeleteCharCaptured()
                    } else {
                        callbacks.onDeleteWordCaptured()
                    }
                    if (deletedUndoCountFlow == null && deleted != null) {
                        fallbackPreviewUndoCount += 1
                    }
                    val nextUndo = deletedUndoCountFlow?.value ?: fallbackPreviewUndoCount
                    val nextCount = if (!fromTap && smartDeleteHudState.direction == -1 && !smartDeleteHudState.didFullSweep) {
                        smartDeleteHudState.wordsAffectedInGesture + 1
                    } else 1
                    smartDeleteHudState = SmartDeleteHudState(
                        isActive = true,
                        direction = -1,
                        speedTier = speedTier,
                        wordsAffectedInGesture = nextCount,
                        undoAvailableCount = nextUndo,
                        lastWordPreview = deleted.orEmpty(),
                        didFullSweep = false
                    )
                }
            }
            SmartDeleteAction.DeleteAll -> {
                if (isLiveTranslationActive) {
                    if (liveTranslateSourceText.isNotEmpty()) {
                        prepareLiveTranslateDeleteIfNeeded()
                        val count = liveTranslateDeletedStack.recordDeletedAll(liveTranslateSourceText)
                        liveTranslateSourceText = ""
                        callbacks.onApplyLiveTranslation(liveCommittedLength, "")
                        liveCommittedLength = 0
                        liveTranslateUndoCount = liveTranslateDeletedStack.size
                        smartDeleteHudState = SmartDeleteHudState(
                            isActive = true,
                            direction = -1,
                            speedTier = SwipeSpeedTier.FAST,
                            wordsAffectedInGesture = count,
                            undoAvailableCount = liveTranslateUndoCount,
                            lastWordPreview = "",
                            didFullSweep = true
                        )
                    }
                } else {
                    val count = callbacks.onDeleteAllText()
                    if (count > 0) {
                        if (deletedUndoCountFlow == null) {
                            fallbackPreviewUndoCount += count
                        }
                        val nextUndo = deletedUndoCountFlow?.value ?: fallbackPreviewUndoCount
                        smartDeleteHudState = SmartDeleteHudState(
                            isActive = true,
                            direction = -1,
                            speedTier = SwipeSpeedTier.FAST,
                            wordsAffectedInGesture = count,
                            undoAvailableCount = nextUndo,
                            lastWordPreview = "",
                            didFullSweep = true
                        )
                    } else if (deletedUndoCountFlow == null) {
                        // Legacy caller that only hooked onDeleteWord without onDeleteAllText
                        val deleted = if (isCharMode) callbacks.onDeleteCharCaptured() else callbacks.onDeleteWordCaptured()
                        if (deleted != null) fallbackPreviewUndoCount += 1
                        smartDeleteHudState = SmartDeleteHudState(
                            isActive = true,
                            direction = -1,
                            speedTier = SwipeSpeedTier.FAST,
                            wordsAffectedInGesture = (smartDeleteHudState.wordsAffectedInGesture + 1).coerceAtLeast(1),
                            undoAvailableCount = fallbackPreviewUndoCount,
                            lastWordPreview = deleted.orEmpty(),
                            didFullSweep = false
                        )
                    }
                }
            }
            SmartDeleteAction.RestoreWord -> {
                if (isLiveTranslationActive) {
                    val restored = if (isCharMode) liveTranslateDeletedStack.popChar() else liveTranslateDeletedStack.popWord()
                    if (restored != null) {
                        liveTranslateSourceText += restored
                        liveTranslateUndoCount = liveTranslateDeletedStack.size
                        val nextCount = if (smartDeleteHudState.direction == 1 && !smartDeleteHudState.didFullSweep) {
                            smartDeleteHudState.wordsAffectedInGesture + 1
                        } else 1
                        smartDeleteHudState = SmartDeleteHudState(
                            isActive = true,
                            direction = 1,
                            speedTier = speedTier,
                            wordsAffectedInGesture = nextCount,
                            undoAvailableCount = liveTranslateUndoCount,
                            lastWordPreview = restored,
                            didFullSweep = false
                        )
                    }
                } else {
                    val restored = if (isCharMode) {
                        callbacks.onRestoreDeletedChar()
                    } else {
                        callbacks.onRestoreDeletedWord()
                    }
                    if (restored != null) {
                        if (deletedUndoCountFlow == null) {
                            fallbackPreviewUndoCount = (fallbackPreviewUndoCount - 1).coerceAtLeast(0)
                        }
                        val nextUndo = deletedUndoCountFlow?.value ?: fallbackPreviewUndoCount
                        val nextCount = if (smartDeleteHudState.direction == 1 && !smartDeleteHudState.didFullSweep) {
                            smartDeleteHudState.wordsAffectedInGesture + 1
                        } else 1
                        smartDeleteHudState = SmartDeleteHudState(
                            isActive = true,
                            direction = 1,
                            speedTier = speedTier,
                            wordsAffectedInGesture = nextCount,
                            undoAvailableCount = nextUndo,
                            lastWordPreview = restored,
                            didFullSweep = false
                        )
                    }
                }
            }
            SmartDeleteAction.RestoreAll -> {
                if (isLiveTranslationActive) {
                    val (restoredText, count) = liveTranslateDeletedStack.popAll()
                    if (count > 0) {
                        liveTranslateSourceText += restoredText
                        liveTranslateUndoCount = liveTranslateDeletedStack.size
                        smartDeleteHudState = SmartDeleteHudState(
                            isActive = true,
                            direction = 1,
                            speedTier = SwipeSpeedTier.FAST,
                            wordsAffectedInGesture = count,
                            undoAvailableCount = liveTranslateUndoCount,
                            lastWordPreview = "",
                            didFullSweep = true
                        )
                    }
                } else {
                    val count = callbacks.onRestoreAllDeletedWords()
                    if (count > 0) {
                        if (deletedUndoCountFlow == null) {
                            fallbackPreviewUndoCount = 0
                        }
                        val nextUndo = deletedUndoCountFlow?.value ?: fallbackPreviewUndoCount
                        smartDeleteHudState = SmartDeleteHudState(
                            isActive = true,
                            direction = 1,
                            speedTier = SwipeSpeedTier.FAST,
                            wordsAffectedInGesture = count,
                            undoAvailableCount = nextUndo,
                            lastWordPreview = "",
                            didFullSweep = true
                        )
                    }
                }
            }
            SmartDeleteAction.SelectAll -> {
                callbacks.onSelectAll()
                smartDeleteHudState = SmartDeleteHudState(
                    isActive = true,
                    direction = 2,
                    speedTier = SwipeSpeedTier.MEDIUM,
                    wordsAffectedInGesture = 1,
                    undoAvailableCount = currentSmartUndoCount(),
                    lastWordPreview = "",
                    didFullSweep = true,
                    customMessage = "✓ تم تحديد كل النص"
                )
            }
        }
        if (fromTap && smartDeleteHudState.isActive) {
            smartDeleteHudDismissSeq += 1
        }
    }

    val translationSuggestions = remember(
        liveTranslateSourceText,
        translateDirection,
        isLiveTranslationActive,
        settings.hiddenSuggestions,
        locallyHiddenSuggestions.size
    ) {
        if (isLiveTranslationActive) {
            callbacks.onGetTranslationSuggestions(liveTranslateSourceText, translateDirection)
                .filterNot { item ->
                    val norm = ArabicNormalizer.normalize(item.text)
                    settings.hiddenSuggestions.contains(norm) || locallyHiddenSuggestions.contains(norm)
                }
        } else {
            emptyList()
        }
    }

    LaunchedEffect(showResizeHint) {
        if (showResizeHint) {
            delay(1800)
            showResizeHint = false
        }
    }
    LaunchedEffect(showVoiceHint) {
        if (showVoiceHint) {
            delay(2200)
            showVoiceHint = false
        }
    }
    LaunchedEffect(voiceLevelFeedback) {
        if (voiceLevelFeedback != null) {
            delay(1800)
            voiceLevelFeedback = null
        }
    }
    LaunchedEffect(translateFeedback) {
        if (translateFeedback != null) {
            delay(2200)
            translateFeedback = null
        }
    }
    LaunchedEffect(suggestionConfirmationMessage) {
        if (suggestionConfirmationMessage != null) {
            delay(2600)
            suggestionConfirmationMessage = null
        }
    }
    LaunchedEffect(translateClearToken) {
        if (translateClearToken > 0) {
            liveTranslateSourceText = ""
            liveCommittedLength = 0
            markLocalSmartDeletePendingFreshSession()
        }
    }
    LaunchedEffect(smartDeleteHudDismissSeq, smartDeleteGestureActive) {
        if (!smartDeleteGestureActive && smartDeleteHudState.isActive) {
            delay(if (smartDeleteHudState.didFullSweep) 1350L else 650L)
            if (!smartDeleteGestureActive) {
                smartDeleteHudState = smartDeleteHudState.copy(isActive = false, direction = 0)
            }
        }
    }
    LaunchedEffect(liveTranslateSourceText, translateDirection, isTranslateBarOpen, isLiveTranslateEnabled) {
        if (isTranslateBarOpen && isLiveTranslateEnabled && liveTranslateSourceText.isNotEmpty()) {
            delay(60)
            val currentSource = liveTranslateSourceText
            val trailingSpace = if (currentSource.endsWith(" ")) " " else ""
            val sourceTrimmed = currentSource.trim()
            if (sourceTrimmed.isNotEmpty()) {
                isLiveTranslating = true
                try {
                    val res = callbacks.onTranslateText(sourceTrimmed, translateDirection)
                    val translatedCore = res.translatedText.trim().ifEmpty { sourceTrimmed }
                    val finalOutput = translatedCore + trailingSpace
                    if (isTranslateBarOpen && isLiveTranslateEnabled && liveTranslateSourceText == currentSource) {
                        callbacks.onApplyLiveTranslation(liveCommittedLength, finalOutput)
                        liveCommittedLength = finalOutput.length
                    }
                } finally {
                    isLiveTranslating = false
                }
            } else if (trailingSpace.isNotEmpty()) {
                callbacks.onApplyLiveTranslation(liveCommittedLength, trailingSpace)
                liveCommittedLength = trailingSpace.length
            }
        } else {
            isLiveTranslating = false
        }
    }

    val activeKeyboardHeightDp = if (isResizeDragging) dragHeightDp else localKeyboardHeightDp
    val activeVoiceLevelPercent = voiceLevelDragPercent.roundToInt().coerceIn(10, 100)

    val supportsGpuBlur = BackgroundRenderHelper.supportsHardwareBlur
    val initialBgBitmap = remember(
        settings.backgroundPreset,
        settings.customBackgroundPath,
        settings.backgroundBlur,
        supportsGpuBlur
    ) {
        BackgroundRenderHelper.cachedBitmap(
            preset = settings.backgroundPreset,
            customPath = settings.customBackgroundPath,
            blurRadius = settings.backgroundBlur,
            gpuBlur = supportsGpuBlur
        )
    }
    var loadedBgBitmap by remember(settings.backgroundPreset, settings.customBackgroundPath) {
        mutableStateOf(initialBgBitmap)
    }
    LaunchedEffect(
        settings.backgroundPreset,
        settings.customBackgroundPath,
        settings.backgroundBlur,
        supportsGpuBlur
    ) {
        if (settings.backgroundPreset == BackgroundPreset.DEFAULT) {
            loadedBgBitmap = null
        } else {
            val cached = BackgroundRenderHelper.cachedBitmap(
                preset = settings.backgroundPreset,
                customPath = settings.customBackgroundPath,
                blurRadius = settings.backgroundBlur,
                gpuBlur = supportsGpuBlur
            )
            if (cached != null) {
                loadedBgBitmap = cached
            } else {
                loadedBgBitmap = BackgroundRenderHelper.loadBackgroundBitmapAsync(
                    context = context,
                    preset = settings.backgroundPreset,
                    customPath = settings.customBackgroundPath,
                    blurRadius = settings.backgroundBlur,
                    gpuBlur = supportsGpuBlur
                )
            }
        }
    }
    val bgBitmap = if (settings.backgroundPreset == BackgroundPreset.DEFAULT) null else loadedBgBitmap

    val hasCustomBg = settings.backgroundPreset != BackgroundPreset.DEFAULT && bgBitmap != null
    val keyAlpha = if (hasCustomBg) settings.keyOpacity else 1f
    val effectivePalette = remember(basePalette, hasCustomBg, keyAlpha) {
        if (!hasCustomBg) {
            basePalette
        } else {
            basePalette.copy(
                normalKeyColor = basePalette.normalKeyColor.copy(alpha = keyAlpha),
                specialKeyColor = basePalette.specialKeyColor.copy(alpha = (keyAlpha * 0.92f).coerceIn(0.25f, 1f)),
                enterKeyColor = basePalette.enterKeyColor.copy(alpha = (keyAlpha * 0.96f).coerceIn(0.3f, 1f)),
                keyTextColor = Color.White,
                hintTextColor = Color(0xFFD1D5DB)
            )
        }
    }

    val topUtilityBarHeightDp = 42.dp
    // Unified keyboard height applied identically across Letters, Numbers, Symbols, Tools, Clipboard, Handwriting, Calculator, Format, Themes, and Emoji
    val totalPanelHeight = activeKeyboardHeightDp.dp

    val keyboardSurfaceContent: @Composable (Modifier) -> Unit = { surfaceModifier ->
        Box(
            modifier = surfaceModifier
                .background(if (panelMode == ImePanelMode.EMOJI) Color.White else effectivePalette.backgroundColor)
        ) {
            if (panelMode != ImePanelMode.EMOJI && bgBitmap != null) {
                val bgImageModifier = if (supportsGpuBlur && settings.backgroundBlur > 0.5f) {
                    Modifier.matchParentSize().blur(settings.backgroundBlur.dp)
                } else {
                    Modifier.matchParentSize()
                }
                Image(
                    bitmap = bgBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = bgImageModifier
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = settings.backgroundDarkness))
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { imeContentCoordsRef.value = it }
            ) {
            if (panelMode == ImePanelMode.EMOJI) {
                // Full pure-white Emoji picker using the exact unified keyboard height
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalPanelHeight)
                ) {
                    EmojiImePanel(
                        recentEmojis = settings.recentEmojis,
                        emojiSkinTones = settings.emojiSkinTones,
                        language = settings.activeLanguage,
                        bottomRowHeightDp = settings.bottomBarHeightDp,
                        initialCategory = activeEmojiCategory,
                        onCategoryChanged = { cat ->
                            if (activeEmojiCategory != cat) {
                                activeEmojiCategory = cat
                                callbacks.onSelectEmojiCategory(cat.id)
                            }
                        },
                        onSelectEmoji = callbacks.onInsertEmoji,
                        onSelectEmojiSkinTone = callbacks.onSelectEmojiSkinTone,
                        onBackspace = callbacks.onBackspace,
                        onOpenSettings = callbacks.onOpenSettings,
                        onOpenSymbols = {
                            keyboardLayer = KeyboardLayer.NUMBERS
                            panelMode = ImePanelMode.KEYS
                        },
                        onBackToLetters = {
                            keyboardLayer = KeyboardLayer.LETTERS
                            panelMode = ImePanelMode.KEYS
                        }
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                ) {
                    // Interactive Google Gemini Chatbot Drawer above the keyboard keys
                    if (isGeminiChatTypingActive) {
                        GeminiChatBar(
                            state = geminiChatState,
                            draftPrompt = geminiPromptDraft,
                            language = settings.activeLanguage,
                            palette = effectivePalette,
                            onSendPrompt = { promptText ->
                                geminiPromptDraft = ""
                                callbacks.onSendGeminiChatMessage(promptText)
                            },
                            onClearDraft = { geminiPromptDraft = "" },
                            onClearChat = {
                                geminiPromptDraft = ""
                                callbacks.onClearGeminiChat()
                            },
                            onCycleDialect = callbacks.onCycleGeminiChatDialect,
                            onToggleExpanded = callbacks.onToggleGeminiChatExpanded,
                            onScanScreenContext = callbacks.onScanScreenIntoGeminiChat,
                            onInsertReply = { text ->
                                callbacks.onInsertGeminiReply(text)
                            },
                            onCopyReply = { text ->
                                callbacks.onCopySuggestion(text)
                            },
                            onClose = {
                                geminiPromptDraft = ""
                                callbacks.onCloseGeminiChat()
                            }
                        )
                    }

                    // Compact Live Translation Header Bar with integrated source box
                    if (!isGeminiChatTypingActive && isTranslateBarOpen && panelMode == ImePanelMode.KEYS) {
                        SimpleTranslationHeaderBar(
                            direction = translateDirection,
                            isLiveEnabled = isLiveTranslateEnabled,
                            isTranslating = isLiveTranslating,
                            sourceText = liveTranslateSourceText,
                            isOfflineReady = isTranslatorReady,
                            palette = effectivePalette,
                            onClose = {
                                isTranslateBarOpen = false
                                isLiveTranslateEnabled = false
                                liveTranslateSourceText = ""
                                liveCommittedLength = 0
                                isLiveTranslating = false
                            },
                            onClearSource = {
                                if (liveCommittedLength > 0) {
                                    callbacks.onApplyLiveTranslation(liveCommittedLength, "")
                                }
                                liveTranslateSourceText = ""
                                liveCommittedLength = 0
                                isLiveTranslating = false
                            },
                            onSwapDirection = {
                                translateDirection = if (translateDirection == TranslationDirection.AR_TO_EN) {
                                    TranslationDirection.EN_TO_AR
                                } else {
                                    TranslationDirection.AR_TO_EN
                                }
                            },
                            onToggleLive = { enabled ->
                                isLiveTranslateEnabled = enabled
                                if (!enabled) {
                                    liveTranslateSourceText = ""
                                    liveCommittedLength = 0
                                    isLiveTranslating = false
                                }
                            }
                        )
                        if (isLiveTranslateEnabled) {
                            TranslationSuggestionsBar(
                                suggestions = translationSuggestions,
                                palette = effectivePalette,
                                onPickSuggestion = { suggestion ->
                                    liveTranslateSourceText = TranslationSuggestionEngine.applySuggestion(
                                        sourceText = liveTranslateSourceText,
                                        suggestion = suggestion
                                    )
                                },
                                onLongPressSuggestion = { text, badge ->
                                    pendingSuggestionAction = PendingSuggestionAction(text = text, badgeLabel = badge)
                                }
                            )
                        }
                    }

                    val handleClickHandwriting: () -> Unit = {
                        isTranslateBarOpen = false
                        isFancyFontBarOpen = false
                        isDateTimeBarOpen = false
                        if (settings.handwritingMode == HandwritingMode.OVERLAY) {
                            panelMode = ImePanelMode.KEYS
                            overlayDrawingActive = !overlayDrawingActive
                        } else {
                            overlayDrawingActive = false
                            panelMode = if (panelMode == ImePanelMode.HANDWRITING_PAD) {
                                ImePanelMode.KEYS
                            } else {
                                ImePanelMode.HANDWRITING_PAD
                            }
                        }
                    }
                    val handleClickThemes: () -> Unit = {
                        overlayDrawingActive = false
                        isTranslateBarOpen = false
                        isFancyFontBarOpen = false
                        isDateTimeBarOpen = false
                        panelMode = if (panelMode == ImePanelMode.THEMES) {
                            ImePanelMode.KEYS
                        } else {
                            ImePanelMode.THEMES
                        }
                    }
                    val handleClickCalculator: () -> Unit = {
                        overlayDrawingActive = false
                        isTranslateBarOpen = false
                        isFancyFontBarOpen = false
                        isDateTimeBarOpen = false
                        panelMode = if (panelMode == ImePanelMode.CALCULATOR) {
                            ImePanelMode.KEYS
                        } else {
                            ImePanelMode.CALCULATOR
                        }
                    }
                    val handleClickFormat: () -> Unit = {
                        overlayDrawingActive = false
                        isTranslateBarOpen = false
                        isFancyFontBarOpen = false
                        isDateTimeBarOpen = false
                        panelMode = if (panelMode == ImePanelMode.FORMAT) {
                            ImePanelMode.KEYS
                        } else {
                            ImePanelMode.FORMAT
                        }
                    }
                    val handleClickTranslate: () -> Unit = {
                        toggleLiveTranslateBar()
                    }
                    val handleLongPressTranslate: () -> Unit = {
                        overlayDrawingActive = false
                        isFancyFontBarOpen = false
                        isDateTimeBarOpen = false
                        panelMode = ImePanelMode.KEYS
                        isTranslateBarOpen = true
                        isLiveTranslateEnabled = true
                        liveTranslateSourceText = ""
                        liveCommittedLength = 0
                        scope.launch {
                            val feedback = callbacks.onTranslateAllText(translateDirection)
                            translateFeedback = feedback ?: "اكتب نصاً أولاً لترجمته"
                        }
                    }
                    val handleToggleIncognito: () -> Unit = {
                        panelMode = ImePanelMode.KEYS
                        callbacks.onSetIncognitoMode(!settings.incognitoModeEnabled)
                    }
                    val handleToggleFancyFontBar: () -> Unit = {
                        isDateTimeBarOpen = false
                        panelMode = ImePanelMode.KEYS
                        isFancyFontBarOpen = !isFancyFontBarOpen
                    }
                    val handleToggleDateTimeBar: () -> Unit = {
                        isFancyFontBarOpen = false
                        panelMode = ImePanelMode.KEYS
                        isDateTimeBarOpen = !isDateTimeBarOpen
                    }
                    val handleOpenClipboard: () -> Unit = {
                        overlayDrawingActive = false
                        isFancyFontBarOpen = false
                        isDateTimeBarOpen = false
                        panelMode = if (panelMode == ImePanelMode.CLIPBOARD) ImePanelMode.KEYS else ImePanelMode.CLIPBOARD
                    }
                    val handleToggleOneHanded: () -> Unit = {
                        panelMode = ImePanelMode.KEYS
                        callbacks.onSetOneHandedMode(!settings.oneHandedModeEnabled)
                    }

                    val numberRowToolsState = NumberRowToolsState(
                        isShowingSuggestions = isNumberRowShowingSuggestions,
                        numberRowMode = numberRowMode,
                        toolbarOrder = settings.toolbarOrder,
                        toolbarVisibleTools = settings.toolbarVisibleTools,
                        isHandwritingActive = panelMode == ImePanelMode.HANDWRITING_PAD || overlayDrawingActive,
                        isTranslateActive = isTranslateBarOpen && isLiveTranslateEnabled,
                        isThemesActive = panelMode == ImePanelMode.THEMES,
                        isCalculatorActive = panelMode == ImePanelMode.CALCULATOR,
                        isFormatActive = numberRowMode == NumberRowContentMode.FORMAT || panelMode == ImePanelMode.FORMAT,
                        isVoiceListening = voiceListeningMode != VoiceListeningMode.IDLE,
                        isIncognitoActive = settings.incognitoModeEnabled,
                        isFancyFontActive = settings.fancyFontStyle != FancyFontStyle.OFF || isFancyFontBarOpen,
                        isDateTimeActive = isDateTimeBarOpen,
                        isClipboardActive = panelMode == ImePanelMode.CLIPBOARD,
                        isOneHandedActive = settings.oneHandedModeEnabled,
                        isMrNotificationActive = settings.mrGestureSettings.notificationShortcutEnabled
                    )
                    val numberRowFormatActions = remember(callbacks, localKeyboardHeightDp) {
                        NumberRowFormatActions(
                            onMoveCursor = callbacks.onMoveCursor,
                            onSelectAll = callbacks.onSelectAll,
                            onCopySelection = callbacks.onCopySelection,
                            onPasteFromSystem = callbacks.onPasteFromSystem,
                            onCut = callbacks.onCut,
                            onInsertText = callbacks.onInsertQuickText,
                            onAdjustKeyboardHeight = { delta ->
                                applyUnifiedKeyboardHeight(localKeyboardHeightDp + delta)
                            }
                        )
                    }
                    val numberRowSuggestionsState = NumberRowSuggestionsState(
                        suggestionsParam = suggestions,
                        suggestionsFlow = suggestionsFlow,
                        aiThinkingFlow = aiThinkingFlow,
                        aiStatusMessageFlow = aiStatusMessageFlow,
                        aiSuggestionsEnabled = settings.aiSuggestionsEnabled && !settings.incognitoModeEnabled,
                        hiddenSuggestions = settings.hiddenSuggestions,
                        locallyHiddenSuggestions = locallyHiddenSuggestions,
                        predictionsEnabled = settings.predictionsEnabled
                    )
                    toolsDispatchRef.onToggleNumberRowSuggestions = {
                        cycleMrNumberRowDisplay()
                    }
                    toolsDispatchRef.onOpenFullToolsGrid = {
                        overlayDrawingActive = false
                        isFancyFontBarOpen = false
                        isDateTimeBarOpen = false
                        panelMode = if (panelMode == ImePanelMode.TOOLS_GRID) ImePanelMode.KEYS else ImePanelMode.TOOLS_GRID
                    }
                    toolsDispatchRef.onClickTool = { tool ->
                        when (tool) {
                            ToolbarToolId.HANDWRITING -> handleClickHandwriting()
                            ToolbarToolId.TRANSLATE -> handleClickTranslate()
                            ToolbarToolId.THEMES -> handleClickThemes()
                            ToolbarToolId.CALCULATOR -> handleClickCalculator()
                            ToolbarToolId.FORMAT -> handleClickFormat()
                            ToolbarToolId.VOICE -> {
                                showVoiceHint = false
                                voiceLevelFeedback = null
                                panelMode = ImePanelMode.KEYS
                                if (voiceListeningMode != VoiceListeningMode.IDLE) {
                                    callbacks.onStopVoice()
                                } else {
                                    callbacks.onStartVoiceContinuous()
                                }
                            }
                            ToolbarToolId.RESIZE -> handleClickFormat()
                            ToolbarToolId.INCOGNITO -> handleToggleIncognito()
                            ToolbarToolId.FANCY_FONT -> handleToggleFancyFontBar()
                            ToolbarToolId.DATE_TIME -> handleToggleDateTimeBar()
                            ToolbarToolId.CLIPBOARD -> handleOpenClipboard()
                            ToolbarToolId.ONE_HANDED -> handleToggleOneHanded()
                            ToolbarToolId.MR_NOTIFICATION -> {
                                callbacks.onToggleMrNotificationShortcut(!settings.mrGestureSettings.notificationShortcutEnabled)
                            }
                        }
                    }
                    toolsDispatchRef.onLongPressTranslate = handleLongPressTranslate
                    toolsDispatchRef.onOpenSettings = callbacks.onOpenSettings
                    toolsDispatchRef.onPickSuggestion = { item ->
                        forceToolsBar = false
                        callbacks.onPickSuggestion(item)
                    }
                    toolsDispatchRef.onRequestAiSuggestions = {
                        forceToolsBar = false
                        callbacks.onRequestAiSuggestions()
                    }
                    toolsDispatchRef.onLongPressSuggestion = { item ->
                        pendingSuggestionAction = PendingSuggestionAction(
                            text = item.text,
                            badgeLabel = item.badgeLabel
                        )
                    }
                    toolsDispatchRef.onOpenGeminiChat = {
                        forceToolsBar = false
                        isTranslateBarOpen = false
                        isLiveTranslateEnabled = false
                        panelMode = ImePanelMode.KEYS
                        callbacks.onOpenGeminiChat()
                    }
                    val stableToolsActions = remember(toolsDispatchRef) {
                        KeyboardToolsActions(
                            onToggleNumberRowSuggestions = { toolsDispatchRef.onToggleNumberRowSuggestions() },
                            onOpenFullToolsGrid = { toolsDispatchRef.onOpenFullToolsGrid() },
                            onClickTool = { toolsDispatchRef.onClickTool(it) },
                            onLongPressTranslate = { toolsDispatchRef.onLongPressTranslate() },
                            onOpenSettings = { toolsDispatchRef.onOpenSettings() },
                            onPickSuggestion = { toolsDispatchRef.onPickSuggestion(it) },
                            onRequestAiSuggestions = { toolsDispatchRef.onRequestAiSuggestions() },
                            onLongPressSuggestion = { toolsDispatchRef.onLongPressSuggestion(it) },
                            onOpenGeminiChat = { toolsDispatchRef.onOpenGeminiChat() }
                        )
                    }

                    val pendingShortcutTool by com.example.engine.MrCapturedTextBridge.pendingImeTool.collectAsState()
                    LaunchedEffect(pendingShortcutTool, sessionResetToken) {
                        val requestedTool = com.example.engine.MrCapturedTextBridge.consumePendingImeTool()
                        if (requestedTool != null) {
                            toolsDispatchRef.onClickTool(requestedTool)
                        }
                    }

                    val isToolsGridMode = panelMode == ImePanelMode.TOOLS_GRID
                    val hasTransientTopBarStatus = forceToolsBar ||
                        (isResizeDragging && !isToolsGridMode) ||
                        isVoiceLevelDragging ||
                        voiceListeningMode != VoiceListeningMode.IDLE ||
                        voiceStatusMessage != null ||
                        voiceLevelFeedback != null ||
                        translateFeedback != null ||
                        showVoiceHint ||
                        (showResizeHint && !isToolsGridMode)

                    // First-use Mr gesture hint banner (dismissible & toggleable in Settings)
                    if (settings.mrGestureSettings.showFirstUseHint &&
                        !settings.mrGestureSettings.firstUseHintDismissed &&
                        !locallyDismissedMrHint &&
                        panelMode == ImePanelMode.KEYS
                    ) {
                        MrFirstUseHintBanner(
                            palette = effectivePalette,
                            onDismiss = {
                                locallyDismissedMrHint = true
                                callbacks.onDismissMrFirstUseHint()
                            }
                        )
                    }

                    // Suggestions now live directly inside Row 0 (number row) when showNumberRow == true.
                    // Only show the separate top bar when the number row is hidden (or smart replies arrive with number row hidden) or a transient status banner is active.
                    if ((settings.showTopBar && (!settings.showNumberRow || hasTransientTopBarStatus)) ||
                        (!settings.showNumberRow && hasActiveSmartReplyOrScan)
                    ) {
                        ImeTopPredictionOrToolsBar(
                            suggestionsState = ImeTopBarSuggestionsState(
                                suggestionsParam = suggestions,
                                suggestionsFlow = suggestionsFlow,
                                aiThinkingFlow = aiThinkingFlow,
                                aiStatusMessageFlow = aiStatusMessageFlow,
                                aiSuggestionsEnabled = settings.aiSuggestionsEnabled,
                                hiddenSuggestions = settings.hiddenSuggestions,
                                locallyHiddenSuggestions = locallyHiddenSuggestions,
                                predictionsEnabled = settings.predictionsEnabled
                            ),
                            panelState = ImeTopBarPanelState(
                                panelMode = panelMode,
                                overlayDrawingActive = overlayDrawingActive,
                                forceToolsBar = forceToolsBar,
                                showNumberRow = settings.showNumberRow,
                                isResizeDragging = isResizeDragging,
                                isVoiceLevelDragging = isVoiceLevelDragging,
                                isTranslateBarOpen = isTranslateBarOpen,
                                isLiveTranslateEnabled = isLiveTranslateEnabled,
                                toolbarOrder = settings.toolbarOrder,
                                toolbarVisibleTools = settings.toolbarVisibleTools,
                                isIncognitoActive = settings.incognitoModeEnabled,
                                isFancyFontActive = settings.fancyFontStyle != FancyFontStyle.OFF,
                                isFancyFontBarOpen = isFancyFontBarOpen,
                                isDateTimeBarOpen = isDateTimeBarOpen,
                                isOneHandedActive = settings.oneHandedModeEnabled
                            ),
                            displayState = ImeTopBarDisplayState(
                                activeKeyboardHeightDp = activeKeyboardHeightDp,
                                activeVoiceLevelPercent = activeVoiceLevelPercent,
                                showResizeHint = showResizeHint,
                                showVoiceHint = showVoiceHint,
                                voiceListeningMode = voiceListeningMode,
                                voiceStatusMessage = voiceStatusMessage,
                                voiceLevelFeedback = voiceLevelFeedback,
                                translateFeedback = translateFeedback,
                                palette = effectivePalette,
                                heightDp = topUtilityBarHeightDp
                            ),
                            predictionActions = ImeTopBarPredictionActions(
                                onShowTools = {
                                    if (!settings.showNumberRow) {
                                        toolsDispatchRef.onOpenFullToolsGrid()
                                    } else {
                                        forceToolsBar = true
                                    }
                                },
                                onPickSuggestion = {
                                    forceToolsBar = false
                                    callbacks.onPickSuggestion(it)
                                },
                                onRequestAiSuggestions = {
                                    forceToolsBar = false
                                    callbacks.onRequestAiSuggestions()
                                },
                                onLongPressSuggestion = { item ->
                                    pendingSuggestionAction = PendingSuggestionAction(
                                        text = item.text,
                                        badgeLabel = item.badgeLabel
                                    )
                                }
                            ),
                            toolbarCoreActions = TopUtilityToolbarCoreActions(
                                onReturnToSuggestions = { forceToolsBar = false },
                                onSwipeToggleNumberRow = { visible -> applyNumberRowSwipeVisibility(visible) },
                                onVoiceDoubleTapContinuous = {
                                    showVoiceHint = false
                                    voiceLevelFeedback = null
                                    callbacks.onStartVoiceContinuous()
                                },
                                onVoiceStop = {
                                    showVoiceHint = false
                                    callbacks.onStopVoice()
                                },
                                onVoiceSingleTapIdle = {
                                    showVoiceHint = true
                                },
                                onClickHandwriting = handleClickHandwriting,
                                onClickThemes = handleClickThemes,
                                onClickCalculator = handleClickCalculator,
                                onClickFormat = handleClickFormat,
                                onClickTranslate = handleClickTranslate,
                                onLongPressTranslate = handleLongPressTranslate,
                                onToggleIncognito = handleToggleIncognito,
                                onToggleFancyFontBar = handleToggleFancyFontBar,
                                onToggleDateTimeBar = handleToggleDateTimeBar,
                                onOpenClipboard = handleOpenClipboard,
                                onToggleOneHanded = handleToggleOneHanded
                            ),
                            toolbarGestureActions = TopUtilityToolbarGestureActions(
                                onResizeTapHint = { showResizeHint = true },
                                onResizeDragStart = {
                                    showResizeHint = false
                                    dragHeightDp = localKeyboardHeightDp
                                    isResizeDragging = true
                                },
                                onResizeDragDeltaDp = { deltaDp ->
                                    dragHeightDp = (dragHeightDp + deltaDp).coerceIn(
                                        com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
                                        com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
                                    )
                                },
                                onResizeDragEnd = {
                                    isResizeDragging = false
                                    applyUnifiedKeyboardHeight(dragHeightDp)
                                },
                                onVoiceLevelDragStart = {
                                    showVoiceHint = false
                                    voiceLevelFeedback = null
                                    voiceLevelDragPercent = settings.voiceListeningLevelPercent.toFloat()
                                    isVoiceLevelDragging = true
                                },
                                onVoiceLevelDragDeltaPercent = { deltaPercent ->
                                    voiceLevelDragPercent = (voiceLevelDragPercent + deltaPercent).coerceIn(10f, 100f)
                                },
                                onVoiceLevelDragEnd = {
                                    isVoiceLevelDragging = false
                                    val finalPercent = voiceLevelDragPercent.roundToInt().coerceIn(10, 100)
                                    callbacks.onSetVoiceListeningLevel(finalPercent)
                                    voiceLevelFeedback = "✓ نسبة الاستماع: $finalPercent%"
                                },
                                onClipboardLongPressStart = { coords ->
                                    startClipboardQuickPopup(coords, placeBelow = true)
                                },
                                onClipboardLongPressDrag = { dx, dy ->
                                    dragClipboardQuickPopup(dx, dy)
                                },
                                onClipboardLongPressRelease = { commit ->
                                    releaseClipboardQuickPopup(commit)
                                }
                            )
                        )
                    }

                    // Compact Incognito Active Privacy Banner
                    if (settings.incognitoModeEnabled) {
                        IncognitoStatusBanner(
                            palette = effectivePalette,
                            onDisable = { callbacks.onSetIncognitoMode(false) }
                        )
                    }

                    // Compact Live Fancy Font Picker Strip
                    if (isFancyFontBarOpen && panelMode == ImePanelMode.KEYS) {
                        FancyFontPickerStrip(
                            activeStyle = settings.fancyFontStyle,
                            palette = effectivePalette,
                            onSelectStyle = { style ->
                                callbacks.onSetFancyFontStyle(style)
                            },
                            onClose = { isFancyFontBarOpen = false }
                        )
                    }

                    // Compact Quick Date & Time Insert Strip
                    if (isDateTimeBarOpen && panelMode == ImePanelMode.KEYS) {
                        DateTimeInsertStrip(
                            palette = effectivePalette,
                            onInsert = { text ->
                                callbacks.onInsertQuickText(text)
                                isDateTimeBarOpen = false
                            },
                            onClose = { isDateTimeBarOpen = false }
                        )
                    }

                    val isPersistentSeparateTopBarVisible = settings.showTopBar && !settings.showNumberRow
                    val effectiveKeysBoxHeightDp = remember(
                        activeKeyboardHeightDp,
                        isPersistentSeparateTopBarVisible
                    ) {
                        if (isPersistentSeparateTopBarVisible) {
                            // Top bar (42dp) + content area = exact unified activeKeyboardHeightDp
                            (activeKeyboardHeightDp - topUtilityBarHeightDp.value).coerceAtLeast(148f)
                        } else {
                            // Unified height across Letters, Numbers, Symbols, Tools, Clipboard, Handwriting, Calculator, Format, Themes
                            activeKeyboardHeightDp
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(effectiveKeysBoxHeightDp.dp)
                            .border(
                                width = if (isResizeDragging) 1.5.dp else 0.dp,
                                color = if (isResizeDragging) effectivePalette.accentColor else Color.Transparent
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        AnimatedContent(
                            targetState = panelMode,
                            transitionSpec = { fadeIn(tween(60)) togetherWith fadeOut(tween(45)) },
                            label = "ime_panel_switch"
                        ) { mode ->
                            when (mode) {
                                ImePanelMode.KEYS -> {
                                    val gridActionHolder = remember { KeyboardGridActionHolder() }
                                    gridActionHolder.canSmartRestore = {
                                        if (isLiveTranslationActive) {
                                            liveTranslateUndoCount > 0
                                        } else {
                                            (deletedUndoCountFlow?.value ?: fallbackPreviewUndoCount) > 0
                                        }
                                    }
                                    gridActionHolder.onKeyTap = { key ->
                                        forceToolsBar = false
                                        when (key.type) {
                                            KeyType.CHAR, KeyType.COMMA -> {
                                                markLocalSmartDeletePendingFreshSession()
                                                if (isGeminiChatTypingActive) {
                                                    geminiPromptDraft += key.output
                                                } else if (isLiveTranslationActive) {
                                                    liveTranslateSourceText += key.output
                                                } else {
                                                    callbacks.onKeyText(key.output)
                                                }
                                                if (shiftState == ShiftState.ONCE) {
                                                    shiftState = ShiftState.OFF
                                                }
                                            }
                                            KeyType.SHIFT -> {
                                                shiftState = when (shiftState) {
                                                    ShiftState.OFF -> ShiftState.ONCE
                                                    ShiftState.ONCE -> ShiftState.CAPS_LOCK
                                                    ShiftState.CAPS_LOCK -> ShiftState.OFF
                                                }
                                            }
                                            KeyType.DELETE -> { /* handled via onPress + repeat loop */ }
                                            KeyType.SPACE -> {
                                                markLocalSmartDeletePendingFreshSession()
                                                if (isGeminiChatTypingActive) {
                                                    geminiPromptDraft += " "
                                                } else if (isLiveTranslationActive) {
                                                    val lastTyped = liveTranslateSourceText
                                                        .trimEnd()
                                                        .substringAfterLast(' ')
                                                        .trim()
                                                    if (lastTyped.length >= 2) {
                                                        callbacks.onLearnWord(lastTyped)
                                                    }
                                                    liveTranslateSourceText += " "
                                                } else {
                                                    callbacks.onSpace()
                                                }
                                            }
                                            KeyType.ENTER -> {
                                                if (isGeminiChatTypingActive) {
                                                    val promptToSend = geminiPromptDraft.trim()
                                                    if (promptToSend.isNotEmpty() && !geminiChatState.isResponding) {
                                                        geminiPromptDraft = ""
                                                        callbacks.onSendGeminiChatMessage(promptToSend)
                                                    }
                                                } else if (isLiveTranslationActive && liveTranslateSourceText.isNotEmpty()) {
                                                    val pending = liveTranslateSourceText.trim()
                                                    val lastTyped = pending.substringAfterLast(' ').trim()
                                                    if (lastTyped.length >= 2) {
                                                        callbacks.onLearnWord(lastTyped)
                                                    }
                                                    val prevLen = liveCommittedLength
                                                    val alreadyCommitted = !isLiveTranslating && prevLen > 0
                                                    liveTranslateSourceText = ""
                                                    liveCommittedLength = 0
                                                    isLiveTranslating = false
                                                    if (alreadyCommitted || pending.isEmpty()) {
                                                        callbacks.onEnter()
                                                    } else {
                                                        scope.launch {
                                                            val res = callbacks.onTranslateText(pending, translateDirection)
                                                            val translated = res.translatedText.trim().ifEmpty { pending }
                                                            callbacks.onApplyLiveTranslation(prevLen, translated)
                                                            callbacks.onEnter()
                                                        }
                                                    }
                                                } else {
                                                    liveTranslateSourceText = ""
                                                    liveCommittedLength = 0
                                                    isLiveTranslating = false
                                                    callbacks.onEnter()
                                                }
                                            }
                                            KeyType.SETTINGS -> callbacks.onOpenSettings()
                                            KeyType.SYMBOLS -> {
                                                keyboardLayer = if (keyboardLayer == KeyboardLayer.LETTERS) {
                                                    KeyboardLayer.SYMBOLS_1
                                                } else {
                                                    KeyboardLayer.LETTERS
                                                }
                                            }
                                            KeyType.ALT_SYMBOLS -> {
                                                keyboardLayer = when (keyboardLayer) {
                                                    KeyboardLayer.NUMBERS -> KeyboardLayer.SYMBOLS_1
                                                    KeyboardLayer.SYMBOLS_1 -> KeyboardLayer.SYMBOLS_2
                                                    KeyboardLayer.SYMBOLS_2 -> KeyboardLayer.SYMBOLS_1
                                                    KeyboardLayer.LETTERS -> KeyboardLayer.SYMBOLS_1
                                                }
                                            }
                                            KeyType.HANDWRITING -> {
                                                if (settings.handwritingMode == HandwritingMode.OVERLAY) {
                                                    overlayDrawingActive = !overlayDrawingActive
                                                } else {
                                                    overlayDrawingActive = false
                                                    panelMode = ImePanelMode.HANDWRITING_PAD
                                                }
                                            }
                                            KeyType.CLIPBOARD -> {
                                                overlayDrawingActive = false
                                                panelMode = ImePanelMode.CLIPBOARD
                                            }
                                            KeyType.EMOJI -> {
                                                overlayDrawingActive = false
                                                panelMode = ImePanelMode.EMOJI
                                            }
                                            KeyType.AI_PROOFREAD -> {
                                                callbacks.onAiProofreadTap()
                                            }
                                            KeyType.TOOLS -> {
                                                cycleMrNumberRowDisplay()
                                            }
                                        }
                                    }
                                    gridActionHolder.onKeyTouchDown = callbacks.onKeyTouchDown
                                    gridActionHolder.onBackspace = { playSound ->
                                        if (isGeminiChatTypingActive) {
                                            if (geminiPromptDraft.isNotEmpty()) {
                                                geminiPromptDraft = TextDeletionHelper.dropLastGrapheme(geminiPromptDraft)
                                            }
                                        } else if (isLiveTranslationActive && liveTranslateSourceText.isNotEmpty()) {
                                            val nextText = TextDeletionHelper.dropLastGrapheme(liveTranslateSourceText)
                                            val removed = liveTranslateSourceText.substring(nextText.length)
                                            liveTranslateSourceText = nextText
                                            if (removed.isNotEmpty()) {
                                                prepareLiveTranslateDeleteIfNeeded()
                                                liveTranslateDeletedStack.recordDeletedChar(removed)
                                                liveTranslateUndoCount = liveTranslateDeletedStack.size
                                            }
                                            if (liveTranslateSourceText.isEmpty()) {
                                                callbacks.onApplyLiveTranslation(liveCommittedLength, "")
                                                liveCommittedLength = 0
                                            }
                                        } else {
                                            callbacks.onBackspace(playSound)
                                        }
                                    }
                                    gridActionHolder.onSmartDeleteGestureStart = { handleSmartDeleteGestureStart() }
                                    gridActionHolder.onSmartDeleteAction = { action, speedTier ->
                                        executeSmartDeleteAction(action, speedTier, fromTap = false)
                                    }
                                    gridActionHolder.onSmartDeleteGestureEnd = { handleSmartDeleteGestureEnd() }
                                    gridActionHolder.onMoveCursor = callbacks.onMoveCursor
                                    gridActionHolder.onAltChar = { ch ->
                                        forceToolsBar = false
                                        if (isGeminiChatTypingActive) {
                                            geminiPromptDraft += ch
                                        } else if (isLiveTranslationActive) {
                                            liveTranslateSourceText += ch
                                        } else {
                                            callbacks.onKeyText(ch)
                                        }
                                        if (shiftState == ShiftState.ONCE) {
                                            shiftState = ShiftState.OFF
                                        }
                                    }
                                    gridActionHolder.onSwipeLanguage = {
                                        keyboardLayer = KeyboardLayer.LETTERS
                                        val nextLang = if (settings.activeLanguage == KeyboardLanguage.ARABIC) {
                                            KeyboardLanguage.ENGLISH
                                        } else {
                                            KeyboardLanguage.ARABIC
                                        }
                                        shiftState = if (nextLang == KeyboardLanguage.ENGLISH) {
                                            ShiftState.ONCE
                                        } else {
                                            ShiftState.OFF
                                        }
                                        callbacks.onToggleLanguage()
                                    }
                                    gridActionHolder.onSelectLanguage = { lang ->
                                        keyboardLayer = KeyboardLayer.LETTERS
                                        shiftState = if (lang == KeyboardLanguage.ENGLISH) {
                                            ShiftState.ONCE
                                        } else {
                                            ShiftState.OFF
                                        }
                                        callbacks.onSelectLanguage(lang)
                                    }
                                    gridActionHolder.onOpenSettings = callbacks.onOpenSettings
                                    gridActionHolder.onShowKeyboardPicker = callbacks.onShowKeyboardPicker
                                    gridActionHolder.onActivateVoiceSearch = callbacks.onStartVoiceContinuous
                                    gridActionHolder.onAiProofreadLongPress = callbacks.onAiProofreadLongPress
                                    gridActionHolder.onClipboardKeyLongPressStart = { coords ->
                                        startClipboardQuickPopup(coords, placeBelow = false)
                                    }
                                    gridActionHolder.onClipboardKeyLongPressDrag = { dx, dy ->
                                        dragClipboardQuickPopup(dx, dy)
                                    }
                                    gridActionHolder.onClipboardKeyLongPressRelease = { commit ->
                                        releaseClipboardQuickPopup(commit)
                                    }
                                    gridActionHolder.onEmojiKeyLongPressStart = { coords ->
                                        startEmojiQuickPopup(coords)
                                    }
                                    gridActionHolder.onEmojiKeyLongPressDrag = { dx ->
                                        dragEmojiQuickPopup(dx)
                                    }
                                    gridActionHolder.onEmojiKeyLongPressRelease = { commit ->
                                        releaseEmojiQuickPopup(commit)
                                    }
                                    gridActionHolder.onSwipeDeleteModeKeyLongPressStart = { coords ->
                                        startSwipeDeleteModePopup(coords)
                                    }
                                    gridActionHolder.onSwipeDeleteModeKeyLongPressDrag = { dx ->
                                        dragSwipeDeleteModePopup(dx)
                                    }
                                    gridActionHolder.onSwipeDeleteModeKeyLongPressRelease = { commit ->
                                        releaseSwipeDeleteModePopup(commit)
                                    }
                                    gridActionHolder.onSymbolsKeyLongPressStart = { coords ->
                                        startSymbolsQuickPopup(coords)
                                    }
                                    gridActionHolder.onSymbolsKeyLongPressDrag = { dx, dy ->
                                        dragSymbolsQuickPopup(dx, dy)
                                    }
                                    gridActionHolder.onSymbolsKeyLongPressRelease = { commit ->
                                        releaseSymbolsQuickPopup(commit)
                                    }
                                    gridActionHolder.onEnterKeyLongPressStart = { coords ->
                                        startEnterQuickPopup(coords)
                                    }
                                    gridActionHolder.onEnterKeyLongPressDrag = { dx ->
                                        dragEnterQuickPopup(dx)
                                    }
                                    gridActionHolder.onEnterKeyLongPressRelease = { commit ->
                                        releaseEnterQuickPopup(commit)
                                    }
                                    gridActionHolder.onAiKeyLongPressStart = { coords ->
                                        startAiArcOrProofreadAlternatives(coords)
                                    }
                                    gridActionHolder.onAiKeyLongPressDrag = { dx, dy ->
                                        dragAiArcQuickPopup(dx, dy)
                                    }
                                    gridActionHolder.onAiKeyLongPressRelease = { commit ->
                                        releaseAiArcQuickPopup(commit)
                                    }

                                    gridActionHolder.onSpaceSwipeUpOpenFormat = {
                                        dismissAllFloatingPopups()
                                        overlayDrawingActive = false
                                        isTranslateBarOpen = false
                                        isLiveTranslateEnabled = false
                                        isFancyFontBarOpen = false
                                        isDateTimeBarOpen = false
                                        panelMode = ImePanelMode.FORMAT
                                    }

                                    val stableCanSmartRestoreProvider = remember(gridActionHolder) {
                                        { gridActionHolder.canSmartRestore() }
                                    }
                                    val stableCoreActions = remember(gridActionHolder) {
                                        KeyboardGridCoreActions(
                                            onKeyTap = { gridActionHolder.onKeyTap(it) },
                                            onKeyTouchDown = { gridActionHolder.onKeyTouchDown(it) },
                                            onBackspace = { gridActionHolder.onBackspace(it) },
                                            onSmartDeleteGestureStart = { gridActionHolder.onSmartDeleteGestureStart() },
                                            onSmartDeleteAction = { a, s -> gridActionHolder.onSmartDeleteAction(a, s) },
                                            onSmartDeleteGestureEnd = { gridActionHolder.onSmartDeleteGestureEnd() },
                                            onMoveCursor = { dx, dy -> gridActionHolder.onMoveCursor(dx, dy) },
                                            onAltChar = { gridActionHolder.onAltChar(it) },
                                            onSwipeLanguage = { gridActionHolder.onSwipeLanguage() },
                                            onSpaceSwipeUpOpenFormat = { gridActionHolder.onSpaceSwipeUpOpenFormat() },
                                            onSelectLanguage = { gridActionHolder.onSelectLanguage(it) },
                                            onOpenSettings = { gridActionHolder.onOpenSettings() },
                                            onShowKeyboardPicker = { gridActionHolder.onShowKeyboardPicker() },
                                            onActivateVoiceSearch = { gridActionHolder.onActivateVoiceSearch() },
                                            onAiProofreadLongPress = { gridActionHolder.onAiProofreadLongPress() }
                                        )
                                    }
                                    val stablePopupActions = remember(gridActionHolder) {
                                        KeyboardGridPopupActions(
                                            onClipboardKeyLongPressStart = { gridActionHolder.onClipboardKeyLongPressStart(it) },
                                            onClipboardKeyLongPressDrag = { dx, dy -> gridActionHolder.onClipboardKeyLongPressDrag(dx, dy) },
                                            onClipboardKeyLongPressRelease = { gridActionHolder.onClipboardKeyLongPressRelease(it) },
                                            onEmojiKeyLongPressStart = { gridActionHolder.onEmojiKeyLongPressStart(it) },
                                            onEmojiKeyLongPressDrag = { gridActionHolder.onEmojiKeyLongPressDrag(it) },
                                            onEmojiKeyLongPressRelease = { gridActionHolder.onEmojiKeyLongPressRelease(it) },
                                            onSwipeDeleteModeKeyLongPressStart = { gridActionHolder.onSwipeDeleteModeKeyLongPressStart(it) },
                                            onSwipeDeleteModeKeyLongPressDrag = { gridActionHolder.onSwipeDeleteModeKeyLongPressDrag(it) },
                                            onSwipeDeleteModeKeyLongPressRelease = { gridActionHolder.onSwipeDeleteModeKeyLongPressRelease(it) },
                                            onSymbolsKeyLongPressStart = { gridActionHolder.onSymbolsKeyLongPressStart(it) },
                                            onSymbolsKeyLongPressDrag = { dx, dy -> gridActionHolder.onSymbolsKeyLongPressDrag(dx, dy) },
                                            onSymbolsKeyLongPressRelease = { gridActionHolder.onSymbolsKeyLongPressRelease(it) },
                                            onEnterKeyLongPressStart = { gridActionHolder.onEnterKeyLongPressStart(it) },
                                            onEnterKeyLongPressDrag = { gridActionHolder.onEnterKeyLongPressDrag(it) },
                                            onEnterKeyLongPressRelease = { gridActionHolder.onEnterKeyLongPressRelease(it) },
                                            onAiKeyLongPressStart = { gridActionHolder.onAiKeyLongPressStart(it) },
                                            onAiKeyLongPressDrag = { dx, dy -> gridActionHolder.onAiKeyLongPressDrag(dx, dy) },
                                            onAiKeyLongPressRelease = { gridActionHolder.onAiKeyLongPressRelease(it) }
                                        )
                                    }

                                    val mrCaptureCallbacks = remember(sessionResetToken, callbacks, toolsDispatchRef) {
                                        MrCaptureCallbacks(
                                            onLongPressArcStart = { coords ->
                                                startMrArcToolsPopup(coords)
                                            },
                                            onLongPressArcDrag = { dx, dy ->
                                                dragMrArcToolsPopup(dx, dy)
                                            },
                                            onLongPressArcRelease = { commit ->
                                                releaseMrArcToolsPopup(commit)
                                            },
                                            onTouchDownFeedback = {
                                                callbacks.onKeyTouchDown(KeyType.TOOLS)
                                            }
                                        )
                                    }

                                    Box(modifier = Modifier.fillMaxSize()) {
                                        KeyboardKeyGrid(
                                            config = KeyboardGridConfig(
                                                language = settings.activeLanguage,
                                                layer = keyboardLayer,
                                                shiftState = shiftState,
                                                showNumberRow = settings.showNumberRow,
                                                aiButtonPosition = settings.aiButtonPosition,
                                                imeActionLabel = imeActionLabel,
                                                sessionResetToken = sessionResetToken,
                                                palette = effectivePalette,
                                                keySizeScale = settings.keySizeScale,
                                                textScale = settings.keyTextScale,
                                                bottomRowHeightDp = settings.bottomBarHeightDp,
                                                dimmedForOverlay = overlayDrawingActive,
                                                enableKeyLift = DevicePerformanceProfile.enableKeyLiftEffect(settings.performanceMode)
                                            ),
                                            smartState = KeyboardGridSmartState(
                                                spacebarCursorSwipeEnabled = settings.spacebarCursorSwipeEnabled,
                                                backspaceSwipeDeleteEnabled = settings.backspaceSwipeDeleteEnabled,
                                                swipeDeleteCharMode = settings.swipeDeleteMode == SwipeDeleteMode.CHARACTERS,
                                                smartDeleteUndoCount = if (isLiveTranslationActive) liveTranslateUndoCount else fallbackPreviewUndoCount,
                                                smartDeleteUndoCountFlow = if (isLiveTranslationActive) null else deletedUndoCountFlow,
                                                canSmartRestoreProvider = stableCanSmartRestoreProvider,
                                                smartDeleteActiveDirection = if (smartDeleteHudState.isActive) smartDeleteHudState.direction else 0,
                                                aiProofreadUiStateFlow = aiProofreadUiStateFlow
                                            ),
                                            coreActions = stableCoreActions,
                                            popupActions = stablePopupActions,
                                            toolsState = numberRowToolsState,
                                            numberRowSuggestionsState = numberRowSuggestionsState,
                                            numberRowFormatActions = numberRowFormatActions,
                                            toolsActions = stableToolsActions,
                                            mrGestureSettings = settings.mrGestureSettings,
                                            mrCaptureCallbacks = mrCaptureCallbacks
                                        )

                                        SmartDeleteFloatingHudPill(
                                            hudState = smartDeleteHudState,
                                            palette = effectivePalette,
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .padding(top = 6.dp)
                                                .zIndex(28f)
                                        )

                                        if (aiStatusMessageFlow != null) {
                                            val isStatusShownInBar = isNumberRowShowingSuggestions ||
                                                (settings.showTopBar && (!settings.showNumberRow || hasTransientTopBarStatus))
                                            AiStatusFloatingToastPill(
                                                aiStatusMessageFlow = aiStatusMessageFlow,
                                                isVisibleElsewhere = isStatusShownInBar,
                                                palette = effectivePalette,
                                                modifier = Modifier
                                                    .align(Alignment.TopCenter)
                                                    .padding(top = 6.dp, start = 10.dp, end = 10.dp)
                                                    .zIndex(28.5f)
                                            )
                                        }

                                        if (overlayDrawingActive) {
                                            HandwritingOverlayArea(
                                                language = settings.activeLanguage,
                                                accentColor = effectivePalette.accentColor,
                                                modelState = if (settings.activeLanguage == KeyboardLanguage.ARABIC) arabicInkModelState else englishInkModelState,
                                                callbacks = callbacks,
                                                onCloseOverlay = { overlayDrawingActive = false }
                                            )
                                        }
                                    }
                                }

                                ImePanelMode.CLIPBOARD -> {
                                    val resolvedClipboardItems = if (clipboardItemsFlow != null) {
                                        clipboardItemsFlow.collectAsState(initial = clipboardItems).value
                                    } else {
                                        clipboardItems
                                    }
                                    ClipboardImePanel(
                                        items = resolvedClipboardItems,
                                        palette = effectivePalette,
                                        onInsert = callbacks.onInsertClipboardItem,
                                        onCopyExistingText = callbacks.onCopyExistingToClipboard,
                                        onCutExistingText = callbacks.onCutExistingToClipboard,
                                        onTogglePin = callbacks.onTogglePinClipboard,
                                        onDelete = callbacks.onDeleteClipboard,
                                        onClearUnpinned = callbacks.onClearUnpinnedClipboard,
                                        onBackToKeys = { panelMode = ImePanelMode.KEYS }
                                    )
                                }

                                ImePanelMode.HANDWRITING_PAD -> {
                                    HandwritingPadPanel(
                                        language = settings.activeLanguage,
                                        palette = effectivePalette,
                                        modelState = if (settings.activeLanguage == KeyboardLanguage.ARABIC) arabicInkModelState else englishInkModelState,
                                        callbacks = callbacks,
                                        onToggleLanguage = callbacks.onToggleLanguage,
                                        onSwitchToOverlay = {
                                            callbacks.onSwitchHandwritingMode(HandwritingMode.OVERLAY)
                                            panelMode = ImePanelMode.KEYS
                                            overlayDrawingActive = true
                                        },
                                        onBackToKeys = { panelMode = ImePanelMode.KEYS }
                                    )
                                }

                                ImePanelMode.TRANSLATE -> {
                                    TranslatorImePanel(
                                        language = settings.activeLanguage,
                                        palette = effectivePalette,
                                        isModelReady = isTranslatorReady,
                                        isDownloading = isTranslatorDownloading,
                                        callbacks = callbacks,
                                        onBackToKeys = { panelMode = ImePanelMode.KEYS }
                                    )
                                }

                                ImePanelMode.CALCULATOR -> {
                                    CalculatorImePanel(
                                        palette = effectivePalette,
                                        onInsertResult = callbacks.onKeyText,
                                        onBackToKeys = { panelMode = ImePanelMode.KEYS }
                                    )
                                }

                                ImePanelMode.FORMAT -> {
                                    val formatCallbacks = remember(callbacks) {
                                        callbacks.copy(
                                            onAdjustKeyboardHeight = { delta ->
                                                applyUnifiedKeyboardHeight(localKeyboardHeightDp + delta)
                                            }
                                        )
                                    }
                                    FormatImePanel(
                                        palette = effectivePalette,
                                        currentHeightDp = activeKeyboardHeightDp,
                                        callbacks = formatCallbacks,
                                        onBackToKeys = { panelMode = ImePanelMode.KEYS }
                                    )
                                }

                                ImePanelMode.TOOLS_GRID -> {
                                    ToolsGridImePanel(
                                        toolsState = numberRowToolsState,
                                        palette = effectivePalette,
                                        actions = stableToolsActions,
                                        onBackToKeys = { panelMode = ImePanelMode.KEYS },
                                        isResizeDragging = isResizeDragging,
                                        activeKeyboardHeightDp = activeKeyboardHeightDp,
                                        showResizeHint = showResizeHint,
                                        onResizeTapHint = { showResizeHint = true },
                                        onResizeDragStart = {
                                            showResizeHint = false
                                            dragHeightDp = localKeyboardHeightDp
                                            isResizeDragging = true
                                        },
                                        onResizeDragDeltaDp = { deltaDp ->
                                            dragHeightDp = (dragHeightDp + deltaDp).coerceIn(
                                                com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
                                                com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
                                            )
                                        },
                                        onResizeDragEnd = {
                                            isResizeDragging = false
                                            applyUnifiedKeyboardHeight(dragHeightDp)
                                        },
                                        onStepResizeDeltaDp = { deltaDp ->
                                            showResizeHint = false
                                            applyUnifiedKeyboardHeight(localKeyboardHeightDp + deltaDp)
                                        }
                                    )
                                }

                                ImePanelMode.THEMES -> {
                                    QuickThemesImePanel(
                                        activeThemeId = settings.keyboardThemeId,
                                        palette = effectivePalette,
                                        onSelectTheme = { themeId ->
                                            callbacks.onSelectKeyboardTheme(themeId)
                                        },
                                        onOpenFullThemeSettings = {
                                            panelMode = ImePanelMode.KEYS
                                            callbacks.onOpenSettings()
                                        },
                                        onBackToKeys = { panelMode = ImePanelMode.KEYS }
                                    )
                                }

                                ImePanelMode.EMOJI -> {
                                    // Handled cleanly in outer branch
                                }
                            }
                        }
                    }
                }
            }

            pendingSuggestionAction?.let { action ->
                SuggestionLongPressOverlayCard(
                    action = action,
                    palette = effectivePalette,
                    onCopy = {
                        callbacks.onCopySuggestion(action.text)
                        if (isPreviewMode) {
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                                ?.setPrimaryClip(ClipData.newPlainText("Mr. Keyboard", action.text))
                        }
                        pendingSuggestionAction = null
                        suggestionConfirmationMessage = "✓ تم نسخ «${action.text}» إلى الحافظة"
                    },
                    onRequestDelete = {
                        pendingSuggestionAction = action.copy(confirmingDelete = true)
                    },
                    onConfirmDelete = {
                        val norm = ArabicNormalizer.normalize(action.text)
                        if (!locallyHiddenSuggestions.contains(norm)) {
                            locallyHiddenSuggestions.add(norm)
                        }
                        callbacks.onDeleteSuggestion(action.text)
                        pendingSuggestionAction = null
                        suggestionConfirmationMessage = "✓ تم حذف الاقتراح «${action.text}»"
                    },
                    onDismiss = {
                        pendingSuggestionAction = null
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .zIndex(35f)
                )
            } ?: suggestionConfirmationMessage?.let { msg ->
                SuggestionConfirmationBanner(
                    message = msg,
                    palette = effectivePalette,
                    onDismiss = { suggestionConfirmationMessage = null },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .zIndex(34f)
                )
            }

            if (isVoiceLevelDragging) {
                VoiceListeningLevelOverlay(
                    percent = activeVoiceLevelPercent,
                    palette = effectivePalette,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = topUtilityBarHeightDp + 4.dp, end = 12.dp)
                        .zIndex(36f)
                )
            }

            if (showClipboardQuickPopup) {
                ClipboardQuickActionsPopup(
                    anchorBounds = clipboardQuickAnchorBounds,
                    containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
                    containerHeightPx = imeContentCoordsRef.value?.size?.height ?: 0,
                    placeBelowAnchor = clipboardQuickPlaceBelow,
                    selectedAction = clipboardQuickSelectedAction,
                    palette = effectivePalette,
                    onSelectAction = { action -> executeClipboardQuickAction(action) }
                )
            }

            if (showEmojiQuickPopup && emojiQuickItems.isNotEmpty()) {
                RecentEmojiQuickPopup(
                    emojis = emojiQuickItems,
                    anchorBounds = emojiQuickAnchorBounds,
                    containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
                    containerHeightPx = imeContentCoordsRef.value?.size?.height ?: 0,
                    selectedIndex = emojiQuickSelectedIndex,
                    palette = effectivePalette,
                    onSelectEmoji = { emoji -> executeEmojiQuickInsert(emoji) }
                )
            }

            if (showSwipeDeleteModePopup) {
                SwipeDeleteModeQuickPopup(
                    anchorBounds = swipeDeleteModeAnchorBounds,
                    containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
                    containerHeightPx = imeContentCoordsRef.value?.size?.height ?: 0,
                    selectedIndex = swipeDeleteModeSelectedIndex,
                    savedMode = settings.swipeDeleteMode,
                    palette = effectivePalette,
                    onSelectMode = { mode -> executeSwipeDeleteModeSelect(mode) }
                )
            }

            if (showMrArcToolsPopup) {
                MrArcToolsPopup(
                    toolsState = NumberRowToolsState(
                        isShowingSuggestions = isNumberRowShowingSuggestions,
                        numberRowMode = numberRowMode,
                        toolbarOrder = settings.toolbarOrder,
                        toolbarVisibleTools = settings.toolbarVisibleTools,
                        isHandwritingActive = panelMode == ImePanelMode.HANDWRITING_PAD || overlayDrawingActive,
                        isTranslateActive = isTranslateBarOpen && isLiveTranslateEnabled,
                        isThemesActive = panelMode == ImePanelMode.THEMES,
                        isCalculatorActive = panelMode == ImePanelMode.CALCULATOR,
                        isFormatActive = numberRowMode == NumberRowContentMode.FORMAT || panelMode == ImePanelMode.FORMAT,
                        isVoiceListening = voiceListeningMode != VoiceListeningMode.IDLE,
                        isIncognitoActive = settings.incognitoModeEnabled,
                        isFancyFontActive = settings.fancyFontStyle != FancyFontStyle.OFF || isFancyFontBarOpen,
                        isDateTimeActive = isDateTimeBarOpen,
                        isClipboardActive = panelMode == ImePanelMode.CLIPBOARD,
                        isOneHandedActive = settings.oneHandedModeEnabled,
                        isMrNotificationActive = settings.mrGestureSettings.notificationShortcutEnabled
                    ),
                    anchorBounds = mrArcAnchorBounds,
                    containerWidthPx = imeContentCoordsRef.value?.size?.width ?: 0,
                    containerHeightPx = imeContentCoordsRef.value?.size?.height ?: 0,
                    hoveredNode = mrArcHoveredNode,
                    palette = effectivePalette,
                    onSelectTool = { tool -> executeMrArcNode(MrArcNode.Tool(tool)) },
                    onOpenMrRowCustomize = { executeMrArcNode(MrArcNode.CustomizeMrRow) },
                    onDismiss = { executeMrArcNode(MrArcNode.Cancel) },
                    modifier = Modifier.matchParentSize()
                )
            }

            if (showMrRowCustomizeDialog) {
                MrRowCustomizeOverlay(
                    selectedOptions = localMrRowDisplayOptions,
                    palette = effectivePalette,
                    onUpdateSelection = { updated ->
                        val sanitized = updated.distinct().take(MrRowDisplayOption.MAX_SELECTED)
                            .ifEmpty { MrRowDisplayOption.defaultSelection }
                        localMrRowDisplayOptions = sanitized
                        mrRowCycleIndex = 0
                        callbacks.onSetMrRowDisplayOptions(sanitized)
                    },
                    onDismiss = { showMrRowCustomizeDialog = false },
                    modifier = Modifier.matchParentSize()
                )
            }

            if (aiProofreadUiStateFlow != null) {
                AiProofreadOverlayHost(
                    stateFlow = aiProofreadUiStateFlow,
                    language = settings.activeLanguage,
                    palette = effectivePalette,
                    onSelectAlternative = callbacks.onSelectAiProofreadAlternative,
                    onSelectDialect = callbacks.onSelectAiProofreadDialect,
                    onUndoToOriginal = callbacks.onAiProofreadTap,
                    onRetryAlternatives = callbacks.onRetryAiProofreadAlternatives,
                    onRescanScreen = callbacks.onRescanAiSmartReplyScreen,
                    onOpenGeminiChat = callbacks.onOpenGeminiChat,
                    onDismiss = callbacks.onDismissAiProofreadWindow,
                    modifier = Modifier.matchParentSize()
                )
            }
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        when {
            settings.floatingKeyboardEnabled -> {
                FloatingKeyboardStage(
                    modifier = modifier,
                    isPreviewMode = isPreviewMode,
                    palette = effectivePalette,
                    savedOffsetXFraction = settings.floatingOffsetXFraction,
                    savedOffsetYDp = settings.floatingOffsetYDp,
                    onPersistOffset = callbacks.onSetFloatingOffset,
                    onExitFloating = { callbacks.onSetFloatingMode(false) },
                    onSwitchToOneHanded = { callbacks.onSetOneHandedMode(true) },
                    keyboardContent = { keyboardSurfaceContent(Modifier.fillMaxWidth()) }
                )
            }
            settings.oneHandedModeEnabled -> {
                OneHandedKeyboardStage(
                    modifier = modifier,
                    isPreviewMode = isPreviewMode,
                    side = settings.oneHandedSide,
                    dockHeightDp = totalPanelHeight,
                    outerBackground = if (panelMode == ImePanelMode.EMOJI) Color.White else effectivePalette.backgroundColor,
                    palette = effectivePalette,
                    onFlipSide = {
                        val nextSide = if (settings.oneHandedSide == OneHandedSide.RIGHT) {
                            OneHandedSide.LEFT
                        } else {
                            OneHandedSide.RIGHT
                        }
                        callbacks.onSetOneHandedSide(nextSide)
                    },
                    onExpandFullWidth = { callbacks.onSetOneHandedMode(false) },
                    onSwitchToFloating = { callbacks.onSetFloatingMode(true) },
                    keyboardContent = { keyboardSurfaceContent(Modifier.fillMaxWidth()) }
                )
            }
            else -> {
                val dockedModifier = modifier
                    .fillMaxWidth()
                    .background(if (panelMode == ImePanelMode.EMOJI) Color.White else effectivePalette.backgroundColor)
                    .let { if (!isPreviewMode) it.navigationBarsPadding().padding(bottom = 16.dp) else it }
                keyboardSurfaceContent(dockedModifier)
            }
        }
    }
}

@Composable
private fun OneHandedKeyboardStage(
    modifier: Modifier,
    isPreviewMode: Boolean,
    side: OneHandedSide,
    dockHeightDp: androidx.compose.ui.unit.Dp,
    outerBackground: Color,
    palette: KeyboardThemePalette,
    onFlipSide: () -> Unit,
    onExpandFullWidth: () -> Unit,
    onSwitchToFloating: () -> Unit,
    keyboardContent: @Composable () -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(outerBackground)
            .let { if (!isPreviewMode) it.navigationBarsPadding().padding(bottom = 16.dp) else it }
            .testTag("one_handed_keyboard_container")
    ) {
        val dockWidth = (maxWidth * 0.19f).coerceIn(52.dp, 88.dp)
        val keyboardWidth = (maxWidth - dockWidth).coerceAtLeast(220.dp)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (side == OneHandedSide.RIGHT) {
                OneHandedSideDock(
                    side = side,
                    dockWidth = dockWidth,
                    dockHeight = dockHeightDp,
                    palette = palette,
                    onFlipSide = onFlipSide,
                    onExpandFullWidth = onExpandFullWidth,
                    onSwitchToFloating = onSwitchToFloating
                )
                Box(modifier = Modifier.width(keyboardWidth)) {
                    keyboardContent()
                }
            } else {
                Box(modifier = Modifier.width(keyboardWidth)) {
                    keyboardContent()
                }
                OneHandedSideDock(
                    side = side,
                    dockWidth = dockWidth,
                    dockHeight = dockHeightDp,
                    palette = palette,
                    onFlipSide = onFlipSide,
                    onExpandFullWidth = onExpandFullWidth,
                    onSwitchToFloating = onSwitchToFloating
                )
            }
        }
    }
}

@Composable
private fun OneHandedSideDock(
    side: OneHandedSide,
    dockWidth: androidx.compose.ui.unit.Dp,
    dockHeight: androidx.compose.ui.unit.Dp,
    palette: KeyboardThemePalette,
    onFlipSide: () -> Unit,
    onExpandFullWidth: () -> Unit,
    onSwitchToFloating: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(dockWidth)
            .height(dockHeight)
            .padding(horizontal = 4.dp, vertical = 10.dp)
            .testTag("one_handed_side_dock"),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(
            onClick = onExpandFullWidth,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(palette.specialKeyColor)
                .border(0.8.dp, palette.keyBorderColor, CircleShape)
                .testTag("btn_one_handed_expand")
        ) {
            Icon(
                imageVector = AppIcons.AspectRatio,
                contentDescription = "العودة للوضع الكامل",
                tint = palette.accentColor,
                modifier = Modifier.size(20.dp)
            )
        }

        IconButton(
            onClick = onFlipSide,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(palette.specialKeyColor)
                .border(0.8.dp, palette.keyBorderColor, CircleShape)
                .testTag("btn_one_handed_flip_side")
        ) {
            Icon(
                imageVector = if (side == OneHandedSide.RIGHT) {
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft
                } else {
                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                },
                contentDescription = "نقل الكيبورد للجهة الأخرى",
                tint = palette.keyTextColor,
                modifier = Modifier.size(24.dp)
            )
        }

        IconButton(
            onClick = onSwitchToFloating,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(palette.specialKeyColor)
                .border(0.8.dp, palette.keyBorderColor, CircleShape)
                .testTag("btn_one_handed_to_floating")
        ) {
            Icon(
                imageVector = AppIcons.GridView,
                contentDescription = "تبديل إلى الكيبورد العائم",
                tint = palette.hintTextColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun FloatingKeyboardStage(
    modifier: Modifier,
    isPreviewMode: Boolean,
    palette: KeyboardThemePalette,
    savedOffsetXFraction: Float,
    savedOffsetYDp: Float,
    onPersistOffset: (Float, Float) -> Unit,
    onExitFloating: () -> Unit,
    onSwitchToOneHanded: () -> Unit,
    keyboardContent: @Composable () -> Unit
) {
    val density = LocalDensity.current
    var offsetXFraction by remember(savedOffsetXFraction) {
        mutableFloatStateOf(savedOffsetXFraction.coerceIn(0f, 1f))
    }
    var liftYDp by remember(savedOffsetYDp) {
        mutableFloatStateOf(savedOffsetYDp.coerceIn(0f, 96f))
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .let { if (!isPreviewMode) it.navigationBarsPadding() else it }
            .padding(
                top = 6.dp,
                bottom = (if (!isPreviewMode) 16.dp else 6.dp) + liftYDp.dp
            )
    ) {
        val floatingWidth = (maxWidth * 0.86f).coerceIn(260.dp, 368.dp).coerceAtMost(maxWidth - 12.dp)
        val maxTravelPx = with(density) { (maxWidth - floatingWidth - 12.dp).coerceAtLeast(0.dp).toPx() }
        val offsetXPx = with(density) { 6.dp.toPx() + offsetXFraction * maxTravelPx }.roundToInt()

        Surface(
            modifier = Modifier
                .width(floatingWidth)
                .offset { IntOffset(offsetXPx, 0) }
                .border(
                    width = 1.dp,
                    color = palette.accentColor.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(18.dp)
                )
                .testTag("floating_keyboard_container"),
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 10.dp,
            color = palette.backgroundColor
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                keyboardContent()

                // Compact Floating Drag Handle Bar with Dock Back & One-Handed Quick Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .background(palette.panelSurfaceColor)
                        .padding(horizontal = 6.dp)
                        .pointerInput(maxTravelPx) {
                            detectDragGestures(
                                onDragEnd = {
                                    onPersistOffset(offsetXFraction, liftYDp)
                                }
                            ) { change, dragAmount ->
                                change.consume()
                                if (maxTravelPx > 1f) {
                                    offsetXFraction = (offsetXFraction + dragAmount.x / maxTravelPx).coerceIn(0f, 1f)
                                }
                                val deltaYDp = dragAmount.y / density.density
                                liftYDp = (liftYDp - deltaYDp).coerceIn(0f, 96f)
                            }
                        }
                        .testTag("floating_drag_handle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onSwitchToOneHanded,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("btn_floating_to_one_handed")
                    ) {
                        Icon(
                            imageVector = AppIcons.SwapHoriz,
                            contentDescription = "تبديل إلى وضع اليد الواحدة",
                            tint = palette.hintTextColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(palette.accentColor.copy(alpha = 0.7f))
                        )
                        Text(
                            text = "اسحب للتحريك",
                            color = palette.hintTextColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = CairoFontFamily
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.specialKeyColor)
                            .clickable(onClick = onExitFloating)
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("btn_floating_dock_back"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.AspectRatio,
                            contentDescription = "تثبيت الكيبورد",
                            tint = palette.accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "تثبيت",
                            color = palette.keyTextColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleTranslationHeaderBar(
    direction: TranslationDirection,
    isLiveEnabled: Boolean,
    isTranslating: Boolean = false,
    sourceText: String,
    isOfflineReady: Boolean,
    palette: KeyboardThemePalette,
    onClose: () -> Unit,
    onClearSource: () -> Unit,
    onSwapDirection: () -> Unit,
    onToggleLive: (Boolean) -> Unit
) {
    val compactDirLabel = if (direction == TranslationDirection.AR_TO_EN) "ع ⇄ EN" else "EN ⇄ ع"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(palette.backgroundColor)
            .padding(horizontal = 8.dp)
            .testTag("simple_translate_header_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(
            onClick = onClose,
            modifier = Modifier
                .size(32.dp)
                .testTag("btn_close_translate_bar")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "إغلاق الترجمة",
                tint = palette.keyTextColor,
                modifier = Modifier.size(18.dp)
            )
        }

        // Direction switcher chip
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.specialKeyColor)
                .clickable(onClick = onSwapDirection)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("btn_swap_translate_dir"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = compactDirLabel,
                color = palette.keyTextColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = CairoFontFamily,
                maxLines = 1
            )
            Icon(
                imageVector = AppIcons.SwapHoriz,
                contentDescription = "تبديل لغتي الترجمة",
                tint = palette.accentColor,
                modifier = Modifier.size(15.dp)
            )
        }

        // Integrated Live Translation Text Area — smooth bidirectional horizontal scroll
        val sourceScrollState = rememberScrollState()
        var previousSourceLength by remember { mutableIntStateOf(0) }
        val textLayoutDirection = if (direction == TranslationDirection.AR_TO_EN) {
            LayoutDirection.Rtl
        } else {
            LayoutDirection.Ltr
        }
        LaunchedEffect(sourceText) {
            val currentLen = sourceText.length
            if (currentLen == 0) {
                sourceScrollState.scrollTo(0)
            } else if (currentLen > previousSourceLength && !sourceScrollState.isScrollInProgress) {
                sourceScrollState.animateScrollTo(sourceScrollState.maxValue)
            }
            previousSourceLength = currentLen
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.panelSurfaceColor)
                .border(
                    1.dp,
                    if (isLiveEnabled) palette.accentColor.copy(alpha = 0.65f) else palette.keyBorderColor,
                    RoundedCornerShape(10.dp)
                )
                .padding(start = 10.dp, end = 6.dp)
                .testTag("live_translate_source_box"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (sourceText.isEmpty()) {
                Text(
                    text = if (isOfflineReady) "اكتب للترجمة بدون نت..." else "اكتب للترجمة الفورية...",
                    color = palette.hintTextColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    fontFamily = CairoFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                CompositionLocalProvider(LocalLayoutDirection provides textLayoutDirection) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .horizontalScroll(sourceScrollState)
                            .testTag("live_translate_source_scroll"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = sourceText,
                            color = palette.keyTextColor,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
            if (isTranslating) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(14.dp)
                        .testTag("live_translate_loading_indicator"),
                    strokeWidth = 1.8.dp,
                    color = palette.accentColor
                )
            }
            if (sourceText.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClearSource)
                        .testTag("btn_clear_live_translate"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "مسح نص الترجمة",
                        tint = palette.hintTextColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        Switch(
            checked = isLiveEnabled,
            onCheckedChange = onToggleLive,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.accentColor,
                checkedTrackColor = palette.accentColor.copy(alpha = 0.35f)
            ),
            modifier = Modifier
                .scale(0.78f)
                .testTag("switch_live_translate")
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TranslationSuggestionsBar(
    suggestions: List<TranslationSuggestion>,
    palette: KeyboardThemePalette,
    onPickSuggestion: (TranslationSuggestion) -> Unit,
    onLongPressSuggestion: (String, String) -> Unit = { _, _ -> }
) {
    if (suggestions.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(palette.topBarColor)
                .padding(horizontal = 10.dp)
                .testTag("translate_suggestions_placeholder"),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = "اكتب لعرض الفصحى والكلمات المشابهة واللهجات (اسحب يميناً ويساراً)...",
                color = palette.hintTextColor.copy(alpha = 0.78f),
                fontSize = 11.sp,
                fontFamily = CairoFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(palette.topBarColor)
            .testTag("translate_suggestions_bar"),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(
            items = suggestions,
            key = { idx, it -> "ts_${idx}_${it.text}_${it.kind.name}" }
        ) { index, item ->
            val badgeText = when (item.kind) {
                TranslationSuggestionKind.MSA -> "فصحى"
                TranslationSuggestionKind.CORRECTION -> "تصحيح"
                TranslationSuggestionKind.SYNONYM -> "مشابهة"
                TranslationSuggestionKind.DIALECT -> "لهجة"
                TranslationSuggestionKind.USER_WORD -> "كلماتك"
                TranslationSuggestionKind.COMPLETION -> ""
                TranslationSuggestionKind.SPACING -> "مسافات"
            }
            val badgeColor = when (item.kind) {
                TranslationSuggestionKind.MSA -> palette.accentColor
                TranslationSuggestionKind.CORRECTION -> Color(0xFF10B981)
                TranslationSuggestionKind.SYNONYM -> ElectricSky
                TranslationSuggestionKind.DIALECT -> Color(0xFFF59E0B)
                TranslationSuggestionKind.USER_WORD -> Color(0xFF0EA5E9)
                TranslationSuggestionKind.COMPLETION -> palette.hintTextColor
                TranslationSuggestionKind.SPACING -> Color(0xFF8B5CF6)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .height(16.dp)
                            .background(palette.hintTextColor.copy(alpha = 0.24f))
                    )
                }
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .combinedClickable(
                            onClick = { onPickSuggestion(item) },
                            onLongClick = { onLongPressSuggestion(item.text, badgeText) }
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("translate_suggestion_chip_$index"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (badgeText.isNotEmpty()) {
                        Text(
                            text = badgeText,
                            color = badgeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = item.text,
                        color = palette.keyTextColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.englishHint.isNotEmpty()) {
                        Text(
                            text = "• ${item.englishHint}",
                            color = palette.hintTextColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IncognitoStatusBanner(
    palette: KeyboardThemePalette,
    onDisable: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF3B1D5E).copy(alpha = 0.92f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("incognito_active_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = AppIcons.Security,
            contentDescription = null,
            tint = Color(0xFFE9D5FF),
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = "وضع الخصوصية نشط • لا حفظ للحافظة أو التعلّم",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = CairoFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.18f))
                .clickable(onClick = onDisable)
                .padding(horizontal = 10.dp, vertical = 3.dp)
                .testTag("btn_exit_incognito"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "إيقاف",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = CairoFontFamily
            )
        }
    }
}

@Composable
private fun FancyFontPickerStrip(
    activeStyle: FancyFontStyle,
    palette: KeyboardThemePalette,
    onSelectStyle: (FancyFontStyle) -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(palette.topBarColor)
            .padding(horizontal = 6.dp)
            .testTag("fancy_font_picker_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(
                items = FancyFontStyle.entries,
                key = { _, style -> style.code }
            ) { _, style ->
                val selected = activeStyle == style
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (selected) palette.accentColor.copy(alpha = 0.24f)
                            else palette.panelSurfaceColor
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) palette.accentColor else palette.keyBorderColor,
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable { onSelectStyle(style) }
                        .padding(horizontal = 10.dp)
                        .testTag("fancy_font_chip_${style.code}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (style == FancyFontStyle.OFF) style.labelAr else "${style.labelAr} (${style.previewSample})",
                        color = if (selected) palette.accentColor else palette.keyTextColor,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(palette.panelSurfaceColor)
                .clickable(onClick = onClose)
                .testTag("btn_close_fancy_font_bar"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "إغلاق شريط الزخرفة",
                tint = palette.hintTextColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun DateTimeInsertStrip(
    palette: KeyboardThemePalette,
    onInsert: (String) -> Unit,
    onClose: () -> Unit
) {
    val chips = remember { DateTimeQuickInserter.buildQuickChips() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(palette.topBarColor)
            .padding(horizontal = 6.dp)
            .testTag("date_time_insert_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(
                items = chips,
                key = { _, chip -> chip.id }
            ) { _, chip ->
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.panelSurfaceColor)
                        .border(1.dp, palette.accentColor.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                        .clickable { onInsert(chip.value) }
                        .padding(horizontal = 10.dp)
                        .testTag("toolbar_date_chip_${chip.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${chip.label}: ${chip.value}",
                        color = palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(palette.panelSurfaceColor)
                .clickable(onClick = onClose)
                .testTag("btn_close_date_time_bar"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "إغلاق التاريخ والوقت",
                tint = palette.hintTextColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Immutable
private data class TopUtilityToolbarFlags(
    val isHandwritingActive: Boolean,
    val isThemesActive: Boolean,
    val isCalculatorActive: Boolean,
    val isFormatActive: Boolean,
    val isTranslateActive: Boolean,
    val isIncognitoActive: Boolean,
    val isFancyFontActive: Boolean,
    val isFancyFontBarOpen: Boolean,
    val isDateTimeBarOpen: Boolean,
    val isClipboardActive: Boolean,
    val isOneHandedActive: Boolean,
    val isResizeDragging: Boolean,
    val isVoiceLevelDragging: Boolean
)

@Immutable
private data class TopUtilityToolbarDisplay(
    val toolbarOrder: List<ToolbarToolId>,
    val toolbarVisibleTools: Set<ToolbarToolId>,
    val currentHeightDp: Float,
    val currentVoiceLevelPercent: Int,
    val showResizeHint: Boolean,
    val showVoiceHint: Boolean,
    val voiceListeningMode: VoiceListeningMode,
    val voiceStatusMessage: String?,
    val translateFeedback: String?,
    val canReturnToSuggestions: Boolean,
    val palette: KeyboardThemePalette,
    val heightDp: androidx.compose.ui.unit.Dp
)

@Immutable
private class TopUtilityToolbarCoreActions(
    val onReturnToSuggestions: () -> Unit,
    val onSwipeToggleNumberRow: (Boolean) -> Unit,
    val onVoiceDoubleTapContinuous: () -> Unit,
    val onVoiceStop: () -> Unit,
    val onVoiceSingleTapIdle: () -> Unit,
    val onClickHandwriting: () -> Unit,
    val onClickThemes: () -> Unit,
    val onClickCalculator: () -> Unit,
    val onClickFormat: () -> Unit,
    val onClickTranslate: () -> Unit,
    val onLongPressTranslate: () -> Unit,
    val onToggleIncognito: () -> Unit,
    val onToggleFancyFontBar: () -> Unit,
    val onToggleDateTimeBar: () -> Unit,
    val onOpenClipboard: () -> Unit,
    val onToggleOneHanded: () -> Unit
)

@Immutable
private class TopUtilityToolbarGestureActions(
    val onResizeTapHint: () -> Unit,
    val onResizeDragStart: () -> Unit,
    val onResizeDragDeltaDp: (Float) -> Unit,
    val onResizeDragEnd: () -> Unit,
    val onVoiceLevelDragStart: () -> Unit,
    val onVoiceLevelDragDeltaPercent: (Float) -> Unit,
    val onVoiceLevelDragEnd: () -> Unit,
    val onClipboardLongPressStart: (LayoutCoordinates?) -> Unit,
    val onClipboardLongPressDrag: (Float, Float) -> Unit,
    val onClipboardLongPressRelease: (Boolean) -> Unit
)

@Composable
private fun TopUtilityToolbar(
    flags: TopUtilityToolbarFlags,
    display: TopUtilityToolbarDisplay,
    coreActions: TopUtilityToolbarCoreActions,
    gestureActions: TopUtilityToolbarGestureActions
) {
    val isHandwritingActive = flags.isHandwritingActive
    val isThemesActive = flags.isThemesActive
    val isCalculatorActive = flags.isCalculatorActive
    val isFormatActive = flags.isFormatActive
    val isTranslateActive = flags.isTranslateActive
    val isIncognitoActive = flags.isIncognitoActive
    val isFancyFontActive = flags.isFancyFontActive
    val isFancyFontBarOpen = flags.isFancyFontBarOpen
    val isDateTimeBarOpen = flags.isDateTimeBarOpen
    val isClipboardActive = flags.isClipboardActive
    val isOneHandedActive = flags.isOneHandedActive
    val isResizeDragging = flags.isResizeDragging
    val isVoiceLevelDragging = flags.isVoiceLevelDragging

    val toolbarOrder = display.toolbarOrder
    val toolbarVisibleTools = display.toolbarVisibleTools
    val currentHeightDp = display.currentHeightDp
    val currentVoiceLevelPercent = display.currentVoiceLevelPercent
    val showResizeHint = display.showResizeHint
    val showVoiceHint = display.showVoiceHint
    val voiceListeningMode = display.voiceListeningMode
    val voiceStatusMessage = display.voiceStatusMessage
    val translateFeedback = display.translateFeedback
    val canReturnToSuggestions = display.canReturnToSuggestions
    val palette = display.palette
    val heightDp = display.heightDp

    val onReturnToSuggestions = coreActions.onReturnToSuggestions
    val onSwipeToggleNumberRow = coreActions.onSwipeToggleNumberRow
    val onVoiceDoubleTapContinuous = coreActions.onVoiceDoubleTapContinuous
    val onVoiceStop = coreActions.onVoiceStop
    val onVoiceSingleTapIdle = coreActions.onVoiceSingleTapIdle
    val onClickHandwriting = coreActions.onClickHandwriting
    val onClickThemes = coreActions.onClickThemes
    val onClickCalculator = coreActions.onClickCalculator
    val onClickFormat = coreActions.onClickFormat
    val onClickTranslate = coreActions.onClickTranslate
    val onLongPressTranslate = coreActions.onLongPressTranslate
    val onToggleIncognito = coreActions.onToggleIncognito
    val onToggleFancyFontBar = coreActions.onToggleFancyFontBar
    val onToggleDateTimeBar = coreActions.onToggleDateTimeBar
    val onOpenClipboard = coreActions.onOpenClipboard
    val onToggleOneHanded = coreActions.onToggleOneHanded

    val onResizeTapHint = gestureActions.onResizeTapHint
    val onResizeDragStart = gestureActions.onResizeDragStart
    val onResizeDragDeltaDp = gestureActions.onResizeDragDeltaDp
    val onResizeDragEnd = gestureActions.onResizeDragEnd
    val onVoiceLevelDragStart = gestureActions.onVoiceLevelDragStart
    val onVoiceLevelDragDeltaPercent = gestureActions.onVoiceLevelDragDeltaPercent
    val onVoiceLevelDragEnd = gestureActions.onVoiceLevelDragEnd
    val onClipboardLongPressStart = gestureActions.onClipboardLongPressStart
    val onClipboardLongPressDrag = gestureActions.onClipboardLongPressDrag
    val onClipboardLongPressRelease = gestureActions.onClipboardLongPressRelease

    val density = LocalDensity.current.density
    val isVoiceListening = voiceListeningMode != VoiceListeningMode.IDLE
    val currentVoiceMode by rememberUpdatedState(voiceListeningMode)
    val currentOnVoiceLevelDragStart by rememberUpdatedState(onVoiceLevelDragStart)
    val currentOnVoiceLevelDragDeltaPercent by rememberUpdatedState(onVoiceLevelDragDeltaPercent)
    val currentOnVoiceLevelDragEnd by rememberUpdatedState(onVoiceLevelDragEnd)
    val currentOnVoiceDoubleTapContinuous by rememberUpdatedState(onVoiceDoubleTapContinuous)
    val currentOnVoiceStop by rememberUpdatedState(onVoiceStop)
    val currentOnVoiceSingleTapIdle by rememberUpdatedState(onVoiceSingleTapIdle)
    val currentOnOpenClipboard by rememberUpdatedState(onOpenClipboard)
    val currentOnClipboardLongPressStart by rememberUpdatedState(onClipboardLongPressStart)
    val currentOnClipboardLongPressDrag by rememberUpdatedState(onClipboardLongPressDrag)
    val currentOnClipboardLongPressRelease by rememberUpdatedState(onClipboardLongPressRelease)
    val currentOnSwipeToggleNumberRow by rememberUpdatedState(onSwipeToggleNumberRow)

    val orderedVisibleTools = remember(toolbarOrder, toolbarVisibleTools) {
        toolbarOrder.filter { it in toolbarVisibleTools && it != ToolbarToolId.FORMAT }
    }
    val hasTransientOverlay = isResizeDragging ||
        isVoiceLevelDragging ||
        isVoiceListening ||
        voiceStatusMessage != null ||
        translateFeedback != null ||
        showVoiceHint ||
        showResizeHint

    val toolsScrollState = rememberScrollState()
    val numberRowSwipeThresholdPx = 20f * density

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp)
            .background(palette.topBarColor)
            .padding(horizontal = 6.dp)
            .testTag("top_utility_toolbar"),
        contentAlignment = Alignment.Center
    ) {
        val rowModifier = if (orderedVisibleTools.size > 6 || canReturnToSuggestions) {
            Modifier
                .fillMaxWidth()
                .horizontalScroll(toolsScrollState)
        } else {
            Modifier.fillMaxWidth()
        }

        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (orderedVisibleTools.size > 6 || canReturnToSuggestions) {
                Arrangement.spacedBy(4.dp)
            } else {
                Arrangement.SpaceBetween
            }
        ) {
            if (canReturnToSuggestions) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.panelSurfaceColor)
                        .pointerInput(density) {
                            var cumulativeDy = 0f
                            var handled = false
                            detectVerticalDragGestures(
                                onDragStart = {
                                    cumulativeDy = 0f
                                    handled = false
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    cumulativeDy += dragAmount
                                    if (!handled && abs(cumulativeDy) >= numberRowSwipeThresholdPx) {
                                        change.consume()
                                        handled = true
                                        currentOnSwipeToggleNumberRow(cumulativeDy < 0f)
                                    }
                                }
                            )
                        }
                        .clickable(onClick = onReturnToSuggestions)
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                        .testTag("btn_return_to_suggestions"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "الاقتراحات ↩",
                        color = palette.accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(width = 32.dp, height = 34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.panelSurfaceColor.copy(alpha = 0.65f))
                        .pointerInput(density) {
                            var cumulativeDy = 0f
                            var handled = false
                            detectVerticalDragGestures(
                                onDragStart = {
                                    cumulativeDy = 0f
                                    handled = false
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    cumulativeDy += dragAmount
                                    if (!handled && abs(cumulativeDy) >= numberRowSwipeThresholdPx) {
                                        change.consume()
                                        handled = true
                                        currentOnSwipeToggleNumberRow(cumulativeDy < 0f)
                                    }
                                }
                            )
                        }
                        .clickable(onClick = onReturnToSuggestions)
                        .testTag("btn_toggle_suggestions_bar"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.GridView,
                        contentDescription = "إظهار وإخفاء الاقتراحات (اسحب للأسفل لإخفاء صف الأرقام وللأعلى لإظهاره)",
                        tint = palette.hintTextColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            orderedVisibleTools.forEach { tool ->
                when (tool) {
                    ToolbarToolId.HANDWRITING -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isHandwritingActive) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { onClickHandwriting() }
                                .testTag("toolbar_handwriting"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Draw,
                                contentDescription = "الكتابة باليد",
                                tint = if (isHandwritingActive) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    ToolbarToolId.TRANSLATE -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isTranslateActive) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .testTag("toolbar_translate")
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = { onClickTranslate() },
                                        onLongPress = { onLongPressTranslate() }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.GTranslate,
                                contentDescription = "ترجمة (اضغط للترجمة الفورية أثناء الكتابة، ضغطة مطولة لترجمة النص الموجود)",
                                tint = if (isTranslateActive) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    ToolbarToolId.THEMES -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isThemesActive) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { onClickThemes() }
                                .testTag("toolbar_themes"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Palette,
                                contentDescription = "الثيمات السريعة",
                                tint = if (isThemesActive) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    ToolbarToolId.INCOGNITO -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isIncognitoActive) Color(0xFF7C3AED).copy(alpha = 0.28f)
                                    else Color.Transparent
                                )
                                .clickable { onToggleIncognito() }
                                .testTag("toolbar_incognito"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Security,
                                contentDescription = "وضع الخصوصية المؤقت",
                                tint = if (isIncognitoActive) Color(0xFFC4B5FD) else palette.hintTextColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    ToolbarToolId.FANCY_FONT -> {
                        val active = isFancyFontActive || isFancyFontBarOpen
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { onToggleFancyFontBar() }
                                .testTag("toolbar_fancy_font"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.AutoFixHigh,
                                contentDescription = "الزخرفة والخطوط الحية",
                                tint = if (active) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    ToolbarToolId.VOICE -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when {
                                        isVoiceLevelDragging -> palette.accentColor.copy(alpha = 0.28f)
                                        voiceListeningMode == VoiceListeningMode.HOLD_TO_TALK -> palette.accentColor.copy(alpha = 0.28f)
                                        voiceListeningMode == VoiceListeningMode.CONTINUOUS -> Color(0x2AEF4444)
                                        else -> Color.Transparent
                                    }
                                )
                                .testTag("toolbar_voice_search")
                                .pointerInput(density) {
                                    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                                    val doubleTapTimeoutMs = viewConfiguration.doubleTapTimeoutMillis
                                    awaitEachGesture {
                                        val down1 = awaitFirstDown(requireUnconsumed = false)
                                        down1.consume()

                                        var releasedEarly = false
                                        var lastY = down1.position.y
                                        val holdResult = withTimeoutOrNull(longPressTimeoutMs) {
                                            while (true) {
                                                val ev = awaitPointerEvent()
                                                val p = ev.changes.firstOrNull { it.id == down1.id } ?: ev.changes.firstOrNull()
                                                if (p == null || !p.pressed) {
                                                    releasedEarly = true
                                                    val elapsed = (p?.uptimeMillis ?: down1.uptimeMillis) - down1.uptimeMillis
                                                    return@withTimeoutOrNull if (elapsed >= longPressTimeoutMs) null else true
                                                } else {
                                                    lastY = p.position.y
                                                }
                                            }
                                            @Suppress("UNREACHABLE_CODE")
                                            true
                                        }

                                        if (holdResult == null) {
                                            currentOnVoiceLevelDragStart()
                                            if (!releasedEarly) {
                                                while (true) {
                                                    val ev = awaitPointerEvent()
                                                    val p = ev.changes.firstOrNull { it.id == down1.id } ?: ev.changes.firstOrNull()
                                                    if (p == null || !p.pressed) break
                                                    val dy = p.position.y - lastY
                                                    lastY = p.position.y
                                                    if (dy != 0f) {
                                                        p.consume()
                                                        val deltaPercent = (-dy / density) * 0.75f
                                                        currentOnVoiceLevelDragDeltaPercent(deltaPercent)
                                                    }
                                                }
                                            }
                                            currentOnVoiceLevelDragEnd()
                                            return@awaitEachGesture
                                        }

                                        if (currentVoiceMode != VoiceListeningMode.IDLE) {
                                            currentOnVoiceStop()
                                            return@awaitEachGesture
                                        }

                                        val secondDown = withTimeoutOrNull(doubleTapTimeoutMs) {
                                            awaitFirstDown(requireUnconsumed = false)
                                        }
                                        if (secondDown != null) {
                                            secondDown.consume()
                                            while (true) {
                                                val ev = awaitPointerEvent()
                                                if (ev.changes.none { it.pressed }) break
                                            }
                                            currentOnVoiceDoubleTapContinuous()
                                        } else {
                                            currentOnVoiceSingleTapIdle()
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isVoiceListening) AppIcons.GraphicEq else AppIcons.Mic,
                                contentDescription = "البحث الصوتي (ضغط مزدوج للفتح، ضغط مطول مع السحب لضبط نسبة الاستماع)",
                                tint = when {
                                    isVoiceLevelDragging -> palette.accentColor
                                    voiceListeningMode == VoiceListeningMode.CONTINUOUS -> Color(0xFFEF4444)
                                    voiceListeningMode == VoiceListeningMode.HOLD_TO_TALK -> palette.accentColor
                                    else -> palette.hintTextColor
                                },
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    ToolbarToolId.RESIZE -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isResizeDragging) palette.accentColor.copy(alpha = 0.24f) else Color.Transparent)
                                .testTag("toolbar_resize")
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = { onResizeTapHint() }
                                    )
                                }
                                .pointerInput(density) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { onResizeDragStart() },
                                        onDragEnd = { onResizeDragEnd() },
                                        onDragCancel = { onResizeDragEnd() },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val deltaDp = -dragAmount.y / density
                                            onResizeDragDeltaDp(deltaDp)
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Height,
                                contentDescription = "تغيير حجم الكيبورد (ضغطة مطولة ثم السحب)",
                                tint = if (isResizeDragging) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    ToolbarToolId.CALCULATOR -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isCalculatorActive) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { onClickCalculator() }
                                .testTag("toolbar_calculator"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Calculate,
                                contentDescription = "الحاسبة",
                                tint = if (isCalculatorActive) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    ToolbarToolId.FORMAT -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isFormatActive) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { onClickFormat() }
                                .testTag("toolbar_format"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Tune,
                                contentDescription = "التنسيق",
                                tint = if (isFormatActive) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    ToolbarToolId.DATE_TIME -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDateTimeBarOpen) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { onToggleDateTimeBar() }
                                .testTag("toolbar_date_time"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Outlined.AccessTime,
                                contentDescription = "إدراج التاريخ والوقت",
                                tint = if (isDateTimeBarOpen) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    ToolbarToolId.CLIPBOARD -> {
                        var clipboardToolCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .onGloballyPositioned { clipboardToolCoords = it }
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isClipboardActive) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .testTag("toolbar_clipboard")
                                .pointerInput(Unit) {
                                    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val downPos = down.position
                                        var releasedEarly = false

                                        val preResult = withTimeoutOrNull(longPressTimeoutMs) {
                                            while (true) {
                                                val ev = awaitPointerEvent()
                                                val ptr = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                                if (ptr == null || !ptr.pressed) {
                                                    releasedEarly = true
                                                    val elapsed = (ptr?.uptimeMillis ?: down.uptimeMillis) - down.uptimeMillis
                                                    return@withTimeoutOrNull elapsed >= longPressTimeoutMs
                                                }
                                            }
                                            @Suppress("UNREACHABLE_CODE")
                                            false
                                        }

                                        if (releasedEarly && preResult != true) {
                                            currentOnOpenClipboard()
                                        } else {
                                            currentOnClipboardLongPressStart(clipboardToolCoords)
                                            if (!releasedEarly) {
                                                while (true) {
                                                    val ev = awaitPointerEvent()
                                                    val ptr = ev.changes.firstOrNull { it.id == down.id } ?: ev.changes.firstOrNull()
                                                    if (ptr == null || !ptr.pressed) break
                                                    ptr.consume()
                                                    currentOnClipboardLongPressDrag(
                                                        ptr.position.x - downPos.x,
                                                        ptr.position.y - downPos.y
                                                    )
                                                }
                                            }
                                            currentOnClipboardLongPressRelease(true)
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.ContentPaste,
                                contentDescription = "الحافظة (اضغط مطولاً للنسخ واللصق وتحديد الكل)",
                                tint = if (isClipboardActive) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    ToolbarToolId.ONE_HANDED -> {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isOneHandedActive) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable { onToggleOneHanded() }
                                .testTag("toolbar_one_handed"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.AspectRatio,
                                contentDescription = "وضع اليد الواحدة",
                                tint = if (isOneHandedActive) palette.accentColor else palette.hintTextColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    ToolbarToolId.MR_NOTIFICATION -> {
                        // Shown inside the Tools Grid panel
                    }
                }
            }
        }

        // Transient Centered Status Pill (mounts over Row without unmounting drag handles)
        if (hasTransientOverlay) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 48.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isResizeDragging -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panelSurfaceColor.copy(alpha = 0.96f))
                                .border(1.dp, palette.accentColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("resize_live_badge")
                        ) {
                            Text(
                                text = "اسحب للأعلى/الأسفل • ${currentHeightDp.toInt()} dp",
                                color = palette.accentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = CairoFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                    isVoiceLevelDragging -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panelSurfaceColor.copy(alpha = 0.96f))
                                .border(1.dp, palette.accentColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("voice_level_live_badge")
                        ) {
                            Text(
                                text = "نسبة الاستماع: $currentVoiceLevelPercent% ↑↓",
                                color = palette.accentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = CairoFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                    isVoiceListening -> {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panelSurfaceColor.copy(alpha = 0.96f))
                                .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .clickable { onVoiceStop() }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                .testTag("voice_active_badge"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.GraphicEq,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = voiceStatusMessage ?: if (voiceListeningMode == VoiceListeningMode.CONTINUOUS) {
                                    "استماع مستمر • اضغط للإيقاف"
                                } else {
                                    "تحدث الآن..."
                                },
                                color = Color(0xFFEF4444),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = CairoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    voiceStatusMessage != null -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panelSurfaceColor.copy(alpha = 0.96f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = voiceStatusMessage,
                                color = palette.accentColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = CairoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    translateFeedback != null -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panelSurfaceColor.copy(alpha = 0.96f))
                                .border(1.dp, palette.accentColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("translate_feedback_badge")
                        ) {
                            Text(
                                text = translateFeedback,
                                color = palette.keyTextColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = CairoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    showVoiceHint -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panelSurfaceColor.copy(alpha = 0.96f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "مرتين للتحدث، ومطولاً مع السحب لنسبة الاستماع",
                                color = palette.hintTextColor,
                                fontSize = 10.5.sp,
                                fontFamily = CairoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    showResizeHint -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panelSurfaceColor.copy(alpha = 0.96f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "اضغط مطولاً واسحب لتغيير الحجم",
                                color = palette.hintTextColor,
                                fontSize = 10.5.sp,
                                fontFamily = CairoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceListeningLevelOverlay(
    percent: Int,
    palette: KeyboardThemePalette,
    modifier: Modifier = Modifier
) {
    val fraction = ((percent - 10) / 90f).coerceIn(0.05f, 1f)
    Surface(
        modifier = modifier
            .width(142.dp)
            .testTag("voice_level_overlay_panel"),
        shape = RoundedCornerShape(16.dp),
        color = palette.panelSurfaceColor.copy(alpha = 0.97f),
        shadowElevation = 10.dp,
        border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accentColor.copy(alpha = 0.75f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Mic,
                    contentDescription = null,
                    tint = palette.accentColor,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "نسبة الاستماع",
                    color = palette.keyTextColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily
                )
            }

            Text(
                text = "$percent%",
                color = palette.accentColor,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = CairoFontFamily,
                modifier = Modifier.testTag("voice_level_percent_text")
            )

            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(92.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.normalKeyColor)
                    .border(1.dp, palette.keyBorderColor, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fraction)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentColor)
                )
            }

            Text(
                text = "اسحب ↑ للرفع • ↓ للخفض",
                color = palette.hintTextColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = CairoFontFamily,
                textAlign = TextAlign.Center
            )
        }
    }
}

private data class PendingSuggestionAction(
    val text: String,
    val badgeLabel: String = "",
    val confirmingDelete: Boolean = false
)

@Composable
private fun SuggestionLongPressOverlayCard(
    action: PendingSuggestionAction,
    palette: KeyboardThemePalette,
    onCopy: () -> Unit,
    onRequestDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("suggestion_long_press_menu"),
        shape = RoundedCornerShape(14.dp),
        color = palette.panelSurfaceColor,
        shadowElevation = 10.dp,
        tonalElevation = 4.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (action.confirmingDelete) Color(0xFFEF4444).copy(alpha = 0.65f) else palette.accentColor.copy(alpha = 0.65f)
        )
    ) {
        if (!action.confirmingDelete) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "«${action.text}»",
                    color = palette.keyTextColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accentColor.copy(alpha = 0.18f))
                        .border(1.dp, palette.accentColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onCopy)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("suggestion_action_copy"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Outlined.ContentCopy,
                        contentDescription = "نسخ الاقتراح",
                        tint = palette.accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "نسخ",
                        color = palette.accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }

                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFEF4444).copy(alpha = 0.16f))
                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.50f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onRequestDelete)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("suggestion_action_delete"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Outlined.DeleteOutline,
                        contentDescription = "حذف الاقتراح",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "حذف",
                        color = Color(0xFFEF4444),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("suggestion_action_close")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "إغلاق",
                        tint = palette.hintTextColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("suggestion_delete_confirm_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "تأكيد حذف «${action.text}»؟",
                    color = palette.keyTextColor,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFEF4444))
                        .clickable(onClick = onConfirmDelete)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("suggestion_confirm_delete_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "تأكيد الحذف",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.specialKeyColor)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("suggestion_cancel_delete_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "إلغاء",
                        color = palette.keyTextColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestionConfirmationBanner(
    message: String,
    palette: KeyboardThemePalette,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clickable(onClick = onDismiss)
            .testTag("suggestion_confirmation_banner"),
        shape = RoundedCornerShape(12.dp),
        color = palette.panelSurfaceColor,
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = Color(0xFF10B981).copy(alpha = 0.65f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = Color(0xFF10B981),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message,
                color = palette.keyTextColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = CairoFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Immutable
private class ImeTopBarSuggestionsState(
    val suggestionsParam: List<SuggestionItem>,
    val suggestionsFlow: StateFlow<List<SuggestionItem>>?,
    val aiThinkingFlow: StateFlow<Boolean>?,
    val aiStatusMessageFlow: StateFlow<String?>?,
    val aiSuggestionsEnabled: Boolean,
    val hiddenSuggestions: Set<String>,
    val locallyHiddenSuggestions: SnapshotStateList<String>,
    val predictionsEnabled: Boolean
)

@Immutable
private data class ImeTopBarPanelState(
    val panelMode: ImePanelMode,
    val overlayDrawingActive: Boolean,
    val forceToolsBar: Boolean,
    val showNumberRow: Boolean = true,
    val isResizeDragging: Boolean,
    val isVoiceLevelDragging: Boolean,
    val isTranslateBarOpen: Boolean,
    val isLiveTranslateEnabled: Boolean,
    val toolbarOrder: List<ToolbarToolId>,
    val toolbarVisibleTools: Set<ToolbarToolId>,
    val isIncognitoActive: Boolean,
    val isFancyFontActive: Boolean,
    val isFancyFontBarOpen: Boolean,
    val isDateTimeBarOpen: Boolean,
    val isOneHandedActive: Boolean
)

@Immutable
private data class ImeTopBarDisplayState(
    val activeKeyboardHeightDp: Float,
    val activeVoiceLevelPercent: Int,
    val showResizeHint: Boolean,
    val showVoiceHint: Boolean,
    val voiceListeningMode: VoiceListeningMode,
    val voiceStatusMessage: String?,
    val voiceLevelFeedback: String?,
    val translateFeedback: String?,
    val palette: KeyboardThemePalette,
    val heightDp: androidx.compose.ui.unit.Dp
)

@Immutable
private class ImeTopBarPredictionActions(
    val onShowTools: () -> Unit,
    val onPickSuggestion: (SuggestionItem) -> Unit,
    val onRequestAiSuggestions: () -> Unit,
    val onLongPressSuggestion: (SuggestionItem) -> Unit
)

@Composable
private fun ImeTopPredictionOrToolsBar(
    suggestionsState: ImeTopBarSuggestionsState,
    panelState: ImeTopBarPanelState,
    displayState: ImeTopBarDisplayState,
    predictionActions: ImeTopBarPredictionActions,
    toolbarCoreActions: TopUtilityToolbarCoreActions,
    toolbarGestureActions: TopUtilityToolbarGestureActions
) {
    val rawSuggestions = if (suggestionsState.suggestionsFlow != null) {
        suggestionsState.suggestionsFlow.collectAsState().value
    } else {
        suggestionsState.suggestionsParam
    }
    val visibleSuggestions = remember(
        rawSuggestions,
        suggestionsState.hiddenSuggestions,
        suggestionsState.locallyHiddenSuggestions.size
    ) {
        if (suggestionsState.hiddenSuggestions.isEmpty() && suggestionsState.locallyHiddenSuggestions.isEmpty()) {
            rawSuggestions
        } else {
            rawSuggestions.filterNot { item ->
                val norm = ArabicNormalizer.normalize(item.text)
                suggestionsState.hiddenSuggestions.contains(norm) || suggestionsState.locallyHiddenSuggestions.contains(norm)
            }
        }
    }

    val isAiThinking = suggestionsState.aiThinkingFlow?.collectAsState()?.value ?: false
    val aiStatusMessage = suggestionsState.aiStatusMessageFlow?.collectAsState()?.value
    val hasSmartReplies = visibleSuggestions.any { it.source == SuggestionSource.AI_SMART_REPLY }

    val showPredictions = (suggestionsState.predictionsEnabled || hasSmartReplies || isAiThinking) &&
        (visibleSuggestions.isNotEmpty() || isAiThinking || !aiStatusMessage.isNullOrBlank()) &&
        panelState.panelMode == ImePanelMode.KEYS &&
        !panelState.forceToolsBar &&
        !panelState.isResizeDragging &&
        !panelState.isVoiceLevelDragging &&
        !panelState.isTranslateBarOpen &&
        !panelState.isFancyFontBarOpen &&
        !panelState.isDateTimeBarOpen &&
        displayState.voiceListeningMode == VoiceListeningMode.IDLE

    if (showPredictions) {
        PredictionStripBar(
            suggestions = visibleSuggestions,
            aiSuggestionsEnabled = suggestionsState.aiSuggestionsEnabled && !panelState.isIncognitoActive,
            isAiThinking = isAiThinking,
            aiStatusMessage = aiStatusMessage,
            showFallbackToolsButton = !panelState.showNumberRow,
            palette = displayState.palette,
            heightDp = displayState.heightDp,
            onShowTools = predictionActions.onShowTools,
            onSwipeToggleNumberRow = toolbarCoreActions.onSwipeToggleNumberRow,
            onRequestAiSuggestions = predictionActions.onRequestAiSuggestions,
            onPickSuggestion = predictionActions.onPickSuggestion,
            onLongPressSuggestion = predictionActions.onLongPressSuggestion
        )
    } else {
        TopUtilityToolbar(
            flags = TopUtilityToolbarFlags(
                isHandwritingActive = panelState.panelMode == ImePanelMode.HANDWRITING_PAD || panelState.overlayDrawingActive,
                isThemesActive = panelState.panelMode == ImePanelMode.THEMES,
                isCalculatorActive = panelState.panelMode == ImePanelMode.CALCULATOR,
                isFormatActive = panelState.panelMode == ImePanelMode.FORMAT,
                isTranslateActive = panelState.isTranslateBarOpen && panelState.isLiveTranslateEnabled,
                isIncognitoActive = panelState.isIncognitoActive,
                isFancyFontActive = panelState.isFancyFontActive,
                isFancyFontBarOpen = panelState.isFancyFontBarOpen,
                isDateTimeBarOpen = panelState.isDateTimeBarOpen,
                isClipboardActive = panelState.panelMode == ImePanelMode.CLIPBOARD,
                isOneHandedActive = panelState.isOneHandedActive,
                isResizeDragging = panelState.isResizeDragging,
                isVoiceLevelDragging = panelState.isVoiceLevelDragging
            ),
            display = TopUtilityToolbarDisplay(
                toolbarOrder = panelState.toolbarOrder,
                toolbarVisibleTools = panelState.toolbarVisibleTools,
                currentHeightDp = displayState.activeKeyboardHeightDp,
                currentVoiceLevelPercent = displayState.activeVoiceLevelPercent,
                showResizeHint = displayState.showResizeHint,
                showVoiceHint = displayState.showVoiceHint,
                voiceListeningMode = displayState.voiceListeningMode,
                voiceStatusMessage = displayState.voiceStatusMessage ?: displayState.voiceLevelFeedback,
                translateFeedback = displayState.translateFeedback,
                canReturnToSuggestions = panelState.forceToolsBar && suggestionsState.predictionsEnabled && visibleSuggestions.isNotEmpty(),
                palette = displayState.palette,
                heightDp = displayState.heightDp
            ),
            coreActions = toolbarCoreActions,
            gestureActions = toolbarGestureActions
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PredictionStripBar(
    suggestions: List<SuggestionItem>,
    aiSuggestionsEnabled: Boolean = true,
    isAiThinking: Boolean = false,
    aiStatusMessage: String? = null,
    showFallbackToolsButton: Boolean = false,
    palette: KeyboardThemePalette,
    heightDp: androidx.compose.ui.unit.Dp,
    onShowTools: () -> Unit,
    onSwipeToggleNumberRow: (Boolean) -> Unit = {},
    onRequestAiSuggestions: () -> Unit = {},
    onPickSuggestion: (SuggestionItem) -> Unit,
    onLongPressSuggestion: (SuggestionItem) -> Unit = {}
) {
    val density = LocalDensity.current.density
    val currentOnSwipeToggleNumberRow by rememberUpdatedState(onSwipeToggleNumberRow)
    val swipeThresholdPx = 20f * density
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp)
            .background(palette.topBarColor)
            .pointerInput(density) {
                var cumulativeDy = 0f
                var handled = false
                detectVerticalDragGestures(
                    onDragStart = {
                        cumulativeDy = 0f
                        handled = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        cumulativeDy += dragAmount
                        if (!handled && abs(cumulativeDy) >= swipeThresholdPx) {
                            change.consume()
                            handled = true
                            currentOnSwipeToggleNumberRow(cumulativeDy < 0f)
                        }
                    }
                )
            }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (showFallbackToolsButton) {
            val fallbackMrOrb = remember(palette) { resolveAiStyleOrbColors(palette) }
            val currentOnShowTools by rememberUpdatedState(onShowTools)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .drawBehind {
                        drawAiStyleOrb(
                            orbColors = fallbackMrOrb,
                            isPressed = false
                        )
                    }
                    .pointerInput(Unit) {
                        val minDownPx = 16.dp.toPx()
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                if (dragAmount > 0f && change.position.y >= minDownPx) {
                                    change.consume()
                                    currentOnShowTools()
                                }
                            }
                        )
                    }
                    .clickable(onClick = onShowTools)
                    .testTag("btn_toggle_suggestions_bar"),
                contentAlignment = Alignment.Center
            ) {
                MrButtonMonogramContent(
                    fgColor = fallbackMrOrb.textColor,
                    textScale = 0.90f
                )
            }
        }
        if (aiSuggestionsEnabled) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isAiThinking) palette.accentColor.copy(alpha = 0.24f)
                        else palette.panelSurfaceColor.copy(alpha = 0.72f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isAiThinking) palette.accentColor else ElectricSky.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable(onClick = onRequestAiSuggestions)
                    .testTag("btn_ai_smart_suggest"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.AutoFixHigh,
                    contentDescription = "اقتراحات الذكاء الاصطناعي للسياق",
                    tint = if (isAiThinking) palette.accentColor else ElectricSky,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        LazyRow(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("prediction_strip_bar"),
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isScanningOrPositiveStatus = !aiStatusMessage.isNullOrBlank() &&
                (aiStatusMessage.startsWith("جارٍ") || aiStatusMessage.startsWith("✓") || aiStatusMessage.startsWith("↩"))
            if (isAiThinking) {
                item(key = "ai_thinking_pill") {
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ElectricSky.copy(alpha = 0.16f))
                            .border(1.dp, ElectricSky.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp)
                            .testTag("prediction_ai_loading_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.AutoFixHigh,
                            contentDescription = null,
                            tint = ElectricSky,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (isScanningOrPositiveStatus) aiStatusMessage!! else "يفهم السياق...",
                            color = ElectricSky,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else if (!aiStatusMessage.isNullOrBlank()) {
                item(key = "ai_status_pill") {
                    val pillBg = if (isScanningOrPositiveStatus) ElectricSky.copy(alpha = 0.16f) else Color(0x33EF4444)
                    val pillBorder = if (isScanningOrPositiveStatus) ElectricSky.copy(alpha = 0.48f) else Color(0x88EF4444)
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(pillBg)
                            .border(1.dp, pillBorder, RoundedCornerShape(8.dp))
                            .clickable(onClick = onRequestAiSuggestions)
                            .padding(horizontal = 8.dp)
                            .testTag(if (isScanningOrPositiveStatus) "prediction_ai_info_pill" else "prediction_ai_error_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = aiStatusMessage,
                            color = palette.keyTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            itemsIndexed(
                items = suggestions,
                key = { idx, item -> "pred_${idx}_${item.source.name}_${item.text}_${item.badgeLabel}" }
            ) { i, item ->
                val isSmartReply = item.source == SuggestionSource.AI_SMART_REPLY
                val isAi = item.source == SuggestionSource.AI || isSmartReply
                val isEmojiWord = item.source == SuggestionSource.EMOJI_WORD
                val hasBadge = item.badgeLabel.isNotEmpty()
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (i > 0 && !isSmartReply) {
                        Box(
                            modifier = Modifier
                                .width(0.8.dp)
                                .height(16.dp)
                                .background(palette.hintTextColor.copy(alpha = 0.24f))
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .padding(horizontal = if (isSmartReply) 2.dp else 0.dp)
                            .clip(RoundedCornerShape(if (isSmartReply) 10.dp else 8.dp))
                            .then(
                                if (isSmartReply) {
                                    Modifier
                                        .background(palette.accentColor.copy(alpha = 0.14f))
                                        .border(
                                            width = 0.9.dp,
                                            color = palette.accentColor.copy(alpha = 0.42f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                } else {
                                    Modifier
                                }
                            )
                            .combinedClickable(
                                onClick = { onPickSuggestion(item) },
                                onLongClick = { onLongPressSuggestion(item) }
                            )
                            .padding(horizontal = 10.dp)
                            .testTag(
                                when {
                                    isSmartReply -> "prediction_smart_reply_chip_$i"
                                    isAi -> "prediction_ai_chip_$i"
                                    isEmojiWord -> "prediction_emoji_chip_$i"
                                    else -> "prediction_chip_$i"
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isAi) {
                            Icon(
                                imageVector = AppIcons.AutoFixHigh,
                                contentDescription = null,
                                tint = palette.accentColor,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        if (hasBadge) {
                            Text(
                                text = item.badgeLabel,
                                color = palette.accentColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = CairoFontFamily,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = item.text,
                            color = if (item.isCorrection) palette.accentColor else palette.keyTextColor,
                            fontSize = 14.sp,
                            fontWeight = if (i == 0 || isAi || isEmojiWord || item.isCorrection) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (
                            item.source == SuggestionSource.PERSONAL ||
                            item.source == SuggestionSource.SHORTCUT ||
                            item.source == SuggestionSource.LEARNED
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentColor)
                            )
                        }
                    }
                }
            }
        }
    }
}

private class LayoutCoordsRef(var value: LayoutCoordinates? = null)

@Immutable
private data class KeyboardGridConfig(
    val language: KeyboardLanguage,
    val layer: KeyboardLayer,
    val shiftState: ShiftState,
    val showNumberRow: Boolean,
    val aiButtonPosition: AiButtonPosition = AiButtonPosition.BOTTOM_SETTINGS_SLOT,
    val imeActionLabel: String,
    val sessionResetToken: Int,
    val palette: KeyboardThemePalette,
    val keySizeScale: Float,
    val textScale: Float,
    val bottomRowHeightDp: Float,
    val dimmedForOverlay: Boolean,
    val enableKeyLift: Boolean = true
)

@Immutable
private data class KeyboardGridSmartState(
    val spacebarCursorSwipeEnabled: Boolean,
    val backspaceSwipeDeleteEnabled: Boolean,
    val swipeDeleteCharMode: Boolean,
    val smartDeleteUndoCount: Int,
    val smartDeleteUndoCountFlow: StateFlow<Int>?,
    val canSmartRestoreProvider: () -> Boolean,
    val smartDeleteActiveDirection: Int,
    val aiProofreadUiStateFlow: StateFlow<AiProofreadUiState>?
)

@Immutable
private class KeyboardGridCoreActions(
    val onKeyTap: (KeySpec) -> Unit,
    val onKeyTouchDown: (KeyType) -> Unit = {},
    val onBackspace: (Boolean) -> Unit,
    val onSmartDeleteGestureStart: () -> Unit,
    val onSmartDeleteAction: (SmartDeleteAction, SwipeSpeedTier) -> Unit,
    val onSmartDeleteGestureEnd: () -> Unit,
    val onMoveCursor: (Int, Int) -> Unit,
    val onAltChar: (String) -> Unit,
    val onSwipeLanguage: () -> Unit,
    val onSpaceSwipeUpOpenFormat: () -> Unit = {},
    val onSelectLanguage: (KeyboardLanguage) -> Unit,
    val onOpenSettings: () -> Unit,
    val onShowKeyboardPicker: () -> Unit,
    val onActivateVoiceSearch: () -> Unit,
    val onAiProofreadLongPress: () -> Unit
)

@Immutable
private class KeyboardGridPopupActions(
    val onClipboardKeyLongPressStart: (LayoutCoordinates?) -> Unit,
    val onClipboardKeyLongPressDrag: (Float, Float) -> Unit,
    val onClipboardKeyLongPressRelease: (Boolean) -> Unit,
    val onEmojiKeyLongPressStart: (LayoutCoordinates?) -> Unit,
    val onEmojiKeyLongPressDrag: (Float) -> Unit,
    val onEmojiKeyLongPressRelease: (Boolean) -> Unit,
    val onSwipeDeleteModeKeyLongPressStart: (LayoutCoordinates?) -> Unit,
    val onSwipeDeleteModeKeyLongPressDrag: (Float) -> Unit,
    val onSwipeDeleteModeKeyLongPressRelease: (Boolean) -> Unit,
    val onSymbolsKeyLongPressStart: (LayoutCoordinates?) -> Unit,
    val onSymbolsKeyLongPressDrag: (Float, Float) -> Unit,
    val onSymbolsKeyLongPressRelease: (Boolean) -> Unit,
    val onEnterKeyLongPressStart: (LayoutCoordinates?) -> Unit,
    val onEnterKeyLongPressDrag: (Float) -> Unit,
    val onEnterKeyLongPressRelease: (Boolean) -> Unit,
    val onAiKeyLongPressStart: (LayoutCoordinates?) -> Unit = {},
    val onAiKeyLongPressDrag: (Float, Float) -> Unit = { _, _ -> },
    val onAiKeyLongPressRelease: (Boolean) -> Unit = {}
)

private class KeyboardGridActionHolder {
    var canSmartRestore: () -> Boolean = { false }
    var onKeyTap: (KeySpec) -> Unit = {}
    var onKeyTouchDown: (KeyType) -> Unit = {}
    var onBackspace: (Boolean) -> Unit = {}
    var onSmartDeleteGestureStart: () -> Unit = {}
    var onSmartDeleteAction: (SmartDeleteAction, SwipeSpeedTier) -> Unit = { _, _ -> }
    var onSmartDeleteGestureEnd: () -> Unit = {}
    var onMoveCursor: (Int, Int) -> Unit = { _, _ -> }
    var onAltChar: (String) -> Unit = {}
    var onSwipeLanguage: () -> Unit = {}
    var onSpaceSwipeUpOpenFormat: () -> Unit = {}
    var onSelectLanguage: (KeyboardLanguage) -> Unit = {}
    var onOpenSettings: () -> Unit = {}
    var onShowKeyboardPicker: () -> Unit = {}
    var onActivateVoiceSearch: () -> Unit = {}
    var onAiProofreadLongPress: () -> Unit = {}
    var onClipboardKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onClipboardKeyLongPressDrag: (Float, Float) -> Unit = { _, _ -> }
    var onClipboardKeyLongPressRelease: (Boolean) -> Unit = {}
    var onEmojiKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onEmojiKeyLongPressDrag: (Float) -> Unit = {}
    var onEmojiKeyLongPressRelease: (Boolean) -> Unit = {}
    var onSwipeDeleteModeKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onSwipeDeleteModeKeyLongPressDrag: (Float) -> Unit = {}
    var onSwipeDeleteModeKeyLongPressRelease: (Boolean) -> Unit = {}
    var onSymbolsKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onSymbolsKeyLongPressDrag: (Float, Float) -> Unit = { _, _ -> }
    var onSymbolsKeyLongPressRelease: (Boolean) -> Unit = {}
    var onEnterKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onEnterKeyLongPressDrag: (Float) -> Unit = {}
    var onEnterKeyLongPressRelease: (Boolean) -> Unit = {}
    var onAiKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onAiKeyLongPressDrag: (Float, Float) -> Unit = { _, _ -> }
    var onAiKeyLongPressRelease: (Boolean) -> Unit = {}
}

private class ToolsDispatchHolder {
    var onToggleNumberRowSuggestions: () -> Unit = {}
    var onOpenFullToolsGrid: () -> Unit = {}
    var onClickTool: (ToolbarToolId) -> Unit = {}
    var onLongPressTranslate: () -> Unit = {}
    var onOpenSettings: () -> Unit = {}
    var onPickSuggestion: (SuggestionItem) -> Unit = {}
    var onRequestAiSuggestions: () -> Unit = {}
    var onLongPressSuggestion: (SuggestionItem) -> Unit = {}
    var onOpenGeminiChat: () -> Unit = {}
}

private class KeyButtonDispatchHolder {
    var onKeyTap: (KeySpec) -> Unit = {}
    var onKeyTouchDown: (KeyType) -> Unit = {}
    var onBackspace: (Boolean) -> Unit = {}
    var onSmartDeleteGestureStart: () -> Unit = {}
    var onSmartDeleteAction: (SmartDeleteAction, SwipeSpeedTier) -> Unit = { _, _ -> }
    var onSmartDeleteGestureEnd: () -> Unit = {}
    var onMoveCursor: (Int, Int) -> Unit = { _, _ -> }
    var onAltChar: (String) -> Unit = {}
    var onSwipeLanguage: () -> Unit = {}
    var onSpaceSwipeUpOpenFormat: () -> Unit = {}
    var onAiProofreadLongPress: () -> Unit = {}
    var onToolsKeyLongPress: () -> Unit = {}
    var onClipboardKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onClipboardKeyLongPressDrag: (Float, Float) -> Unit = { _, _ -> }
    var onClipboardKeyLongPressRelease: (Boolean) -> Unit = {}
    var onEmojiKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onEmojiKeyLongPressDrag: (Float) -> Unit = {}
    var onEmojiKeyLongPressRelease: (Boolean) -> Unit = {}
    var onSwipeDeleteModeKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onSwipeDeleteModeKeyLongPressDrag: (Float) -> Unit = {}
    var onSwipeDeleteModeKeyLongPressRelease: (Boolean) -> Unit = {}
    var onSymbolsKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onSymbolsKeyLongPressDrag: (Float, Float) -> Unit = { _, _ -> }
    var onSymbolsKeyLongPressRelease: (Boolean) -> Unit = {}
    var onEnterKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onEnterKeyLongPressDrag: (Float) -> Unit = {}
    var onEnterKeyLongPressRelease: (Boolean) -> Unit = {}
    var onAiKeyLongPressStart: (LayoutCoordinates?) -> Unit = {}
    var onAiKeyLongPressDrag: (Float, Float) -> Unit = { _, _ -> }
    var onAiKeyLongPressRelease: (Boolean) -> Unit = {}
    var resolveKeyBounds: (String) -> Rect? = { null }
    var computeAltPopupX: (KeySpec, Rect?) -> Int = { _, _ -> 0 }
    var cursorStepPx: Float = 18f
    var cursorStepYPx: Float = 26f
    var slideDeadzonePx: Float = 6f
    var chipWidthPx: Float = 40f
    var chipGapPx: Float = 4f
    var popupHorizPadPx: Float = 6f
    var diacriticChipWidthPx: Float = 36f
    var diacriticChipGapPx: Float = 2.5f
    var diacriticPopupHorizPadPx: Float = 4f
}

@Composable
private fun KeyboardKeyGrid(
    config: KeyboardGridConfig,
    smartState: KeyboardGridSmartState,
    coreActions: KeyboardGridCoreActions,
    popupActions: KeyboardGridPopupActions,
    toolsState: NumberRowToolsState = NumberRowToolsState(),
    numberRowSuggestionsState: NumberRowSuggestionsState? = null,
    numberRowFormatActions: NumberRowFormatActions? = null,
    toolsActions: KeyboardToolsActions? = null,
    mrGestureSettings: com.example.data.preferences.MrGestureSettings = com.example.data.preferences.MrGestureSettings(),
    mrCaptureCallbacks: MrCaptureCallbacks = MrCaptureCallbacks()
) {
    val language = config.language
    val layer = config.layer
    val shiftState = config.shiftState
    val showNumberRow = config.showNumberRow
    val aiButtonPosition = config.aiButtonPosition
    val imeActionLabel = config.imeActionLabel
    val sessionResetToken = config.sessionResetToken
    val palette = config.palette
    val keySizeScale = config.keySizeScale
    val textScale = config.textScale
    val bottomRowHeightDp = config.bottomRowHeightDp
    val dimmedForOverlay = config.dimmedForOverlay
    val enableKeyLift = config.enableKeyLift

    val spacebarCursorSwipeEnabled = smartState.spacebarCursorSwipeEnabled
    val backspaceSwipeDeleteEnabled = smartState.backspaceSwipeDeleteEnabled
    val swipeDeleteCharMode = smartState.swipeDeleteCharMode
    val smartDeleteUndoCount = smartState.smartDeleteUndoCount
    val smartDeleteUndoCountFlow = smartState.smartDeleteUndoCountFlow
    val canSmartRestoreProvider = smartState.canSmartRestoreProvider
    val smartDeleteActiveDirection = smartState.smartDeleteActiveDirection
    val aiProofreadUiStateFlow = smartState.aiProofreadUiStateFlow

    val onKeyTap = coreActions.onKeyTap
    val onKeyTouchDown = coreActions.onKeyTouchDown
    val onBackspace = coreActions.onBackspace
    val onSmartDeleteGestureStart = coreActions.onSmartDeleteGestureStart
    val onSmartDeleteAction = coreActions.onSmartDeleteAction
    val onSmartDeleteGestureEnd = coreActions.onSmartDeleteGestureEnd
    val onMoveCursor = coreActions.onMoveCursor
    val onAltChar = coreActions.onAltChar
    val onSwipeLanguage = coreActions.onSwipeLanguage
    val onSpaceSwipeUpOpenFormat = coreActions.onSpaceSwipeUpOpenFormat
    val onOpenSettings = coreActions.onOpenSettings
    val onShowKeyboardPicker = coreActions.onShowKeyboardPicker
    val onActivateVoiceSearch = coreActions.onActivateVoiceSearch
    val onAiProofreadLongPress = coreActions.onAiProofreadLongPress

    val onClipboardKeyLongPressStart = popupActions.onClipboardKeyLongPressStart
    val onClipboardKeyLongPressDrag = popupActions.onClipboardKeyLongPressDrag
    val onClipboardKeyLongPressRelease = popupActions.onClipboardKeyLongPressRelease
    val onEmojiKeyLongPressStart = popupActions.onEmojiKeyLongPressStart
    val onEmojiKeyLongPressDrag = popupActions.onEmojiKeyLongPressDrag
    val onEmojiKeyLongPressRelease = popupActions.onEmojiKeyLongPressRelease
    val onSwipeDeleteModeKeyLongPressStart = popupActions.onSwipeDeleteModeKeyLongPressStart
    val onSwipeDeleteModeKeyLongPressDrag = popupActions.onSwipeDeleteModeKeyLongPressDrag
    val onSwipeDeleteModeKeyLongPressRelease = popupActions.onSwipeDeleteModeKeyLongPressRelease
    val onSymbolsKeyLongPressStart = popupActions.onSymbolsKeyLongPressStart
    val onSymbolsKeyLongPressDrag = popupActions.onSymbolsKeyLongPressDrag
    val onSymbolsKeyLongPressRelease = popupActions.onSymbolsKeyLongPressRelease
    val onEnterKeyLongPressStart = popupActions.onEnterKeyLongPressStart
    val onEnterKeyLongPressDrag = popupActions.onEnterKeyLongPressDrag
    val onEnterKeyLongPressRelease = popupActions.onEnterKeyLongPressRelease
    val onAiKeyLongPressStart = popupActions.onAiKeyLongPressStart
    val onAiKeyLongPressDrag = popupActions.onAiKeyLongPressDrag
    val onAiKeyLongPressRelease = popupActions.onAiKeyLongPressRelease

    val density = LocalDensity.current
    val rows = remember(language, layer, shiftState, showNumberRow, aiButtonPosition) {
        KeyboardLayouts.rowsFor(
            language = language,
            layer = layer,
            shiftState = shiftState,
            showNumberRow = showNumberRow,
            aiButtonPosition = aiButtonPosition
        )
    }
    var activeAltKey by remember(sessionResetToken) { mutableStateOf<KeySpec?>(null) }
    var activeAltKeyBounds by remember(sessionResetToken) { mutableStateOf<Rect?>(null) }
    var selectedAltIndex by remember(sessionResetToken) { mutableIntStateOf(0) }
    var altPopupSize by remember(sessionResetToken) { mutableStateOf(IntSize.Zero) }
    val activeLiftedRowIdxState = remember(sessionResetToken) { mutableIntStateOf(-1) }
    val activeLiftedSlotIdState = remember(sessionResetToken) { mutableStateOf("") }
    val gridCoordsRef = remember { LayoutCoordsRef() }
    val keyCoordsMap = remember { HashMap<String, LayoutCoordinates>(48) }
    LaunchedEffect(language, layer, shiftState, showNumberRow, aiButtonPosition) {
        keyCoordsMap.clear()
    }

    fun resolveKeyBounds(slotId: String): Rect? {
        val root = gridCoordsRef.value ?: return null
        val coords = keyCoordsMap[slotId] ?: return null
        return if (root.isAttached && coords.isAttached) {
            root.localBoundingBoxOf(coords, clipBounds = false)
        } else {
            null
        }
    }

    var showSettingsMenuPopup by remember(sessionResetToken) { mutableStateOf(false) }
    val spaceDragOffsetState = remember(sessionResetToken) { mutableFloatStateOf(0f) }
    val spaceVerticalPullOffsetState = remember(sessionResetToken) { mutableFloatStateOf(0f) }
    var isSpaceSwiping by remember(sessionResetToken) { mutableStateOf(false) }
    val cursorStepPx = with(density) { 18.dp.toPx() }
    val cursorStepYPx = with(density) { 26.dp.toPx() }
    val spaceThresholdCrossed by remember(sessionResetToken) {
        derivedStateOf { isSpaceSwiping && abs(spaceDragOffsetState.floatValue) > 36f }
    }

    val clampedScale = keySizeScale.coerceIn(0.75f, 1.15f)
    val rowGap = if (clampedScale < 0.95f) 7.dp else 5.dp
    val bottomRowWeight = (bottomRowHeightDp / 46f).coerceIn(0.85f, 1.3f)
    val bottomRowIndex = rows.lastIndex

    val chipWidthDp = 40.dp
    val chipHeightDp = 42.dp
    val chipGapDp = 4.dp
    val popupHorizPadDp = 6.dp
    val popupGapAboveKeyDp = 6.dp

    val diacriticChipGapDp = 2.5.dp
    val diacriticPopupHorizPadDp = 4.dp
    val diacriticChipHeightDp = 58.dp
    fun resolveDiacriticChipWidthDp(): androidx.compose.ui.unit.Dp {
        val gridWidthDp = with(density) { (gridCoordsRef.value?.size?.width ?: 0).toDp().value }
        return if (gridWidthDp > 0f) {
            ((gridWidthDp - 22f) / 8f - diacriticChipGapDp.value).coerceIn(34f, 44f).dp
        } else {
            36.dp
        }
    }

    val chipWidthPx = with(density) { chipWidthDp.toPx() }
    val chipGapPx = with(density) { chipGapDp.toPx() }
    val popupHorizPadPx = with(density) { popupHorizPadDp.toPx() }
    val diacriticChipWidthPx = with(density) { resolveDiacriticChipWidthDp().toPx() }
    val diacriticChipGapPx = with(density) { diacriticChipGapDp.toPx() }
    val diacriticPopupHorizPadPx = with(density) { diacriticPopupHorizPadDp.toPx() }
    val popupGapPx = with(density) { popupGapAboveKeyDp.roundToPx() }
    val slideDeadzonePx = with(density) { 6.dp.toPx() }

    fun isDiacriticAltKey(keySpec: KeySpec): Boolean {
        return keySpec.altChars.isNotEmpty() && keySpec.altChars.all { isArabicDiacriticMark(it) }
    }

    fun computeAltPopupX(keySpec: KeySpec, bounds: Rect?): Int {
        val gridW = gridCoordsRef.value?.size?.width ?: 0
        val count = keySpec.altChars.size.coerceAtLeast(1)
        val isDiacritics = isDiacriticAltKey(keySpec)
        val curChipW = if (isDiacritics) resolveDiacriticChipWidthDp() else chipWidthDp
        val curGap = if (isDiacritics) diacriticChipGapDp else chipGapDp
        val curPad = if (isDiacritics) diacriticPopupHorizPadDp else popupHorizPadDp
        val curChipWPx = with(density) { curChipW.toPx() }
        val curPadPx = if (isDiacritics) diacriticPopupHorizPadPx else popupHorizPadPx

        val estimatedW = with(density) {
            (curPad * 2 + curChipW * count + curGap * (count - 1).coerceAtLeast(0)).roundToPx()
        }
        val popupW = if (altPopupSize.width > 0) altPopupSize.width else estimatedW
        val anchorX = bounds?.center?.x ?: (gridW / 2f)
        // Align first option directly above the pressed key when space permits, clamping inside grid edges
        val rawX = (anchorX - (curPadPx + curChipWPx / 2f)).roundToInt()
        return if (gridW > popupW + 8) {
            rawX.coerceIn(4, gridW - popupW - 4)
        } else {
            rawX.coerceAtLeast(4)
        }
    }

    val themeOrbColors = remember(palette, dimmedForOverlay) {
        resolveAiStyleOrbColors(palette = palette, dimmedForOverlay = dimmedForOverlay)
    }
    val themeOrbBoostedColors = remember(palette, dimmedForOverlay) {
        resolveAiStyleOrbColors(palette = palette, dimmedForOverlay = dimmedForOverlay, boostAccent = true)
    }
    val spaceDragOffsetProvider = remember(sessionResetToken) {
        { spaceDragOffsetState.floatValue }
    }
    val spaceVerticalPullProvider = remember(sessionResetToken) {
        { spaceVerticalPullOffsetState.floatValue }
    }
    val zeroOffsetProvider = remember { { 0f } }
    val keyDispatchHolder = remember { KeyButtonDispatchHolder() }
    keyDispatchHolder.onKeyTap = onKeyTap
    keyDispatchHolder.onKeyTouchDown = onKeyTouchDown
    keyDispatchHolder.onBackspace = onBackspace
    keyDispatchHolder.onSmartDeleteGestureStart = onSmartDeleteGestureStart
    keyDispatchHolder.onSmartDeleteAction = onSmartDeleteAction
    keyDispatchHolder.onSmartDeleteGestureEnd = onSmartDeleteGestureEnd
    keyDispatchHolder.onMoveCursor = onMoveCursor
    keyDispatchHolder.onAltChar = onAltChar
    keyDispatchHolder.onSwipeLanguage = onSwipeLanguage
    keyDispatchHolder.onSpaceSwipeUpOpenFormat = onSpaceSwipeUpOpenFormat
    keyDispatchHolder.onAiProofreadLongPress = onAiProofreadLongPress
    keyDispatchHolder.onToolsKeyLongPress = { toolsActions?.onOpenFullToolsGrid() }
    keyDispatchHolder.onClipboardKeyLongPressStart = onClipboardKeyLongPressStart
    keyDispatchHolder.onClipboardKeyLongPressDrag = onClipboardKeyLongPressDrag
    keyDispatchHolder.onClipboardKeyLongPressRelease = onClipboardKeyLongPressRelease
    keyDispatchHolder.onEmojiKeyLongPressStart = onEmojiKeyLongPressStart
    keyDispatchHolder.onEmojiKeyLongPressDrag = onEmojiKeyLongPressDrag
    keyDispatchHolder.onEmojiKeyLongPressRelease = onEmojiKeyLongPressRelease
    keyDispatchHolder.onSwipeDeleteModeKeyLongPressStart = onSwipeDeleteModeKeyLongPressStart
    keyDispatchHolder.onSwipeDeleteModeKeyLongPressDrag = onSwipeDeleteModeKeyLongPressDrag
    keyDispatchHolder.onSwipeDeleteModeKeyLongPressRelease = onSwipeDeleteModeKeyLongPressRelease
    keyDispatchHolder.onSymbolsKeyLongPressStart = onSymbolsKeyLongPressStart
    keyDispatchHolder.onSymbolsKeyLongPressDrag = onSymbolsKeyLongPressDrag
    keyDispatchHolder.onSymbolsKeyLongPressRelease = onSymbolsKeyLongPressRelease
    keyDispatchHolder.onEnterKeyLongPressStart = onEnterKeyLongPressStart
    keyDispatchHolder.onEnterKeyLongPressDrag = onEnterKeyLongPressDrag
    keyDispatchHolder.onEnterKeyLongPressRelease = onEnterKeyLongPressRelease
    keyDispatchHolder.onAiKeyLongPressStart = onAiKeyLongPressStart
    keyDispatchHolder.onAiKeyLongPressDrag = onAiKeyLongPressDrag
    keyDispatchHolder.onAiKeyLongPressRelease = onAiKeyLongPressRelease
    keyDispatchHolder.resolveKeyBounds = ::resolveKeyBounds
    keyDispatchHolder.computeAltPopupX = ::computeAltPopupX
    keyDispatchHolder.cursorStepPx = cursorStepPx
    keyDispatchHolder.cursorStepYPx = cursorStepYPx
    keyDispatchHolder.slideDeadzonePx = slideDeadzonePx
    keyDispatchHolder.chipWidthPx = chipWidthPx
    keyDispatchHolder.chipGapPx = chipGapPx
    keyDispatchHolder.popupHorizPadPx = popupHorizPadPx
    keyDispatchHolder.diacriticChipWidthPx = diacriticChipWidthPx
    keyDispatchHolder.diacriticChipGapPx = diacriticChipGapPx
    keyDispatchHolder.diacriticPopupHorizPadPx = diacriticPopupHorizPadPx

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                gridCoordsRef.value = it
                keyDispatchHolder.diacriticChipWidthPx = with(density) { resolveDiacriticChipWidthDp().toPx() }
            }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(rowGap)
        ) {
            rows.forEachIndexed { rowIdx, row ->
                val isNumRow = showNumberRow && rowIdx == 0 && layer == KeyboardLayer.LETTERS
                val isToolsExpandableRow = rowIdx == 0 &&
                    ((showNumberRow && layer == KeyboardLayer.LETTERS) || layer == KeyboardLayer.SYMBOLS_1)
                val isIndentedMiddleLettersRow = layer == KeyboardLayer.LETTERS &&
                    row.size == 9 &&
                    rowIdx == (if (showNumberRow) 2 else 1)
                val rowWeight = when {
                    rowIdx == bottomRowIndex -> bottomRowWeight
                    isNumRow -> 0.96f
                    else -> 1f
                }
                val rowKeyGap = if (row.size >= 11) 3.5.dp else 4.dp
                val totalRowWeight = remember(row) { row.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f) }
                val centerMrWeight = remember(row) { row.firstOrNull { it.type == KeyType.TOOLS }?.weight ?: 1.18f }
                val activeRow0Mode = if (toolsState.numberRowMode != NumberRowContentMode.NUMBERS) {
                    toolsState.numberRowMode
                } else if (toolsState.isShowingSuggestions) {
                    NumberRowContentMode.SUGGESTIONS
                } else {
                    NumberRowContentMode.NUMBERS
                }
                if (isToolsExpandableRow &&
                    activeRow0Mode == NumberRowContentMode.SUGGESTIONS &&
                    numberRowSuggestionsState != null &&
                    toolsActions != null
                ) {
                    NumberRowInlineSuggestionsBar(
                        suggestionsState = numberRowSuggestionsState,
                        palette = palette,
                        textScale = textScale,
                        dimmedForOverlay = dimmedForOverlay,
                        actions = toolsActions,
                        rowKeyCount = row.size,
                        totalRowWeight = totalRowWeight,
                        centerKeyWeight = centerMrWeight,
                        keyGap = rowKeyGap,
                        mrSettings = mrGestureSettings,
                        mrCaptureCallbacks = mrCaptureCallbacks,
                        onMrPullingDownChanged = { pulling ->
                            if (pulling) {
                                activeLiftedRowIdxState.intValue = rowIdx
                            } else if (activeLiftedRowIdxState.intValue == rowIdx) {
                                activeLiftedRowIdxState.intValue = -1
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(rowWeight)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    placeable.placeRelative(
                                        x = 0,
                                        y = 0,
                                        zIndex = if (activeLiftedRowIdxState.intValue == rowIdx) 3f else 0f
                                    )
                                }
                            }
                    )
                } else if (isToolsExpandableRow &&
                    activeRow0Mode == NumberRowContentMode.FORMAT &&
                    numberRowFormatActions != null &&
                    toolsActions != null
                ) {
                    NumberRowInlineFormatBar(
                        formatActions = numberRowFormatActions,
                        palette = palette,
                        textScale = textScale,
                        dimmedForOverlay = dimmedForOverlay,
                        actions = toolsActions,
                        rowKeyCount = row.size,
                        totalRowWeight = totalRowWeight,
                        centerKeyWeight = centerMrWeight,
                        keyGap = rowKeyGap,
                        mrSettings = mrGestureSettings,
                        mrCaptureCallbacks = mrCaptureCallbacks,
                        onMrPullingDownChanged = { pulling ->
                            if (pulling) {
                                activeLiftedRowIdxState.intValue = rowIdx
                            } else if (activeLiftedRowIdxState.intValue == rowIdx) {
                                activeLiftedRowIdxState.intValue = -1
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(rowWeight)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    placeable.placeRelative(
                                        x = 0,
                                        y = 0,
                                        zIndex = if (activeLiftedRowIdxState.intValue == rowIdx) 3f else 0f
                                    )
                                }
                            }
                    )
                } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(rowWeight)
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                placeable.placeRelative(
                                    x = 0,
                                    y = 0,
                                    zIndex = if (activeLiftedRowIdxState.intValue == rowIdx) 3f else 0f
                                )
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(if (row.size >= 11) 3.5.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isIndentedMiddleLettersRow) {
                        Spacer(modifier = Modifier.weight(0.45f))
                    }
                    row.forEachIndexed { colIdx, key ->
                        val keySlotId = "${rowIdx}_${colIdx}_${key.label}_${key.output}"
                        val isSpecial = key.type != KeyType.CHAR && key.type != KeyType.COMMA && key.type != KeyType.SPACE
                        val isDialpadKey = layer == KeyboardLayer.NUMBERS && key.weight >= 1.2f
                        val isSwipeDeleteModeKey = key.type == KeyType.CHAR && key.label == "ظ"
                        val spaceDragActive = key.type == KeyType.SPACE && spaceThresholdCrossed
                        val keyOrbColors = when {
                            key.type == KeyType.AI_PROOFREAD || key.type == KeyType.TOOLS -> themeOrbColors
                            else -> null
                        }
                        val bg = when {
                            key.type == KeyType.ENTER -> palette.enterKeyColor
                            keyOrbColors != null -> keyOrbColors.fillColor
                            key.type == KeyType.SHIFT && shiftState != ShiftState.OFF -> palette.accentColor.copy(alpha = 0.28f)
                            key.type == KeyType.COMMA -> palette.specialKeyColor
                            key.type == KeyType.SPACE -> if (spaceDragActive) {
                                palette.accentColor.copy(alpha = 0.24f)
                            } else {
                                palette.normalKeyColor
                            }
                            isSpecial -> palette.specialKeyColor
                            else -> palette.normalKeyColor
                        }.let { if (dimmedForOverlay && keyOrbColors == null) it.copy(alpha = it.alpha * 0.35f) else it }

                        val fg = when {
                            key.type == KeyType.ENTER -> palette.enterContentColor
                            keyOrbColors != null -> keyOrbColors.textColor
                            key.type == KeyType.SHIFT && shiftState != ShiftState.OFF -> palette.accentColor
                            spaceDragActive -> palette.accentColor
                            else -> palette.keyTextColor
                        }.let { if (dimmedForOverlay && keyOrbColors == null) it.copy(alpha = 0.35f) else it }

                        val trackKeyBounds = key.altChars.isNotEmpty() ||
                            key.type == KeyType.CLIPBOARD ||
                            key.type == KeyType.EMOJI ||
                            key.type == KeyType.SYMBOLS ||
                            key.type == KeyType.ENTER ||
                            key.type == KeyType.AI_PROOFREAD ||
                            isSwipeDeleteModeKey
                        val boundsModifier = if (trackKeyBounds) {
                            Modifier.onGloballyPositioned { coords ->
                                keyCoordsMap[keySlotId] = coords
                            }
                        } else {
                            Modifier
                        }

                        Box(
                            modifier = Modifier
                                .weight(key.weight)
                                .fillMaxHeight()
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, placeable.height) {
                                        placeable.placeRelative(
                                            x = 0,
                                            y = 0,
                                            zIndex = if (activeLiftedSlotIdState.value == keySlotId) 4f else 0f
                                        )
                                    }
                                }
                                .then(boundsModifier),
                            contentAlignment = Alignment.Center
                        ) {
                            val keyActions = remember(sessionResetToken, keySlotId, key, rowIdx, isSwipeDeleteModeKey, keyDispatchHolder) {
                                KeyboardKeyButtonActions(
                                    onTouchDown = {
                                        keyDispatchHolder.onKeyTouchDown(key.type)
                                    },
                                    onLiftStateChanged = { lifted ->
                                        if (lifted) {
                                            activeLiftedRowIdxState.intValue = rowIdx
                                            activeLiftedSlotIdState.value = keySlotId
                                        } else {
                                            if (activeLiftedRowIdxState.intValue == rowIdx) activeLiftedRowIdxState.intValue = -1
                                            if (activeLiftedSlotIdState.value == keySlotId) activeLiftedSlotIdState.value = ""
                                        }
                                    },
                                    onTap = {
                                        activeAltKey = null
                                        activeAltKeyBounds = null
                                        if (key.type == KeyType.SETTINGS) {
                                            showSettingsMenuPopup = true
                                        } else {
                                            showSettingsMenuPopup = false
                                            keyDispatchHolder.onKeyTap(key)
                                        }
                                    },
                                    onDeletePress = { isInitial ->
                                        activeAltKey = null
                                        activeAltKeyBounds = null
                                        keyDispatchHolder.onBackspace(isInitial)
                                    },
                                    onSmartDeleteSwipeStart = {
                                        activeAltKey = null
                                        activeAltKeyBounds = null
                                        showSettingsMenuPopup = false
                                        keyDispatchHolder.onSmartDeleteGestureStart()
                                    },
                                    onSmartDeleteAction = { action, speedTier ->
                                        keyDispatchHolder.onSmartDeleteAction(action, speedTier)
                                    },
                                    onSmartDeleteSwipeEnd = {
                                        keyDispatchHolder.onSmartDeleteGestureEnd()
                                    },
                                    onLongPress = {
                                        activeAltKey = null
                                        activeAltKeyBounds = null
                                        if (key.type == KeyType.AI_PROOFREAD) {
                                            showSettingsMenuPopup = false
                                            keyDispatchHolder.onAiProofreadLongPress()
                                        } else if (key.type == KeyType.TOOLS) {
                                            showSettingsMenuPopup = false
                                            keyDispatchHolder.onToolsKeyLongPress()
                                        } else if (key.altChars.isNotEmpty()) {
                                            activeAltKey = key
                                            activeAltKeyBounds = keyDispatchHolder.resolveKeyBounds(keySlotId)
                                            selectedAltIndex = 0
                                        }
                                    },
                                    onAltCharsStart = {
                                        showSettingsMenuPopup = false
                                        when {
                                            key.type == KeyType.AI_PROOFREAD -> {
                                                activeAltKey = null
                                                activeAltKeyBounds = null
                                                keyDispatchHolder.onAiKeyLongPressStart(keyCoordsMap[keySlotId])
                                            }
                                            key.type == KeyType.CLIPBOARD -> {
                                                activeAltKey = null
                                                activeAltKeyBounds = null
                                                keyDispatchHolder.onClipboardKeyLongPressStart(keyCoordsMap[keySlotId])
                                            }
                                            key.type == KeyType.EMOJI -> {
                                                activeAltKey = null
                                                activeAltKeyBounds = null
                                                keyDispatchHolder.onEmojiKeyLongPressStart(keyCoordsMap[keySlotId])
                                            }
                                            key.type == KeyType.SYMBOLS -> {
                                                activeAltKey = null
                                                activeAltKeyBounds = null
                                                keyDispatchHolder.onSymbolsKeyLongPressStart(keyCoordsMap[keySlotId])
                                            }
                                            key.type == KeyType.ENTER -> {
                                                activeAltKey = null
                                                activeAltKeyBounds = null
                                                keyDispatchHolder.onEnterKeyLongPressStart(keyCoordsMap[keySlotId])
                                            }
                                            isSwipeDeleteModeKey -> {
                                                activeAltKey = null
                                                activeAltKeyBounds = null
                                                keyDispatchHolder.onSwipeDeleteModeKeyLongPressStart(keyCoordsMap[keySlotId])
                                            }
                                            else -> {
                                                activeAltKey = key
                                                activeAltKeyBounds = keyDispatchHolder.resolveKeyBounds(keySlotId)
                                                selectedAltIndex = 0
                                            }
                                        }
                                    },
                                    onAltCharsDrag = { totalDx, totalDy ->
                                        when {
                                            key.type == KeyType.AI_PROOFREAD -> keyDispatchHolder.onAiKeyLongPressDrag(totalDx, totalDy)
                                            key.type == KeyType.CLIPBOARD -> keyDispatchHolder.onClipboardKeyLongPressDrag(totalDx, totalDy)
                                            key.type == KeyType.EMOJI -> keyDispatchHolder.onEmojiKeyLongPressDrag(totalDx)
                                            key.type == KeyType.SYMBOLS -> keyDispatchHolder.onSymbolsKeyLongPressDrag(totalDx, totalDy)
                                            key.type == KeyType.ENTER -> keyDispatchHolder.onEnterKeyLongPressDrag(totalDx)
                                            isSwipeDeleteModeKey -> keyDispatchHolder.onSwipeDeleteModeKeyLongPressDrag(totalDx)
                                            else -> {
                                                val parentKey = activeAltKey
                                                if (parentKey != null && parentKey.altChars.isNotEmpty()) {
                                                    val bounds = activeAltKeyBounds ?: keyDispatchHolder.resolveKeyBounds(keySlotId)
                                                    if (abs(totalDx) <= keyDispatchHolder.slideDeadzonePx) {
                                                        selectedAltIndex = 0
                                                    } else {
                                                        val isDiacritics = isDiacriticAltKey(parentKey)
                                                        val curChipWPx = if (isDiacritics) keyDispatchHolder.diacriticChipWidthPx else keyDispatchHolder.chipWidthPx
                                                        val curGapPx = if (isDiacritics) keyDispatchHolder.diacriticChipGapPx else keyDispatchHolder.chipGapPx
                                                        val curPadPx = if (isDiacritics) keyDispatchHolder.diacriticPopupHorizPadPx else keyDispatchHolder.popupHorizPadPx
                                                        val popupX = keyDispatchHolder.computeAltPopupX(parentKey, bounds).toFloat()
                                                        val anchorX = bounds?.center?.x ?: (popupX + curPadPx + curChipWPx / 2f)
                                                        val fingerGridX = anchorX + totalDx
                                                        val pitchPx = curChipWPx + curGapPx
                                                        var bestIdx = 0
                                                        var bestDist = Float.MAX_VALUE
                                                        for (i in parentKey.altChars.indices) {
                                                            val centerX = popupX + curPadPx + i * pitchPx + curChipWPx / 2f
                                                            val dist = abs(fingerGridX - centerX)
                                                            if (dist < bestDist) {
                                                                bestDist = dist
                                                                bestIdx = i
                                                            }
                                                        }
                                                        selectedAltIndex = bestIdx
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    onAltCharsRelease = { commitSelection ->
                                        when {
                                            key.type == KeyType.AI_PROOFREAD -> keyDispatchHolder.onAiKeyLongPressRelease(commitSelection)
                                            key.type == KeyType.CLIPBOARD -> keyDispatchHolder.onClipboardKeyLongPressRelease(commitSelection)
                                            key.type == KeyType.EMOJI -> keyDispatchHolder.onEmojiKeyLongPressRelease(commitSelection)
                                            key.type == KeyType.SYMBOLS -> keyDispatchHolder.onSymbolsKeyLongPressRelease(commitSelection)
                                            key.type == KeyType.ENTER -> keyDispatchHolder.onEnterKeyLongPressRelease(commitSelection)
                                            isSwipeDeleteModeKey -> keyDispatchHolder.onSwipeDeleteModeKeyLongPressRelease(commitSelection)
                                            else -> {
                                                val parentKey = activeAltKey
                                                if (commitSelection && parentKey != null && parentKey.altChars.isNotEmpty()) {
                                                    val chosen = parentKey.altChars.getOrElse(selectedAltIndex) {
                                                        parentKey.altChars.first()
                                                    }
                                                    keyDispatchHolder.onAltChar(chosen)
                                                }
                                                activeAltKey = null
                                                activeAltKeyBounds = null
                                                selectedAltIndex = 0
                                            }
                                        }
                                    },
                                    onSpaceInteractiveDrag = { totalDx ->
                                        spaceDragOffsetState.floatValue = totalDx.coerceIn(-120f, 120f)
                                        isSpaceSwiping = true
                                    },
                                    onSpaceSwipeRelease = { triggered, _ ->
                                        spaceDragOffsetState.floatValue = 0f
                                        isSpaceSwiping = false
                                        if (triggered) {
                                            activeAltKey = null
                                            activeAltKeyBounds = null
                                            showSettingsMenuPopup = false
                                            keyDispatchHolder.onSwipeLanguage()
                                        }
                                    },
                                    onSpaceVerticalPullDrag = { totalDyPx ->
                                        spaceVerticalPullOffsetState.floatValue = totalDyPx
                                        if (totalDyPx < -1f) {
                                            activeLiftedRowIdxState.intValue = rowIdx
                                            activeLiftedSlotIdState.value = keySlotId
                                        }
                                    },
                                    onSpaceVerticalPullRelease = { triggered ->
                                        spaceVerticalPullOffsetState.floatValue = 0f
                                        if (activeLiftedRowIdxState.intValue == rowIdx) activeLiftedRowIdxState.intValue = -1
                                        if (activeLiftedSlotIdState.value == keySlotId) activeLiftedSlotIdState.value = ""
                                        if (triggered) {
                                            activeAltKey = null
                                            activeAltKeyBounds = null
                                            showSettingsMenuPopup = false
                                            keyDispatchHolder.onSpaceSwipeUpOpenFormat()
                                        }
                                    }
                                )
                            }
                            if (key.type == KeyType.TOOLS) {
                                MrGestureOrbButton(
                                    orbColors = keyOrbColors ?: themeOrbColors,
                                    palette = palette,
                                    textScale = textScale,
                                    mrSettings = mrGestureSettings,
                                    onTapToggleNumbersSuggestions = {
                                        showSettingsMenuPopup = false
                                        keyDispatchHolder.onKeyTap(key)
                                    },
                                    captureCallbacks = mrCaptureCallbacks,
                                    onPullingDownChanged = { pulling ->
                                        if (pulling) {
                                            activeLiftedRowIdxState.intValue = rowIdx
                                            activeLiftedSlotIdState.value = keySlotId
                                        } else {
                                            if (activeLiftedRowIdxState.intValue == rowIdx) activeLiftedRowIdxState.intValue = -1
                                            if (activeLiftedSlotIdState.value == keySlotId) activeLiftedSlotIdState.value = ""
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(clampedScale.coerceAtMost(1.0f))
                                )
                            } else {
                                KeyboardKeyButton(
                                    visual = KeyboardKeyVisualConfig(
                                        key = key,
                                        activeLanguage = language,
                                        isDialpadKey = isDialpadKey,
                                        spaceDragOffsetProvider = if (key.type == KeyType.SPACE) spaceDragOffsetProvider else zeroOffsetProvider,
                                        spaceVerticalPullProvider = if (key.type == KeyType.SPACE) spaceVerticalPullProvider else zeroOffsetProvider,
                                        imeActionLabel = imeActionLabel,
                                        bgColor = bg,
                                        fgColor = fg,
                                        hintColor = palette.hintTextColor,
                                        borderColor = keyOrbColors?.borderColor ?: palette.keyBorderColor,
                                        orbColors = keyOrbColors,
                                        textScale = textScale,
                                        aiProofreadUiStateFlow = if (key.type == KeyType.AI_PROOFREAD) aiProofreadUiStateFlow else null,
                                        enableKeyLift = enableKeyLift
                                    ),
                                    gestureConfig = KeyboardKeyGestureConfig(
                                        backspaceSwipeDeleteEnabled = backspaceSwipeDeleteEnabled,
                                        swipeDeleteCharMode = swipeDeleteCharMode,
                                        spacebarCursorSwipeEnabled = spacebarCursorSwipeEnabled,
                                        smartDeleteUndoCount = if (key.type == KeyType.DELETE) smartDeleteUndoCount else 0,
                                        smartDeleteUndoCountFlow = if (key.type == KeyType.DELETE) smartDeleteUndoCountFlow else null,
                                        canSmartRestoreProvider = canSmartRestoreProvider,
                                        smartDeleteActiveDirection = if (key.type == KeyType.DELETE) smartDeleteActiveDirection else 0
                                    ),
                                    actions = keyActions,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(clampedScale.coerceAtMost(1.0f))
                                )
                            }
                        }
                    }
                    if (isIndentedMiddleLettersRow) {
                        Spacer(modifier = Modifier.weight(0.45f))
                    }
                }
                }
            }
        }

        // Interactive Floating Language Preview Pill while quick-swiping Spacebar horizontally
        if (isSpaceSwiping) {
            val targetLang = if (language == KeyboardLanguage.ARABIC) {
                KeyboardLanguage.ENGLISH
            } else {
                KeyboardLanguage.ARABIC
            }
            val willSwitch = spaceThresholdCrossed
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 54.dp)
                    .graphicsLayer { translationX = spaceDragOffsetState.floatValue * 0.25f }
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.panelSurfaceColor)
                    .border(
                        width = 1.2.dp,
                        color = if (willSwitch) palette.accentColor else palette.keyBorderColor,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp)
                    .testTag("space_swipe_preview_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val previewLang = if (willSwitch) targetLang else language
                val previewTint = if (willSwitch) palette.accentColor else palette.keyTextColor
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (!willSwitch) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = null,
                                tint = previewTint.copy(alpha = 0.80f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (willSwitch) "⇄ ${previewLang.flag} ${previewLang.labelAr}" else "${previewLang.flag} ${previewLang.labelAr}",
                            color = previewTint,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily
                        )
                        if (!willSwitch) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = previewTint.copy(alpha = 0.80f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Long-press character variants bar positioned directly above the pressed key with slide-to-select
        activeAltKey?.let { parentKey ->
            val bounds = activeAltKeyBounds
            val isDiacritics = isDiacriticAltKey(parentKey)
            val curChipW = if (isDiacritics) resolveDiacriticChipWidthDp() else chipWidthDp
            val curChipH = if (isDiacritics) diacriticChipHeightDp else chipHeightDp
            val curGap = if (isDiacritics) diacriticChipGapDp else chipGapDp
            val curPad = if (isDiacritics) diacriticPopupHorizPadDp else popupHorizPadDp

            val popupX = computeAltPopupX(parentKey, bounds)
            val fallbackPopupH = with(density) { (curChipH + 12.dp).roundToPx() }
            val popupH = if (altPopupSize.height > 0) altPopupSize.height else fallbackPopupH
            val minTopOffsetPx = -with(density) { 48.dp.roundToPx() }
            val popupY = ((bounds?.top ?: popupH.toFloat()) - popupH - popupGapPx)
                .roundToInt()
                .coerceAtLeast(minTopOffsetPx)

            Row(
                modifier = Modifier
                    .zIndex(25f)
                    .offset { IntOffset(popupX, popupY) }
                    .onSizeChanged { altPopupSize = it }
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.panelSurfaceColor)
                    .border(1.4.dp, palette.accentColor.copy(alpha = 0.88f), RoundedCornerShape(14.dp))
                    .padding(horizontal = curPad, vertical = 6.dp)
                    .testTag("alt_chars_popup"),
                horizontalArrangement = Arrangement.spacedBy(curGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                parentKey.altChars.forEachIndexed { idx, ch ->
                    val isSelected = idx == selectedAltIndex
                    val chipScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.10f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "alt_chip_scale_$idx"
                    )
                    Box(
                        modifier = Modifier
                            .size(width = curChipW, height = curChipH)
                            .graphicsLayer {
                                scaleX = chipScale
                                scaleY = chipScale
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) palette.accentColor else palette.normalKeyColor)
                            .border(
                                width = if (isSelected) 1.4.dp else 0.6.dp,
                                color = if (isSelected) palette.accentColor else palette.keyBorderColor,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onAltChar(ch)
                                activeAltKey = null
                                activeAltKeyBounds = null
                            }
                            .testTag("alt_char_option_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isArabicDiacriticMark(ch)) {
                            ArabicDiacriticMarkChipContent(
                                mark = ch,
                                markColor = if (isSelected) Color.White else palette.keyTextColor,
                                isSelected = isSelected
                            )
                        } else {
                            Text(
                                text = ch,
                                color = if (isSelected) Color.White else palette.keyTextColor,
                                fontSize = if (ch.any { it in '\u0600'..'\u06FF' } && ch.any { it.isLetter() }) 20.sp else 18.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = when {
                                    ch.any { it in '\u0600'..'\u06FF' } -> if (ch.any { it.isLetter() }) OrnamentalKeyboardArabicFontFamily else KeyboardArabicFontFamily
                                    ch.any { it.isLetter() } -> OrnamentalKeyboardLatinFontFamily
                                    else -> KeyboardLatinFontFamily
                                },
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    shadow = if (ch.any { it.isLetter() }) {
                                        Shadow(
                                            color = Color.Black.copy(alpha = 0.20f),
                                            offset = Offset(0f, 1.2f),
                                            blurRadius = 2f
                                        )
                                    } else null
                                )
                            )
                        }
                    }
                }
            }
        }

        // Long-press on Spacebar now directly activates 2D Cursor Navigation (see space_cursor_swipe_pill above),
        // and long-press on 123? opens SymbolsQuickActionsPopup at the root overlay.

        // Tap Settings Key -> Options Menu: Switch Keyboard / App Settings / Voice Search
        if (showSettingsMenuPopup) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        showSettingsMenuPopup = false
                    }
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.panelSurfaceColor)
                    .border(1.2.dp, palette.accentColor.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                    .padding(8.dp)
                    .testTag("settings_options_popup"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.normalKeyColor)
                        .clickable {
                            showSettingsMenuPopup = false
                            onShowKeyboardPicker()
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("settings_opt_ime_picker"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Keyboard,
                        contentDescription = "اختيار لوحة المفاتيح",
                        tint = palette.accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "اختيار لوحة المفاتيح",
                        color = palette.keyTextColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.normalKeyColor)
                        .clickable {
                            showSettingsMenuPopup = false
                            onOpenSettings()
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("settings_opt_app_settings"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "إعدادات التطبيق",
                        tint = palette.accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "إعدادات التطبيق",
                        color = palette.keyTextColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.normalKeyColor)
                        .clickable {
                            showSettingsMenuPopup = false
                            onActivateVoiceSearch()
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("settings_opt_voice_search"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Mic,
                        contentDescription = "البحث الصوتي",
                        tint = palette.accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "البحث الصوتي",
                        color = palette.keyTextColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily
                    )
                }
            }
        }
    }
}

private class KeyGestureHolder(
    var isLiftEligible: Boolean,
    var onTouchDown: () -> Unit,
    var onLiftStateChanged: (Boolean) -> Unit,
    var onTap: () -> Unit,
    var onDeletePress: (isInitialPress: Boolean) -> Unit,
    var backspaceSwipeDeleteEnabled: Boolean,
    var swipeDeleteCharMode: Boolean,
    var spacebarCursorSwipeEnabled: Boolean,
    var smartDeleteUndoCount: Int,
    var canSmartRestoreProvider: () -> Boolean,
    var onSmartDeleteSwipeStart: () -> Unit,
    var onSmartDeleteAction: (SmartDeleteAction, SwipeSpeedTier) -> Unit,
    var onSmartDeleteSwipeEnd: () -> Unit,
    var onLongPress: () -> Unit,
    var onAltCharsStart: () -> Unit,
    var onAltCharsDrag: (totalDx: Float, totalDy: Float) -> Unit,
    var onAltCharsRelease: (commitSelection: Boolean) -> Unit,
    var onSpaceInteractiveDrag: (totalDx: Float) -> Unit,
    var onSpaceSwipeRelease: (triggered: Boolean, totalDx: Float) -> Unit,
    var onSpaceVerticalPullDrag: (totalDyPx: Float) -> Unit = {},
    var onSpaceVerticalPullRelease: (triggered: Boolean) -> Unit = {}
)

@Immutable
private data class KeyboardKeyVisualConfig(
    val key: KeySpec,
    val activeLanguage: KeyboardLanguage,
    val isDialpadKey: Boolean,
    val spaceDragOffsetProvider: () -> Float,
    val spaceVerticalPullProvider: () -> Float = { 0f },
    val imeActionLabel: String,
    val bgColor: Color,
    val fgColor: Color,
    val hintColor: Color,
    val borderColor: Color,
    val orbColors: AiStyleOrbColors? = null,
    val textScale: Float,
    val aiProofreadUiStateFlow: StateFlow<AiProofreadUiState>?,
    val enableKeyLift: Boolean = true
)

@Immutable
private data class KeyboardKeyGestureConfig(
    val backspaceSwipeDeleteEnabled: Boolean,
    val swipeDeleteCharMode: Boolean,
    val spacebarCursorSwipeEnabled: Boolean,
    val smartDeleteUndoCount: Int,
    val smartDeleteUndoCountFlow: StateFlow<Int>?,
    val canSmartRestoreProvider: () -> Boolean,
    val smartDeleteActiveDirection: Int
)

@Immutable
private class KeyboardKeyButtonActions(
    val onTouchDown: () -> Unit = {},
    val onLiftStateChanged: (Boolean) -> Unit,
    val onTap: () -> Unit,
    val onDeletePress: (isInitialPress: Boolean) -> Unit,
    val onSmartDeleteSwipeStart: () -> Unit,
    val onSmartDeleteAction: (SmartDeleteAction, SwipeSpeedTier) -> Unit,
    val onSmartDeleteSwipeEnd: () -> Unit,
    val onLongPress: () -> Unit,
    val onAltCharsStart: () -> Unit,
    val onAltCharsDrag: (totalDx: Float, totalDy: Float) -> Unit,
    val onAltCharsRelease: (commitSelection: Boolean) -> Unit,
    val onSpaceInteractiveDrag: (totalDx: Float) -> Unit,
    val onSpaceSwipeRelease: (triggered: Boolean, totalDx: Float) -> Unit,
    val onSpaceVerticalPullDrag: (totalDyPx: Float) -> Unit = {},
    val onSpaceVerticalPullRelease: (triggered: Boolean) -> Unit = {}
)

@Composable
private fun KeyboardKeyButton(
    visual: KeyboardKeyVisualConfig,
    gestureConfig: KeyboardKeyGestureConfig,
    actions: KeyboardKeyButtonActions,
    modifier: Modifier = Modifier
) {
    val key = visual.key
    val isDialpadKey = visual.isDialpadKey
    val spaceDragOffsetProvider = visual.spaceDragOffsetProvider
    val spaceVerticalPullProvider = visual.spaceVerticalPullProvider
    val imeActionLabel = visual.imeActionLabel
    val bgColor = visual.bgColor
    val fgColor = visual.fgColor
    val hintColor = visual.hintColor
    val borderColor = visual.borderColor
    val textScale = visual.textScale
    val aiProofreadUiStateFlow = visual.aiProofreadUiStateFlow

    val backspaceSwipeDeleteEnabled = gestureConfig.backspaceSwipeDeleteEnabled
    val swipeDeleteCharMode = gestureConfig.swipeDeleteCharMode
    val spacebarCursorSwipeEnabled = gestureConfig.spacebarCursorSwipeEnabled
    val smartDeleteUndoCount = gestureConfig.smartDeleteUndoCount
    val smartDeleteUndoCountFlow = gestureConfig.smartDeleteUndoCountFlow
    val canSmartRestoreProvider = gestureConfig.canSmartRestoreProvider
    val smartDeleteActiveDirection = gestureConfig.smartDeleteActiveDirection

    val onTouchDown = actions.onTouchDown
    val onLiftStateChanged = actions.onLiftStateChanged
    val onTap = actions.onTap
    val onDeletePress = actions.onDeletePress
    val onSmartDeleteSwipeStart = actions.onSmartDeleteSwipeStart
    val onSmartDeleteAction = actions.onSmartDeleteAction
    val onSmartDeleteSwipeEnd = actions.onSmartDeleteSwipeEnd
    val onLongPress = actions.onLongPress
    val onAltCharsStart = actions.onAltCharsStart
    val onAltCharsDrag = actions.onAltCharsDrag
    val onAltCharsRelease = actions.onAltCharsRelease
    val onSpaceInteractiveDrag = actions.onSpaceInteractiveDrag
    val onSpaceSwipeRelease = actions.onSpaceSwipeRelease
    val onSpaceVerticalPullDrag = actions.onSpaceVerticalPullDrag
    val onSpaceVerticalPullRelease = actions.onSpaceVerticalPullRelease

    val scope = rememberCoroutineScope()
    val pressedState = remember { mutableStateOf(false) }
    val isLiftEligible = visual.enableKeyLift && (key.type == KeyType.CHAR || key.type == KeyType.COMMA)

    val resolvedTag = when (key.type) {
        KeyType.HANDWRITING -> "key_handwriting"
        KeyType.CLIPBOARD -> "key_clipboard"
        KeyType.EMOJI -> "key_emoji"
        KeyType.SETTINGS -> "key_settings"
        KeyType.COMMA -> "key_comma"
        KeyType.SPACE -> "key_space"
        KeyType.SYMBOLS -> "key_symbols"
        KeyType.DELETE -> "key_delete"
        KeyType.ENTER -> "key_enter"
        KeyType.AI_PROOFREAD -> "key_ai_proofread"
        KeyType.TOOLS -> "key_tools"
        else -> "key_${key.label}"
    }

    val holder = remember {
        KeyGestureHolder(
            isLiftEligible = isLiftEligible,
            onTouchDown = onTouchDown,
            onLiftStateChanged = onLiftStateChanged,
            onTap = onTap,
            onDeletePress = onDeletePress,
            backspaceSwipeDeleteEnabled = backspaceSwipeDeleteEnabled,
            swipeDeleteCharMode = swipeDeleteCharMode,
            spacebarCursorSwipeEnabled = spacebarCursorSwipeEnabled,
            smartDeleteUndoCount = smartDeleteUndoCount,
            canSmartRestoreProvider = canSmartRestoreProvider,
            onSmartDeleteSwipeStart = onSmartDeleteSwipeStart,
            onSmartDeleteAction = onSmartDeleteAction,
            onSmartDeleteSwipeEnd = onSmartDeleteSwipeEnd,
            onLongPress = onLongPress,
            onAltCharsStart = onAltCharsStart,
            onAltCharsDrag = onAltCharsDrag,
            onAltCharsRelease = onAltCharsRelease,
            onSpaceInteractiveDrag = onSpaceInteractiveDrag,
            onSpaceSwipeRelease = onSpaceSwipeRelease,
            onSpaceVerticalPullDrag = onSpaceVerticalPullDrag,
            onSpaceVerticalPullRelease = onSpaceVerticalPullRelease
        )
    }
    holder.isLiftEligible = isLiftEligible
    holder.onTouchDown = onTouchDown
    holder.onLiftStateChanged = onLiftStateChanged
    holder.onTap = onTap
    holder.onDeletePress = onDeletePress
    holder.backspaceSwipeDeleteEnabled = backspaceSwipeDeleteEnabled
    holder.swipeDeleteCharMode = swipeDeleteCharMode
    holder.spacebarCursorSwipeEnabled = spacebarCursorSwipeEnabled
    holder.smartDeleteUndoCount = smartDeleteUndoCount
    holder.canSmartRestoreProvider = canSmartRestoreProvider
    holder.onSmartDeleteSwipeStart = onSmartDeleteSwipeStart
    holder.onSmartDeleteAction = onSmartDeleteAction
    holder.onSmartDeleteSwipeEnd = onSmartDeleteSwipeEnd
    holder.onLongPress = onLongPress
    holder.onAltCharsStart = onAltCharsStart
    holder.onAltCharsDrag = onAltCharsDrag
    holder.onAltCharsRelease = onAltCharsRelease
    holder.onSpaceInteractiveDrag = onSpaceInteractiveDrag
    holder.onSpaceSwipeRelease = onSpaceSwipeRelease
    holder.onSpaceVerticalPullDrag = onSpaceVerticalPullDrag
    holder.onSpaceVerticalPullRelease = onSpaceVerticalPullRelease

    val gestureMode = when {
        key.type == KeyType.SPACE -> 0
        key.type == KeyType.DELETE -> 1
        key.altChars.isNotEmpty() ||
            key.type == KeyType.CLIPBOARD ||
            key.type == KeyType.EMOJI ||
            (key.type == KeyType.CHAR && key.label == "ظ") -> 2
        key.type == KeyType.AI_PROOFREAD -> 4
        else -> 3
    }

    val gestureModifier = remember(gestureMode) {
        when (gestureMode) {
            0 -> Modifier.pointerInput(0) {
                val touchSlopPx = viewConfiguration.touchSlop.coerceAtLeast(10f)
                val maxPullUpPx = 46.dp.toPx()
                val pullUpTriggerPx = 24.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressedState.value = true
                    holder.onTouchDown()
                    val downPos = down.position
                    var totalDx = 0f
                    var totalDy = 0f
                    var isDraggingHorizontal = false
                    var isPullingUp = false
                    var completedCleanly = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (pointer == null || !pointer.pressed) {
                                break
                            }
                            totalDx = pointer.position.x - downPos.x
                            totalDy = pointer.position.y - downPos.y
                            if (!isDraggingHorizontal && !isPullingUp) {
                                if (totalDy < -touchSlopPx && abs(totalDy) > abs(totalDx)) {
                                    isPullingUp = true
                                } else if (abs(totalDx) > touchSlopPx) {
                                    isDraggingHorizontal = true
                                }
                            }
                            if (isPullingUp) {
                                pointer.consume()
                                holder.onSpaceVerticalPullDrag(totalDy.coerceIn(-maxPullUpPx, 0f))
                            } else if (isDraggingHorizontal) {
                                pointer.consume()
                                holder.onSpaceInteractiveDrag(totalDx)
                            }
                        }

                        completedCleanly = true
                        if (isPullingUp) {
                            holder.onSpaceVerticalPullRelease(totalDy <= -pullUpTriggerPx)
                        } else if (isDraggingHorizontal) {
                            holder.onSpaceSwipeRelease(abs(totalDx) > 36f, totalDx)
                        } else {
                            holder.onTap()
                        }
                    } finally {
                        pressedState.value = false
                        if (!completedCleanly && isDraggingHorizontal) {
                            holder.onSpaceSwipeRelease(false, 0f)
                        }
                        if (!completedCleanly && isPullingUp) {
                            holder.onSpaceVerticalPullRelease(false)
                        }
                    }
                }
            }
            1 -> Modifier.pointerInput(1) {
                val tracker = SmartSwipeDeleteTracker(densityPxPerDp = density)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressedState.value = true
                    holder.onTouchDown()
                    val swipeEnabled = holder.backspaceSwipeDeleteEnabled
                    var hasSwiped = false
                    var hasFiredInitialDelete = false
                    var lastEventTimeMs = down.uptimeMillis
                    tracker.start(down.position.x, down.uptimeMillis, down.position.y)

                    val repeatJob = scope.launch {
                        delay(280)
                        if (pressedState.value && !hasSwiped) {
                            hasFiredInitialDelete = true
                            holder.onDeletePress(true)
                            delay(120)
                            while (pressedState.value && !hasSwiped) {
                                holder.onDeletePress(false)
                                delay(65)
                            }
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (pointer != null) {
                                lastEventTimeMs = pointer.uptimeMillis
                            }
                            if (pointer == null || !pointer.pressed) {
                                break
                            }
                            val action = tracker.onMove(
                                xPx = pointer.position.x,
                                timeMs = pointer.uptimeMillis,
                                canRestore = holder.canSmartRestoreProvider(),
                                yPx = pointer.position.y,
                                allowWordDeleteRestore = swipeEnabled,
                                charMode = holder.swipeDeleteCharMode
                            )
                            if (tracker.isSwiping) {
                                pointer.consume()
                                if (!hasSwiped) {
                                    hasSwiped = true
                                    repeatJob.cancel()
                                    holder.onSmartDeleteSwipeStart()
                                }
                            }
                            if (action != null) {
                                holder.onSmartDeleteAction(action, tracker.lastSpeedTier)
                            }
                        }

                        if (!hasSwiped && !hasFiredInitialDelete) {
                            holder.onDeletePress(true)
                        }
                    } finally {
                        pressedState.value = false
                        repeatJob.cancel()
                        tracker.finish(lastEventTimeMs)
                        if (hasSwiped) {
                            holder.onSmartDeleteSwipeEnd()
                        }
                    }
                }
            }
            2 -> Modifier.pointerInput(2) {
                val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressedState.value = true
                    holder.onTouchDown()
                    if (holder.isLiftEligible) holder.onLiftStateChanged(true)
                    val downPos = down.position
                    var releasedEarly = false
                    var popupStarted = false
                    var popupReleased = false

                    try {
                        val preResult = withTimeoutOrNull(longPressTimeoutMs) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (pointer == null || !pointer.pressed) {
                                    releasedEarly = true
                                    val elapsed = (pointer?.uptimeMillis ?: down.uptimeMillis) - down.uptimeMillis
                                    return@withTimeoutOrNull elapsed >= longPressTimeoutMs
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            false
                        }

                        if (releasedEarly && preResult != true) {
                            holder.onTap()
                        } else {
                            popupStarted = true
                            holder.onAltCharsStart()
                            if (!releasedEarly) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (pointer == null || !pointer.pressed) {
                                        break
                                    }
                                    val totalDx = pointer.position.x - downPos.x
                                    val totalDy = pointer.position.y - downPos.y
                                    pointer.consume()
                                    holder.onAltCharsDrag(totalDx, totalDy)
                                }
                            }
                            popupReleased = true
                            holder.onAltCharsRelease(true)
                        }
                    } finally {
                        pressedState.value = false
                        if (holder.isLiftEligible) holder.onLiftStateChanged(false)
                        if (popupStarted && !popupReleased) {
                            holder.onAltCharsRelease(false)
                        }
                    }
                }
            }
            4 -> Modifier.pointerInput(4) {
                val longPressTimeoutMs = minOf(viewConfiguration.longPressTimeoutMillis, 320L)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressedState.value = true
                    holder.onTouchDown()
                    val downPos = down.position
                    val downTimeMs = down.uptimeMillis
                    // Compute tap slop dynamically from live laid-out key size (never initial 0x0)
                    val tapSlopPx = maxOf(
                        size.width * 1.15f,
                        size.height * 1.15f,
                        viewConfiguration.touchSlop * 2.5f
                    )
                    var releasedEarly = false
                    var movedOutsideTap = false
                    var aiPopupStarted = false
                    var aiPopupReleased = false

                    try {
                        val preResult = withTimeoutOrNull(longPressTimeoutMs) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (pointer == null || !pointer.pressed) {
                                    releasedEarly = true
                                    val elapsed = (pointer?.uptimeMillis ?: downTimeMs) - downTimeMs
                                    return@withTimeoutOrNull if (elapsed >= longPressTimeoutMs) null else false
                                }
                                val dx = pointer.position.x - downPos.x
                                val dy = pointer.position.y - downPos.y
                                if (abs(dx) > tapSlopPx || abs(dy) > tapSlopPx) {
                                    movedOutsideTap = true
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            false
                        }

                        if (releasedEarly && preResult != true) {
                            if (!movedOutsideTap) {
                                holder.onTap()
                            }
                        } else if (!movedOutsideTap) {
                            aiPopupStarted = true
                            holder.onAltCharsStart()
                            if (!releasedEarly) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (pointer == null || !pointer.pressed) break
                                    val dragDx = pointer.position.x - downPos.x
                                    val dragDy = pointer.position.y - downPos.y
                                    pointer.consume()
                                    holder.onAltCharsDrag(dragDx, dragDy)
                                }
                            }
                            aiPopupReleased = true
                            holder.onAltCharsRelease(true)
                        } else if (!releasedEarly) {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed }) break
                            }
                        }
                    } finally {
                        pressedState.value = false
                        if (aiPopupStarted && !aiPopupReleased) {
                            holder.onAltCharsRelease(false)
                        }
                    }
                }
            }
            else -> Modifier.pointerInput(gestureMode) {
                val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressedState.value = true
                    holder.onTouchDown()
                    if (holder.isLiftEligible) holder.onLiftStateChanged(true)
                    val downPos = down.position
                    val tapSlopPx = maxOf(
                        size.width * 1.15f,
                        size.height * 1.15f,
                        viewConfiguration.touchSlop * 2.5f
                    )
                    var releasedEarly = false
                    var movedOutside = false

                    try {
                        val preResult = withTimeoutOrNull(longPressTimeoutMs) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (pointer == null || !pointer.pressed) {
                                    releasedEarly = true
                                    val dx = (pointer?.position?.x ?: downPos.x) - downPos.x
                                    val dy = (pointer?.position?.y ?: downPos.y) - downPos.y
                                    if (abs(dx) > tapSlopPx || abs(dy) > tapSlopPx) {
                                        movedOutside = true
                                    }
                                    val elapsed = (pointer?.uptimeMillis ?: down.uptimeMillis) - down.uptimeMillis
                                    return@withTimeoutOrNull elapsed >= longPressTimeoutMs
                                }
                                val dx = pointer.position.x - downPos.x
                                val dy = pointer.position.y - downPos.y
                                if (abs(dx) > tapSlopPx || abs(dy) > tapSlopPx) {
                                    movedOutside = true
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            false
                        }

                        if (releasedEarly && preResult != true) {
                            if (!movedOutside) {
                                holder.onTap()
                            }
                        } else {
                            if (!movedOutside) {
                                holder.onLongPress()
                            }
                            if (!releasedEarly) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.none { it.pressed }) break
                                }
                            }
                        }
                    } finally {
                        pressedState.value = false
                        if (holder.isLiftEligible) holder.onLiftStateChanged(false)
                    }
                }
            }
        }
    }

    val pressedBgColor = remember(bgColor) {
        bgColor.copy(alpha = (bgColor.alpha * 0.72f).coerceAtLeast(0.25f))
    }

    val orbColors = visual.orbColors
    val isOrbKey = orbColors != null
    val keyDensity = LocalDensity.current
    val keyCornerRadius = remember(keyDensity) {
        val r = with(keyDensity) { 8.dp.toPx() }
        androidx.compose.ui.geometry.CornerRadius(r, r)
    }
    val keyBorderStroke = remember(keyDensity) {
        androidx.compose.ui.graphics.drawscope.Stroke(width = with(keyDensity) { 0.5.dp.toPx() })
    }
    val liftModifier = if (isOrbKey || isLiftEligible || key.type == KeyType.SPACE) {
        Modifier.graphicsLayer {
            if (key.type == KeyType.SPACE) {
                val pullUpPx = spaceVerticalPullProvider()
                if (pullUpPx < -0.5f) {
                    translationY = pullUpPx
                    val progress = (-pullUpPx / 46.dp.toPx()).coerceIn(0f, 1f)
                    scaleX = 1f + progress * 0.045f
                    scaleY = 1f + progress * 0.045f
                }
            } else if (isOrbKey && pressedState.value) {
                scaleX = 0.93f
                scaleY = 0.93f
            } else if (isLiftEligible && pressedState.value) {
                translationY = -5.dp.toPx()
                scaleX = 1.06f
                scaleY = 1.06f
            }
        }
    } else {
        Modifier
    }
    val baseModifier = modifier
        .then(liftModifier)
        .drawBehind {
            if (orbColors != null) {
                drawAiStyleOrb(
                    orbColors = orbColors,
                    isPressed = pressedState.value
                )
            } else {
                drawRoundRect(
                    color = if (pressedState.value) pressedBgColor else bgColor,
                    cornerRadius = keyCornerRadius
                )
                drawRoundRect(
                    color = borderColor,
                    cornerRadius = keyCornerRadius,
                    style = keyBorderStroke
                )
            }
        }
        .testTag(resolvedTag)
        .then(gestureModifier)

    val containsArabic = remember(key.label) {
        key.label.any { it in '\u0600'..'\u06FF' }
    }
    val isOrnamentalLetterKey = remember(key.type, key.label, isDialpadKey) {
        key.type == KeyType.CHAR && !isDialpadKey && key.label.any { it.isLetter() }
    }
    val keyFontFamily = when {
        isOrnamentalLetterKey && containsArabic -> OrnamentalKeyboardArabicFontFamily
        isOrnamentalLetterKey -> OrnamentalKeyboardLatinFontFamily
        containsArabic -> KeyboardArabicFontFamily
        else -> KeyboardLatinFontFamily
    }

    Box(
        modifier = baseModifier,
        contentAlignment = Alignment.Center
    ) {
        when (key.type) {
            KeyType.DELETE -> {
                DeleteKeyVisualContent(
                    bgColor = bgColor,
                    fgColor = fgColor,
                    hintColor = hintColor,
                    borderColor = borderColor,
                    backspaceSwipeDeleteEnabled = backspaceSwipeDeleteEnabled,
                    fallbackUndoCount = smartDeleteUndoCount,
                    undoCountFlow = smartDeleteUndoCountFlow,
                    activeDirection = smartDeleteActiveDirection
                )
            }
            KeyType.SHIFT -> {
                Icon(
                    imageVector = AppIcons.KeyboardCapslock,
                    contentDescription = "تبديل الأحرف",
                    tint = fgColor,
                    modifier = Modifier.size(21.dp)
                )
            }
            KeyType.ENTER -> {
                if (imeActionLabel.isNotBlank()) {
                    Text(
                        text = imeActionLabel,
                        color = fgColor,
                        fontSize = (12.5f * textScale.coerceAtMost(1.3f)).sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = KeyboardArabicFontFamily,
                        maxLines = 1
                    )
                } else {
                    Icon(
                        imageVector = AppIcons.AutoMirrored.KeyboardReturn,
                        contentDescription = "إدخال",
                        tint = fgColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            KeyType.SETTINGS -> {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "إعدادات Mr. Keyboard",
                    tint = fgColor,
                    modifier = Modifier.size(21.dp)
                )
            }
            KeyType.HANDWRITING -> {
                Icon(
                    imageVector = AppIcons.Draw,
                    contentDescription = "الكتابة باليد",
                    tint = fgColor,
                    modifier = Modifier.size((19f * textScale.coerceAtMost(1.15f)).dp)
                )
            }
            KeyType.CLIPBOARD -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = AppIcons.Outlined.ContentPaste,
                        contentDescription = "الحافظة (اضغط مطولاً للنسخ واللصق وتحديد الكل)",
                        tint = fgColor,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size((20f * textScale.coerceAtMost(1.15f)).dp)
                    )
                    Text(
                        text = "...",
                        color = hintColor.copy(alpha = 0.78f),
                        fontSize = 8.sp,
                        lineHeight = 8.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 3.dp, top = 1.dp)
                    )
                }
            }
            KeyType.EMOJI -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = AppIcons.Outlined.EmojiEmotions,
                        contentDescription = "الإيموجي (اضغط مطولاً لاختيار من آخر ٧ إيموجي حديثة)",
                        tint = fgColor,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size((21f * textScale.coerceAtMost(1.15f)).dp)
                    )
                    Text(
                        text = "...",
                        color = hintColor.copy(alpha = 0.78f),
                        fontSize = 8.sp,
                        lineHeight = 8.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 3.dp, top = 1.dp)
                    )
                }
            }
            KeyType.COMMA -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = key.label,
                        color = fgColor,
                        fontSize = (20f * textScale.coerceAtMost(1.35f)).sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = keyFontFamily,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    if (key.hint.isNotEmpty()) {
                        Text(
                            text = key.hint,
                            color = hintColor,
                            fontSize = 8.sp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 4.dp, bottom = 2.dp)
                        )
                    }
                }
            }
            KeyType.SPACE -> {
                Column(
                    modifier = Modifier.graphicsLayer {
                        translationX = spaceDragOffsetProvider() * 0.34f
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = null,
                                tint = fgColor.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .size((14f * textScale.coerceAtMost(1.25f)).dp)
                                    .testTag("space_arrow_left_icon")
                            )
                            Text(
                                text = key.label,
                                color = fgColor.copy(alpha = 0.90f),
                                fontSize = (12f * textScale.coerceAtMost(1.25f)).sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = keyFontFamily,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = fgColor.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .size((14f * textScale.coerceAtMost(1.25f)).dp)
                                    .testTag("space_arrow_right_icon")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(2.4.dp)
                            .clip(KeyRoundedShape)
                            .background(fgColor.copy(alpha = 0.72f))
                    )
                }
            }
            KeyType.AI_PROOFREAD -> {
                AiProofreadKeyVisualContent(
                    fgColor = fgColor,
                    hintColor = hintColor,
                    textScale = textScale,
                    proofreadStateFlow = aiProofreadUiStateFlow
                )
            }
            KeyType.TOOLS -> {
                MrButtonMonogramContent(
                    fgColor = fgColor,
                    textScale = textScale
                )
            }
            else -> {
                val contentBoxModifier = if (isOrnamentalLetterKey) {
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val lineW = 14.dp.toPx()
                            val cx = size.width / 2f
                            val cy = size.height - 4.5.dp.toPx()
                            drawLine(
                                color = fgColor.copy(alpha = 0.24f),
                                start = Offset(cx - lineW / 2f, cy),
                                end = Offset(cx + lineW / 2f, cy),
                                strokeWidth = 0.9.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawCircle(
                                color = fgColor.copy(alpha = 0.36f),
                                radius = 1.2.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                        }
                } else {
                    Modifier.fillMaxSize()
                }

                Box(modifier = contentBoxModifier) {
                    if (key.hint.isNotEmpty()) {
                        Text(
                            text = key.hint,
                            color = hintColor,
                            fontSize = if (isDialpadKey) 9.5.sp else 9.sp,
                            lineHeight = 9.5.sp,
                            fontFamily = if (key.hint.any { it in '\u0600'..'\u06FF' }) KeyboardArabicFontFamily else KeyboardLatinFontFamily,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 4.dp, top = 2.dp)
                        )
                    }
                    val resolvedFontSize = when {
                        isDialpadKey -> (22f * textScale.coerceAtMost(1.38f)).sp
                        key.label.length > 3 -> (12f * textScale.coerceAtMost(1.28f)).sp
                        key.label.length > 1 && isOrnamentalLetterKey && containsArabic -> (17.5f * textScale.coerceAtMost(1.30f)).sp
                        key.label.length > 1 && isOrnamentalLetterKey -> (16.5f * textScale.coerceAtMost(1.30f)).sp
                        key.label.length > 1 -> (15f * textScale.coerceAtMost(1.30f)).sp
                        isOrnamentalLetterKey && containsArabic -> (22.5f * textScale).sp
                        isOrnamentalLetterKey -> (19f * textScale).sp
                        else -> (19.5f * textScale).sp
                    }
                    Text(
                        text = key.label,
                        color = fgColor,
                        fontSize = resolvedFontSize,
                        fontWeight = if (isDialpadKey || isOrnamentalLetterKey) FontWeight.SemiBold else FontWeight.Medium,
                        fontFamily = keyFontFamily,
                        maxLines = 1,
                        softWrap = false,
                        style = CleanKeyTextStyle,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiStatusFloatingToastPill(
    aiStatusMessageFlow: StateFlow<String?>,
    isVisibleElsewhere: Boolean,
    palette: KeyboardThemePalette,
    modifier: Modifier = Modifier
) {
    val statusMessage by aiStatusMessageFlow.collectAsState()
    val visible = !isVisibleElsewhere && !statusMessage.isNullOrBlank()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.94f, animationSpec = tween(110)),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.96f, animationSpec = tween(150)),
        modifier = modifier
    ) {
        val text = statusMessage.orEmpty()
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(palette.panelSurfaceColor.copy(alpha = 0.97f))
                .border(
                    width = 1.dp,
                    color = palette.accentColor.copy(alpha = 0.75f),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("ai_status_floating_pill"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.accentColor.copy(alpha = 0.18f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Ai",
                    color = palette.accentColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
            Text(
                text = text,
                color = palette.keyTextColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = CairoFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AiProofreadOverlayHost(
    stateFlow: StateFlow<AiProofreadUiState>,
    language: KeyboardLanguage,
    palette: KeyboardThemePalette,
    onSelectAlternative: (AiProofreadAlternative) -> Unit,
    onSelectDialect: (com.example.data.preferences.AiProofreadDialect) -> Unit,
    onUndoToOriginal: () -> Unit,
    onRetryAlternatives: () -> Unit,
    onRescanScreen: () -> Unit,
    onOpenGeminiChat: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by stateFlow.collectAsState()
    if (state.showAlternativesWindow) {
        AiProofreadAlternativesOverlay(
            state = state,
            language = language,
            palette = palette,
            onSelectAlternative = onSelectAlternative,
            onSelectDialect = onSelectDialect,
            onUndoToOriginal = onUndoToOriginal,
            onRetryAlternatives = onRetryAlternatives,
            onRescanScreen = onRescanScreen,
            onOpenGeminiChat = onOpenGeminiChat,
            onDismiss = onDismiss,
            modifier = modifier
        )
    }
}

@Composable
private fun AiProofreadKeyVisualContent(
    fgColor: Color,
    hintColor: Color,
    textScale: Float,
    proofreadStateFlow: StateFlow<AiProofreadUiState>?
) {
    val state = proofreadStateFlow?.collectAsState()?.value ?: AiProofreadUiState()
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (state.isProofreading || state.isScanningScreen || state.isLoadingAlternatives) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(18.dp)
                    .testTag("key_ai_proofread_loading"),
                strokeWidth = 2.dp,
                color = fgColor
            )
        } else {
            Text(
                text = "Ai",
                color = fgColor,
                fontSize = (14.5f * textScale.coerceIn(0.85f, 1.25f)).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = KeyboardLatinFontFamily,
                maxLines = 1,
                softWrap = false,
                style = CleanKeyTextStyle,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center)
            )
            if (state.hasActiveProofread) {
                Text(
                    text = "↩",
                    color = fgColor.copy(alpha = 0.90f),
                    fontSize = 8.5.sp,
                    lineHeight = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 3.dp)
                        .testTag("key_ai_proofread_active_badge")
                )
            } else if (state.hasActiveSmartReply) {
                Text(
                    text = "✦",
                    color = fgColor.copy(alpha = 0.92f),
                    fontSize = 8.5.sp,
                    lineHeight = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 3.dp)
                        .testTag("key_ai_smart_reply_active_badge")
                )
            }
        }
    }
}

@Composable
private fun DeleteKeyVisualContent(
    bgColor: Color,
    fgColor: Color,
    hintColor: Color,
    borderColor: Color,
    backspaceSwipeDeleteEnabled: Boolean,
    fallbackUndoCount: Int,
    undoCountFlow: StateFlow<Int>?,
    activeDirection: Int
) {
    val undoCount = if (backspaceSwipeDeleteEnabled && undoCountFlow != null) {
        undoCountFlow.collectAsState().value
    } else {
        fallbackUndoCount
    }
    val effectiveDeleteBorderColor = when {
        activeDirection == 2 -> ElectricSky
        backspaceSwipeDeleteEnabled && activeDirection < 0 -> Color(0xFFEF4444)
        backspaceSwipeDeleteEnabled && (activeDirection == 1 || undoCount > 0) -> Color(0xFF10B981)
        else -> borderColor
    }
    val showDeleteActiveBorder = activeDirection == 2 ||
        (backspaceSwipeDeleteEnabled && (activeDirection != 0 || undoCount > 0))
    val effectiveBorderWidthDp = if (showDeleteActiveBorder) 1.15.dp else 0.5.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .border(
                width = if (showDeleteActiveBorder) effectiveBorderWidthDp else 0.dp,
                color = if (showDeleteActiveBorder) effectiveDeleteBorderColor.copy(alpha = 0.78f) else Color.Transparent,
                shape = KeyRoundedShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (backspaceSwipeDeleteEnabled) {
            DeleteKeyGestureHintsOverlay(
                hintColor = hintColor,
                undoCount = undoCount,
                activeDirection = activeDirection,
                accentColor = ElectricSky
            )
        }
        KeyBackspaceXIcon(
            fillColor = fgColor,
            xColor = bgColor,
            modifier = Modifier
                .padding(
                    top = if (backspaceSwipeDeleteEnabled) 2.dp else 0.dp,
                    start = if (backspaceSwipeDeleteEnabled) 5.dp else 0.dp
                )
                .size(
                    width = if (backspaceSwipeDeleteEnabled) 20.dp else 24.dp,
                    height = if (backspaceSwipeDeleteEnabled) 15.dp else 18.dp
                )
        )
    }
}

@Composable
private fun KeyBackspaceXIcon(fillColor: Color, xColor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.28f, 0f)
            lineTo(w * 0.94f, 0f)
            quadraticTo(w, 0f, w, h * 0.16f)
            lineTo(w, h * 0.84f)
            quadraticTo(w, h, w * 0.94f, h)
            lineTo(w * 0.28f, h)
            lineTo(0f, h * 0.5f)
            close()
        }
        drawPath(path = path, color = fillColor)
        val cx = w * 0.60f
        val cy = h * 0.5f
        val r = h * 0.22f
        val stroke = 1.6.dp.toPx()
        drawLine(color = xColor, start = Offset(cx - r, cy - r), end = Offset(cx + r, cy + r), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = xColor, start = Offset(cx + r, cy - r), end = Offset(cx - r, cy + r), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
