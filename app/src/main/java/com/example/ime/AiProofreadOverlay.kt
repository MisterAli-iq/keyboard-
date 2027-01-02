package com.example.ime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.KeyboardLanguage
import com.example.engine.AiOverlayMode
import com.example.engine.AiProofreadAlternative
import com.example.engine.AiProofreadUiState
import com.example.ui.theme.AppIcons
import com.example.ui.theme.KeyboardArabicFontFamily
import com.example.ui.theme.KeyboardLatinFontFamily

/**
 * Scrollable in-keyboard overlay window displaying 2 to 6 high-precision AI correction & rewriting
 * suggestions with a top dialect selector (فصحى / عراقية / مصرية / خليجية) that remembers the
 * user's chosen dialect and supports both online Gemini AI and the downloaded offline AI pack.
 */
@Composable
fun AiProofreadAlternativesOverlay(
    state: AiProofreadUiState,
    language: KeyboardLanguage,
    palette: KeyboardThemePalette,
    onSelectAlternative: (AiProofreadAlternative) -> Unit,
    onSelectDialect: (AiProofreadDialect) -> Unit = {},
    onUndoToOriginal: () -> Unit,
    onRetryAlternatives: () -> Unit,
    onRescanScreen: () -> Unit = {},
    onOpenGeminiChat: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSmartReply = state.mode == AiOverlayMode.SMART_REPLY
    val isArabicUi = language == KeyboardLanguage.ARABIC
    val titleFont = if (isArabicUi) KeyboardArabicFontFamily else KeyboardLatinFontFamily
    val cardSurfaceColor = palette.topBarColor.copy(alpha = 0.98f)
    val itemBgColor = palette.normalKeyColor.copy(alpha = 0.94f)
    var showDialectPicker by remember(state.mode) { mutableStateOf(isSmartReply) }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (isArabicUi) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Box(
            modifier = modifier
                .zIndex(16f)
                .background(palette.backgroundColor.copy(alpha = 0.94f))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("ai_proofread_alternatives_window")
        ) {
            Surface(
                color = cardSurfaceColor,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 1.dp,
                        color = palette.accentColor.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Header row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.AutoFixHigh,
                            contentDescription = null,
                            tint = palette.accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    isSmartReply && isArabicUi -> "ردود ذكية على المحادثة"
                                    isSmartReply -> "Smart Conversation Replies"
                                    isArabicUi -> "اقتراحات التعديل والتصحيح"
                                    else -> "AI Edits & Corrections"
                                },
                                color = palette.keyTextColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = titleFont,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("ai_alt_header_title")
                            )
                            val subtitle = when {
                                isSmartReply && state.conversationSummary.isNotBlank() ->
                                    state.conversationSummary
                                isSmartReply && state.alternatives.isNotEmpty() ->
                                    if (isArabicUi) {
                                        "${state.alternatives.size} ردود مقترحة (${state.selectedDialect.shortLabelAr}) • مرّر للاختيار"
                                    } else {
                                        "${state.alternatives.size} smart replies • Scroll to pick"
                                    }
                                state.usedOfflinePack && state.alternatives.isNotEmpty() ->
                                    if (isArabicUi) {
                                        "${state.alternatives.size} اقتراحات • الحزمة المحلية بدون إنترنت"
                                    } else {
                                        "${state.alternatives.size} options • Offline pack"
                                    }
                                state.alternatives.isNotEmpty() ->
                                    if (isArabicUi) {
                                        "${state.alternatives.size} اقتراحات متاحة • مرّر للاختيار"
                                    } else {
                                        "${state.alternatives.size} options • Scroll to pick"
                                    }
                                state.usedOfflinePack ->
                                    if (isArabicUi) "الوضع المحلي بدون إنترنت" else "Offline local pack"
                                else -> null
                            }
                            if (subtitle != null) {
                                Text(
                                    text = subtitle,
                                    color = palette.hintTextColor,
                                    fontSize = 10.sp,
                                    fontFamily = titleFont,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("ai_alt_status_subtitle")
                                )
                            }
                        }

                        if (isSmartReply) {
                            Surface(
                                onClick = onOpenGeminiChat,
                                color = Color(0xFF4285F4),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_ai_open_gemini_chat")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = if (isArabicUi) "✦ جيمناي" else "✦ Gemini",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = titleFont,
                                        maxLines = 1
                                    )
                                }
                            }
                            Surface(
                                onClick = onRescanScreen,
                                color = palette.specialKeyColor.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .border(
                                        width = 0.8.dp,
                                        color = palette.keyBorderColor,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .testTag("btn_ai_smart_reply_rescan")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (isArabicUi) "↻ مسح" else "↻ Scan",
                                        color = palette.keyTextColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = titleFont,
                                        maxLines = 1
                                    )
                                }
                            }
                        } else if (state.originalText.isNotBlank()) {
                            Surface(
                                onClick = onUndoToOriginal,
                                color = palette.specialKeyColor.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .border(
                                        width = 0.8.dp,
                                        color = palette.keyBorderColor,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .testTag("btn_ai_alt_undo_original")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (isArabicUi) "↩ الأصلي" else "↩ Original",
                                        color = palette.keyTextColor,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = titleFont,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("btn_ai_alt_close")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isArabicUi) "إغلاق نافذة التعديلات" else "Close edits window",
                                tint = palette.keyTextColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Top Dialect Selector Button inside the choice menu
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { showDialectPicker = !showDialectPicker },
                            color = palette.accentColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .border(
                                    width = 1.dp,
                                    color = palette.accentColor.copy(alpha = 0.48f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .testTag("btn_ai_alt_dialect_toggle")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Language,
                                        contentDescription = null,
                                        tint = palette.accentColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isArabicUi) {
                                            "تغيير اللهجة: ${state.selectedDialect.labelAr}"
                                        } else {
                                            "Dialect: ${state.selectedDialect.labelAr}"
                                        },
                                        color = palette.keyTextColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = KeyboardArabicFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = if (showDialectPicker) {
                                        Icons.Default.KeyboardArrowUp
                                    } else {
                                        Icons.Default.KeyboardArrowDown
                                    },
                                    contentDescription = if (isArabicUi) "اختيار اللهجة" else "Choose dialect",
                                    tint = palette.accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (state.usedOfflinePack) {
                            val isLocalLlm = state.tier == com.example.engine.AiProofreadTier.ON_DEVICE_LLM
                            Surface(
                                color = palette.specialKeyColor.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .border(
                                        width = 0.8.dp,
                                        color = palette.accentColor.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .testTag(if (isLocalLlm) "badge_ai_result_local" else "badge_ai_alt_offline_mode")
                            ) {
                                Text(
                                    text = when {
                                        isLocalLlm && isArabicUi -> "محلي ⚡"
                                        isLocalLlm -> "Local ⚡"
                                        isArabicUi -> "بدون نت"
                                        else -> "Offline"
                                    },
                                    color = palette.accentColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = titleFont,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)
                                )
                            }
                        }

                        if (!(state.isLoadingAlternatives || state.isScanningScreen) && state.alternatives.isNotEmpty()) {
                            Surface(
                                onClick = onRetryAlternatives,
                                color = palette.specialKeyColor.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .border(
                                        width = 0.8.dp,
                                        color = palette.keyBorderColor,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .testTag("btn_ai_regenerate_improve")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (isArabicUi) "↻ تحسين" else "↻ Improve",
                                        color = palette.keyTextColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = titleFont,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Expandable 4-dialect selector strip (فصحى • عراقية • مصرية • خليجية)
                    AnimatedVisibility(
                        visible = showDialectPicker,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("ai_alt_dialect_picker_row"),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AiProofreadDialect.entries.forEach { dialect ->
                                val isSelected = state.selectedDialect == dialect
                                Surface(
                                    onClick = {
                                        showDialectPicker = false
                                        onSelectDialect(dialect)
                                    },
                                    color = if (isSelected) {
                                        palette.accentColor
                                    } else {
                                        itemBgColor
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .border(
                                            width = if (isSelected) 1.2.dp else 0.8.dp,
                                            color = if (isSelected) {
                                                palette.accentColor
                                            } else {
                                                palette.keyBorderColor
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .testTag("chip_ai_dialect_${dialect.code}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            text = dialect.labelAr,
                                            color = if (isSelected) Color.White else palette.keyTextColor,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontFamily = KeyboardArabicFontFamily,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = palette.keyBorderColor.copy(alpha = 0.6f),
                        thickness = 0.7.dp
                    )

                    // Scrollable body
                    when {
                        state.isLoadingAlternatives || state.isScanningScreen -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp)
                                    .testTag("ai_alt_loading"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.6.dp,
                                    color = palette.accentColor
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = when {
                                        state.isScanningScreen && isArabicUi ->
                                            "جارٍ مسح الشاشة وفهم المحادثة بالذكاء الاصطناعي..."
                                        state.isScanningScreen ->
                                            "Scanning screen and understanding conversation..."
                                        isSmartReply && isArabicUi ->
                                            "جارٍ توليد ردود ذكية (${state.selectedDialect.labelAr})..."
                                        isSmartReply ->
                                            "Generating smart replies (${state.selectedDialect.labelAr})..."
                                        isArabicUi ->
                                            "جارٍ إعداد اقتراحات التعديل (${state.selectedDialect.labelAr})..."
                                        else ->
                                            "Preparing suggestions (${state.selectedDialect.labelAr})..."
                                    },
                                    color = palette.keyTextColor,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = titleFont,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        state.alternativesError != null && state.alternatives.isEmpty() -> {
                            val errText = state.alternativesError
                            val needsAccessibilityAction = errText.contains("إمكانية الوصول") ||
                                errText.contains("قراءة الشاشة") ||
                                errText.contains("تصوير الشاشة")
                            val context = androidx.compose.ui.platform.LocalContext.current
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp)
                                    .testTag("ai_alt_error"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = errText,
                                    color = Color(0xFFFF8A80),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = titleFont,
                                    textAlign = TextAlign.Center
                                )
                                if (needsAccessibilityAction) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(
                                                        com.example.overlay.MrScreenCaptureAccessibilityService
                                                            .buildOpenAccessibilitySettingsIntent(context)
                                                    )
                                                }
                                            },
                                            color = palette.accentColor,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("btn_ai_alt_open_a11y")
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = if (isArabicUi) "فتح إمكانية الوصول" else "Open Accessibility",
                                                    color = Color.White,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = titleFont,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        Surface(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(
                                                        com.example.overlay.MrScreenCaptureAccessibilityService
                                                            .buildOpenAppInfoIntent(context)
                                                    )
                                                }
                                            },
                                            color = palette.specialKeyColor.copy(alpha = 0.92f),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .border(
                                                    width = 0.9.dp,
                                                    color = palette.keyBorderColor,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .testTag("btn_ai_alt_open_app_info")
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = if (isArabicUi) "معلومات التطبيق" else "App info",
                                                    color = palette.keyTextColor,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = titleFont,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    onClick = onRetryAlternatives,
                                    color = if (needsAccessibilityAction) palette.specialKeyColor.copy(alpha = 0.9f) else palette.accentColor,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_ai_alt_retry")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (isArabicUi) "إعادة المحاولة" else "Try again",
                                            color = if (needsAccessibilityAction) palette.keyTextColor else Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = titleFont
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            val scrollState = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(scrollState)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("ai_alt_scroll_container"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                state.alternatives.forEachIndexed { index, alt ->
                                    val isCurrentlyApplied = state.appliedText.trim() == alt.text.trim()
                                    val textHasArabic = alt.text.any { it in '\u0600'..'\u06FF' }
                                    val bodyFont = if (textHasArabic) KeyboardArabicFontFamily else KeyboardLatinFontFamily

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isCurrentlyApplied) {
                                                    palette.accentColor.copy(alpha = 0.16f)
                                                } else {
                                                    itemBgColor
                                                }
                                            )
                                            .border(
                                                width = if (isCurrentlyApplied) 1.4.dp else 0.9.dp,
                                                color = if (isCurrentlyApplied) {
                                                    palette.accentColor
                                                } else {
                                                    palette.accentColor.copy(alpha = 0.32f)
                                                },
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onSelectAlternative(alt) }
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                            .testTag("ai_alt_option_card_$index"),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Surface(
                                                    color = palette.accentColor.copy(alpha = 0.2f),
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = when {
                                                            isSmartReply && isArabicUi -> "رد ${index + 1}"
                                                            isSmartReply -> "Reply ${index + 1}"
                                                            isArabicUi -> "اقتراح ${index + 1}"
                                                            else -> "Option ${index + 1}"
                                                        },
                                                        color = palette.accentColor,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        fontFamily = titleFont,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Text(
                                                    text = alt.title,
                                                    color = palette.hintTextColor,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = titleFont,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Surface(
                                                onClick = { onSelectAlternative(alt) },
                                                color = if (isCurrentlyApplied) {
                                                    palette.accentColor.copy(alpha = 0.25f)
                                                } else {
                                                    palette.accentColor
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("btn_ai_alt_apply_$index")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    if (isCurrentlyApplied) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = palette.accentColor,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = when {
                                                            isSmartReply && isCurrentlyApplied && isArabicUi -> "مُدرج"
                                                            isSmartReply && isCurrentlyApplied -> "Inserted"
                                                            isSmartReply && isArabicUi -> "إدراج"
                                                            isSmartReply -> "Insert"
                                                            isCurrentlyApplied && isArabicUi -> "مُطبّق"
                                                            isCurrentlyApplied -> "Applied"
                                                            isArabicUi -> "اختيار"
                                                            else -> "Apply"
                                                        },
                                                        color = if (isCurrentlyApplied) palette.accentColor else Color.White,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        fontFamily = titleFont
                                                    )
                                                }
                                            }
                                        }

                                        // Full multi-line text with NO truncation — scrollable via parent container
                                        CompositionLocalProvider(
                                            LocalLayoutDirection provides if (textHasArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
                                        ) {
                                            Text(
                                                text = alt.text,
                                                color = palette.keyTextColor,
                                                fontSize = 13.5.sp,
                                                lineHeight = 20.sp,
                                                fontFamily = bodyFont,
                                                softWrap = true,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("ai_alt_option_text_$index")
                                            )
                                        }
                                    }
                                }

                                // Regenerate button at the bottom of the scroll list
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Surface(
                                        onClick = onRetryAlternatives,
                                        color = palette.specialKeyColor.copy(alpha = 0.85f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .border(
                                                width = 0.8.dp,
                                                color = palette.keyBorderColor,
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .testTag("btn_ai_alt_refresh")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.AutoFixHigh,
                                                contentDescription = null,
                                                tint = palette.accentColor,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = when {
                                                    isSmartReply && isArabicUi -> "توليد ردود أخرى"
                                                    isSmartReply -> "Generate more replies"
                                                    isArabicUi -> "توليد اقتراحات أخرى"
                                                    else -> "Generate more options"
                                                },
                                                color = palette.keyTextColor,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = titleFont
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
