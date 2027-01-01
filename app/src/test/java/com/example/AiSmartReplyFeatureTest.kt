package com.example

import android.graphics.Bitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardSettings
import com.example.engine.AiAlternativesResult
import com.example.engine.AiOverlayMode
import com.example.engine.AiProofreadAlternative
import com.example.engine.AiProofreadUiState
import com.example.engine.AiSmartReplyEngine
import com.example.engine.AiSmartReplyResult
import com.example.engine.InkModelState
import com.example.engine.SuggestionItem
import com.example.engine.SuggestionSource
import com.example.ime.AiProofreadAlternativesOverlay
import com.example.ime.ImeActionCallbacks
import com.example.ime.ImeKeyboardPanel
import com.example.ime.KeyboardThemeStore
import com.example.ui.theme.MrKeyboardTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiSmartReplyFeatureTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `AiProofreadDialect supports all 5 requested dialects with Iraqi first and Syrian included`() {
        assertEquals(5, AiProofreadDialect.entries.size)
        assertEquals(AiProofreadDialect.IRAQI, AiProofreadDialect.entries.first())
        assertEquals(AiProofreadDialect.SYRIAN, AiProofreadDialect.fromCode("syrian"))
        assertEquals("لهجة سورية", AiProofreadDialect.SYRIAN.labelAr)
        assertEquals("سورية", AiProofreadDialect.SYRIAN.shortLabelAr)

        val iraqiPrompt = AiSmartReplyEngine.buildScreenAnalysisPrompt(
            dialect = AiProofreadDialect.IRAQI,
            keyboardLanguage = KeyboardLanguage.ARABIC
        )
        assertTrue(iraqiPrompt.contains("اللهجة العراقية"))
        assertTrue(iraqiPrompt.contains("شلونك"))
        assertTrue(iraqiPrompt.contains("عاشت إيدك"))

        val syrianPrompt = AiSmartReplyEngine.dialectStyleInstructions(AiProofreadDialect.SYRIAN)
        assertTrue(syrianPrompt.contains("اللهجة السورية"))
        assertTrue(syrianPrompt.contains("هلق"))
    }

    @Test
    fun `AiSmartReplyEngine analyzes screen conversation JSON and regenerates across 5 dialects with caching`() = runBlocking {
        var textCalls = 0
        val engine = AiSmartReplyEngine(
            visionRunner = { _, _ ->
                """
                {
                  "hasConversation": true,
                  "conversationSummary": "صديق يسألك شلونك وشكو ماكو اليوم",
                  "lastIncomingMessage": "هلا حبيبي شلونك شكو ماكو اليوم؟",
                  "detectedLanguage": "ar",
                  "replies": [
                    {"title": "طبيعي", "text": "الحمد لله تمام، إنت شلونك شكو ماكو؟"},
                    {"title": "ودود", "text": "هلا وغلا يا غالي، كلش بخير بشوفتك!"},
                    {"title": "مختصر", "text": "تمام الحمد لله، وإنت؟"},
                    {"title": "مؤدب", "text": "الله يحفظك بخير الحمد لله، شلون أمورك؟"},
                    {"title": "متفاعل", "text": "والله ماشي الحال، فاضي نلتقي اليوم؟"}
                  ]
                }
                """.trimIndent()
            },
            textRunner = { prompt ->
                textCalls += 1
                if (prompt.contains("السورية")) {
                    """
                    {
                      "replies": [
                        {"title": "طبيعي", "text": "الحمد لله منيح، إنت كيفك شو أخبارك؟"},
                        {"title": "ودود", "text": "يا أهلاً يا غالي، تمام الحمد لله!"}
                      ]
                    }
                    """.trimIndent()
                } else {
                    """
                    {
                      "replies": [
                        {"title": "طبيعي", "text": "الحمد لله بخير، كيف حالك اليوم؟"},
                        {"title": "ودود", "text": "أهلاً بك، أنا بخير ولله الحمد!"}
                      ]
                    }
                    """.trimIndent()
                }
            }
        )

        val bmp = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        val screenResult = engine.analyzeScreenAndSuggestReplies(
            screenBitmap = bmp,
            dialect = AiProofreadDialect.IRAQI,
            keyboardLanguage = KeyboardLanguage.ARABIC
        )
        assertTrue(screenResult is AiSmartReplyResult.Success)
        val success = screenResult as AiSmartReplyResult.Success
        assertEquals(5, success.replies.size)
        assertEquals("الحمد لله تمام، إنت شلونك شكو ماكو؟", success.replies.first().text)
        assertTrue(success.conversationSummary.contains("صديق"))

        // Switch to Syrian dialect
        val syrianResult = engine.regenerateRepliesForDialect(
            conversationSummary = success.conversationSummary,
            lastIncomingMessage = success.lastIncomingMessage,
            detectedLanguage = success.detectedLanguage,
            dialect = AiProofreadDialect.SYRIAN,
            keyboardLanguage = KeyboardLanguage.ARABIC
        )
        assertTrue(syrianResult is AiAlternativesResult.Success)
        val syrianReplies = (syrianResult as AiAlternativesResult.Success).alternatives
        assertEquals(2, syrianReplies.size)
        assertTrue(syrianReplies.first().text.contains("منيح"))
        assertEquals(1, textCalls)

        // Cached second call for Syrian dialect avoids redundant network request
        val cachedSyrian = engine.regenerateRepliesForDialect(
            conversationSummary = success.conversationSummary,
            lastIncomingMessage = success.lastIncomingMessage,
            detectedLanguage = success.detectedLanguage,
            dialect = AiProofreadDialect.SYRIAN,
            keyboardLanguage = KeyboardLanguage.ARABIC,
            bypassCache = false
        )
        assertTrue(cachedSyrian is AiAlternativesResult.Success)
        assertEquals(1, textCalls)
    }

    @Test
    fun `AiProofreadAlternativesOverlay in SMART_REPLY mode shows all 5 dialects and triggers callbacks`() {
        val selectedDialects = mutableListOf<AiProofreadDialect>()
        val selectedReplies = mutableListOf<AiProofreadAlternative>()
        var rescanCalls = 0
        var retryCalls = 0

        val state = AiProofreadUiState(
            mode = AiOverlayMode.SMART_REPLY,
            hasActiveSmartReply = true,
            showAlternativesWindow = true,
            selectedDialect = AiProofreadDialect.IRAQI,
            conversationSummary = "سؤال عن موعد اللقاء الليلة",
            alternatives = listOf(
                AiProofreadAlternative("طبيعي", "هسه أرتب أموري وأدزلك خبر"),
                AiProofreadAlternative("ودود", "على راسي حبيبي، نلتقي بالليل إن شاء الله")
            )
        )

        composeTestRule.setContent {
            MrKeyboardTheme {
                AiProofreadAlternativesOverlay(
                    state = state,
                    language = KeyboardLanguage.ARABIC,
                    palette = KeyboardThemeStore.paletteFor(com.example.data.preferences.KeyboardThemeId.entries.first()),
                    onSelectAlternative = { selectedReplies.add(it) },
                    onSelectDialect = { selectedDialects.add(it) },
                    onUndoToOriginal = {},
                    onRetryAlternatives = { retryCalls += 1 },
                    onRescanScreen = { rescanCalls += 1 },
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("ai_proofread_alternatives_window").assertIsDisplayed()
        composeTestRule.onNodeWithText("ردود ذكية على المحادثة").assertIsDisplayed()
        composeTestRule.onNodeWithText("سؤال عن موعد اللقاء الليلة").assertIsDisplayed()

        // All 5 dialect chips are visible immediately in SMART_REPLY mode
        composeTestRule.onNodeWithTag("chip_ai_dialect_iraqi").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chip_ai_dialect_msa").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chip_ai_dialect_gulf").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chip_ai_dialect_egyptian").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chip_ai_dialect_syrian").assertIsDisplayed()

        // Select Syrian dialect
        composeTestRule.onNodeWithTag("chip_ai_dialect_syrian").performClick()
        assertEquals(listOf(AiProofreadDialect.SYRIAN), selectedDialects)

        // Tap reply card 0 -> inserts reply
        composeTestRule.onNodeWithTag("btn_ai_alt_apply_0").performClick()
        assertEquals(1, selectedReplies.size)
        assertEquals("هسه أرتب أموري وأدزلك خبر", selectedReplies.first().text)

        // Tap rescan button in header
        composeTestRule.onNodeWithTag("btn_ai_smart_reply_rescan").performClick()
        assertEquals(1, rescanCalls)

        // Tap generate more replies button
        composeTestRule.onNodeWithTag("btn_ai_alt_refresh").performClick()
        assertEquals(1, retryCalls)
    }

    @Test
    fun `long pressing Ai triggers smart reply callback and displays smart reply chips in suggestion strip`() {
        var smartReplyLongPresses = 0
        var proofreadLongPresses = 0
        val pickedSuggestions = mutableListOf<SuggestionItem>()
        val aiUiStateFlow = MutableStateFlow(AiProofreadUiState())
        val suggestionsFlow = MutableStateFlow<List<SuggestionItem>>(emptyList())

        composeTestRule.setContent {
            MrKeyboardTheme {
                ImeKeyboardPanel(
                    settings = KeyboardSettings(
                        activeLanguage = KeyboardLanguage.ARABIC,
                        showNumberRow = true,
                        showTopBar = true
                    ),
                    suggestions = emptyList(),
                    suggestionsFlow = suggestionsFlow,
                    clipboardItems = emptyList(),
                    imeActionLabel = "",
                    arabicInkModelState = InkModelState.READY,
                    englishInkModelState = InkModelState.READY,
                    hasActiveComposingWord = false,
                    isPreviewMode = true,
                    aiProofreadUiStateFlow = aiUiStateFlow,
                    callbacks = ImeActionCallbacks(
                        onKeyText = {},
                        onBackspace = {},
                        onSpace = {},
                        onEnter = {},
                        onToggleLanguage = {},
                        onPickSuggestion = { pickedSuggestions.add(it) },
                        onAiProofreadLongPress = { proofreadLongPresses += 1 },
                        onAiSmartReplyLongPress = { smartReplyLongPresses += 1 },
                        onInsertEmoji = {},
                        onInsertClipboardItem = {},
                        onCopyClipboardAgain = {},
                        onTogglePinClipboard = {},
                        onDeleteClipboard = {},
                        onClearUnpinnedClipboard = {},
                        onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                        onDownloadInkModel = {},
                        onSwitchHandwritingMode = {},
                        onOpenSettings = {},
                        onShowKeyboardPicker = {}
                    )
                )
            }
        }

        // First long-press on Ai without active proofread fires onAiSmartReplyLongPress
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertEquals(1, smartReplyLongPresses)
        assertEquals(0, proofreadLongPresses)
        composeTestRule.onAllNodesWithTag("ai_arc_quick_popup").assertCountEquals(0)

        // When smart replies arrive, suggestion strip automatically displays them
        val replyItem = SuggestionItem(
            text = "عاشت إيدك، هسه أشوفه",
            source = SuggestionSource.AI_SMART_REPLY,
            badgeLabel = "طبيعي"
        )
        suggestionsFlow.value = listOf(replyItem)
        aiUiStateFlow.value = AiProofreadUiState(
            mode = AiOverlayMode.SMART_REPLY,
            hasActiveSmartReply = true,
            selectedDialect = AiProofreadDialect.IRAQI,
            alternatives = listOf(AiProofreadAlternative("طبيعي", replyItem.text))
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("key_ai_smart_reply_active_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("prediction_smart_reply_chip_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("prediction_smart_reply_chip_0").performClick()
        assertEquals(listOf(replyItem), pickedSuggestions)
    }

    @Test
    fun `scanning screen immediately switches number row to suggestions strip and flash overlay stays lightweight`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. Verify lightweight full-screen scan flash alpha curves and drawing safety
        assertEquals(0f, com.example.overlay.SmartReplyScanFlashView.computeVeilAlpha(0f), 0.001f)
        assertEquals(0f, com.example.overlay.SmartReplyScanFlashView.computeVeilAlpha(1f), 0.001f)
        assertTrue(com.example.overlay.SmartReplyScanFlashView.computeVeilAlpha(0.28f) in 0.05f..0.09f)
        assertTrue(com.example.overlay.SmartReplyScanFlashView.computeBorderAlpha(0.5f) in 0.35f..0.45f)
        assertTrue(com.example.overlay.SmartReplyScanFlashView.computeBeamAlpha(0.5f) in 0.18f..0.26f)

        val flashView = com.example.overlay.SmartReplyScanFlashView(context)
        flashView.layout(0, 0, 1080, 2400)
        val canvasBitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        flashView.draw(android.graphics.Canvas(canvasBitmap))
        canvasBitmap.recycle()

        // 2. Verify text-focus instruction in multimodal prompt
        val prompt = AiSmartReplyEngine.buildScreenAnalysisPrompt(
            dialect = AiProofreadDialect.IRAQI,
            keyboardLanguage = KeyboardLanguage.ARABIC
        )
        assertTrue(prompt.contains("STRICT TEXT FOCUS RULES"))
        assertTrue(prompt.contains("focusedScreenTexts"))

        // 3. Verify number row immediately switches to suggestions strip when isScanningScreen starts
        val aiUiStateFlow = MutableStateFlow(AiProofreadUiState())
        val suggestionsFlow = MutableStateFlow<List<SuggestionItem>>(emptyList())
        val aiThinkingFlow = MutableStateFlow(false)
        val aiStatusFlow = MutableStateFlow<String?>(null)

        composeTestRule.setContent {
            MrKeyboardTheme {
                ImeKeyboardPanel(
                    settings = KeyboardSettings(
                        activeLanguage = KeyboardLanguage.ARABIC,
                        showNumberRow = true,
                        showTopBar = true
                    ),
                    suggestions = emptyList(),
                    suggestionsFlow = suggestionsFlow,
                    aiThinkingFlow = aiThinkingFlow,
                    aiStatusMessageFlow = aiStatusFlow,
                    clipboardItems = emptyList(),
                    imeActionLabel = "",
                    arabicInkModelState = InkModelState.READY,
                    englishInkModelState = InkModelState.READY,
                    hasActiveComposingWord = false,
                    isPreviewMode = true,
                    aiProofreadUiStateFlow = aiUiStateFlow,
                    callbacks = ImeActionCallbacks(
                        onKeyText = {},
                        onBackspace = {},
                        onSpace = {},
                        onEnter = {},
                        onToggleLanguage = {},
                        onPickSuggestion = {},
                        onInsertEmoji = {},
                        onInsertClipboardItem = {},
                        onCopyClipboardAgain = {},
                        onTogglePinClipboard = {},
                        onDeleteClipboard = {},
                        onClearUnpinnedClipboard = {},
                        onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                        onDownloadInkModel = {},
                        onSwitchHandwritingMode = {},
                        onOpenSettings = {},
                        onShowKeyboardPicker = {}
                    )
                )
            }
        }

        // Initially Row 0 is in NUMBERS mode -> prediction_strip_bar is not shown yet
        composeTestRule.onAllNodesWithTag("prediction_strip_bar").assertCountEquals(0)

        // Start screen scan -> Row 0 immediately switches from number row to suggestions strip
        aiThinkingFlow.value = true
        aiStatusFlow.value = "جارٍ مسح الشاشة وفهم النصوص..."
        aiUiStateFlow.value = AiProofreadUiState(
            mode = AiOverlayMode.SMART_REPLY,
            isScanningScreen = true,
            selectedDialect = AiProofreadDialect.IRAQI
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("prediction_ai_loading_pill").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_open_gemini_chat_strip").assertIsDisplayed()
    }

    @Test
    fun `continuous scan shimmer stays active across cycles and chat viewport crops out keyboard`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

        // Continuous shimmer curves stay visibly glowing across the full 0..1 cycle
        assertTrue(com.example.overlay.SmartReplyScanFlashView.computeContinuousBorderAlpha(0f) >= 0.25f)
        assertTrue(com.example.overlay.SmartReplyScanFlashView.computeContinuousBorderAlpha(0.25f) >= 0.45f)
        assertTrue(com.example.overlay.SmartReplyScanFlashView.computeContinuousBeamAlpha(0.5f) >= 0.20f)
        assertTrue(com.example.overlay.SmartReplyScanFlashView.computeContinuousVeilAlpha(0.2f, 0) > 0.04f)
        assertTrue(com.example.overlay.SmartReplyScanFlashView.computeContinuousVeilAlpha(0.5f, 2) in 0.01f..0.03f)

        val flashView = com.example.overlay.SmartReplyScanFlashView(context)
        flashView.layout(0, 0, 1080, 2400)
        flashView.startContinuousScanAnimation()
        assertTrue(flashView.isContinuousMode)
        val canvasBitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        flashView.draw(android.graphics.Canvas(canvasBitmap))
        flashView.cancelAnimation()
        canvasBitmap.recycle()

        // Keyboard viewport crop excludes bottom keyboard region cleanly
        val crop = AiSmartReplyEngine.computeChatViewportCropRect(
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            keyboardTopYOnScreenPx = 1520
        )
        assertEquals(0, crop?.left)
        assertEquals(0, crop?.top)
        assertEquals(1080, crop?.right)
        assertEquals(1520, crop?.bottom)

        // RTL/LTR checkmark speaker distinction exists in prompt
        val prompt = AiSmartReplyEngine.buildScreenAnalysisPrompt(
            dialect = AiProofreadDialect.IRAQI,
            keyboardLanguage = KeyboardLanguage.ARABIC
        )
        assertTrue(prompt.contains("CRITICAL ARABIC RTL & ENGLISH LTR SPEAKER DETECTION"))
        assertTrue(prompt.contains("✓✓"))

        // Salvage valid replies and transcript even if model conservatively marked hasConversation=false
        val salvaged = AiSmartReplyEngine.parseScreenReplyJson(
            """
            {
              "hasConversation": false,
              "focusedScreenTexts": ["الطرف الآخر: وينك هسه؟"],
              "conversationSummary": "سؤال عن مكانك حالياً",
              "lastIncomingMessage": "وينك هسه؟",
              "detectedLanguage": "ar",
              "replies": [
                {"title": "طبيعي", "text": "بالطريق جاي هسه"}
              ]
            }
            """.trimIndent()
        )
        assertTrue(salvaged is AiSmartReplyResult.Success)
        val ok = salvaged as AiSmartReplyResult.Success
        assertEquals("بالطريق جاي هسه", ok.replies.first().text)
        assertTrue(ok.conversationTranscript.contains("وينك هسه؟"))
    }

    @Test
    fun `GeminiChatEngine streams multi-turn context-aware replies and GeminiChatBar inserts replies`() = runBlocking {
        val capturedPrompts = mutableListOf<String>()
        val capturedHistorySizes = mutableListOf<Int>()
        val partials = mutableListOf<String>()

        val chatEngine = com.example.engine.GeminiChatEngine(
            chatStreamRunner = { history, prompt, onPartial ->
                capturedHistorySizes.add(history.size)
                capturedPrompts.add(prompt)
                onPartial("هلا حبيبي، ")
                onPartial("هلا حبيبي، هسه مشغول شوية وراح أخابرك بعدين")
                "هلا حبيبي، هسه مشغول شوية وراح أخابرك بعدين"
            }
        )

        val screenCtx = com.example.engine.GeminiChatScreenContext(
            summary = "صديق يسألك إذا فاضي هسه",
            lastIncomingMessage = "فاضي نطلع هسه؟",
            transcript = "الطرف الآخر: فاضي نطلع هسه؟"
        )
        val turn1 = chatEngine.sendMessageStream(
            userMessage = "اعتذر منه بلطف بالعراقي",
            dialect = AiProofreadDialect.IRAQI,
            keyboardLanguage = KeyboardLanguage.ARABIC,
            screenContext = screenCtx,
            onPartialText = { partials.add(it) }
        )
        assertTrue(turn1 is com.example.engine.GeminiChatTurnResult.Success)
        assertEquals(2, partials.size)
        assertEquals(0, capturedHistorySizes.first())
        assertTrue(capturedPrompts.first().contains("فاضي نطلع هسه؟"))
        assertEquals(2, chatEngine.historySize())

        // Second turn keeps multi-turn memory
        val turn2 = chatEngine.sendMessageStream(
            userMessage = "اجعله أقصر",
            dialect = AiProofreadDialect.IRAQI,
            keyboardLanguage = KeyboardLanguage.ARABIC,
            screenContext = screenCtx,
            onPartialText = {}
        )
        assertTrue(turn2 is com.example.engine.GeminiChatTurnResult.Success)
        assertEquals(2, capturedHistorySizes[1])
        assertEquals(4, chatEngine.historySize())

        chatEngine.clearConversation()
        assertEquals(0, chatEngine.historySize())
    }

    @Test
    fun `GeminiChatBar displays messages, quick prompts, and triggers send and insert callbacks`() {
        val sentPrompts = mutableListOf<String>()
        val insertedReplies = mutableListOf<String>()
        val geminiStateFlow = MutableStateFlow(
            com.example.engine.GeminiChatUiState(
                isOpen = true,
                screenContext = com.example.engine.GeminiChatScreenContext(
                    summary = "صديقك يسأل عن موعد الاجتماع",
                    lastIncomingMessage = "إمتى نلتقي اليوم؟"
                ),
                selectedDialect = AiProofreadDialect.IRAQI,
                messages = listOf(
                    com.example.engine.GeminiChatMessage(1L, isUser = true, text = "اكتب رد لطيف"),
                    com.example.engine.GeminiChatMessage(2L, isUser = false, text = "على راسي، نلتقي الساعة 8 إن شاء الله")
                )
            )
        )

        composeTestRule.setContent {
            MrKeyboardTheme {
                ImeKeyboardPanel(
                    settings = KeyboardSettings(
                        activeLanguage = KeyboardLanguage.ARABIC,
                        showNumberRow = true,
                        showTopBar = true
                    ),
                    suggestions = emptyList(),
                    clipboardItems = emptyList(),
                    imeActionLabel = "",
                    arabicInkModelState = InkModelState.READY,
                    englishInkModelState = InkModelState.READY,
                    hasActiveComposingWord = false,
                    isPreviewMode = true,
                    geminiChatUiStateFlow = geminiStateFlow,
                    callbacks = ImeActionCallbacks(
                        onKeyText = {},
                        onBackspace = {},
                        onSpace = {},
                        onEnter = {},
                        onToggleLanguage = {},
                        onPickSuggestion = {},
                        onSendGeminiChatMessage = { sentPrompts.add(it) },
                        onInsertGeminiReply = { insertedReplies.add(it) },
                        onInsertEmoji = {},
                        onInsertClipboardItem = {},
                        onCopyClipboardAgain = {},
                        onTogglePinClipboard = {},
                        onDeleteClipboard = {},
                        onClearUnpinnedClipboard = {},
                        onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                        onDownloadInkModel = {},
                        onSwitchHandwritingMode = {},
                        onOpenSettings = {},
                        onShowKeyboardPicker = {}
                    )
                )
            }
        }

        composeTestRule.onNodeWithTag("gemini_chat_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("gemini_msg_bubble_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_gemini_insert_1").performClick()
        assertEquals(listOf("على راسي، نلتقي الساعة 8 إن شاء الله"), insertedReplies)

        composeTestRule.onNodeWithTag("chip_gemini_quick_smart_reply").performClick()
        assertEquals(1, sentPrompts.size)
        assertTrue(sentPrompts.first().contains("رد ذكي"))
    }

    @Test
    fun `hybrid screen text fallback, black-frame guard, plain-text parser, and safe crop work reliably`() = runBlocking {
        // 1. Solid black FLAG_SECURE bitmap is detected as blank/black
        val blackBmp = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)
        blackBmp.eraseColor(android.graphics.Color.BLACK)
        assertTrue(AiSmartReplyEngine.isBitmapBlankOrBlack(blackBmp))
        blackBmp.recycle()

        // 2. Real chat-like bitmap with light background and colored bubbles is NOT blank
        val chatBmp = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)
        chatBmp.eraseColor(android.graphics.Color.WHITE)
        val greenBubble = android.graphics.Color.rgb(37, 211, 102)
        val greyBubble = android.graphics.Color.rgb(220, 225, 232)
        for (y in 80..160) {
            for (x in 20..180) {
                chatBmp.setPixel(x, y, greenBubble)
            }
        }
        for (y in 200..290) {
            for (x in 20..170) {
                chatBmp.setPixel(x, y, greyBubble)
            }
        }
        assertEquals(false, AiSmartReplyEngine.isBitmapBlankOrBlack(chatBmp))
        chatBmp.recycle()

        // 3. Conservative crop rejects suspect small keyboardTopY (< 42% screen height)
        assertEquals(
            null,
            AiSmartReplyEngine.computeChatViewportCropRect(
                screenWidthPx = 1080,
                screenHeightPx = 2400,
                keyboardTopYOnScreenPx = 700
            )
        )

        // 4. Hybrid text-only fallback succeeds when screenshot is null/blocked but Accessibility text exists
        var capturedPrompt = ""
        val engine = AiSmartReplyEngine(
            visionRunner = null,
            textRunner = { prompt ->
                capturedPrompt = prompt
                """
                {
                  "hasConversation": true,
                  "focusedScreenTexts": ["الطرف الآخر: شلونك اليوم وين واصل؟"],
                  "conversationSummary": "يسألك عن حالك ومكانك حالياً",
                  "lastIncomingMessage": "شلونك اليوم وين واصل؟",
                  "detectedLanguage": "ar",
                  "replies": [
                    {"title": "طبيعي", "text": "الحمد لله تمام، هسه بالطريق جاي"},
                    {"title": "مختصر", "text": "تمام، شوية وأوصل"}
                  ]
                }
                """.trimIndent()
            }
        )
        val hybridResult = engine.analyzeScreenAndSuggestReplies(
            screenBitmap = null,
            dialect = AiProofreadDialect.IRAQI,
            keyboardLanguage = KeyboardLanguage.ARABIC,
            visibleScreenText = "[يمين] شلونك اليوم وين واصل؟"
        )
        assertTrue(hybridResult is AiSmartReplyResult.Success)
        assertTrue(capturedPrompt.contains("[يمين] شلونك اليوم وين واصل؟"))
        assertEquals("الحمد لله تمام، هسه بالطريق جاي", (hybridResult as AiSmartReplyResult.Success).replies.first().text)

        // 5. Missing both screenshot and text returns clear protected-screen Arabic error
        val protectedErr = engine.analyzeScreenAndSuggestReplies(
            screenBitmap = null,
            dialect = AiProofreadDialect.IRAQI,
            keyboardLanguage = KeyboardLanguage.ARABIC,
            visibleScreenText = ""
        )
        assertTrue(protectedErr is AiSmartReplyResult.Error)
        assertTrue((protectedErr as AiSmartReplyResult.Error).message.contains("محمي"))

        // 6. Schema-free plain-text fallback parser handles SUMMARY / LAST / REPLY lines cleanly
        val plainParsed = AiSmartReplyEngine.parsePlainTextRepliesFallback(
            raw = """
                SUMMARY: صديقك يسأل إذا خلصت الشغل
                LAST: خلصت الشغل لو بعدك؟
                REPLY: إي والله هسه خلصت الحمد لله
                REPLY: باقيلي شوية وأكمل، عاشت إيدك على السؤال
                REPLY: هسه خلصت
            """.trimIndent()
        )
        assertTrue(plainParsed is AiSmartReplyResult.Success)
        val plainOk = plainParsed as AiSmartReplyResult.Success
        assertEquals(3, plainOk.replies.size)
        assertEquals("إي والله هسه خلصت الحمد لله", plainOk.replies.first().text)
        assertEquals("خلصت الشغل لو بعدك؟", plainOk.lastIncomingMessage)

        // 7. Fast-latency model routing & adaptive vision sizing
        assertEquals("gemini-3.5-flash-lite", AiSmartReplyEngine.PRIMARY_MODEL)
        assertEquals("gemini-4-hydrogen", AiSmartReplyEngine.FALLBACK_MODEL)
        assertEquals("gemini-3.5-flash-lite", com.example.engine.GeminiChatEngine.PRIMARY_MODEL)
        assertEquals("gemini-4-hydrogen", com.example.engine.GeminiChatEngine.FALLBACK_MODEL)
        assertEquals(768, AiSmartReplyEngine.resolveVisionMaxSidePx(hasVisibleText = true))
        assertEquals(960, AiSmartReplyEngine.resolveVisionMaxSidePx(hasVisibleText = false))
    }

    @Test
    fun `PersonalGeminiConfig, transparent Arabic diagnostics, and Settings card work reliably`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.example.data.ai.PersonalGeminiConfig.resetForTests()
        com.example.data.ai.PersonalGeminiConfig.clearApiKey(context)

        // 1. Default state has no personal key (automatic Firebase AI mode)
        assertEquals(false, com.example.data.ai.PersonalGeminiConfig.hasPersonalApiKey(context))

        // 2. Transparent Arabic diagnostics expose real causes clearly
        val appCheckDiag = com.example.data.ai.PersonalGeminiClient.diagnoseArabicError(
            t = IllegalStateException("Firebase AppCheck token failed: HTTP 403 PERMISSION_DENIED"),
            fallbackAr = "تعذّر فهم المحادثة واقتراح الردود."
        )
        assertTrue(appCheckDiag.contains("App Check"))
        assertTrue(appCheckDiag.contains("مفتاح Gemini"))

        val regionDiag = com.example.data.ai.PersonalGeminiClient.diagnoseArabicError(
            t = com.example.data.ai.PersonalGeminiHttpException(
                statusCode = 400,
                apiStatus = "FAILED_PRECONDITION",
                apiMessage = "User location is not supported for the API use."
            ),
            fallbackAr = "تعذّر فهم المحادثة"
        )
        assertTrue(regionDiag.contains("VPN"))

        val badKeyDiag = com.example.data.ai.PersonalGeminiClient.diagnoseArabicError(
            t = com.example.data.ai.PersonalGeminiHttpException(
                statusCode = 400,
                apiStatus = "INVALID_ARGUMENT",
                apiMessage = "API key not valid. Please pass a valid API key."
            ),
            fallbackAr = "تعذّر فهم المحادثة"
        )
        assertTrue(badKeyDiag.contains("غير صالح"))

        // 3. Response JSON parser extracts text cleanly
        val extracted = com.example.data.ai.PersonalGeminiClient.extractTextFromResponse(
            """{"candidates":[{"content":{"parts":[{"text":"متصل"}]}}]}"""
        )
        assertEquals("متصل", extracted)

        // 4. Personal key save, mask, and clear via config & Compose card
        com.example.data.ai.PersonalGeminiConfig.setApiKey(context, "AIzaSyTestFakeKey1234567890")
        assertTrue(com.example.data.ai.PersonalGeminiConfig.hasPersonalApiKey(context))
        assertEquals("AIzaSy••••••7890", com.example.data.ai.PersonalGeminiConfig.maskedKeyPreview(context))

        composeTestRule.setContent {
            MrKeyboardTheme {
                com.example.ui.screens.PersonalGeminiConnectionCard()
            }
        }
        composeTestRule.onNodeWithTag("card_personal_gemini_connection").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_test_gemini_connection").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_clear_gemini_key").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(false, com.example.data.ai.PersonalGeminiConfig.hasPersonalApiKey(context))
    }

    @Test
    fun `long pressing 123 key shows Cancel, Keyboard Picker, and Settings popup and IME picker label matches requested name`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("✪Mister Ali لوحة مفاتيح", context.getString(R.string.ime_service_label))

        var pickerClicks = 0
        var settingsClicks = 0

        composeTestRule.setContent {
            MrKeyboardTheme {
                ImeKeyboardPanel(
                    settings = KeyboardSettings(
                        activeLanguage = KeyboardLanguage.ARABIC,
                        showNumberRow = true,
                        showTopBar = true
                    ),
                    suggestions = emptyList(),
                    clipboardItems = emptyList(),
                    imeActionLabel = "",
                    arabicInkModelState = InkModelState.READY,
                    englishInkModelState = InkModelState.READY,
                    hasActiveComposingWord = false,
                    isPreviewMode = true,
                    callbacks = ImeActionCallbacks(
                        onKeyText = {},
                        onBackspace = {},
                        onSpace = {},
                        onEnter = {},
                        onToggleLanguage = {},
                        onPickSuggestion = {},
                        onInsertEmoji = {},
                        onInsertClipboardItem = {},
                        onCopyClipboardAgain = {},
                        onTogglePinClipboard = {},
                        onDeleteClipboard = {},
                        onClearUnpinnedClipboard = {},
                        onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                        onDownloadInkModel = {},
                        onSwitchHandwritingMode = {},
                        onOpenSettings = { settingsClicks += 1 },
                        onShowKeyboardPicker = { pickerClicks += 1 }
                    )
                )
            }
        }

        // Long press ؟123 key without sliding -> 3-button popup stays visible for tap
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { up() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("symbols_quick_actions_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("symbols_quick_cancel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("symbols_quick_keyboard_picker").assertIsDisplayed()
        composeTestRule.onNodeWithTag("symbols_quick_settings").assertIsDisplayed()

        // 1. Tap Cancel (X) -> dismisses popup cleanly without triggering picker/settings
        composeTestRule.onNodeWithTag("symbols_quick_cancel").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("symbols_quick_actions_popup").assertCountEquals(0)
        assertEquals(0, pickerClicks)
        assertEquals(0, settingsClicks)

        // 2. Long press again and tap Keyboard Picker
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("symbols_quick_keyboard_picker").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, pickerClicks)
        composeTestRule.onAllNodesWithTag("symbols_quick_actions_popup").assertCountEquals(0)

        // 3. Long press again and tap Keyboard Settings
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("symbols_quick_settings").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, settingsClicks)
        composeTestRule.onAllNodesWithTag("symbols_quick_actions_popup").assertCountEquals(0)
    }
}
