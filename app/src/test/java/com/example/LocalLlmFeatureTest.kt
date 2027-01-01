package com.example

import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.engine.LocalAiToolResult
import com.example.engine.LocalLlmModelManager
import com.example.engine.LocalLlmModelVariant
import com.example.engine.LocalLlmStatus
import com.example.engine.LocalRewriteStyle
import com.example.engine.LocalTranslateTarget
import com.example.ui.screens.LocalLlmDownloadCard
import com.example.ui.theme.MrKeyboardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ar-rIQ-w412dp-h915dp-xxhdpi")
class LocalLlmFeatureTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `LocalLlmModelManager formats sizes, strips think tags, supports dual variants and offline fallbacks`() {
        assertEquals("0 MB", LocalLlmModelManager.formatBytes(0L))
        assertEquals("512 KB", LocalLlmModelManager.formatBytes(512L * 1024L))
        assertEquals("420 MB", LocalLlmModelManager.formatBytes(420L * 1024L * 1024L))
        assertEquals("1.49 GB", LocalLlmModelManager.formatBytes(LocalLlmModelManager.EXPECTED_SIZE_BYTES))
        assertEquals("585 MB", LocalLlmModelManager.formatBytes(LocalLlmModelVariant.LITE_QWEN3_0_6B.expectedSizeBytes))

        val stripped = LocalLlmModelManager.stripReasoningTags("<think>تحليل داخلي</think>مرحباً شلونك؟").trim()
        assertEquals("مرحباً شلونك؟", stripped)

        val unclosed = LocalLlmModelManager.stripReasoningTags("أهلاً<think>جاري التفكير...").trim()
        assertEquals("أهلاً", unclosed)

        val partialStatus = LocalLlmStatus(
            isInstalled = false,
            downloadedBytes = 500_000_000L,
            totalBytes = 1_000_000_000L,
            canResume = true
        )
        assertEquals(0.5f, partialStatus.progress, 0.001f)
        assertFalse(partialStatus.isReadyForInference)

        val readyStatus = LocalLlmStatus(
            isInstalled = true,
            isEnabled = true,
            isDeviceSupported = true,
            downloadedBytes = 1_500_000_000L,
            totalBytes = 1_500_000_000L
        )
        assertEquals(1f, readyStatus.progress, 0.001f)
        assertTrue(readyStatus.isReadyForInference)

        val unsupportedStatus = readyStatus.copy(isDeviceSupported = false)
        assertFalse(unsupportedStatus.isReadyForInference)

        assertTrue(
            LocalLlmModelVariant.FULL_QWEN25_1_5B.downloadUrl.startsWith("https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/")
        )
        assertTrue(
            LocalLlmModelVariant.LITE_QWEN3_0_6B.downloadUrl.startsWith("https://huggingface.co/litert-community/Qwen3-0.6B/")
        )
        assertEquals(LocalLlmModelVariant.FULL_QWEN25_1_5B, LocalLlmModelVariant.fromId("unknown"))
        assertEquals(LocalLlmModelVariant.LITE_QWEN3_0_6B, LocalLlmModelVariant.fromId("qwen3_0_6b"))

        // Offline rewrite style fallbacks across all 6 styles
        LocalRewriteStyle.entries.forEach { style ->
            val rewritten = LocalLlmModelManager.fallbackRewriteInStyle("شلونك اليوم، أتمنى تكون بخير", style)
            assertTrue("Expected non-blank rewrite for $style", rewritten.isNotBlank())
        }
        assertTrue(LocalLlmModelManager.fallbackRewriteInStyle("أريد موعداً", LocalRewriteStyle.FORMAL).contains("تحية طيبة"))
        assertTrue(LocalLlmModelManager.fallbackRewriteInStyle("أريد موعداً", LocalRewriteStyle.IRAQI).contains("هلا عيني"))

        // Offline 2-line conversation summarizer fallback
        val longChat = "أحمد: هلا شلونك باجر نروح للسوق.\nعلي: تمام الساعة خمسة العصر.\nأحمد: لا تنسى تجيب الغراض المطلوبة."
        val summary = LocalLlmModelManager.fallbackSummarizeTwoLines(longChat)
        val lines = summary.lines().filter { it.isNotBlank() }
        assertEquals(2, lines.size)
        assertTrue(lines.first().contains("أحمد"))
        assertTrue(lines.last().contains("الغراض"))
    }

    @Test
    fun `LocalLlmDownloadCard supports dual variants, auto-unload toggle, 32-bit guard, and local AI tools drawer`() {
        var downloads = 0
        var pauses = 0
        val toggles = mutableListOf<Boolean>()
        val autoUnloadToggles = mutableListOf<Boolean>()
        val selectedVariants = mutableListOf<LocalLlmModelVariant>()
        var deletes = 0
        val rewrites = mutableListOf<Pair<String, LocalRewriteStyle>>()
        val summaries = mutableListOf<String>()
        val translations = mutableListOf<Pair<String, LocalTranslateTarget>>()

        val stateHolder = androidx.compose.runtime.mutableStateOf(LocalLlmStatus(isInstalled = false))

        composeTestRule.setContent {
            MrKeyboardTheme {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier.verticalScroll(
                        androidx.compose.foundation.rememberScrollState()
                    )
                ) {
                    LocalLlmDownloadCard(
                        status = stateHolder.value,
                        onSelectVariant = { selectedVariants.add(it) },
                        onStartDownload = { downloads += 1 },
                        onPauseDownload = { pauses += 1 },
                        onToggleEnabled = { toggles.add(it) },
                        onToggleAutoUnloadIdle = { autoUnloadToggles.add(it) },
                        onDelete = { deletes += 1 },
                        onRunRewrite = { text, style ->
                            rewrites.add(text to style)
                            LocalAiToolResult("نتيجة: $text (${style.labelAr})", true, "ذكاء محلي")
                        },
                        onRunSummarize = { text ->
                            summaries.add(text)
                            LocalAiToolResult("ملخص من سطرين", true, "تلخيص محلي")
                        },
                        onRunContextualTranslate = { text, target ->
                            translations.add(text to target)
                            LocalAiToolResult("How are you?", true, "ترجمة ذكية محلية")
                        }
                    )
                }
            }
        }

        // 1. Fresh state, privacy badge & variant selection
        composeTestRule.onNodeWithTag("card_local_llm_download").assertIsDisplayed()
        composeTestRule.onNodeWithTag("badge_local_llm_privacy").assertIsDisplayed()
        composeTestRule.onNodeWithText("نموذج الذكاء المحلي الكامل").assertIsDisplayed()
        assertEquals(
            com.example.data.preferences.AiExecutionMode.AUTO_LOCAL_FIRST,
            com.example.data.preferences.AiExecutionMode.fromCode("unknown")
        )
        assertEquals(
            com.example.data.preferences.AiExecutionMode.LOCAL_ONLY,
            com.example.data.preferences.AiExecutionMode.fromCode("local_only")
        )
        composeTestRule.onNodeWithTag("chip_llm_variant_qwen3_0_6b").performClick()
        assertEquals(listOf(LocalLlmModelVariant.LITE_QWEN3_0_6B), selectedVariants)
        composeTestRule.onNodeWithTag("btn_download_local_llm").performClick()
        assertEquals(1, downloads)

        // 2. Installed & enabled state with auto-unload switch
        stateHolder.value = LocalLlmStatus(
            isInstalled = true,
            isEnabled = true,
            autoUnloadIdleEnabled = true,
            installedVariants = setOf(LocalLlmModelVariant.FULL_QWEN25_1_5B),
            downloadedBytes = LocalLlmModelManager.EXPECTED_SIZE_BYTES,
            totalBytes = LocalLlmModelManager.EXPECTED_SIZE_BYTES
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("switch_local_llm_enabled").assertIsOn().performClick()
        assertEquals(listOf(false), toggles)
        composeTestRule.onNodeWithTag("switch_local_llm_auto_unload").assertIsOn().performClick()
        assertEquals(listOf(false), autoUnloadToggles)
        composeTestRule.onNodeWithTag("btn_delete_local_llm").performClick()
        assertEquals(1, deletes)

        // 3. Downloading state
        stateHolder.value = LocalLlmStatus(
            isInstalled = false,
            isDownloading = true,
            downloadedBytes = 400L * 1024L * 1024L,
            totalBytes = 1_500L * 1024L * 1024L,
            speedBytesPerSec = 10L * 1024L * 1024L
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("progress_local_llm").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_pause_local_llm").performClick()
        assertEquals(1, pauses)

        // 4. 32-bit unsupported device disables download button
        stateHolder.value = LocalLlmStatus(
            isInstalled = false,
            isDeviceSupported = false
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_download_local_llm").assertIsNotEnabled()

        // 5. Installed but disabled state + collapsible local AI tools drawer
        stateHolder.value = LocalLlmStatus(
            isInstalled = true,
            isEnabled = false,
            autoUnloadIdleEnabled = false,
            downloadedBytes = LocalLlmModelManager.EXPECTED_SIZE_BYTES,
            totalBytes = LocalLlmModelManager.EXPECTED_SIZE_BYTES
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("switch_local_llm_enabled").assertIsOff()
        composeTestRule.onNodeWithTag("switch_local_llm_auto_unload").assertIsOff()

        composeTestRule.onNodeWithTag("btn_toggle_local_ai_tools").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("local_ai_tools_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("input_local_ai_tools").performScrollTo().performTextInput("شلونك اليوم؟")
        composeTestRule.onNodeWithTag("btn_local_rewrite_iraqi").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("شلونك اليوم؟" to LocalRewriteStyle.IRAQI), rewrites)
        composeTestRule.onNodeWithTag("local_ai_tool_result_box").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("btn_local_summarize").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("شلونك اليوم؟"), summaries)

        composeTestRule.onNodeWithTag("btn_local_translate_en").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("شلونك اليوم؟" to LocalTranslateTarget.ENGLISH), translations)
    }
}
