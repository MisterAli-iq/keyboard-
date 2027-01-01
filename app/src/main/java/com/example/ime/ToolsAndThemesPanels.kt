package com.example.ime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.DefaultKeyboardSizes
import com.example.data.preferences.KeyboardThemeId
import com.example.data.preferences.MrGestureSettings
import com.example.data.preferences.ToolbarToolId
import com.example.data.repository.ArabicNormalizer
import com.example.engine.IosEmojiAtlas
import com.example.engine.IosEmojiIcon
import com.example.engine.SuggestionItem
import com.example.engine.SuggestionSource
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CairoFontFamily
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.KeyboardLatinFontFamily
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

enum class NumberRowContentMode {
    NUMBERS,
    SUGGESTIONS,
    FORMAT;

    fun next(): NumberRowContentMode = when (this) {
        NUMBERS -> SUGGESTIONS
        SUGGESTIONS -> FORMAT
        FORMAT -> NUMBERS
    }
}

@Immutable
data class NumberRowFormatActions(
    val onMoveCursor: (dx: Int, dy: Int) -> Unit,
    val onSelectAll: () -> Unit,
    val onCopySelection: () -> Unit,
    val onPasteFromSystem: () -> Unit,
    val onCut: () -> Unit,
    val onInsertText: (String) -> Unit,
    val onAdjustKeyboardHeight: (Float) -> Unit
)

@Immutable
data class NumberRowToolsState(
    val numberRowMode: NumberRowContentMode = NumberRowContentMode.NUMBERS,
    val isShowingSuggestions: Boolean = numberRowMode == NumberRowContentMode.SUGGESTIONS,
    val toolbarOrder: List<ToolbarToolId> = ToolbarToolId.defaultOrder,
    val toolbarVisibleTools: Set<ToolbarToolId> = ToolbarToolId.defaultVisibleSet,
    val isHandwritingActive: Boolean = false,
    val isTranslateActive: Boolean = false,
    val isThemesActive: Boolean = false,
    val isCalculatorActive: Boolean = false,
    val isFormatActive: Boolean = numberRowMode == NumberRowContentMode.FORMAT,
    val isVoiceListening: Boolean = false,
    val isIncognitoActive: Boolean = false,
    val isFancyFontActive: Boolean = false,
    val isDateTimeActive: Boolean = false,
    val isClipboardActive: Boolean = false,
    val isOneHandedActive: Boolean = false,
    val isMrNotificationActive: Boolean = false
)

@Immutable
class NumberRowSuggestionsState(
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
class KeyboardToolsActions(
    val onToggleNumberRowSuggestions: () -> Unit,
    val onOpenFullToolsGrid: () -> Unit,
    val onClickTool: (ToolbarToolId) -> Unit,
    val onLongPressTranslate: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onPickSuggestion: (SuggestionItem) -> Unit = {},
    val onRequestAiSuggestions: () -> Unit = {},
    val onLongPressSuggestion: (SuggestionItem) -> Unit = {},
    val onOpenGeminiChat: () -> Unit = {}
)

internal fun imeToolIcon(tool: ToolbarToolId, isVoiceListening: Boolean = false): ImageVector = when (tool) {
    ToolbarToolId.HANDWRITING -> AppIcons.Draw
    ToolbarToolId.TRANSLATE -> AppIcons.GTranslate
    ToolbarToolId.THEMES -> AppIcons.Palette
    ToolbarToolId.CALCULATOR -> AppIcons.Calculate
    ToolbarToolId.FORMAT -> AppIcons.Tune
    ToolbarToolId.VOICE -> if (isVoiceListening) AppIcons.GraphicEq else AppIcons.Mic
    ToolbarToolId.RESIZE -> AppIcons.Height
    ToolbarToolId.INCOGNITO -> AppIcons.Security
    ToolbarToolId.FANCY_FONT -> AppIcons.AutoFixHigh
    ToolbarToolId.DATE_TIME -> AppIcons.Outlined.AccessTime
    ToolbarToolId.CLIPBOARD -> AppIcons.ContentPaste
    ToolbarToolId.ONE_HANDED -> AppIcons.AspectRatio
    ToolbarToolId.MR_NOTIFICATION -> AppIcons.GridView
}

internal fun isImeToolActive(tool: ToolbarToolId, state: NumberRowToolsState): Boolean = when (tool) {
    ToolbarToolId.HANDWRITING -> state.isHandwritingActive
    ToolbarToolId.TRANSLATE -> state.isTranslateActive
    ToolbarToolId.THEMES -> state.isThemesActive
    ToolbarToolId.CALCULATOR -> state.isCalculatorActive
    ToolbarToolId.FORMAT -> state.isFormatActive
    ToolbarToolId.VOICE -> state.isVoiceListening
    ToolbarToolId.RESIZE -> false
    ToolbarToolId.INCOGNITO -> state.isIncognitoActive
    ToolbarToolId.FANCY_FONT -> state.isFancyFontActive
    ToolbarToolId.DATE_TIME -> state.isDateTimeActive
    ToolbarToolId.CLIPBOARD -> state.isClipboardActive
    ToolbarToolId.ONE_HANDED -> state.isOneHandedActive
    ToolbarToolId.MR_NOTIFICATION -> state.isMrNotificationActive
}

@Immutable
internal data class AiStyleOrbColors(
    val fillColor: Color,
    val topHighlightColor: Color,
    val bottomShadeColor: Color,
    val textColor: Color,
    val borderColor: Color,
    val ringEndColor: Color,
    val haloColor: Color
)

/**
 * Resolves a refined, theme-adaptive circular orb palette shared by both the (Ai) key and
 * the (MR) key so both harmonize seamlessly with every keyboard theme (light, dark, AMOLED,
 * gold, rose, emerald, lavender, dynamic Material You, and custom backgrounds).
 */
internal fun resolveAiStyleOrbColors(
    palette: KeyboardThemePalette,
    dimmedForOverlay: Boolean = false,
    boostAccent: Boolean = false
): AiStyleOrbColors {
    val isLightTheme = palette.backgroundColor.luminance() > 0.5f
    val accent = palette.accentColor
    val surfaceAnchor = if (isLightTheme) palette.normalKeyColor else palette.specialKeyColor

    val fillMix = when {
        boostAccent -> if (isLightTheme) 0.30f else 0.36f
        isLightTheme -> 0.14f
        else -> 0.20f
    }
    val baseFill = lerp(surfaceAnchor, accent, fillMix)
        .copy(alpha = palette.normalKeyColor.alpha.coerceAtLeast(0.86f))

    val baseTop = if (isLightTheme) {
        lerp(baseFill, Color.White, 0.36f)
    } else {
        lerp(baseFill, lerp(accent, palette.keyTextColor, 0.25f), 0.22f)
    }
    val baseBottom = if (isLightTheme) {
        lerp(baseFill, accent, 0.18f)
    } else {
        lerp(baseFill, palette.backgroundColor, 0.34f)
    }

    val baseText = if (isLightTheme) {
        lerp(accent, palette.keyTextColor, 0.40f)
    } else {
        lerp(accent, palette.keyTextColor, 0.44f)
    }

    val baseRingStart = lerp(accent, palette.keyTextColor, if (isLightTheme) 0.08f else 0.22f)
        .copy(alpha = if (isLightTheme) 0.72f else 0.78f)
    val baseRingEnd = lerp(accent, palette.backgroundColor, 0.26f)
        .copy(alpha = if (isLightTheme) 0.56f else 0.62f)
    val baseHalo = accent.copy(alpha = if (isLightTheme) 0.10f else 0.13f)

    return if (!dimmedForOverlay) {
        AiStyleOrbColors(
            fillColor = baseFill,
            topHighlightColor = baseTop,
            bottomShadeColor = baseBottom,
            textColor = baseText,
            borderColor = baseRingStart,
            ringEndColor = baseRingEnd,
            haloColor = baseHalo
        )
    } else {
        AiStyleOrbColors(
            fillColor = baseFill.copy(alpha = baseFill.alpha * 0.35f),
            topHighlightColor = baseTop.copy(alpha = baseTop.alpha * 0.35f),
            bottomShadeColor = baseBottom.copy(alpha = baseBottom.alpha * 0.35f),
            textColor = baseText.copy(alpha = 0.35f),
            borderColor = baseRingStart.copy(alpha = baseRingStart.alpha * 0.35f),
            ringEndColor = baseRingEnd.copy(alpha = baseRingEnd.alpha * 0.35f),
            haloColor = baseHalo.copy(alpha = baseHalo.alpha * 0.35f)
        )
    }
}

/**
 * Draws the refined, theme-harmonized circular orb (subtle ambient halo + sculpted gradient fill
 * + metallic theme-accent ring) shared identically by both the (Ai) button and the (MR) button.
 */
internal fun DrawScope.drawAiStyleOrb(
    orbColors: AiStyleOrbColors,
    isPressed: Boolean
) {
    val maxCircleRadius = (size.height / 2f - 0.5.dp.toPx()).coerceAtLeast(1f)
    val circleRadius = ((minOf(size.width, size.height) / 2f) + 1.5.dp.toPx())
        .coerceAtMost(maxCircleRadius)
        .coerceAtLeast(1f)
    val topGradColor = if (isPressed) {
        lerp(orbColors.topHighlightColor, orbColors.borderColor, 0.26f)
    } else {
        orbColors.topHighlightColor
    }
    val midGradColor = orbColors.fillColor
    val bottomGradColor = if (isPressed) {
        lerp(orbColors.bottomShadeColor, orbColors.ringEndColor, 0.24f)
    } else {
        orbColors.bottomShadeColor
    }
    val fillBrush = Brush.linearGradient(
        colors = listOf(topGradColor, midGradColor, bottomGradColor),
        start = Offset(center.x - circleRadius, center.y - circleRadius),
        end = Offset(center.x + circleRadius, center.y + circleRadius)
    )
    val ringBrush = Brush.linearGradient(
        colors = listOf(
            orbColors.borderColor,
            orbColors.borderColor.copy(alpha = (orbColors.borderColor.alpha * 0.58f).coerceIn(0f, 1f)),
            orbColors.ringEndColor
        ),
        start = Offset(center.x - circleRadius, center.y - circleRadius),
        end = Offset(center.x + circleRadius, center.y + circleRadius)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                orbColors.haloColor.copy(
                    alpha = (orbColors.haloColor.alpha * if (isPressed) 1.55f else 1f).coerceIn(0f, 0.28f)
                ),
                Color.Transparent
            ),
            center = center,
            radius = circleRadius + 2.5.dp.toPx()
        ),
        radius = circleRadius + 2.5.dp.toPx(),
        center = center
    )
    drawCircle(
        brush = fillBrush,
        radius = circleRadius,
        center = center
    )
    drawCircle(
        brush = ringBrush,
        radius = circleRadius,
        center = center,
        style = Stroke(width = 1.15.dp.toPx())
    )
}

/**
 * Shared visual monogram for the center (MR) orb button matching the (Ai) button typography
 * and keeping its appearance 100% identical when toggling between Numbers and Suggestions.
 */
@Composable
internal fun MrButtonMonogramContent(
    fgColor: Color,
    textScale: Float = 1f
) {
    Text(
        text = "MR",
        color = fgColor,
        fontSize = (12.5f * textScale.coerceIn(0.85f, 1.18f)).sp,
        fontWeight = FontWeight.Bold,
        fontFamily = KeyboardLatinFontFamily,
        letterSpacing = 0.2.sp,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        style = TextStyle(
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        )
    )
}

/**
 * Renders live suggestions directly inside Row 0 (the number row) next to the leading
 * (MR) circular orb button (placed before digit 1). The (MR) button keeps the exact same
 * position, width, height, sky-blue orb shape, and "MR" monogram without changing shape or showing an X.
 * - Single tap on MR: toggles cleanly between Numbers ([MR] 1..0) and Suggestions ([MR] [suggestions...]).
 * - Long press on MR: opens the full Tools Grid downward over the letters area.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NumberRowInlineSuggestionsBar(
    suggestionsState: NumberRowSuggestionsState,
    palette: KeyboardThemePalette,
    textScale: Float,
    dimmedForOverlay: Boolean,
    actions: KeyboardToolsActions,
    rowKeyCount: Int = 11,
    totalRowWeight: Float = 11.18f,
    centerKeyWeight: Float = 1.18f,
    keyGap: Dp = 3.5.dp,
    mrSettings: MrGestureSettings = MrGestureSettings(),
    mrCaptureCallbacks: MrCaptureCallbacks = MrCaptureCallbacks(),
    onMrPullingDownChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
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
    val indexedSuggestions = remember(visibleSuggestions) {
        visibleSuggestions.mapIndexed { idx, item -> IndexedValue(idx, item) }
    }

    val mrOrbColors = remember(palette, dimmedForOverlay) {
        resolveAiStyleOrbColors(palette = palette, dimmedForOverlay = dimmedForOverlay)
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val totalGapsDp = keyGap * (rowKeyCount - 1).coerceAtLeast(0)
        val exactMrWidth = (((maxWidth - totalGapsDp) * (centerKeyWeight / totalRowWeight.coerceAtLeast(1f)))
            .coerceAtLeast(24.dp))

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(keyGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Leading (MR) circular orb — identical physics (tap, fast swipe down, long-press drag capture/pin)
            MrGestureOrbButton(
                orbColors = mrOrbColors,
                palette = palette,
                textScale = textScale,
                mrSettings = mrSettings,
                onTapToggleNumbersSuggestions = { actions.onToggleNumberRowSuggestions() },
                captureCallbacks = mrCaptureCallbacks,
                onPullingDownChanged = onMrPullingDownChanged,
                modifier = Modifier
                    .width(exactMrWidth)
                    .fillMaxHeight()
            )

            // Single wide horizontally scrollable suggestions strip spanning digits 1..0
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
                    item(key = "nr_ai_thinking_pill") {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(vertical = 2.dp)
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
                                modifier = Modifier.size(13.dp)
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
                    item(key = "nr_ai_status_pill") {
                        val pillBg = if (isScanningOrPositiveStatus) ElectricSky.copy(alpha = 0.16f) else Color(0x33EF4444)
                        val pillBorder = if (isScanningOrPositiveStatus) ElectricSky.copy(alpha = 0.48f) else Color(0x88EF4444)
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(pillBg)
                                .border(1.dp, pillBorder, RoundedCornerShape(8.dp))
                                .clickable(onClick = actions.onRequestAiSuggestions)
                                .padding(horizontal = 8.dp)
                                .testTag(if (isScanningOrPositiveStatus) "prediction_ai_info_pill" else "prediction_ai_error_pill"),
                            verticalAlignment = Alignment.CenterVertically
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
                item(key = "nr_gemini_chat_pill") {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFF4285F4).copy(alpha = 0.22f),
                                        Color(0xFF8B5CF6).copy(alpha = 0.22f)
                                    )
                                )
                            )
                            .border(0.9.dp, Color(0xFF4285F4).copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .clickable(onClick = actions.onOpenGeminiChat)
                            .padding(horizontal = 8.dp)
                            .testTag("btn_open_gemini_chat_strip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "✦ جيمناي",
                            color = palette.keyTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1
                        )
                    }
                }
                if (indexedSuggestions.isEmpty() && !isAiThinking && aiStatusMessage.isNullOrBlank()) {
                    item(key = "nr_empty_start") {
                        if (suggestionsState.aiSuggestionsEnabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.panelSurfaceColor.copy(alpha = 0.72f))
                                    .border(0.8.dp, ElectricSky.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .clickable(onClick = actions.onRequestAiSuggestions)
                                    .padding(horizontal = 10.dp)
                                    .testTag("btn_ai_smart_suggest"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.AutoFixHigh,
                                    contentDescription = "اقتراحات الذكاء الاصطناعي للسياق",
                                    tint = ElectricSky,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "اقتراحات ذكية",
                                    color = palette.keyTextColor,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = CairoFontFamily,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = indexedSuggestions,
                        key = { iv -> "nr_s_${iv.index}_${iv.value.source.name}_${iv.value.text}_${iv.value.badgeLabel}" }
                    ) { iv ->
                        NumberRowSuggestionChip(
                            index = iv.index,
                            item = iv.value,
                            palette = palette,
                            onPick = { actions.onPickSuggestion(iv.value) },
                            onLongPress = { actions.onLongPressSuggestion(iv.value) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Row 0 inline horizontally scrollable Format strip shown right beside the stationary (MR) orb
 * when cycling via MR tap (Numbers -> Suggestions -> Format -> Numbers).
 * Mirrors the exact visual geometry and strip feel of [NumberRowInlineSuggestionsBar] while
 * exposing EVERY text-formatting & cursor control via horizontal scrolling:
 * Right, Left, Up, Down, Select All, Copy, Paste, Cut, Brackets/Quotes/Dash, Height -/+, and Date/Time chips.
 */
@Composable
internal fun NumberRowInlineFormatBar(
    formatActions: NumberRowFormatActions,
    palette: KeyboardThemePalette,
    textScale: Float,
    dimmedForOverlay: Boolean,
    actions: KeyboardToolsActions,
    rowKeyCount: Int = 11,
    totalRowWeight: Float = 11.18f,
    centerKeyWeight: Float = 1.18f,
    keyGap: Dp = 3.5.dp,
    mrSettings: MrGestureSettings = MrGestureSettings(),
    mrCaptureCallbacks: MrCaptureCallbacks = MrCaptureCallbacks(),
    onMrPullingDownChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val mrOrbColors = remember(palette, dimmedForOverlay) {
        resolveAiStyleOrbColors(palette = palette, dimmedForOverlay = dimmedForOverlay)
    }
    val dateTimeChips = remember { com.example.engine.DateTimeQuickInserter.buildQuickChips() }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val totalGapsDp = keyGap * (rowKeyCount - 1).coerceAtLeast(0)
        val exactMrWidth = (((maxWidth - totalGapsDp) * (centerKeyWeight / totalRowWeight.coerceAtLeast(1f)))
            .coerceAtLeast(24.dp))

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(keyGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MrGestureOrbButton(
                orbColors = mrOrbColors,
                palette = palette,
                textScale = textScale,
                mrSettings = mrSettings,
                onTapToggleNumbersSuggestions = { actions.onToggleNumberRowSuggestions() },
                captureCallbacks = mrCaptureCallbacks,
                onPullingDownChanged = onMrPullingDownChanged,
                modifier = Modifier
                    .width(exactMrWidth)
                    .fillMaxHeight()
            )

            LazyRow(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("format_strip_bar"),
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item(key = "fmt_right") {
                    NumberRowFormatChip(
                        showDivider = false,
                        label = "يمين",
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        palette = palette,
                        tag = "format_strip_right",
                        onClick = { formatActions.onMoveCursor(1, 0) }
                    )
                }
                item(key = "fmt_left") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "يسار",
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        palette = palette,
                        tag = "format_strip_left",
                        onClick = { formatActions.onMoveCursor(-1, 0) }
                    )
                }
                item(key = "fmt_up") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "أعلى",
                        icon = Icons.Default.KeyboardArrowUp,
                        palette = palette,
                        tag = "format_strip_up",
                        onClick = { formatActions.onMoveCursor(0, -1) }
                    )
                }
                item(key = "fmt_down") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "تحت",
                        icon = Icons.Default.KeyboardArrowDown,
                        palette = palette,
                        tag = "format_strip_down",
                        onClick = { formatActions.onMoveCursor(0, 1) }
                    )
                }
                item(key = "fmt_select_all") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "تحديد الكل",
                        icon = AppIcons.SelectAll,
                        palette = palette,
                        tag = "format_strip_select_all",
                        onClick = formatActions.onSelectAll
                    )
                }
                item(key = "fmt_copy") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "نسخ",
                        icon = AppIcons.ContentCopy,
                        palette = palette,
                        tag = "format_strip_copy",
                        onClick = formatActions.onCopySelection
                    )
                }
                item(key = "fmt_paste") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "لصق",
                        icon = AppIcons.ContentPaste,
                        palette = palette,
                        tag = "format_strip_paste",
                        onClick = formatActions.onPasteFromSystem
                    )
                }
                item(key = "fmt_cut") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "قص",
                        icon = AppIcons.ContentCut,
                        palette = palette,
                        tag = "format_strip_cut",
                        onClick = formatActions.onCut
                    )
                }
                item(key = "fmt_guillemets") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "« »",
                        icon = null,
                        palette = palette,
                        tag = "format_strip_guillemets",
                        onClick = { formatActions.onInsertText("«»") }
                    )
                }
                item(key = "fmt_parens") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "( )",
                        icon = null,
                        palette = palette,
                        tag = "format_strip_parens",
                        onClick = { formatActions.onInsertText("()") }
                    )
                }
                item(key = "fmt_quotes") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "\" \"",
                        icon = null,
                        palette = palette,
                        tag = "format_strip_quotes",
                        onClick = { formatActions.onInsertText("\"\"") }
                    )
                }
                item(key = "fmt_dash") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "—",
                        icon = null,
                        palette = palette,
                        tag = "format_strip_dash",
                        onClick = { formatActions.onInsertText("—") }
                    )
                }
                item(key = "fmt_height_down") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "− ارتفاع",
                        icon = AppIcons.Height,
                        palette = palette,
                        tag = "format_strip_height_down",
                        onClick = { formatActions.onAdjustKeyboardHeight(-12f) }
                    )
                }
                item(key = "fmt_height_up") {
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "+ ارتفاع",
                        icon = AppIcons.Height,
                        palette = palette,
                        tag = "format_strip_height_up",
                        onClick = { formatActions.onAdjustKeyboardHeight(12f) }
                    )
                }
                items(
                    items = dateTimeChips,
                    key = { chip -> "fmt_dt_${chip.id}" }
                ) { chip ->
                    NumberRowFormatChip(
                        showDivider = true,
                        label = "${chip.label}: ${chip.value}",
                        icon = AppIcons.Outlined.AccessTime,
                        palette = palette,
                        tag = "format_strip_date_${chip.id}",
                        onClick = { formatActions.onInsertText(chip.value) }
                    )
                }
            }
        }
    }
}

@Composable
private fun NumberRowFormatChip(
    showDivider: Boolean,
    label: String,
    icon: ImageVector?,
    palette: KeyboardThemePalette,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showDivider) {
            Box(
                modifier = Modifier
                    .width(0.8.dp)
                    .height(16.dp)
                    .background(palette.hintTextColor.copy(alpha = 0.24f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 9.dp)
                .testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = palette.accentColor,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NumberRowSuggestionChip(
    index: Int,
    item: SuggestionItem,
    palette: KeyboardThemePalette,
    onPick: () -> Unit,
    onLongPress: () -> Unit
) {
    val isSmartReply = item.source == SuggestionSource.AI_SMART_REPLY
    val isAi = item.source == SuggestionSource.AI || isSmartReply
    val isEmojiWord = item.source == SuggestionSource.EMOJI_WORD
    val hasBadge = item.badgeLabel.isNotEmpty()

    Row(
        modifier = Modifier.fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (index > 0 && !isSmartReply) {
            Box(
                modifier = Modifier
                    .width(0.8.dp)
                    .height(16.dp)
                    .background(palette.hintTextColor.copy(alpha = 0.24f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = if (isSmartReply) 2.dp else 0.dp, vertical = if (isSmartReply) 3.dp else 0.dp)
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
                    onClick = onPick,
                    onLongClick = onLongPress
                )
                .padding(horizontal = 10.dp)
                .testTag(
                    when {
                        isSmartReply -> "prediction_smart_reply_chip_$index"
                        isAi -> "prediction_ai_chip_$index"
                        isEmojiWord -> "prediction_emoji_chip_$index"
                        else -> "prediction_chip_$index"
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isAi) {
                Icon(
                    imageVector = AppIcons.AutoFixHigh,
                    contentDescription = null,
                    tint = palette.accentColor,
                    modifier = Modifier.size(11.dp)
                )
            }
            if (hasBadge) {
                Text(
                    text = item.badgeLabel,
                    color = when (item.source) {
                        SuggestionSource.AI, SuggestionSource.AI_SMART_REPLY, SuggestionSource.LEARNED -> palette.accentColor
                        else -> palette.accentColor
                    },
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily,
                    maxLines = 1
                )
            }
            if (isEmojiWord && item.baseWord.isNotEmpty() && item.associatedEmoji.isNotEmpty()) {
                if (IosEmojiAtlas.isReady()) {
                    Text(
                        text = item.baseWord,
                        color = palette.keyTextColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IosEmojiIcon(
                        emoji = item.associatedEmoji,
                        sizeDp = 20.dp,
                        fallbackFontSizeSp = 17.sp,
                        atlasVersion = IosEmojiAtlas.version
                    )
                } else {
                    val styled = remember(item.text, item.baseWord, item.associatedEmoji) {
                        buildAnnotatedString {
                            append(item.baseWord)
                            append(" ")
                            withStyle(
                                SpanStyle(
                                    fontSize = 17.sp,
                                    fontFamily = FontFamily.Default
                                )
                            ) {
                                append(item.associatedEmoji)
                            }
                        }
                    }
                    Text(
                        text = styled,
                        color = palette.keyTextColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = item.text,
                    color = if (item.isCorrection) palette.accentColor else palette.keyTextColor,
                    fontSize = 13.sp,
                    fontWeight = if (index == 0 || isAi || item.isCorrection) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = CairoFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (
                item.source == SuggestionSource.PERSONAL ||
                item.source == SuggestionSource.SHORTCUT ||
                item.source == SuggestionSource.LEARNED
            ) {
                Box(
                    modifier = Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(palette.accentColor)
                )
            }
        }
    }
}

/**
 * Full grid of ALL keyboard tools expanding downward over the letters area,
 * triggered ONLY by long-pressing the center (MR) button in the number row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ToolsGridImePanel(
    toolsState: NumberRowToolsState,
    palette: KeyboardThemePalette,
    actions: KeyboardToolsActions,
    onBackToKeys: () -> Unit,
    isResizeDragging: Boolean = false,
    activeKeyboardHeightDp: Float = DefaultKeyboardSizes.HEIGHT_DP,
    showResizeHint: Boolean = false,
    onResizeTapHint: () -> Unit = {},
    onResizeDragStart: () -> Unit = {},
    onResizeDragDeltaDp: (Float) -> Unit = {},
    onResizeDragEnd: () -> Unit = {},
    onStepResizeDeltaDp: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val latestOnStepResizeDeltaDp by rememberUpdatedState(onStepResizeDeltaDp)
    var isStepResizeExpanded by remember { mutableStateOf(false) }
    val allOrderedTools = remember(toolsState.toolbarOrder) {
        val base = toolsState.toolbarOrder.distinct()
        val missing = ToolbarToolId.entries.filter { it !in base }
        (base + missing).filter {
            it != ToolbarToolId.RESIZE &&
                it != ToolbarToolId.FORMAT &&
                it != ToolbarToolId.ONE_HANDED
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.backgroundColor)
            .testTag("tools_grid_panel")
    ) {
        // Outside dismiss strip above the tools grid — tapping outside closes back to letters without altering Numbers/Suggestions
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .background(palette.backgroundColor.copy(alpha = 0.92f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBackToKeys
                )
                .semantics { contentDescription = "الضغط خارج شبكة الأدوات لإغلاقها" }
                .testTag("tools_grid_outside_scrim"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(3.5.dp)
                    .clip(CircleShape)
                    .background(palette.hintTextColor.copy(alpha = 0.45f))
            )
        }

        // Header strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(palette.topBarColor)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val headerOrbColors = remember(palette) { resolveAiStyleOrbColors(palette) }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .drawBehind {
                            drawAiStyleOrb(
                                orbColors = headerOrbColors,
                                isPressed = false
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MrButtonMonogramContent(fgColor = headerOrbColors.textColor, textScale = 0.85f)
                }
                when {
                    isResizeDragging -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(palette.accentColor.copy(alpha = 0.16f))
                                .border(0.8.dp, palette.accentColor.copy(alpha = 0.65f), RoundedCornerShape(7.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .testTag("tools_grid_resize_live_badge")
                        ) {
                            Text(
                                text = "الارتفاع: ${activeKeyboardHeightDp.roundToInt()} dp",
                                color = palette.accentColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = CairoFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                    isStepResizeExpanded -> {
                        Text(
                            text = "تغيير الحجم",
                            color = palette.accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    showResizeHint -> {
                        Text(
                            text = "اضغط مطولاً واسحب أو انقر لـ + و -",
                            color = palette.hintTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("tools_grid_resize_hint")
                        )
                    }
                    else -> {
                        Text(
                            text = "جميع الأدوات",
                            color = palette.keyTextColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Inline step-by-step (- / height / +) controls revealed on single tap of Resize button:
                // - Single tap: steps by ±1 dp for exact precision.
                // - Press & hold: smoothly auto-repeats (±3 dp) so resizing is fast and effortless.
                AnimatedVisibility(
                    visible = isStepResizeExpanded,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.specialKeyColor.copy(alpha = 0.90f))
                            .border(0.8.dp, palette.accentColor.copy(alpha = 0.60f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 3.dp, vertical = 2.dp)
                            .testTag("tools_grid_resize_stepper"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        var minusPressed by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (minusPressed) palette.accentColor.copy(alpha = 0.28f)
                                    else palette.normalKeyColor
                                )
                                .border(
                                    width = if (minusPressed) 1.dp else 0.5.dp,
                                    color = if (minusPressed) palette.accentColor else palette.keyBorderColor,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            minusPressed = true
                                            latestOnStepResizeDeltaDp(-1f)
                                            val repeatJob = scope.launch {
                                                delay(280L)
                                                while (minusPressed) {
                                                    latestOnStepResizeDeltaDp(-3f)
                                                    delay(55L)
                                                }
                                            }
                                            tryAwaitRelease()
                                            minusPressed = false
                                            repeatJob.cancel()
                                        }
                                    )
                                }
                                .semantics {
                                    contentDescription = "تصغير حجم الكيبورد"
                                    onClick {
                                        latestOnStepResizeDeltaDp(-1f)
                                        true
                                    }
                                }
                                .testTag("tools_grid_resize_minus"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "−",
                                color = palette.keyTextColor,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                        Text(
                            text = "${activeKeyboardHeightDp.roundToInt()}",
                            color = palette.accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .testTag("tools_grid_resize_value")
                        )
                        var plusPressed by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (plusPressed) palette.accentColor.copy(alpha = 0.28f)
                                    else palette.normalKeyColor
                                )
                                .border(
                                    width = if (plusPressed) 1.dp else 0.5.dp,
                                    color = if (plusPressed) palette.accentColor else palette.keyBorderColor,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            plusPressed = true
                                            latestOnStepResizeDeltaDp(1f)
                                            val repeatJob = scope.launch {
                                                delay(280L)
                                                while (plusPressed) {
                                                    latestOnStepResizeDeltaDp(3f)
                                                    delay(55L)
                                                }
                                            }
                                            tryAwaitRelease()
                                            plusPressed = false
                                            repeatJob.cancel()
                                        }
                                    )
                                }
                                .semantics {
                                    contentDescription = "تكبير حجم الكيبورد"
                                    onClick {
                                        latestOnStepResizeDeltaDp(1f)
                                        true
                                    }
                                }
                                .testTag("tools_grid_resize_plus"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+",
                                color = palette.keyTextColor,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Resize button placed directly BEFORE the close (×) button:
                // - Single tap: toggles inline - / + step-by-step controls right beside it.
                // - Long-press then drag UP/DOWN: smoothly enlarges/shrinks keyboard height.
                val resizeActive = isResizeDragging || isStepResizeExpanded
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (resizeActive) palette.accentColor.copy(alpha = 0.22f)
                            else palette.specialKeyColor
                        )
                        .border(
                            width = if (resizeActive) 1.dp else 0.5.dp,
                            color = if (resizeActive) palette.accentColor else palette.keyBorderColor,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    isStepResizeExpanded = !isStepResizeExpanded
                                    if (!isStepResizeExpanded) {
                                        onResizeTapHint()
                                    }
                                }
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
                        }
                        .testTag("tools_grid_resize"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Height,
                        contentDescription = "تغيير حجم الكيبورد (انقر لعرض أزرار + و -، أو اضغط مطولاً واسحب للأعلى وللأسفل)",
                        tint = if (resizeActive) palette.accentColor else palette.keyTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.specialKeyColor)
                        .clickable(onClick = onBackToKeys)
                        .testTag("tools_grid_close"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "العودة إلى لوحة المفاتيح",
                        tint = palette.keyTextColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // Grid of all tools + Settings shortcut
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentPadding = PaddingValues(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            items(
                items = allOrderedTools,
                key = { it.code }
            ) { tool ->
                val isActive = isImeToolActive(tool, toolsState)
                ToolsGridCard(
                    label = tool.labelAr,
                    icon = imeToolIcon(tool, isVoiceListening = toolsState.isVoiceListening),
                    isActive = isActive,
                    accentOverride = when {
                        tool == ToolbarToolId.INCOGNITO && isActive -> Color(0xFFA78BFA)
                        tool == ToolbarToolId.VOICE && isActive -> Color(0xFFEF4444)
                        else -> palette.accentColor
                    },
                    palette = palette,
                    onClick = { actions.onClickTool(tool) },
                    onLongClick = if (tool == ToolbarToolId.TRANSLATE) {
                        { actions.onLongPressTranslate() }
                    } else null,
                    modifier = Modifier.testTag("tools_grid_item_${tool.code}")
                )
            }

            item(key = "shortcut_settings") {
                ToolsGridCard(
                    label = "الإعدادات",
                    icon = Icons.Default.Settings,
                    isActive = false,
                    accentOverride = palette.accentColor,
                    palette = palette,
                    onClick = {
                        onBackToKeys()
                        actions.onOpenSettings()
                    },
                    onLongClick = null,
                    modifier = Modifier.testTag("tools_grid_item_settings")
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolsGridCard(
    label: String,
    icon: ImageVector,
    isActive: Boolean,
    accentOverride: Color,
    palette: KeyboardThemePalette,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val cardBg = if (isActive) {
        accentOverride.copy(alpha = 0.18f)
    } else {
        palette.normalKeyColor.copy(alpha = 0.88f)
    }
    val borderCol = if (isActive) {
        accentOverride.copy(alpha = 0.70f)
    } else {
        palette.keyBorderColor.copy(alpha = 0.55f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(cardBg)
            .border(if (isActive) 1.2.dp else 0.7.dp, borderCol, RoundedCornerShape(13.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentOverride)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(
                        if (isActive) accentOverride.copy(alpha = 0.24f)
                        else palette.specialKeyColor.copy(alpha = 0.85f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isActive) accentOverride else palette.keyTextColor,
                    modifier = Modifier.size(17.dp)
                )
            }
            Text(
                text = label,
                color = if (isActive) accentOverride else palette.keyTextColor,
                fontSize = 10.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                fontFamily = CairoFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Quick inline theme switcher opened from the Themes tool button,
 * letting the user switch keyboard themes instantaneously right over the letters area.
 */
@Composable
internal fun QuickThemesImePanel(
    activeThemeId: KeyboardThemeId,
    palette: KeyboardThemePalette,
    onSelectTheme: (KeyboardThemeId) -> Unit,
    onOpenFullThemeSettings: () -> Unit,
    onBackToKeys: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.backgroundColor)
            .testTag("quick_themes_panel")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .background(palette.topBarColor)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Palette,
                    contentDescription = null,
                    tint = palette.accentColor,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = "الثيمات السريعة",
                    color = palette.keyTextColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily,
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.panelSurfaceColor)
                        .border(0.8.dp, palette.accentColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenFullThemeSettings)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("quick_themes_open_settings"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "تخصيص",
                        color = palette.accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.specialKeyColor)
                        .clickable(onClick = onBackToKeys)
                        .testTag("quick_themes_close"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "العودة إلى لوحة المفاتيح",
                        tint = palette.keyTextColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentPadding = PaddingValues(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            items(
                items = KeyboardThemeId.entries,
                key = { it.code }
            ) { themeId ->
                val previewPalette = remember(themeId) { KeyboardThemeStore.paletteFor(themeId) }
                val isSelected = themeId == activeThemeId
                QuickThemeCard(
                    themeId = themeId,
                    previewPalette = previewPalette,
                    isSelected = isSelected,
                    onClick = { onSelectTheme(themeId) }
                )
            }
        }
    }
}

@Composable
private fun QuickThemeCard(
    themeId: KeyboardThemeId,
    previewPalette: KeyboardThemePalette,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(previewPalette.backgroundColor)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) previewPalette.accentColor else previewPalette.keyBorderColor.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(6.dp)
            .testTag("quick_theme_card_${themeId.code}")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Miniature 2-row keyboard preview
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    repeat(5) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(11.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(previewPalette.normalKeyColor)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.1f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(previewPalette.specialKeyColor)
                    )
                    Box(
                        modifier = Modifier
                            .weight(2.6f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(previewPalette.normalKeyColor)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1.3f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(previewPalette.enterKeyColor)
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = themeId.labelAr.substringBefore(" ("),
                    color = previewPalette.keyTextColor,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    fontFamily = CairoFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "الثيم المختار",
                        tint = previewPalette.accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}
