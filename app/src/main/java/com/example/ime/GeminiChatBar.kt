package com.example.ime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.KeyboardLanguage
import com.example.engine.GeminiChatMessage
import com.example.engine.GeminiChatUiState
import com.example.ui.theme.AppIcons
import com.example.ui.theme.KeyboardArabicFontFamily
import com.example.ui.theme.KeyboardLatinFontFamily

private val GeminiBlue = Color(0xFF4285F4)
private val GeminiCyan = Color(0xFF38BDF8)
private val GeminiViolet = Color(0xFF8B5CF6)

private data class GeminiQuickPrompt(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val promptAr: String,
    val promptEn: String
)

private val ContextQuickPrompts = listOf(
    GeminiQuickPrompt(
        id = "smart_reply",
        labelAr = "رد عراقي ذكي",
        labelEn = "Smart Reply",
        promptAr = "اكتب لي أفضل رد ذكي وطبيعي جداً على آخر رسالة بالمحادثة وجاهز للإرسال مباشرة.",
        promptEn = "Write the best natural reply to the latest message, ready to send."
    ),
    GeminiQuickPrompt(
        id = "summarize",
        labelAr = "لخّص المحادثة",
        labelEn = "Summarize",
        promptAr = "لخّص لي المحادثة الموجودة على الشاشة بنقاط واضحة ومختصرة.",
        promptEn = "Summarize the visible conversation briefly in clear bullet points."
    ),
    GeminiQuickPrompt(
        id = "polite_apology",
        labelAr = "اعتذار لطيف",
        labelEn = "Polite Apology",
        promptAr = "اكتب رد اعتذار لطيف ومحترم يناسب هذه المحادثة وجاهز للإرسال.",
        promptEn = "Write a polite, warm apology reply fitting this conversation."
    ),
    GeminiQuickPrompt(
        id = "funny_reply",
        labelAr = "رد مضحك",
        labelEn = "Witty Reply",
        promptAr = "اكتب رد لطيف وخفيف الظل ومضحك يناسب هذه المحادثة وجاهز للإرسال.",
        promptEn = "Write a light, witty, friendly reply fitting this conversation."
    ),
    GeminiQuickPrompt(
        id = "formal_reply",
        labelAr = "رد رسمي",
        labelEn = "Formal Reply",
        promptAr = "اكتب رد رسمي ومرتب ومحترم جداً يناسب هذه المحادثة وجاهز للإرسال.",
        promptEn = "Write a polished, formal reply fitting this conversation."
    ),
    GeminiQuickPrompt(
        id = "explain_translate",
        labelAr = "اشرح وترجم",
        labelEn = "Explain",
        promptAr = "اشرح لي المقصود من آخر رسالة وترجمها بوضوح إذا كانت بلغة أخرى.",
        promptEn = "Explain the meaning of the latest message clearly and translate if needed."
    )
)

private val GeneralQuickPrompts = listOf(
    GeminiQuickPrompt(
        id = "draft_polite",
        labelAr = "رسالة رسمية",
        labelEn = "Formal Message",
        promptAr = "اكتب لي رسالة رسمية قصيرة ومهذبة جاهزة للإرسال.",
        promptEn = "Draft a short, polite formal message ready to send."
    ),
    GeminiQuickPrompt(
        id = "congrats",
        labelAr = "تهنئة جميلة",
        labelEn = "Congrats",
        promptAr = "اكتب لي تهنئة دافئة وجميلة جاهزة للإرسال.",
        promptEn = "Write a warm congratulations message ready to send."
    ),
    GeminiQuickPrompt(
        id = "apology",
        labelAr = "رسالة اعتذار",
        labelEn = "Apology",
        promptAr = "اكتب لي رسالة اعتذار صادقة ولطيفة وقصيرة.",
        promptEn = "Write a sincere, short apology message."
    ),
    GeminiQuickPrompt(
        id = "translate_en",
        labelAr = "ترجمة احترافية",
        labelEn = "Pro Translate",
        promptAr = "أنا سأكتب لك جملة وأريدك أن تترجمها للإنكليزية بشكل طبيعي واحترافي.",
        promptEn = "Help me translate my next sentence naturally."
    )
)

/**
 * Interactive in-keyboard Google Gemini conversational chatbot drawer sitting cleanly above the
 * keyboard keys so the user can type prompts directly on the keyboard without losing app focus,
 * stream live Gemini answers, understand scanned screen conversations, and insert any reply
 * into the active chat field in one tap.
 */
@Composable
fun GeminiChatBar(
    state: GeminiChatUiState,
    draftPrompt: String,
    language: KeyboardLanguage,
    palette: KeyboardThemePalette,
    onSendPrompt: (String) -> Unit,
    onClearDraft: () -> Unit,
    onClearChat: () -> Unit,
    onCycleDialect: () -> Unit,
    onToggleExpanded: () -> Unit,
    onScanScreenContext: () -> Unit,
    onInsertReply: (String) -> Unit,
    onCopyReply: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isArabicUi = language == KeyboardLanguage.ARABIC
    val titleFont = if (isArabicUi) KeyboardArabicFontFamily else KeyboardLatinFontFamily
    val geminiGradient = Brush.horizontalGradient(listOf(GeminiBlue, GeminiCyan, GeminiViolet))
    val messagesScroll = rememberScrollState()

    val lastMsgLength = state.messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(state.messages.size, lastMsgLength) {
        if (state.messages.isNotEmpty()) {
            messagesScroll.scrollTo(messagesScroll.maxValue)
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (isArabicUi) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.topBarColor.copy(alpha = 0.98f))
                .border(
                    width = 1.1.dp,
                    brush = geminiGradient,
                    shape = RoundedCornerShape(14.dp)
                )
                .testTag("gemini_chat_bar")
        ) {
            // Header row: Gemini badge + context indicator + dialect + scan + expand + close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(geminiGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.AutoFixHigh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = if (isArabicUi) "جيمناي AI" else "Gemini AI",
                            color = palette.keyTextColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = titleFont,
                            maxLines = 1,
                            modifier = Modifier.testTag("gemini_chat_title")
                        )
                        if (state.isResponding) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(11.dp)
                                    .testTag("gemini_chat_loading"),
                                strokeWidth = 1.8.dp,
                                color = GeminiCyan
                            )
                        }
                    }
                    val subtitle = when {
                        state.isResponding ->
                            if (isArabicUi) "جيمناي يفكر ويكتب الآن..." else "Gemini is typing..."
                        state.screenContext.isPresent ->
                            state.screenContext.summary.ifBlank { state.screenContext.lastIncomingMessage }
                        else ->
                            if (isArabicUi) "اسأل جيمناي أو اطلب منه صياغة رد" else "Ask Gemini or draft any reply"
                    }
                    Text(
                        text = subtitle,
                        color = palette.hintTextColor,
                        fontSize = 9.5.sp,
                        fontFamily = titleFont,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("gemini_chat_subtitle")
                    )
                }

                // Dialect selector pill
                Surface(
                    onClick = onCycleDialect,
                    color = GeminiBlue.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_gemini_cycle_dialect")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.selectedDialect.shortLabelAr,
                            color = palette.keyTextColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = KeyboardArabicFontFamily,
                            maxLines = 1
                        )
                    }
                }

                // Scan screen into Gemini context button
                Surface(
                    onClick = onScanScreenContext,
                    color = palette.specialKeyColor.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_gemini_scan_screen")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isArabicUi) "مسح" else "Scan",
                            color = palette.keyTextColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = titleFont,
                            maxLines = 1
                        )
                    }
                }

                if (state.messages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier.testTag("btn_gemini_clear_chat")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = if (isArabicUi) "محادثة جديدة" else "Clear chat",
                            tint = palette.hintTextColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onToggleExpanded,
                    modifier = Modifier.testTag("btn_gemini_toggle_expand")
                ) {
                    Icon(
                        imageVector = if (state.isExpanded) {
                            Icons.Default.KeyboardArrowDown
                        } else {
                            Icons.Default.KeyboardArrowUp
                        },
                        contentDescription = if (isArabicUi) "توسيع أو تصغير" else "Expand or collapse",
                        tint = palette.keyTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("btn_gemini_close")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = if (isArabicUi) "إغلاق جيمناي" else "Close Gemini",
                        tint = palette.keyTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(
                color = palette.keyBorderColor.copy(alpha = 0.5f),
                thickness = 0.6.dp
            )

            // Quick Gemini prompt chips
            val quickPrompts = if (state.screenContext.isPresent) ContextQuickPrompts else GeneralQuickPrompts
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("gemini_quick_prompts_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                quickPrompts.forEach { chip ->
                    Surface(
                        onClick = {
                            if (!state.isResponding) {
                                onSendPrompt(if (isArabicUi) chip.promptAr else chip.promptEn)
                            }
                        },
                        color = palette.normalKeyColor.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .border(
                                width = 0.8.dp,
                                color = GeminiBlue.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .testTag("chip_gemini_quick_${chip.id}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isArabicUi) chip.labelAr else chip.labelEn,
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

            // Messages conversation feed
            if (state.messages.isNotEmpty()) {
                val maxFeedHeight = if (state.isExpanded) 200.dp else 108.dp
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp, max = maxFeedHeight)
                        .verticalScroll(messagesScroll)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("gemini_messages_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.messages.forEachIndexed { idx, msg ->
                        GeminiMessageBubble(
                            index = idx,
                            message = msg,
                            isArabicUi = isArabicUi,
                            palette = palette,
                            onInsert = { onInsertReply(msg.text) },
                            onCopy = { onCopyReply(msg.text) }
                        )
                    }
                }
            }

            // Live keyboard-fed prompt input bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 6.dp, top = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.normalKeyColor.copy(alpha = 0.94f))
                        .border(
                            width = 0.9.dp,
                            color = if (draftPrompt.isNotEmpty()) GeminiCyan.copy(alpha = 0.7f) else palette.keyBorderColor,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("gemini_prompt_input_box"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val hasDraft = draftPrompt.isNotEmpty()
                    val displayHasArabic = draftPrompt.any { it in '\u0600'..'\u06FF' } || (isArabicUi && !hasDraft)
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (displayHasArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
                    ) {
                        Text(
                            text = if (hasDraft) {
                                "$draftPrompt|"
                            } else if (isArabicUi) {
                                "اكتب طلبك لجيمناي هنا باستخدام الكيبورد..."
                            } else {
                                "Type your message to Gemini..."
                            },
                            color = if (hasDraft) palette.keyTextColor else palette.hintTextColor,
                            fontSize = 12.sp,
                            fontFamily = if (displayHasArabic) KeyboardArabicFontFamily else KeyboardLatinFontFamily,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (draftPrompt.isNotEmpty()) {
                    IconButton(
                        onClick = onClearDraft,
                        modifier = Modifier.testTag("btn_gemini_clear_draft")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isArabicUi) "مسح النص" else "Clear input",
                            tint = palette.hintTextColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                val canSend = draftPrompt.trim().isNotEmpty() && !state.isResponding
                Surface(
                    onClick = {
                        if (canSend) {
                            onSendPrompt(draftPrompt.trim())
                        }
                    },
                    color = if (canSend) GeminiBlue else palette.specialKeyColor.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_gemini_send")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (isArabicUi) "إرسال لجيمناي" else "Send to Gemini",
                            tint = if (canSend) Color.White else palette.hintTextColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GeminiMessageBubble(
    index: Int,
    message: GeminiChatMessage,
    isArabicUi: Boolean,
    palette: KeyboardThemePalette,
    onInsert: () -> Unit,
    onCopy: () -> Unit
) {
    val textHasArabic = message.text.any { it in '\u0600'..'\u06FF' }
    val bodyFont = if (textHasArabic) KeyboardArabicFontFamily else KeyboardLatinFontFamily
    val titleFont = if (isArabicUi) KeyboardArabicFontFamily else KeyboardLatinFontFamily

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    message.isError -> Color(0x33FF5252)
                    message.isUser -> palette.accentColor.copy(alpha = 0.14f)
                    else -> palette.normalKeyColor.copy(alpha = 0.96f)
                }
            )
            .border(
                width = 0.8.dp,
                color = when {
                    message.isError -> Color(0x88FF8A80)
                    message.isUser -> palette.accentColor.copy(alpha = 0.35f)
                    else -> GeminiBlue.copy(alpha = 0.38f)
                },
                shape = RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 9.dp, vertical = 6.dp)
            .testTag("gemini_msg_bubble_$index"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = when {
                    message.isUser && isArabicUi -> "أنت"
                    message.isUser -> "You"
                    isArabicUi -> "✦ جيمناي"
                    else -> "✦ Gemini"
                },
                color = if (message.isUser) palette.accentColor else GeminiCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = titleFont
            )

            if (!message.isUser && !message.isError && !message.isStreaming && message.text.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        onClick = onCopy,
                        color = palette.specialKeyColor.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_gemini_copy_$index")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isArabicUi) "نسخ" else "Copy",
                                color = palette.keyTextColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = titleFont
                            )
                        }
                    }
                    Surface(
                        onClick = onInsert,
                        color = GeminiBlue,
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_gemini_insert_$index")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isArabicUi) "إدراج" else "Insert",
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = titleFont
                            )
                        }
                    }
                }
            }
        }

        CompositionLocalProvider(
            LocalLayoutDirection provides if (textHasArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            Text(
                text = if (message.text.isBlank() && message.isStreaming) {
                    if (isArabicUi) "جارٍ التفكير..." else "Thinking..."
                } else {
                    message.text
                },
                color = if (message.isError) Color(0xFFFF8A80) else palette.keyTextColor,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                fontFamily = bodyFont,
                softWrap = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !message.isUser && !message.isError && !message.isStreaming && message.text.isNotBlank()) {
                        onInsert()
                    }
                    .testTag("gemini_msg_text_$index")
            )
        }
    }
}
