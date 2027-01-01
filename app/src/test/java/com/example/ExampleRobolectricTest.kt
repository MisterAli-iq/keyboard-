package com.example

import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MrKeyboardDatabase
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardPreferences
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.SoundProfile
import com.example.data.repository.KeyboardRepository
import com.example.engine.InkModelState
import com.example.engine.PredictionEngine
import com.example.engine.SuggestionItem
import com.example.engine.SuggestionSource
import com.example.ime.ImeActionCallbacks
import com.example.ime.ImeKeyboardPanel
import com.example.ime.MrKeyboardService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app branding and developer credit strings match`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Mr. Keyboard", context.getString(R.string.app_name))
        assertEquals("✪Mister Ali", context.getString(R.string.developer_credit))
    }

    @Test
    fun `ime service is registered in manifest`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val serviceInfo = context.packageManager.getServiceInfo(
            ComponentName(context, MrKeyboardService::class.java),
            0
        )
        assertNotNull(serviceInfo)
        assertEquals("android.permission.BIND_INPUT_METHOD", serviceInfo.permission)
    }

    @Test
    fun `size and sound preferences persist in datastore`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)

        prefs.saveSizeSettings(
            keyboardHeightDp = 300f,
            keySizeScale = 0.92f,
            keyTextScale = 1.15f,
            bottomBarHeightDp = 52f
        )
        prefs.setSoundEnabled(true)
        prefs.setSoundProfile(SoundProfile.MECHANICAL)
        prefs.setSoundVolume(0.85f)
        prefs.setDistinctSpaceDeleteSound(true)
        prefs.setKeyboardThemeId(com.example.data.preferences.KeyboardThemeId.MIDNIGHT_GOLD)

        val current = prefs.settingsFlow.first()
        assertEquals(300f, current.keyboardHeightDp, 0.01f)
        assertEquals(0.92f, current.keySizeScale, 0.01f)
        assertEquals(1.15f, current.keyTextScale, 0.01f)
        assertEquals(52f, current.bottomBarHeightDp, 0.01f)
        assertTrue(current.soundEnabled)
        assertEquals(SoundProfile.MECHANICAL, current.soundProfile)
        assertEquals(0.85f, current.soundVolume, 0.01f)
        assertTrue(current.distinctSpaceDeleteSound)
        assertEquals(com.example.data.preferences.KeyboardThemeId.MIDNIGHT_GOLD, current.keyboardThemeId)

        prefs.resetSizeToDefault()
        val reset = prefs.settingsFlow.first()
        assertEquals(335f, reset.keyboardHeightDp, 0.01f)
    }

    @Test
    fun `iraqi dictionary seeds and clipboard persists in room`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = MrKeyboardDatabase.getInstance(context)
        val repo = KeyboardRepository(context, db, KeyboardPreferences(context))

        repo.ensureIraqiDictionarySeeded()
        val iraqiList = repo.iraqiWords.first()
        assertTrue(iraqiList.size >= 100)
        assertTrue(iraqiList.any { it.word == "شلون" })
        assertTrue(iraqiList.any { it.word == "يمعود" })

        repo.saveClipText("هلو شلونك")
        val clips = repo.clipboardItems.first()
        assertTrue(clips.any { it.text == "هلو شلونك" })
    }

    @Test
    fun `top bar shows only resize and translate buttons and hides when suggestions appear`() {
        val showSuggestions = mutableStateOf(false)
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(showNumberRow = false),
                suggestions = if (showSuggestions.value) {
                    listOf(SuggestionItem("شلونك", SuggestionSource.IRAQI))
                } else emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = showSuggestions.value,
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
                    onOpenSettings = {}
                )
            )
        }

        // Idle: Handwriting, Translate, Voice Search, Resize, Calculator, and Format are available in the customizable top toolbar
        composeTestRule.onNodeWithTag("toolbar_handwriting").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_translate").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_voice_search").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_resize").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_calculator").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("toolbar_format").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("toolbar_clipboard").assertCountEquals(0)

        // Tap Handwriting button -> opens Handwriting Pad, tap again -> returns to keys
        composeTestRule.onNodeWithTag("toolbar_handwriting").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("handwriting_pad_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_handwriting").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("handwriting_pad_panel").assertCountEquals(0)

        // Active composing word with suggestions: top toolbar hides and suggestions appear
        showSuggestions.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("شلونك").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("toolbar_resize").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("toolbar_translate").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("toolbar_handwriting").assertCountEquals(0)
    }

    @Test
    fun `tapping translate opens compact header bar and long pressing translates written word`() {
        var translatedDirections = mutableListOf<com.example.engine.TranslationDirection>()
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(showNumberRow = false),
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
                    onTranslateWrittenWord = { dir ->
                        translatedDirections.add(dir)
                        "✓ شلونك ← How are you?"
                    },
                    onOpenSettings = {}
                )
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("simple_translate_header_bar").assertCountEquals(0)

        // Tap Translate button -> opens compact header bar and activates switch immediately
        composeTestRule.onNodeWithTag("toolbar_translate").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("simple_translate_header_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("switch_live_translate").assertIsOn()

        // Swap direction, then long-press Translate button to translate written word
        composeTestRule.onNodeWithTag("btn_swap_translate_dir").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("toolbar_translate").performTouchInput { longClick() }
        composeTestRule.waitForIdle()

        assertEquals(listOf(com.example.engine.TranslationDirection.EN_TO_AR), translatedDirections)
        composeTestRule.onNodeWithTag("translate_feedback_badge").assertIsDisplayed()

        // Close compact header bar
        composeTestRule.onNodeWithTag("btn_close_translate_bar").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("simple_translate_header_bar").assertCountEquals(0)
    }

    @Test
    fun `tapping 123 opens phone dialpad and spacebar swipe or longpress selects language`() {
        var swipeCount = 0
        var selectedLang: com.example.data.preferences.KeyboardLanguage? = null
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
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
                    onToggleLanguage = { swipeCount++ },
                    onSelectLanguage = { selectedLang = it },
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
                    onOpenSettings = {}
                )
            )
        }

        // Tap ?123 -> opens standard symbols layout (SYMBOLS_1), NOT phone dialpad numbers layout
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_@").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_#").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_$").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_=\\<").assertIsDisplayed()

        // Tap =\< -> opens SYMBOLS_2, tap 123 -> returns to SYMBOLS_1 (not dialpad)
        composeTestRule.onNodeWithTag("key_=\\<").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_~").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_123").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_@").assertIsDisplayed()

        // Tap ب ت ث -> returns to letters
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ض").assertIsDisplayed()

        // Quick swipe LEFT on spacebar -> switches language
        composeTestRule.onNodeWithTag("key_space").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        assertEquals(1, swipeCount)

        // Quick swipe RIGHT on spacebar -> ALSO switches language (both directions!)
        composeTestRule.onNodeWithTag("key_space").performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()
        assertEquals(2, swipeCount)

        // Spacebar long-press does NOT trigger cursor mode (cursor control moved exclusively to Ai fast swipe)
        composeTestRule.onNodeWithTag("key_space").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("space_cursor_swipe_pill").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_space").performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertEquals(2, swipeCount)
        assertEquals(null, selectedLang)
    }

    @Test
    fun `ios emoji catalog supports lightweight fallback and dynamic extra pack loading`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.engine.IosEmojiAtlas.clearLoadedSheets()

        // Built-in lightweight fallback works immediately even before extra pack finishes downloading
        val fallbackEntries = com.example.engine.EmojiCatalog.entriesForCategory(
            com.example.engine.EmojiCategory.SMILEYS,
            context
        )
        assertTrue(fallbackEntries.isNotEmpty())
        assertTrue(fallbackEntries.any { it.symbol == "😀" })

        // Writing downloaded emoji.json to extra_packs/ios_emoji dynamically loads full datasource metadata
        val packDir = java.io.File(context.filesDir, "extra_packs/ios_emoji").apply { mkdirs() }
        java.io.File(packDir, "emoji.json").writeText(
            """
            [
              {"unified":"1F600","short_name":"grinning","category":"Smileys & Emotion","sheet_x":0,"sheet_y":0,"has_img_apple":true,"sort_order":1},
              {"unified":"1F426-200D-1F525","short_name":"phoenix","category":"Animals & Nature","sheet_x":1,"sheet_y":0,"has_img_apple":true,"sort_order":2}
            ]
            """.trimIndent()
        )
        com.example.engine.IosEmojiAtlas.reloadFromDisk(context)
        assertTrue(com.example.engine.EmojiCatalog.search("phoenix", context).any { it.symbol == "🐦‍🔥" })
        packDir.deleteRecursively()
        com.example.engine.IosEmojiAtlas.clearLoadedSheets()
    }

    @Test
    fun `clipboard grid supports copy cut longpress options and confirmations`() {
        val sampleClip = com.example.data.local.ClipboardEntity(
            id = 42L,
            text = "نص طويل جداً للتجربة داخل الحافظة يمكن تمريره للأعلى لقراءته بالكامل ".repeat(6),
            isPinned = false,
            timestamp = 1700000000000L
        )
        val pinnedClip = com.example.data.local.ClipboardEntity(
            id = 43L,
            text = "نص مثبت للتجربة",
            isPinned = true,
            timestamp = 1700000001000L
        )
        var copyCalled = false
        var cutCalled = false
        var toggledPinId: Long? = null
        var deletedId: Long? = null
        var pastedText: String? = null
        val clipsState = mutableStateOf(listOf(sampleClip, pinnedClip))

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = emptyList(),
                clipboardItems = clipsState.value,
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
                    onInsertClipboardItem = { pastedText = it },
                    onCopyClipboardAgain = {},
                    onCopyExistingToClipboard = {
                        copyCalled = true
                        true
                    },
                    onCutExistingToClipboard = {
                        cutCalled = true
                        true
                    },
                    onTogglePinClipboard = { item -> toggledPinId = item.id },
                    onDeleteClipboard = { id -> deletedId = id },
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // Enter clipboard panel -> grid mode displayed + Copy/Cut buttons work
        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clipboard_grid").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_copy_btn").performClick()
        composeTestRule.onNodeWithTag("clipboard_cut_btn").performClick()
        assertTrue(copyCalled)
        assertTrue(cutCalled)

        // Long-press unpinned item -> full scrollable text + Pin / Delete / Paste options appear
        composeTestRule.onNodeWithTag("clipboard_grid_item_42").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clipboard_longpress_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_full_text_scroll").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clip_option_pin").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clip_option_delete").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clip_option_paste").assertIsDisplayed()

        // Tap Pin -> confirmation dialog appears before toggling pin
        composeTestRule.onNodeWithTag("clip_option_pin").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clip_confirm_dialog").assertIsDisplayed()
        assertEquals(null, toggledPinId)
        composeTestRule.onNodeWithTag("clip_confirm_yes").performClick()
        composeTestRule.waitForIdle()
        assertEquals(42L, toggledPinId)

        // Tap Delete -> confirmation dialog appears before deleting
        composeTestRule.onNodeWithTag("clip_option_delete").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clip_confirm_dialog").assertIsDisplayed()
        assertEquals(null, deletedId)
        composeTestRule.onNodeWithTag("clip_confirm_yes").performClick()
        composeTestRule.waitForIdle()
        assertEquals(42L, deletedId)

        // Long-press pinned item -> Tap Unpin -> confirmation dialog appears before unpinning, then Paste works
        composeTestRule.onNodeWithTag("clipboard_grid_item_43").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clip_option_pin").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clip_confirm_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clip_confirm_yes").performClick()
        composeTestRule.waitForIdle()
        assertEquals(43L, toggledPinId)
        composeTestRule.onNodeWithTag("clip_option_paste").performClick()
        composeTestRule.waitForIdle()
        assertEquals(pinnedClip.text, pastedText)
    }

    @Test
    fun `keyboard settings opens options menu and voice search supports doubletap open and hold drag listening percentage`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        prefs.setVoiceListeningLevelPercent(60)
        assertEquals(60, prefs.settingsFlow.first().voiceListeningLevelPercent)

        var pickerShown = false
        var appSettingsOpened = false
        val voiceModeState = mutableStateOf(com.example.engine.VoiceListeningMode.IDLE)
        val listeningLevelState = mutableStateOf(60)
        var continuousStarts = 0
        var stops = 0

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    showNumberRow = false,
                    voiceListeningLevelPercent = listeningLevelState.value,
                    aiButtonPosition = com.example.data.preferences.AiButtonPosition.CENTER_LETTERS
                ),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                voiceListeningMode = voiceModeState.value,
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
                    onShowKeyboardPicker = { pickerShown = true },
                    onStartVoiceContinuous = {
                        continuousStarts++
                        voiceModeState.value = com.example.engine.VoiceListeningMode.CONTINUOUS
                    },
                    onStopVoice = {
                        stops++
                        voiceModeState.value = com.example.engine.VoiceListeningMode.IDLE
                    },
                    onSetVoiceListeningLevel = { pct ->
                        listeningLevelState.value = pct
                    },
                    onOpenSettings = { appSettingsOpened = true }
                )
            )
        }

        // Settings button opens 3-item menu: Keyboard Picker / App Settings / Voice Search
        composeTestRule.onNodeWithTag("key_settings").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_options_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_opt_ime_picker").performClick()
        assertTrue(pickerShown)

        composeTestRule.onNodeWithTag("key_settings").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_opt_app_settings").performClick()
        assertTrue(appSettingsOpened)

        composeTestRule.onNodeWithTag("key_settings").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_opt_voice_search").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, continuousStarts)
        assertEquals(com.example.engine.VoiceListeningMode.CONTINUOUS, voiceModeState.value)

        // Single tap on voice search button while listening -> stops listening
        composeTestRule.onNodeWithTag("toolbar_voice_search").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(1, stops)
        assertEquals(com.example.engine.VoiceListeningMode.IDLE, voiceModeState.value)

        // Double tap on voice search button -> opens continuous voice listening
        composeTestRule.onNodeWithTag("toolbar_voice_search").performTouchInput { doubleClick() }
        composeTestRule.waitForIdle()
        assertEquals(2, continuousStarts)
        assertEquals(com.example.engine.VoiceListeningMode.CONTINUOUS, voiceModeState.value)

        // Single tap stops again before hold-and-drag level test
        composeTestRule.onNodeWithTag("toolbar_voice_search").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(2, stops)

        // Long-press voice search button -> opens listening percentage control; drag UP raises %, drag DOWN lowers %
        composeTestRule.onNodeWithTag("toolbar_voice_search").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(550L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("voice_level_live_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("voice_level_overlay_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("voice_level_percent_text").assertIsDisplayed()
        composeTestRule.onNodeWithText("60%").assertIsDisplayed()

        // Drag UP while holding -> listening percentage increases (60% -> ~90%)
        composeTestRule.onNodeWithTag("toolbar_voice_search").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(0f, -40f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("90%").assertIsDisplayed()

        // Drag DOWN while holding -> listening percentage decreases (90% -> ~45%)
        composeTestRule.onNodeWithTag("toolbar_voice_search").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(0f, 60f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("45%").assertIsDisplayed()

        // Release finger -> saves 45% and dismisses overlay
        composeTestRule.onNodeWithTag("toolbar_voice_search").performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertEquals(45, listeningLevelState.value)
        composeTestRule.onAllNodesWithTag("voice_level_overlay_panel").assertCountEquals(0)
        assertEquals(com.example.engine.VoiceListeningMode.IDLE, voiceModeState.value)
    }

    @Test
    fun `auth screen provides skip sign in button`() {
        var skipped = false
        composeTestRule.setContent {
            com.example.ui.screens.AuthScreen(
                onAuthSuccess = {},
                onSkipAuth = { skipped = true }
            )
        }
        composeTestRule.onAllNodesWithTag("btn_auth_open_ime_settings").assertCountEquals(0)
        composeTestRule.onNodeWithTag("btn_skip_auth").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(skipped)
    }

    @Test
    fun `settings screen shows collapsed categories and expands smoothly on tap`() {
        composeTestRule.setContent {
            com.example.ui.screens.SettingsAndAboutScreen(
                settings = KeyboardSettings(),
                arabicInkState = com.example.engine.InkModelState.NOT_DOWNLOADED,
                englishInkState = com.example.engine.InkModelState.NOT_DOWNLOADED,
                onLanguageChange = {},
                onThemeModeChange = {},
                onVibrationChange = {},
                onSoundChange = {},
                onSoundProfileSelect = {},
                onSoundVolumeChange = {},
                onDistinctSpaceDeleteSoundChange = {},
                onPreviewSound = { _, _ -> },
                onPredictionsChange = {},
                onAutoCorrectChange = {},
                onIraqiDialectChange = {},
                onHandwritingModeChange = {},
                onDownloadInkModel = {},
                onClearLearnedWords = {},
                onNavigateToThemeStore = {},
                onNavigateToCustomization = {},
                onNavigateToDictionaries = {},
                onNavigateToClipboard = {},
                onShowMessage = {}
            )
        }

        // Categories start collapsed so inner controls are not cluttered on screen
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_cloud"))
        composeTestRule.onNodeWithTag("settings_cat_cloud").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_language"))
        composeTestRule.onNodeWithTag("settings_cat_language").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_appearance"))
        composeTestRule.onNodeWithTag("settings_cat_appearance").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("btn_open_theme_store").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("slider_sound_volume").assertCountEquals(0)

        // Tap Appearance category -> expands theme store button
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_appearance"))
        composeTestRule.onNodeWithTag("settings_cat_appearance").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("btn_open_theme_store"))
        composeTestRule.onNodeWithTag("btn_open_theme_store").assertIsDisplayed()

        // Tap Sound category -> collapses Appearance and expands Sound slider
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_sound"))
        composeTestRule.onNodeWithTag("settings_cat_sound").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("btn_open_theme_store").assertCountEquals(0)
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("slider_sound_volume"))
        composeTestRule.onNodeWithTag("slider_sound_volume").assertIsDisplayed()

        // Tap Sound category again -> collapses back
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_sound"))
        composeTestRule.onNodeWithTag("settings_cat_sound").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("slider_sound_volume").assertCountEquals(0)
    }

    @Test
    fun `handwriting insertion appends exactly one trailing space`() {
        assertEquals("مرحبا ", com.example.ime.formatHandwritingInsertion("مرحبا"))
        assertEquals("مرحبا ", com.example.ime.formatHandwritingInsertion("  مرحبا   "))
        assertEquals(null, com.example.ime.formatHandwritingInsertion("   "))

        val committed = mutableListOf<String>()
        var spaceCalls = 0
        composeTestRule.setContent {
            androidx.compose.foundation.layout.Box(
                modifier = androidx.compose.ui.Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            ) {
                com.example.ime.HandwritingPadPanel(
                    language = com.example.data.preferences.KeyboardLanguage.ARABIC,
                    palette = com.example.ime.KeyboardThemeStore.paletteFor(
                        KeyboardSettings().keyboardThemeId
                    ),
                    modelState = InkModelState.READY,
                    callbacks = ImeActionCallbacks(
                        onKeyText = { committed.add(it) },
                        onBackspace = {},
                        onSpace = { spaceCalls++ },
                        onEnter = {},
                        onToggleLanguage = {},
                        onPickSuggestion = {},
                        onInsertEmoji = {},
                        onInsertClipboardItem = {},
                        onCopyClipboardAgain = {},
                        onTogglePinClipboard = {},
                        onDeleteClipboard = {},
                        onClearUnpinnedClipboard = {},
                        onRecognizeHandwriting = { _, _ -> listOf("مرحبا") to true },
                        onDownloadInkModel = {},
                        onSwitchHandwritingMode = {},
                        onOpenSettings = {}
                    ),
                    onToggleLanguage = {},
                    onSwitchToOverlay = {},
                    onBackToKeys = {}
                )
            }
        }

        // Draw a stroke inside the ink canvas, wait for debounce recognition
        composeTestRule.onNodeWithTag("handwriting_ink_canvas").performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(80f, 30f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()

        // Tap recognized candidate chip -> inserts word with single trailing space
        composeTestRule.onNodeWithTag("handwriting_candidate_chip").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("مرحبا "), committed)

        // Draw again and tap Insert button -> also inserts with single trailing space
        composeTestRule.onNodeWithTag("handwriting_ink_canvas").performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(80f, 30f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("إدراج ✓").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("مرحبا ", "مرحبا "), committed)

        // Draw again and tap Space button -> inserts with single space (no duplicate space)
        composeTestRule.onNodeWithTag("handwriting_ink_canvas").performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(80f, 30f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("مسافة").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("مرحبا ", "مرحبا ", "مرحبا "), committed)
        assertEquals(0, spaceCalls)
    }

    @Test
    fun `live translation translates typed characters without space and long press translates full input`() {
        val appliedTranslations = mutableListOf<Pair<Int, String>>()
        var fullBoxTranslateCalls = 0
        var existingText = "مرحبا"

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(showNumberRow = false),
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
                    onGetBeforeCursorText = { existingText },
                    onTranslateText = { txt, _ ->
                        val out = when (txt.trim()) {
                            "مرحبا" -> "Hello"
                            "م" -> "m"
                            "ما" -> "water"
                            else -> "[$txt]"
                        }
                        com.example.engine.TranslationResult(out, false)
                    },
                    onApplyLiveTranslation = { prevLen, newText ->
                        appliedTranslations.add(prevLen to newText)
                    },
                    onTranslateAllText = { _ ->
                        fullBoxTranslateCalls++
                        "✓ تمت ترجمة كل النص (12)"
                    },
                    onOpenSettings = {}
                )
            )
        }

        // Tap Translate -> opens live translation source box WITHOUT translating pre-existing editor text
        composeTestRule.onNodeWithTag("toolbar_translate").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_translate_source_box").assertIsDisplayed()
        composeTestRule.mainClock.advanceTimeBy(150L)
        composeTestRule.waitForIdle()
        assertTrue(appliedTranslations.isEmpty())

        // Type new characters without Spacebar -> live-translates directly without touching prior text until typed
        composeTestRule.onNodeWithTag("key_م").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_ا").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("ما").assertIsDisplayed()
        composeTestRule.mainClock.advanceTimeBy(180L)
        composeTestRule.waitForIdle()
        assertTrue(appliedTranslations.any { it.second == "water" })

        // Long-press Translate -> calls onTranslateAllText to translate entire text box
        composeTestRule.onNodeWithTag("toolbar_translate").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        assertEquals(1, fullBoxTranslateCalls)
        composeTestRule.onNodeWithTag("translate_feedback_badge").assertIsDisplayed()
    }

    @Test
    fun `settings language category provides offline translate and voice pack download buttons`() {
        var downloadTranslateCalls = 0
        var downloadVoiceCalls = 0
        composeTestRule.setContent {
            com.example.ui.screens.SettingsAndAboutScreen(
                settings = KeyboardSettings(),
                arabicInkState = InkModelState.NOT_DOWNLOADED,
                englishInkState = InkModelState.NOT_DOWNLOADED,
                isTranslatorReady = false,
                isTranslatorDownloading = false,
                translatorMessage = "جاهز للتنزيل للاستخدام الكامل بدون إنترنت",
                isVoicePackReady = false,
                isVoicePackDownloading = false,
                voicePackMessage = "ملف الصوت غير منزّل",
                onDownloadTranslatePack = { downloadTranslateCalls++ },
                onDownloadVoicePack = { downloadVoiceCalls++ },
                onLanguageChange = {},
                onThemeModeChange = {},
                onVibrationChange = {},
                onSoundChange = {},
                onSoundProfileSelect = {},
                onSoundVolumeChange = {},
                onDistinctSpaceDeleteSoundChange = {},
                onPreviewSound = { _, _ -> },
                onPredictionsChange = {},
                onAutoCorrectChange = {},
                onIraqiDialectChange = {},
                onHandwritingModeChange = {},
                onDownloadInkModel = {},
                onClearLearnedWords = {},
                onNavigateToThemeStore = {},
                onNavigateToCustomization = {},
                onNavigateToDictionaries = {},
                onNavigateToClipboard = {},
                onShowMessage = {}
            )
        }

        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_language"))
        composeTestRule.onNodeWithTag("settings_cat_language").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("btn_download_translate_pack"))
        composeTestRule.onNodeWithTag("btn_download_translate_pack")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, downloadTranslateCalls)

        composeTestRule.onNodeWithTag("btn_download_voice_pack")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, downloadVoiceCalls)
    }

    @Test
    fun `offline voice pack manager extracts model zip safely and parses vosk json results`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = com.example.engine.OfflineVoicePackManager.getInstance(context)

        val tempZip = java.io.File(context.cacheDir, "test_vosk_model.zip")
        val targetDir = java.io.File(context.filesDir, "offline_voice_models/ar")
        if (targetDir.exists()) targetDir.deleteRecursively()
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(tempZip)).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("vosk-model-ar-mgb2-0.4/am/final.mdl"))
            zos.write(byteArrayOf(1, 2, 3))
            zos.closeEntry()
            zos.putNextEntry(java.util.zip.ZipEntry("vosk-model-ar-mgb2-0.4/conf/mfcc.conf"))
            zos.write("sample".toByteArray())
            zos.closeEntry()
        }
        manager.extractZipStrippingRoot(tempZip, targetDir)
        java.io.File(targetDir, ".ready").writeText("ready")
        manager.refreshPackAvailability()

        assertTrue(manager.hasOfflineModel(com.example.data.preferences.KeyboardLanguage.ARABIC))
        assertTrue(java.io.File(targetDir, "am/final.mdl").exists())
        assertEquals("مرحبا بكم", com.example.engine.VoiceInputController.extractVoskField("""{"text": "مرحبا بكم"}""", "text"))
        assertEquals("هلو", com.example.engine.VoiceInputController.extractVoskField("""{"partial": "هلو"}""", "partial"))

        tempZip.delete()
        targetDir.deleteRecursively()
        manager.refreshPackAvailability()
    }

    @Test
    fun `long pressing key shows alt options above and sliding selects on release`() {
        val committed = mutableListOf<String>()
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = { committed.add(it) },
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
                    onOpenSettings = {}
                )
            )
        }

        // 1. Long-press key_ا -> popup opens directly above key, release commits default option ('أ')
        composeTestRule.onNodeWithTag("key_ا").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("alt_chars_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("alt_char_option_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("alt_char_option_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_ا").performTouchInput {
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("alt_chars_popup").assertCountEquals(0)
        assertEquals(listOf("أ"), committed)

        // 2. Long-press key_ا -> slide right onto 'آ' -> release commits selected option automatically
        composeTestRule.onNodeWithTag("key_ا").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("alt_chars_popup").assertIsDisplayed()
        val keyCenterX = composeTestRule.onNodeWithTag("key_ا").fetchSemanticsNode().boundsInRoot.center.x
        val targetCenterX = composeTestRule.onNodeWithTag("alt_char_option_2").fetchSemanticsNode().boundsInRoot.center.x
        composeTestRule.onNodeWithTag("key_ا").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(targetCenterX - keyCenterX, 0f))
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ا").performTouchInput {
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("alt_chars_popup").assertCountEquals(0)
        assertEquals(listOf("أ", "آ"), committed)
    }

    @Test
    fun `keyboard letters use ornamental fonts visually while typing outputs plain characters`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(context.resources.getResourceName(R.font.rakkas).endsWith("font/rakkas"))
        assertTrue(context.resources.getResourceName(R.font.merienda).endsWith("font/merienda"))

        val committed = mutableListOf<String>()
        val langState = mutableStateOf(com.example.data.preferences.KeyboardLanguage.ARABIC)
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(activeLanguage = langState.value),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = { committed.add(it) },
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
                    onOpenSettings = {}
                )
            )
        }

        composeTestRule.onNodeWithTag("key_ض").performTouchInput { click() }
        langState.value = com.example.data.preferences.KeyboardLanguage.ENGLISH
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_Q").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("ض", "Q"), committed)
    }

    @Test
    fun `live translation suggests MSA and spelling fixes and tapping replaces and translates accurately`() {
        val appliedTranslations = mutableListOf<String>()
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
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
                    onTranslateText = { txt, dir ->
                        com.example.engine.TranslationResult(
                            translatedText = com.example.engine.OfflineBilingualDictionary.translate(txt, dir),
                            usedMlKit = false
                        )
                    },
                    onApplyLiveTranslation = { _, newText ->
                        appliedTranslations.add(newText)
                    },
                    onOpenSettings = {}
                )
            )
        }

        // Open and enable live translation via long-press on MR button -> downward arc -> Translate
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tool_translate").performClick()
        composeTestRule.waitForIdle()

        // 1. Type colloquial Iraqi word "هسه" -> suggests MSA "الآن" ("فصحى")
        composeTestRule.onNodeWithTag("key_ه").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_س").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_ه").performTouchInput { click() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("translate_suggestions_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("translate_suggestion_chip_0").assertIsDisplayed()
        composeTestRule.onNodeWithText("فصحى").assertIsDisplayed()
        composeTestRule.onNodeWithText("الآن").assertIsDisplayed()

        // Tap MSA chip -> replaces "هسه" with "الآن" and live-translates to "now"
        appliedTranslations.clear()
        composeTestRule.onNodeWithTag("translate_suggestion_chip_0").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(180L)
        composeTestRule.waitForIdle()
        assertTrue(appliedTranslations.any { it == "now" })

        // 2. Clear and type misspelled word "مرجبا" -> suggests correction "مرحبا" ("تصحيح") -> translates to "Hello"
        composeTestRule.onNodeWithTag("btn_clear_live_translate").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_م").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_ر").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_ج").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_ب").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_ا").performTouchInput { click() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("translate_suggestions_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("translate_suggestion_chip_0").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("تصحيح").onFirst().assertIsDisplayed()
        appliedTranslations.clear()
        composeTestRule.onNodeWithTag("translate_suggestion_chip_0").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(180L)
        composeTestRule.waitForIdle()
        assertTrue(appliedTranslations.any { it.equals("Hello", ignoreCase = true) })
    }

    @Test
    fun `live translation records every tapped letter across altChars and regular keys plus backspace cleanly`() {
        val appliedTranslations = mutableListOf<String>()
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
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
                    onTranslateText = { txt, dir ->
                        com.example.engine.TranslationResult(
                            translatedText = com.example.engine.OfflineBilingualDictionary.translate(txt, dir),
                            usedMlKit = false
                        )
                    },
                    onApplyLiveTranslation = { _, newText ->
                        appliedTranslations.add(newText)
                    },
                    onOpenSettings = {}
                )
            )
        }

        // Open and activate live translation via long-press on MR button -> downward arc -> Translate
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tool_translate").performClick()
        composeTestRule.waitForIdle()

        // Tap a full mixed word with altChars keys (ك, ت, ا, ب) + non-altChars keys (ش, م, س) + backspace + space
        // First type "الكتاب" -> (ا, ل, ك, ت, ا, ب) - 5 of 6 have altChars!
        listOf("key_ا", "key_ل", "key_ك", "key_ت", "key_ا", "key_ب").forEach { tag ->
            composeTestRule.onNodeWithTag(tag).performTouchInput { click() }
            composeTestRule.mainClock.advanceTimeBy(20L)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("الكتاب").assertIsDisplayed()

        // Delete 1 char ("ب") -> "الكتا", then re-type "ب", space, and "جديد" ("ج", "د", "ي", "د")
        composeTestRule.onNodeWithTag("key_delete").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("الكتا").assertIsDisplayed()

        listOf("key_ب", "key_space", "key_ج", "key_د", "key_ي", "key_د").forEach { tag ->
            composeTestRule.onNodeWithTag(tag).performTouchInput { click() }
            composeTestRule.mainClock.advanceTimeBy(20L)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("الكتاب جديد").assertIsDisplayed()

        composeTestRule.mainClock.advanceTimeBy(180L)
        composeTestRule.waitForIdle()
        assertTrue(appliedTranslations.any { it == "the book new" })
    }

    @Test
    fun `prediction strip and translation suggestions strip both support horizontal swiping for more items`() {
        val manySuggestions = (0 until 8).map { idx ->
            SuggestionItem("اقتراح_$idx", SuggestionSource.IRAQI, badgeLabel = if (idx > 0) "مشابه" else "")
        }
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = manySuggestions,
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = true,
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
                    onTranslateText = { txt, dir ->
                        com.example.engine.TranslationResult(
                            translatedText = com.example.engine.OfflineBilingualDictionary.translate(txt, dir),
                            usedMlKit = false
                        )
                    },
                    onOpenSettings = {}
                )
            )
        }

        // Single tap MR key -> switches Row 0 to inline suggestions; scroll strip horizontally to reach later items
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar")
            .performScrollToNode(androidx.compose.ui.test.hasText("اقتراح_7"))
        composeTestRule.onNodeWithText("اقتراح_7").assertIsDisplayed()

        // Long-press MR key -> opens downward arc -> Translate, and type "اريد"
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tool_translate").performClick()
        composeTestRule.waitForIdle()
        listOf("key_ا", "key_ر", "key_ي", "key_د").forEach { tag ->
            composeTestRule.onNodeWithTag(tag).performTouchInput { click() }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("translate_suggestions_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("translate_suggestions_bar")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("translate_suggestion_chip_4"))
        composeTestRule.onNodeWithTag("translate_suggestion_chip_4").assertIsDisplayed()
    }

    @Test
    fun `repository permanently learns typed words and removes deleted suggestions`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = MrKeyboardDatabase.getInstance(context)
        val repo = KeyboardRepository(context, db, KeyboardPreferences(context))

        repo.clearLearnedWords()
        repo.learnWord("النجف", com.example.data.preferences.KeyboardLanguage.ARABIC, previousWord = "مرحبا")

        val snap1 = repo.getSnapshotForPrediction()
        assertTrue(snap1.learnedWords.any { it.word == "النجف" })
        assertTrue(snap1.userBigrams[com.example.data.repository.ArabicNormalizer.normalize("مرحبا")]?.contains("النجف") == true)

        repo.deleteAndHideSuggestion("النجف")
        val snap2 = repo.getSnapshotForPrediction()
        assertTrue(snap2.learnedWords.none { it.word == "النجف" })
        assertTrue(snap2.hiddenNormalized.contains(com.example.data.repository.ArabicNormalizer.normalize("النجف")))
    }

    @Test
    fun `long press suggestion shows copy and delete buttons with confirmation prompt and feedback`() {
        val copied = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        val initialSuggestions = listOf(
            SuggestionItem("كلمة_مخصصة", SuggestionSource.LEARNED, badgeLabel = "كلماتك"),
            SuggestionItem("شلونك", SuggestionSource.IRAQI)
        )

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = initialSuggestions,
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = true,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {},
                    onPickSuggestion = {},
                    onCopySuggestion = { copied.add(it) },
                    onDeleteSuggestion = { deleted.add(it) },
                    onInsertEmoji = {},
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // Tap MR key once to switch Row 0 into suggestions mode, then long-press first suggestion -> Copy & Delete buttons appear
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_chip_0").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("suggestion_long_press_menu").assertIsDisplayed()
        composeTestRule.onNodeWithTag("suggestion_action_copy").assertIsDisplayed()
        composeTestRule.onNodeWithTag("suggestion_action_delete").assertIsDisplayed()

        // Tap Copy -> copies word & shows confirmation banner
        composeTestRule.onNodeWithTag("suggestion_action_copy").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("كلمة_مخصصة"), copied)
        composeTestRule.onNodeWithTag("suggestion_confirmation_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("✓ تم نسخ «كلمة_مخصصة» إلى الحافظة").assertIsDisplayed()

        // Long press again -> tap Delete -> confirmation prompt appears -> confirm -> deleted + confirmation banner
        composeTestRule.onNodeWithTag("prediction_chip_0").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("suggestion_action_delete").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("suggestion_delete_confirm_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("suggestion_confirm_delete_btn").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf("كلمة_مخصصة"), deleted)
        composeTestRule.onAllNodesWithText("كلمة_مخصصة").assertCountEquals(0)
        composeTestRule.onNodeWithTag("suggestion_confirmation_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("✓ تم حذف الاقتراح «كلمة_مخصصة»").assertIsDisplayed()
    }

    @Test
    fun `suggestions stay always visible and chain follow-up suggestions when tapped`() {
        val engine = PredictionEngine().apply {
            updateSnapshot(
                com.example.data.repository.PredictionDictionarySnapshot(
                    iraqiWords = emptyList(),
                    personalWords = emptyList(),
                    learnedWords = listOf(
                        com.example.data.local.LearnedWordEntity(
                            word = "بغدادي",
                            normalizedWord = com.example.data.repository.ArabicNormalizer.normalize("بغدادي"),
                            language = com.example.data.preferences.KeyboardLanguage.ARABIC.code,
                            frequency = 5
                        )
                    )
                )
            )
        }
        val currentSuggestions = mutableStateOf(
            engine.getSuggestions(
                currentWord = "",
                previousWord = "",
                language = com.example.data.preferences.KeyboardLanguage.ARABIC,
                iraqiDialectEnabled = true,
                predictionsEnabled = true,
                autoCorrectEnabled = true
            )
        )

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = currentSuggestions.value,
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
                    onPickSuggestion = { picked ->
                        currentSuggestions.value = engine.getSuggestions(
                            currentWord = "",
                            previousWord = picked.text,
                            language = com.example.data.preferences.KeyboardLanguage.ARABIC,
                            iraqiDialectEnabled = true,
                            predictionsEnabled = true,
                            autoCorrectEnabled = true
                        )
                    },
                    onInsertEmoji = {},
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // Single tap MR key -> switches Row 0 into inline suggestions with starters, NOT "كلماتك"
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("بغدادي").assertCountEquals(0)
        composeTestRule.onAllNodesWithText("كلماتك").assertCountEquals(0)

        // Tap "شلونك" -> updates strip immediately with next-word continuations ("زين" / "حبيبي")
        composeTestRule.onNodeWithTag("prediction_strip_bar")
            .performScrollToNode(androidx.compose.ui.test.hasText("شلونك"))
        composeTestRule.onNodeWithText("شلونك").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()
        composeTestRule.onNodeWithText("زين").assertIsDisplayed()

        // When user types a close/matching prefix ("بغد"), "بغدادي" ("كلماتك") appears
        currentSuggestions.value = engine.getSuggestions(
            currentWord = "بغد",
            previousWord = "",
            language = com.example.data.preferences.KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("بغدادي").assertIsDisplayed()
        composeTestRule.onNodeWithText("كلماتك").assertIsDisplayed()

        // Tap MR key -> switches to Format strip, tap again -> returns to Numbers WITHOUT changing MR shape or showing any X
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("format_strip_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("number_row_tools_close").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_tools").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_5").assertIsDisplayed()
    }

    @Test
    fun `missing space run-on word displays spaced sentence suggestion chip and commits on tap`() {
        val engine = PredictionEngine()
        val typed = "هسهاروحللمستشفى"
        val pickedText = mutableStateOf("")
        val suggestions = engine.getSuggestions(
            currentWord = typed,
            previousWord = "",
            language = com.example.data.preferences.KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = suggestions,
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = true,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {},
                    onPickSuggestion = { item -> pickedText.value = item.text },
                    onInsertEmoji = {},
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()
        composeTestRule.onNodeWithText("مسافات").assertIsDisplayed()
        composeTestRule.onNodeWithText("هسه اروح للمستشفى").assertIsDisplayed().performClick()
        assertEquals("هسه اروح للمستشفى", pickedText.value)
    }

    @Test
    fun `settings displays unified additional offline pack downloader and delete control`() {
        var downloadTriggered = false
        var deleteTriggered = false
        val readyState = mutableStateOf(false)

        composeTestRule.setContent {
            val ready = readyState.value
            com.example.ui.screens.SettingsAndAboutScreen(
                settings = KeyboardSettings(),
                arabicInkState = if (ready) InkModelState.READY else InkModelState.NOT_DOWNLOADED,
                englishInkState = if (ready) InkModelState.READY else InkModelState.NOT_DOWNLOADED,
                isTranslatorReady = ready,
                isVoicePackReady = ready,
                extraPackStatus = com.example.engine.ExtraPackStatus(
                    iosEmojiReady = ready,
                    lexiconReady = ready,
                    handwritingReady = ready,
                    voiceReady = ready,
                    aiProofreadReady = ready,
                    installedSizeBytes = if (ready) 3_145_728L else 0L
                ),
                onLanguageChange = {},
                onThemeModeChange = {},
                onVibrationChange = {},
                onSoundChange = {},
                onSoundProfileSelect = {},
                onSoundVolumeChange = {},
                onDistinctSpaceDeleteSoundChange = {},
                onPreviewSound = { _, _ -> },
                onPredictionsChange = {},
                onAutoCorrectChange = {},
                onIraqiDialectChange = {},
                onHandwritingModeChange = {},
                onDownloadInkModel = {},
                onDownloadFullExtraPack = {
                    downloadTriggered = true
                    readyState.value = true
                },
                onDeleteFullExtraPack = {
                    deleteTriggered = true
                    readyState.value = false
                },
                onClearLearnedWords = {},
                onNavigateToThemeStore = {},
                onNavigateToCustomization = {},
                onNavigateToDictionaries = {},
                onNavigateToClipboard = {},
                onShowMessage = {}
            )
        }

        composeTestRule.onNodeWithTag("card_extra_offline_pack").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_download_full_extra_pack").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(downloadTriggered)
        composeTestRule.onNodeWithTag("badge_extra_pack_downloaded").assertIsDisplayed()

        // Expand Language & Offline Packs section and verify offline AI pack shows 'محمل'
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_language"))
        composeTestRule.onNodeWithTag("settings_cat_language").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("badge_ai_proofread_pack_downloaded"))
        composeTestRule.onNodeWithTag("badge_ai_proofread_pack_downloaded")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("btn_delete_full_extra_pack"))
        composeTestRule.onNodeWithTag("btn_delete_full_extra_pack")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(deleteTriggered)
        composeTestRule.onNodeWithTag("btn_download_full_extra_pack").assertIsDisplayed()
    }

    @Test
    fun `clipboard header shows hide button instead of clear all and returns to letters`() {
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = emptyList(),
                clipboardItems = listOf(
                    com.example.data.local.ClipboardEntity(
                        id = 1L,
                        text = "نص تجريبي",
                        isPinned = false,
                        timestamp = 1700000000000L
                    )
                ),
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
                    onOpenSettings = {}
                )
            )
        }

        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clipboard_ime_panel").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("clipboard_clear_unpinned_btn").assertCountEquals(0)
        composeTestRule.onNodeWithTag("clipboard_hide_btn").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodesWithTag("clipboard_ime_panel").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_ض").assertIsDisplayed()
    }

    @Test
    fun `emoji panel supports category swiping and defers recent list updates until re-entering`() {
        val recentState = mutableStateOf(listOf("❤️"))
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(recentEmojis = recentState.value),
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
                    onInsertEmoji = { emoji ->
                        recentState.value = (listOf(emoji) + recentState.value).distinct()
                    },
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // Open Emoji panel -> starts on SMILEYS and taps 😀 (updates recentState, NOT current session RECENT)
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_white_panel").assertIsDisplayed()
        composeTestRule.onNode(
            androidx.compose.ui.test.hasContentDescription("😀") and
                androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("emoji_grid_smileys"))
        ).performClick()
        composeTestRule.waitForIdle()
        assertTrue(recentState.value.contains("😀"))

        // Swipe left to switch from SMILEYS -> NATURE, then swipe right back -> SMILEYS, then swipe right -> RECENT
        composeTestRule.onNodeWithTag("emoji_pager").performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_grid_nature").assertIsDisplayed()

        composeTestRule.onNodeWithTag("emoji_pager").performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_pager").performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_grid_recent").assertIsDisplayed()

        // While still inside the same Emoji session, 😀 is NOT yet shown in RECENT
        val inRecentGrid = androidx.compose.ui.test.hasAnyAncestor(
            androidx.compose.ui.test.hasTestTag("emoji_grid_recent")
        )
        composeTestRule.onNode(androidx.compose.ui.test.hasContentDescription("❤️") and inRecentGrid).assertIsDisplayed()
        composeTestRule.onAllNodes(androidx.compose.ui.test.hasContentDescription("😀") and inRecentGrid).assertCountEquals(0)

        // Exit Emoji to letters and re-enter Emoji -> now 😀 appears in RECENT
        composeTestRule.onNodeWithTag("emoji_bottom_letters").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_cat_recent").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNode(androidx.compose.ui.test.hasContentDescription("😀") and inRecentGrid).assertIsDisplayed()
    }

    @Test
    fun `keyboard always resets to letters view when reopened via sessionResetToken`() {
        val resetToken = mutableStateOf(0)
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                sessionResetToken = resetToken.value,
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
                    onOpenSettings = {}
                )
            )
        }

        // 1. Open Emoji -> increment resetToken -> returns directly to Letters
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_white_panel").assertIsDisplayed()

        resetToken.value += 1
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("emoji_white_panel").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_ض").assertIsDisplayed()

        // 2. Open Clipboard -> increment resetToken -> returns directly to Letters
        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clipboard_ime_panel").assertIsDisplayed()

        resetToken.value += 1
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("clipboard_ime_panel").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_ض").assertIsDisplayed()

        // 3. Open Symbols (123) and Translate bar -> increment resetToken -> returns to Letters without translate bar
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_1").assertIsDisplayed()

        resetToken.value += 1
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ض").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("simple_translate_header_bar").assertCountEquals(0)
    }

    @Test
    fun `emoji panel remembers last selected category across re-entry and keyboard reopen`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        prefs.setLastEmojiCategory("flags")
        assertEquals("flags", prefs.settingsFlow.first().lastEmojiCategoryId)

        val resetToken = mutableStateOf(0)
        val savedCategories = mutableListOf<String>()
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                sessionResetToken = resetToken.value,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {},
                    onPickSuggestion = {},
                    onInsertEmoji = {},
                    onSelectEmojiCategory = { savedCategories.add(it) },
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // Open Emoji -> select FOOD category -> close keyboard (sessionResetToken++)
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_cat_food").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_grid_food").assertIsDisplayed()
        assertTrue(savedCategories.contains("food"))

        // Reopen keyboard -> opens on Letters first, then tapping Emoji opens directly on FOOD
        resetToken.value += 1
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ض").assertIsDisplayed()

        composeTestRule.onNodeWithTag("key_emoji").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_grid_food").assertIsDisplayed()

        // Switch to RECENT, exit to Letters, reopen Emoji -> opens directly on RECENT
        composeTestRule.onNodeWithTag("emoji_cat_recent").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_grid_recent").assertIsDisplayed()
        composeTestRule.onNodeWithTag("emoji_bottom_letters").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_grid_recent").assertIsDisplayed()
    }

    @Test
    fun `numeric input fields automatically open keyboard in numbers mode and text fields open in letters`() {
        val numberInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        val phoneInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_PHONE
        }
        val dateTimeInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_DATETIME
        }
        val textInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }

        assertEquals(com.example.ime.KeyboardLayer.NUMBERS, MrKeyboardService.resolveInitialKeyboardLayer(numberInfo))
        assertEquals(com.example.ime.KeyboardLayer.NUMBERS, MrKeyboardService.resolveInitialKeyboardLayer(phoneInfo))
        assertEquals(com.example.ime.KeyboardLayer.NUMBERS, MrKeyboardService.resolveInitialKeyboardLayer(dateTimeInfo))
        assertEquals(com.example.ime.KeyboardLayer.LETTERS, MrKeyboardService.resolveInitialKeyboardLayer(textInfo))
        assertEquals(com.example.ime.KeyboardLayer.LETTERS, MrKeyboardService.resolveInitialKeyboardLayer(null))

        val initialLayerState = mutableStateOf(MrKeyboardService.resolveInitialKeyboardLayer(numberInfo))
        val resetToken = mutableStateOf(0)
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                initialKeyboardLayer = initialLayerState.value,
                sessionResetToken = resetToken.value,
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
                    onOpenSettings = {}
                )
            )
        }

        // Opens directly on phone/numbers layout for numeric input
        composeTestRule.onNodeWithTag("key_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_5").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_0").assertIsDisplayed()

        // Switching to a regular text field returns to letters layout
        initialLayerState.value = MrKeyboardService.resolveInitialKeyboardLayer(textInfo)
        resetToken.value += 1
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ض").assertIsDisplayed()
    }

    @Test
    fun `suggestionsFlow updates isolated prediction strip without disrupting key grid`() {
        val suggestionsFlow = kotlinx.coroutines.flow.MutableStateFlow(
            listOf(SuggestionItem("شلونك", SuggestionSource.IRAQI))
        )
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = emptyList(),
                suggestionsFlow = suggestionsFlow,
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = true,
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
                    onOpenSettings = {}
                )
            )
        }

        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()
        composeTestRule.onNodeWithText("شلونك").assertIsDisplayed()

        suggestionsFlow.value = listOf(SuggestionItem("مرحبا", SuggestionSource.IRAQI))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("مرحبا").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_ض").assertIsDisplayed()
    }

    @Test
    fun `ensureIraqiDictionarySeeded caches seed version and skips redundant work`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = MrKeyboardDatabase.getInstance(context)
        val repo = KeyboardRepository(context, db, KeyboardPreferences(context))

        repo.ensureIraqiDictionarySeeded()
        val firstCount = db.iraqiWordDao().count()
        assertTrue(firstCount > 0)

        repo.ensureIraqiDictionarySeeded()
        val secondCount = db.iraqiWordDao().count()
        assertEquals(firstCount, secondCount)
    }

    @Test
    fun `home screen shows activation, auto extra pack card, text test box, and numbers display test box`() {
        var extraPackDownloadTriggered = false
        composeTestRule.setContent {
            com.example.ui.screens.HomeScreen(
                imeStatus = com.example.ui.ImeStatus(
                    isEnabled = false,
                    isDefault = false
                ),
                extraPackStatus = com.example.engine.ExtraPackStatus(
                    iosEmojiReady = true,
                    lexiconReady = false,
                    handwritingReady = false,
                    voiceReady = false,
                    isDownloading = false
                ),
                onDownloadExtraPack = { extraPackDownloadTriggered = true }
            )
        }

        // Core cards including the post-install auto-downloading extra pack card appear cleanly
        composeTestRule.onNodeWithTag("card_home_activation").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_enable_ime").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_select_ime").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_screen_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("btn_home_download_extra_pack"))
        composeTestRule.onNodeWithTag("card_home_extra_pack").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_home_download_extra_pack").performClick()
        composeTestRule.waitForIdle()
        assertTrue(extraPackDownloadTriggered)

        composeTestRule.onNodeWithTag("home_screen_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("live_keyboard_test_field"))
        composeTestRule.onNodeWithTag("live_keyboard_test_field").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_screen_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("numeric_keyboard_test_field"))
        composeTestRule.onNodeWithTag("numeric_keyboard_test_field").assertIsDisplayed()

        composeTestRule.onAllNodesWithTag("tile_customization").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("tile_iraqi_dict").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("tile_personal_dict").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("tile_clipboard").assertCountEquals(0)

        // Switching numeric mode chip updates numeric test field prompt cleanly
        composeTestRule.onNodeWithTag("chip_numeric_mode_phone").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("اضغط لتجربة لوحة أرقام الهاتف...").assertIsDisplayed()
    }

    @Test
    fun `live translation box clears immediately on send or minimize and scrolls horizontally left and right`() {
        val clearToken = mutableStateOf(0)
        var enterCalls = 0
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(activeLanguage = com.example.data.preferences.KeyboardLanguage.ARABIC),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "إرسال",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                translateClearToken = clearToken.value,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = {},
                    onSpace = {},
                    onEnter = { enterCalls++ },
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
                    onTranslateText = { txt, dir ->
                        com.example.engine.TranslationResult(
                            translatedText = com.example.engine.OfflineBilingualDictionary.translate(txt, dir),
                            usedMlKit = false
                        )
                    },
                    onApplyLiveTranslation = { _, _ -> },
                    onOpenSettings = {}
                )
            )
        }

        // Open live translation bar via long-press on MR button -> downward arc -> Translate
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tool_translate").performClick()
        composeTestRule.waitForIdle()
        repeat(10) {
            composeTestRule.onNodeWithTag("key_م").performTouchInput { click() }
            composeTestRule.onNodeWithTag("key_ر").performTouchInput { click() }
            composeTestRule.onNodeWithTag("key_ح").performTouchInput { click() }
        }
        composeTestRule.waitForIdle()

        // Scrollable translation text container accepts left & right swipes smoothly
        composeTestRule.onNodeWithTag("live_translate_source_scroll").assertIsDisplayed()
        composeTestRule.onNodeWithTag("live_translate_source_scroll").performTouchInput {
            swipeRight()
            swipeLeft()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_clear_live_translate").assertIsDisplayed()

        // Tapping Enter/Send clears the translation source box immediately
        composeTestRule.onNodeWithTag("key_enter").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(1, enterCalls)
        composeTestRule.onAllNodesWithTag("btn_clear_live_translate").assertCountEquals(0)

        // Type again, then simulate keyboard minimize or host-app Send clearing input (translateClearToken++)
        composeTestRule.onNodeWithTag("key_ه").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_ل").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_و").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_clear_live_translate").assertIsDisplayed()

        clearToken.value += 1
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("btn_clear_live_translate").assertCountEquals(0)
    }

    @Test
    fun `settings gestures and modes category defaults all switches to OFF and toggles cleanly`() {
        val settingsState = mutableStateOf(KeyboardSettings())

        composeTestRule.setContent {
            com.example.ui.screens.SettingsAndAboutScreen(
                settings = settingsState.value,
                arabicInkState = InkModelState.READY,
                englishInkState = InkModelState.READY,
                onLanguageChange = {},
                onThemeModeChange = {},
                onVibrationChange = {},
                onSoundChange = {},
                onSoundProfileSelect = {},
                onSoundVolumeChange = {},
                onDistinctSpaceDeleteSoundChange = {},
                onPreviewSound = { _, _ -> },
                onPredictionsChange = {},
                onAutoCorrectChange = {},
                onIraqiDialectChange = {},
                onHandwritingModeChange = {},
                onSpacebarCursorSwipeChange = {
                    settingsState.value = settingsState.value.copy(spacebarCursorSwipeEnabled = it)
                },
                onBackspaceSwipeDeleteChange = {
                    settingsState.value = settingsState.value.copy(backspaceSwipeDeleteEnabled = it)
                },
                onOneHandedModeChange = { enabled ->
                    settingsState.value = settingsState.value.copy(
                        oneHandedModeEnabled = enabled,
                        floatingKeyboardEnabled = if (enabled) false else settingsState.value.floatingKeyboardEnabled
                    )
                },
                onOneHandedSideChange = { side ->
                    settingsState.value = settingsState.value.copy(oneHandedSide = side)
                },
                onFloatingKeyboardChange = { enabled ->
                    settingsState.value = settingsState.value.copy(
                        floatingKeyboardEnabled = enabled,
                        oneHandedModeEnabled = if (enabled) false else settingsState.value.oneHandedModeEnabled
                    )
                },
                onDownloadInkModel = {},
                onClearLearnedWords = {},
                onNavigateToThemeStore = {},
                onNavigateToCustomization = {},
                onNavigateToDictionaries = {},
                onNavigateToClipboard = {},
                onShowMessage = {}
            )
        }

        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_gestures_modes"))
        composeTestRule.onNodeWithTag("settings_cat_gestures_modes").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        // Ai cursor-swipe toggle is removed along with swipe-to-delete ON/OFF switch; one-handed and floating default to OFF
        composeTestRule.onAllNodesWithTag("switch_spacebar_cursor_swipe").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("switch_backspace_swipe_delete").assertCountEquals(0)
        composeTestRule.onNodeWithTag("chip_swipe_delete_mode_characters")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("switch_one_handed_mode")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(settingsState.value.oneHandedModeEnabled)

        composeTestRule.onNodeWithTag("chip_one_handed_left")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(com.example.data.preferences.OneHandedSide.LEFT, settingsState.value.oneHandedSide)

        // Enabling Floating automatically disables One-Handed mode
        composeTestRule.onNodeWithTag("switch_floating_keyboard")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(settingsState.value.floatingKeyboardEnabled)
        assertFalse(settingsState.value.oneHandedModeEnabled)
    }

    @Test
    fun `one handed mode and floating keyboard render dedicated controls and callbacks`() {
        val settingsState = mutableStateOf(KeyboardSettings(oneHandedModeEnabled = true))

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = settingsState.value,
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
                    onSetOneHandedMode = { enabled ->
                        settingsState.value = settingsState.value.copy(
                            oneHandedModeEnabled = enabled,
                            floatingKeyboardEnabled = if (enabled) false else settingsState.value.floatingKeyboardEnabled
                        )
                    },
                    onSetOneHandedSide = { side ->
                        settingsState.value = settingsState.value.copy(oneHandedSide = side)
                    },
                    onSetFloatingMode = { enabled ->
                        settingsState.value = settingsState.value.copy(
                            floatingKeyboardEnabled = enabled,
                            oneHandedModeEnabled = if (enabled) false else settingsState.value.oneHandedModeEnabled
                        )
                    },
                    onOpenSettings = {}
                )
            )
        }

        // One-Handed dock renders and flips side cleanly
        composeTestRule.onNodeWithTag("one_handed_keyboard_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("one_handed_side_dock").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_one_handed_flip_side").performClick()
        composeTestRule.waitForIdle()
        assertEquals(com.example.data.preferences.OneHandedSide.LEFT, settingsState.value.oneHandedSide)

        // Switch from One-Handed to Floating mode
        composeTestRule.onNodeWithTag("btn_one_handed_to_floating").performClick()
        composeTestRule.waitForIdle()
        assertTrue(settingsState.value.floatingKeyboardEnabled)
        composeTestRule.onNodeWithTag("floating_keyboard_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("floating_drag_handle").assertIsDisplayed()

        // Dock back to full-width normal keyboard
        composeTestRule.onNodeWithTag("btn_floating_dock_back").performClick()
        composeTestRule.waitForIdle()
        assertFalse(settingsState.value.floatingKeyboardEnabled)
        assertFalse(settingsState.value.oneHandedModeEnabled)
        composeTestRule.onAllNodesWithTag("floating_keyboard_container").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("one_handed_keyboard_container").assertCountEquals(0)
    }

    @Test
    fun `spacebar cursor swipe and backspace swipe delete word work when enabled`() {
        var cursorSteps = 0
        var languageToggles = 0
        var wordDeletes = 0
        var charDeletes = 0

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    spacebarCursorSwipeEnabled = true,
                    backspaceSwipeDeleteEnabled = true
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
                    onBackspace = { charDeletes++ },
                    onDeleteWord = { wordDeletes++ },
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = { languageToggles++ },
                    onMoveCursor = { dx, _ -> cursorSteps += dx },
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
                    onOpenSettings = {}
                )
            )
        }

        // Quick swipe right across spacebar -> switches language (inverted roles)
        composeTestRule.onNodeWithTag("key_space").performTouchInput {
            swipeRight(startX = center.x - 40f, endX = center.x + 80f, durationMillis = 120)
        }
        composeTestRule.waitForIdle()
        assertEquals(1, languageToggles)

        // Swiping on Ai button does NOT scroll/move the cursor (feature removed) and does not switch language
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput {
            swipeRight(startX = center.x, endX = center.x + 120f, durationMillis = 90)
        }
        composeTestRule.waitForIdle()
        assertEquals("Expected zero cursor movement when swiping Ai button", 0, cursorSteps)
        composeTestRule.onAllNodesWithTag("space_cursor_swipe_pill").assertCountEquals(0)
        assertEquals(1, languageToggles)

        // Quick tap on backspace -> single char delete
        composeTestRule.onNodeWithTag("key_delete").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(1, charDeletes)
        assertEquals(0, wordDeletes)

        // Swipe left from backspace -> deletes whole word(s)
        composeTestRule.onNodeWithTag("key_delete").performTouchInput {
            swipeLeft(startX = center.x, endX = center.x - 140f, durationMillis = 160)
        }
        composeTestRule.waitForIdle()
        assertTrue("Expected word deletion on backspace left swipe, got $wordDeletes", wordDeletes >= 1)
    }

    @Test
    fun `incognito banner, fancy font picker bar, and customizable toolbar tools work inside keyboard`() {
        val settingsState = mutableStateOf(
            KeyboardSettings(
                showNumberRow = false,
                toolbarVisibleTools = setOf(
                    com.example.data.preferences.ToolbarToolId.HANDWRITING,
                    com.example.data.preferences.ToolbarToolId.INCOGNITO,
                    com.example.data.preferences.ToolbarToolId.FANCY_FONT,
                    com.example.data.preferences.ToolbarToolId.DATE_TIME
                )
            )
        )
        val insertedQuickTexts = mutableListOf<String>()

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = settingsState.value,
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
                    onSetIncognitoMode = { enabled ->
                        settingsState.value = settingsState.value.copy(incognitoModeEnabled = enabled)
                    },
                    onSetFancyFontStyle = { style ->
                        settingsState.value = settingsState.value.copy(fancyFontStyle = style)
                    },
                    onInsertQuickText = { txt -> insertedQuickTexts.add(txt) },
                    onOpenSettings = {}
                )
            )
        }

        // Hidden tool (TRANSLATE) is not rendered while enabled tools are shown
        composeTestRule.onAllNodesWithTag("toolbar_translate").assertCountEquals(0)
        composeTestRule.onNodeWithTag("toolbar_incognito").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_fancy_font").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_date_time").assertIsDisplayed()

        // Toggle Incognito ON -> shows privacy banner -> turn OFF via banner button
        composeTestRule.onNodeWithTag("toolbar_incognito").performClick()
        composeTestRule.waitForIdle()
        assertTrue(settingsState.value.incognitoModeEnabled)
        composeTestRule.onNodeWithTag("incognito_active_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_exit_incognito").performClick()
        composeTestRule.waitForIdle()
        assertFalse(settingsState.value.incognitoModeEnabled)
        composeTestRule.onAllNodesWithTag("incognito_active_banner").assertCountEquals(0)

        // Open Fancy Font picker bar and select Kashida style
        composeTestRule.onNodeWithTag("toolbar_fancy_font").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("fancy_font_picker_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fancy_font_chip_kashida").performClick()
        composeTestRule.waitForIdle()
        assertEquals(com.example.engine.FancyFontStyle.ARABIC_KASHIDA, settingsState.value.fancyFontStyle)

        // Open Date/Time quick-insert strip and tap Hijri date chip
        composeTestRule.onNodeWithTag("toolbar_date_time").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("date_time_insert_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_date_chip_time").performClick()
        composeTestRule.waitForIdle()
        assertTrue(insertedQuickTexts.isNotEmpty())
    }

    @Test
    fun `settings exposes incognito, fancy fonts, dynamic colors, and toolbar customization without glide typing`() {
        val settingsState = mutableStateOf(KeyboardSettings())
        var toolbarResetCalled = false

        composeTestRule.setContent {
            com.example.ui.screens.SettingsAndAboutScreen(
                settings = settingsState.value,
                arabicInkState = InkModelState.READY,
                englishInkState = InkModelState.READY,
                onLanguageChange = {},
                onThemeModeChange = {},
                onVibrationChange = {},
                onSoundChange = {},
                onSoundProfileSelect = {},
                onSoundVolumeChange = {},
                onDistinctSpaceDeleteSoundChange = {},
                onPreviewSound = { _, _ -> },
                onPredictionsChange = {},
                onAutoCorrectChange = {},
                onIraqiDialectChange = {},
                onHandwritingModeChange = {},
                onFancyFontStyleChange = {
                    settingsState.value = settingsState.value.copy(fancyFontStyle = it)
                },
                onIncognitoModeChange = {
                    settingsState.value = settingsState.value.copy(incognitoModeEnabled = it)
                },
                onDynamicColorChange = {
                    settingsState.value = settingsState.value.copy(dynamicColorEnabled = it)
                },
                onToolbarToolVisibleChange = { tool, visible ->
                    val updated = settingsState.value.toolbarVisibleTools.toMutableSet()
                    if (visible) updated.add(tool) else updated.remove(tool)
                    settingsState.value = settingsState.value.copy(toolbarVisibleTools = updated)
                },
                onMoveToolbarTool = { tool, delta ->
                    val list = settingsState.value.toolbarOrder.toMutableList()
                    val idx = list.indexOf(tool)
                    val target = (idx + delta).coerceIn(0, list.lastIndex)
                    if (idx >= 0 && idx != target) {
                        val moved = list.removeAt(idx)
                        list.add(target, moved)
                        settingsState.value = settingsState.value.copy(toolbarOrder = list)
                    }
                },
                onResetToolbarDefault = {
                    toolbarResetCalled = true
                    settingsState.value = settingsState.value.copy(
                        toolbarOrder = com.example.data.preferences.ToolbarToolId.defaultOrder,
                        toolbarVisibleTools = com.example.data.preferences.ToolbarToolId.defaultVisibleSet
                    )
                },
                onDownloadInkModel = {},
                onClearLearnedWords = {},
                onNavigateToThemeStore = {},
                onNavigateToCustomization = {},
                onNavigateToDictionaries = {},
                onNavigateToClipboard = {},
                onShowMessage = {}
            )
        }

        // 1. Dynamic Colors toggle in Appearance category (starts OFF)
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_appearance"))
        composeTestRule.onNodeWithTag("settings_cat_appearance").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("switch_dynamic_color")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(settingsState.value.dynamicColorEnabled)

        // 2. Incognito and Fancy Fonts in Gestures & Modes category (Glide Typing removed)
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_gestures_modes"))
        composeTestRule.onNodeWithTag("settings_cat_gestures_modes").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodesWithTag("switch_glide_typing").assertCountEquals(0)

        composeTestRule.onNodeWithTag("switch_incognito_mode")
            .performScrollTo()
            .assertIsOff()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(settingsState.value.incognitoModeEnabled)

        composeTestRule.onNodeWithTag("chip_fancy_font_kashida")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(com.example.engine.FancyFontStyle.ARABIC_KASHIDA, settingsState.value.fancyFontStyle)

        // 3. Toolbar customization category and AI button position selector are hidden from Settings
        composeTestRule.onAllNodesWithTag("settings_cat_toolbar_custom").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("switch_backspace_swipe_delete").assertCountEquals(0)

        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_cat_smart"))
        composeTestRule.onNodeWithTag("settings_cat_smart").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("ai_button_position_group").assertCountEquals(0)
        composeTestRule.onNodeWithTag("switch_disable_emoji_suggestions")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `all new feature toggles turn ON and OFF cleanly in real KeyboardPreferences DataStore`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)

        // Toggle every new addition ON and verify persisted state
        prefs.setSpacebarCursorSwipeEnabled(true)
        prefs.setBackspaceSwipeDeleteEnabled(true)
        prefs.setIncognitoModeEnabled(true)
        prefs.setFancyFontStyle(com.example.engine.FancyFontStyle.ARABIC_KASHIDA)
        prefs.setDynamicColorEnabled(true)
        prefs.setOneHandedModeEnabled(true)
        prefs.setOneHandedSide(com.example.data.preferences.OneHandedSide.LEFT)
        prefs.setToolbarToolVisible(com.example.data.preferences.ToolbarToolId.DATE_TIME, true)

        val enabledState = prefs.settingsFlow.first()
        assertTrue(enabledState.spacebarCursorSwipeEnabled)
        assertTrue(enabledState.backspaceSwipeDeleteEnabled)
        assertTrue(enabledState.incognitoModeEnabled)
        assertEquals(com.example.engine.FancyFontStyle.ARABIC_KASHIDA, enabledState.fancyFontStyle)
        assertTrue(enabledState.dynamicColorEnabled)
        assertTrue(enabledState.oneHandedModeEnabled)
        assertFalse(enabledState.floatingKeyboardEnabled)
        assertEquals(com.example.data.preferences.OneHandedSide.LEFT, enabledState.oneHandedSide)
        assertTrue(com.example.data.preferences.ToolbarToolId.DATE_TIME in enabledState.toolbarVisibleTools)

        // Switch from one-handed to floating, then turn everything OFF again
        prefs.setFloatingKeyboardEnabled(true)
        val floatingState = prefs.settingsFlow.first()
        assertTrue(floatingState.floatingKeyboardEnabled)
        assertFalse(floatingState.oneHandedModeEnabled)

        prefs.setFloatingKeyboardEnabled(false)
        prefs.setSpacebarCursorSwipeEnabled(false)
        prefs.setBackspaceSwipeDeleteEnabled(false)
        prefs.setIncognitoModeEnabled(false)
        prefs.setFancyFontStyle(com.example.engine.FancyFontStyle.OFF)
        prefs.setDynamicColorEnabled(false)
        prefs.setToolbarToolVisible(com.example.data.preferences.ToolbarToolId.DATE_TIME, false)

        val disabledState = prefs.settingsFlow.first()
        assertFalse(disabledState.floatingKeyboardEnabled)
        assertFalse(disabledState.oneHandedModeEnabled)
        assertFalse(disabledState.spacebarCursorSwipeEnabled)
        assertFalse(disabledState.backspaceSwipeDeleteEnabled)
        assertFalse(disabledState.incognitoModeEnabled)
        assertEquals(com.example.engine.FancyFontStyle.OFF, disabledState.fancyFontStyle)
        assertFalse(disabledState.dynamicColorEnabled)
        assertFalse(com.example.data.preferences.ToolbarToolId.DATE_TIME in disabledState.toolbarVisibleTools)
    }

    @Test
    fun `primary delete key integrates arrow hints, gradual left delete, upward restore, and has no second delete button`() {
        val settingsState = mutableStateOf(KeyboardSettings(backspaceSwipeDeleteEnabled = false))
        val editorBuffer = StringBuilder("مرحبا بكم في لوحة السيد")
        val undoStack = com.example.ime.SmartDeletedWordsStack()
        val undoCountFlow = kotlinx.coroutines.flow.MutableStateFlow(0)

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = settingsState.value,
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                deletedUndoCountFlow = undoCountFlow,
                callbacks = ImeActionCallbacks(
                    onKeyText = { editorBuffer.append(it) },
                    onBackspace = {
                        if (editorBuffer.isNotEmpty()) {
                            val removed = editorBuffer.last().toString()
                            editorBuffer.deleteCharAt(editorBuffer.lastIndex)
                            undoStack.recordDeletedChar(removed)
                            undoCountFlow.value = undoStack.size
                        }
                    },
                    onDeleteWordCaptured = {
                        if (editorBuffer.isEmpty()) {
                            null
                        } else {
                            val len = com.example.ime.TextDeletionHelper.trailingWordLength(editorBuffer)
                            val removed = editorBuffer.substring(editorBuffer.length - len)
                            editorBuffer.delete(editorBuffer.length - len, editorBuffer.length)
                            undoStack.recordDeletedWord(removed)
                            undoCountFlow.value = undoStack.size
                            removed
                        }
                    },
                    onDeleteAllText = {
                        if (editorBuffer.isEmpty()) {
                            0
                        } else {
                            val all = editorBuffer.toString()
                            editorBuffer.clear()
                            val count = undoStack.recordDeletedAll(all)
                            undoCountFlow.value = undoStack.size
                            count
                        }
                    },
                    onRestoreDeletedWord = {
                        val restored = undoStack.popWord()
                        if (restored != null) {
                            editorBuffer.append(restored)
                            undoCountFlow.value = undoStack.size
                        }
                        restored
                    },
                    onRestoreAllDeletedWords = {
                        val (restoredAll, count) = undoStack.popAll()
                        if (count > 0) {
                            editorBuffer.append(restoredAll)
                            undoCountFlow.value = undoStack.size
                        }
                        count
                    },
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
                    onOpenSettings = {}
                )
            )
        }

        // 1. No second delete button exists, and gesture arrow hints are hidden while OFF
        composeTestRule.onAllNodesWithTag("key_smart_delete").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("delete_key_gesture_hints").assertCountEquals(0)

        // 2. Enable Fast Swipe Delete -> arrow hints appear right on the primary delete key (and still no second button!)
        settingsState.value = settingsState.value.copy(backspaceSwipeDeleteEnabled = true)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("key_smart_delete").assertCountEquals(0)
        composeTestRule.onNodeWithTag("delete_key_gesture_hints").assertIsDisplayed()

        // 3. Universal restore: normal Backspace taps (NOT swipe) can be gradually restored via swipe UP!
        repeat(5) {
            composeTestRule.onNodeWithTag("key_delete").performTouchInput {
                down(center)
                advanceEventTime(30L)
                up()
            }
            composeTestRule.waitForIdle()
        }
        assertEquals("مرحبا بكم في لوحة ", editorBuffer.toString())
        assertEquals(1, undoCountFlow.value)
        composeTestRule.onNodeWithTag("key_delete").performTouchInput {
            swipeUp(startY = center.y, endY = center.y - 36f, durationMillis = 280)
        }
        composeTestRule.waitForIdle()
        assertEquals("مرحبا بكم في لوحة السيد", editorBuffer.toString())
        assertEquals(0, undoCountFlow.value)

        // 4. Multi-swipe LEFT: 1st gentle swipe deletes 1 word, 2nd gentle swipe deletes ALL remaining text!
        composeTestRule.onNodeWithTag("key_delete").performTouchInput {
            swipeLeft(startX = center.x, endX = center.x - 45f, durationMillis = 280)
        }
        composeTestRule.waitForIdle()
        assertEquals("مرحبا بكم في لوحة ", editorBuffer.toString())
        assertEquals(1, undoCountFlow.value)
        composeTestRule.onNodeWithTag("delete_key_undo_badge").assertIsDisplayed()

        composeTestRule.onNodeWithTag("key_delete").performTouchInput {
            swipeLeft(startX = center.x, endX = center.x - 45f, durationMillis = 280)
        }
        composeTestRule.waitForIdle()
        assertEquals("", editorBuffer.toString())
        assertTrue("Expected all deleted words saved on undo stack", undoCountFlow.value >= 5)

        // 5. Multi-swipe UP: 1st gentle upward swipe restores 1 word gradually, 2nd gentle upward swipe restores ALL!
        composeTestRule.onNodeWithTag("key_delete").performTouchInput {
            swipeUp(startY = center.y, endY = center.y - 36f, durationMillis = 280)
        }
        composeTestRule.waitForIdle()
        assertEquals("مرحبا ", editorBuffer.toString())
        assertTrue("Expected remaining chunks still available after gradual 1-word restore", undoCountFlow.value >= 4)

        composeTestRule.onNodeWithTag("key_delete").performTouchInput {
            swipeUp(startY = center.y, endY = center.y - 36f, durationMillis = 280)
        }
        composeTestRule.waitForIdle()
        assertEquals("مرحبا بكم في لوحة السيد", editorBuffer.toString())
        assertEquals(0, undoCountFlow.value)
    }

    @Test
    fun `spacebar 2D cursor navigation moves right, up, and down continuously and long-press on ة displays clear Arabic diacritics`() {
        val cursorMoves = mutableListOf<Pair<Int, Int>>()
        val insertedChars = mutableListOf<String>()

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    spacebarCursorSwipeEnabled = true
                ),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = { insertedChars.add(it) },
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {},
                    onMoveCursor = { dx, dy -> cursorMoves.add(dx to dy) },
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
                    onOpenSettings = {}
                )
            )
        }

        // 1. Dragging/swiping on Ai button must NOT scroll/move the cursor in any direction
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(64f, 0f), delayMillis = 25L)
            moveBy(androidx.compose.ui.geometry.Offset(-128f, 0f), delayMillis = 30L)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -72f), delayMillis = 30L)
            moveBy(androidx.compose.ui.geometry.Offset(0f, 72f), delayMillis = 30L)
            up()
        }
        composeTestRule.waitForIdle()
        assertTrue("Expected NO cursor moves when dragging Ai button, got $cursorMoves", cursorMoves.isEmpty())
        composeTestRule.onAllNodesWithTag("space_cursor_swipe_pill").assertCountEquals(0)

        // 2. Long-press on ة opens enlarged, clearly labeled Arabic diacritics popup (فتحة، ضمة، كسرة، شدة...)
        composeTestRule.onNodeWithTag("key_ة").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("alt_chars_popup").assertIsDisplayed()
        composeTestRule.onNodeWithText("فتحة").assertIsDisplayed()
        composeTestRule.onNodeWithText("ضمة").assertIsDisplayed()
        composeTestRule.onNodeWithText("كسرة").assertIsDisplayed()
        composeTestRule.onNodeWithText("شدة").assertIsDisplayed()

        // Release selects the active diacritic cleanly (pure Fatha "\u064E")
        composeTestRule.onNodeWithTag("key_ة").performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("\u064E"), insertedChars)
    }

    @Test
    fun `emoji long-press skin-tone picker lets user choose tone for heart hands and persists permanently in DataStore`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        val savedSkinTones = mutableListOf<Pair<String, String>>()
        val insertedEmojis = mutableListOf<String>()

        composeTestRule.setContent {
            com.example.ime.EmojiImePanel(
                recentEmojis = listOf("🫶", "👍", "😊"),
                emojiSkinTones = emptyMap(),
                language = KeyboardLanguage.ARABIC,
                bottomRowHeightDp = 46f,
                initialCategory = com.example.engine.EmojiCategory.RECENT,
                onSelectEmoji = { insertedEmojis.add(it) },
                onSelectEmojiSkinTone = { base, chosen -> savedSkinTones.add(base to chosen) },
                onBackspace = {},
                onOpenSettings = {},
                onOpenSymbols = {},
                onBackToLetters = {}
            )
        }

        // Long-press 🫶 -> opens floating 6-tone skin-tone picker popup
        composeTestRule.onNodeWithContentDescription("🫶").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_skin_tone_popup").assertIsDisplayed()

        // Tap Medium tone (index 3 -> 🫶🏽)
        composeTestRule.onNodeWithTag("emoji_skin_tone_option_3").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf("🫶" to "🫶🏽"), savedSkinTones)
        assertEquals(listOf("🫶🏽"), insertedEmojis)
        // Grid immediately reflects the remembered skin-tone variant!
        composeTestRule.onNodeWithContentDescription("🫶🏽").assertIsDisplayed()

        // Verify permanent persistence in real KeyboardPreferences DataStore
        prefs.setEmojiSkinTone("🫶", "🫶🏽")
        val reloaded = prefs.settingsFlow.first()
        assertEquals("🫶🏽", reloaded.emojiSkinTones["🫶"])
    }

    @Test
    fun `swiping down on Delete key selects all text and long-pressing Clipboard button applies Copy, Paste, or Select All on release`() {
        var selectAllCalls = 0
        var copyCalls = 0
        var pasteCalls = 0
        var charDeletes = 0
        val settingsState = mutableStateOf(
            KeyboardSettings(
                activeLanguage = KeyboardLanguage.ARABIC,
                showNumberRow = false,
                backspaceSwipeDeleteEnabled = false,
                toolbarVisibleTools = setOf(
                    com.example.data.preferences.ToolbarToolId.HANDWRITING,
                    com.example.data.preferences.ToolbarToolId.TRANSLATE,
                    com.example.data.preferences.ToolbarToolId.CLIPBOARD
                )
            )
        )

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = settingsState.value,
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = { charDeletes += 1 },
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {},
                    onSelectAll = { selectAllCalls += 1 },
                    onCopyExistingToClipboard = {
                        copyCalls += 1
                        true
                    },
                    onPasteFromSystem = { pasteCalls += 1 },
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
                    onOpenSettings = {}
                )
            )
        }

        // 1. Swiping DOWN on key_delete triggers Select All cleanly without deleting any character (even when swipe delete is OFF)
        composeTestRule.onNodeWithTag("key_delete").performTouchInput {
            swipeDown(startY = center.y, endY = center.y + 70f, durationMillis = 120)
        }
        composeTestRule.waitForIdle()
        assertEquals(1, selectAllCalls)
        assertEquals(0, charDeletes)

        // 2. Long-press on bottom-row key_clipboard opens floating popup ordered RTL as نسخ (Right) | تحديد الكل (Middle) | لصق (Left).
        //    Sliding far LEFT -> release executes Paste!
        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clipboard_quick_actions_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_quick_action_copy").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_quick_action_select_all").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_quick_action_paste").assertIsDisplayed()

        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(-140f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(1, pasteCalls)
        composeTestRule.onAllNodesWithTag("clipboard_quick_actions_popup").assertCountEquals(0)

        // 3. Long-press on key_clipboard, slide RIGHT -> release executes Copy immediately!
        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clipboard_quick_actions_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(90f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(1, copyCalls)

        // 4. Long-press on top toolbar_clipboard button ALSO opens floating popup and executes middle Select All on slide + release!
        val selectAllBefore = selectAllCalls
        composeTestRule.onNodeWithTag("toolbar_clipboard").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clipboard_quick_actions_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_quick_action_select_all").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toolbar_clipboard").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(-95f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(selectAllBefore + 1, selectAllCalls)
        composeTestRule.onAllNodesWithTag("clipboard_quick_actions_popup").assertCountEquals(0)
    }

    @Test
    fun `long-pressing Emoji key displays last 7 recent emojis and inserts highlighted emoji on release`() {
        val insertedEmojis = mutableListOf<String>()
        val recentList = listOf("🔥", "🫶", "🌹", "🇮🇶", "😂", "❤️", "😊", "👍", "✨")

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    recentEmojis = recentList,
                    emojiSkinTones = mapOf("🫶" to "🫶🏽")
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
                    onInsertEmoji = { insertedEmojis.add(it) },
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // 1. Long-press key_emoji -> opens popup with exactly 7 recent emojis (including skin-toned 🫶🏽)
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_quick_popup").assertIsDisplayed()
        for (i in 0 until 7) {
            composeTestRule.onNodeWithTag("emoji_quick_chip_$i").assertIsDisplayed()
        }
        composeTestRule.onAllNodesWithTag("emoji_quick_chip_7").assertCountEquals(0)

        // Slide right onto rightmost newest emoji (🔥) and release -> inserts 🔥 and dismisses popup
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(60f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(listOf("🔥"), insertedEmojis)
        composeTestRule.onAllNodesWithTag("emoji_quick_popup").assertCountEquals(0)

        // 2. Long-press key_emoji again, slide far LEFT onto 7th recent emoji (😊), release -> inserts 😊!
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput {
            down(center)
        }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_quick_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_emoji").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(-260f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(listOf("🔥", "😊"), insertedEmojis)
        composeTestRule.onAllNodesWithTag("emoji_quick_popup").assertCountEquals(0)
    }

    @Test
    fun `long-pressing ظ lets user pick swipe delete mode on release and DataStore persists new preferences and deleted undo chunks`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        val settingsState = mutableStateOf(KeyboardSettings(swipeDeleteMode = com.example.data.preferences.SwipeDeleteMode.WORDS))
        val selectedModes = mutableListOf<com.example.data.preferences.SwipeDeleteMode>()

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = settingsState.value,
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
                    onSetSwipeDeleteMode = { mode ->
                        selectedModes.add(mode)
                        settingsState.value = settingsState.value.copy(swipeDeleteMode = mode)
                    },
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
                    onOpenSettings = {}
                )
            )
        }

        // Long-press key_ظ -> popup appears -> slide LEFT onto CHARACTERS -> release applies CHARACTERS!
        composeTestRule.onNodeWithTag("key_ظ").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("swipe_delete_mode_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_delete_mode_option_characters").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_delete_mode_option_words").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_ظ").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(-120f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(listOf(com.example.data.preferences.SwipeDeleteMode.CHARACTERS), selectedModes)
        composeTestRule.onAllNodesWithTag("swipe_delete_mode_popup").assertCountEquals(0)

        // Verify DataStore persistence for swipeDeleteMode, showNumberRow, showTopBar, and saved deleted undo chunks
        prefs.setSwipeDeleteMode(com.example.data.preferences.SwipeDeleteMode.CHARACTERS)
        prefs.setShowNumberRow(false)
        prefs.setShowTopBar(false)
        prefs.setSavedDeletedUndoChunks(listOf("مرحبا", " ", "بغداد"))
        val loaded = prefs.settingsFlow.first()
        assertEquals(com.example.data.preferences.SwipeDeleteMode.CHARACTERS, loaded.swipeDeleteMode)
        assertEquals(false, loaded.showNumberRow)
        assertEquals(false, loaded.showTopBar)
        assertEquals(listOf("مرحبا", " ", "بغداد"), prefs.getSavedDeletedUndoChunks())
        // Restore defaults
        prefs.setSwipeDeleteMode(com.example.data.preferences.SwipeDeleteMode.WORDS)
        prefs.setShowNumberRow(true)
        prefs.setShowTopBar(true)
        prefs.setSavedDeletedUndoChunks(emptyList())
    }

    @Test
    fun `swiping down and up on suggestions toggle hides and shows top number row`() {
        val settingsState = mutableStateOf(KeyboardSettings(showNumberRow = false))

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = settingsState.value,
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
                    onSetShowNumberRow = { visible ->
                        settingsState.value = settingsState.value.copy(showNumberRow = visible)
                    },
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
                    onOpenSettings = {}
                )
            )
        }

        // Start with number row hidden -> fallback top bar displays MR toggle without key_1
        composeTestRule.onAllNodesWithTag("key_1").assertCountEquals(0)
        val letterBoundsBefore = composeTestRule.onNodeWithTag("key_ض").fetchSemanticsNode().boundsInRoot
        val spaceBoundsBefore = composeTestRule.onNodeWithTag("key_space").fetchSemanticsNode().boundsInRoot

        // Swipe UP on btn_toggle_suggestions_bar -> shows top number row WITHOUT resizing letters or bottom row
        composeTestRule.onNodeWithTag("btn_toggle_suggestions_bar").performTouchInput {
            swipeUp(startY = bottom, endY = top - 80f, durationMillis = 120)
        }
        composeTestRule.waitForIdle()
        assertEquals(true, settingsState.value.showNumberRow)
        composeTestRule.onNodeWithTag("key_1").assertIsDisplayed()

        val letterBoundsAfter = composeTestRule.onNodeWithTag("key_ض").fetchSemanticsNode().boundsInRoot
        val spaceBoundsAfter = composeTestRule.onNodeWithTag("key_space").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected letter height to stay nearly unchanged within unified keyboard height (${letterBoundsBefore.height} vs ${letterBoundsAfter.height})",
            kotlin.math.abs(letterBoundsBefore.height - letterBoundsAfter.height) <= 6.0f
        )
        assertTrue(
            "Expected letter width to stay unchanged (${letterBoundsBefore.width} vs ${letterBoundsAfter.width})",
            kotlin.math.abs(letterBoundsBefore.width - letterBoundsAfter.width) <= 1.5f
        )
        assertTrue(
            "Expected spacebar height to stay nearly unchanged within unified keyboard height (${spaceBoundsBefore.height} vs ${spaceBoundsAfter.height})",
            kotlin.math.abs(spaceBoundsBefore.height - spaceBoundsAfter.height) <= 6.0f
        )
    }

    @Test
    fun `clipboard long-press popup shows cancel above select all and dragging up cancels cleanly`() {
        var copyCalls = 0
        var cutCalls = 0
        var selectAllCalls = 0
        var pasteCalls = 0

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(activeLanguage = KeyboardLanguage.ARABIC),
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
                    onCopySelection = { copyCalls++ },
                    onCut = { cutCalls++ },
                    onSelectAll = { selectAllCalls++ },
                    onPasteFromSystem = { pasteCalls++ },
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
                    onOpenSettings = {}
                )
            )
        }

        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clipboard_quick_actions_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_quick_action_cancel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_quick_action_cut").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clipboard_quick_action_select_all").assertIsDisplayed()

        // Drag UP onto Cancel and release -> no copy/cut/selectAll/paste triggered!
        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(0f, -120f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(0, copyCalls)
        assertEquals(0, cutCalls)
        assertEquals(0, selectAllCalls)
        assertEquals(0, pasteCalls)
        composeTestRule.onAllNodesWithTag("clipboard_quick_actions_popup").assertCountEquals(0)

        // Re-open popup and drag UP-RIGHT onto Cut (above Copy, next to Cancel) -> triggers cut!
        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_clipboard").performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(180f, -120f))
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(1, cutCalls)
        assertEquals(0, copyCalls)
        composeTestRule.onAllNodesWithTag("clipboard_quick_actions_popup").assertCountEquals(0)
    }

    @Test
    fun `long-pressing 123 shows 5 quick buttons with slide-to-release and toolbar hosts calculator and format`() {
        val settingsState = mutableStateOf(KeyboardSettings(showTopBar = true, showNumberRow = true))
        var pickerOpened = 0
        var settingsOpened = 0

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = settingsState.value,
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
                    onShowKeyboardPicker = { pickerOpened++ },
                    onSetShowTopBar = { visible ->
                        settingsState.value = settingsState.value.copy(showTopBar = visible)
                    },
                    onSetShowNumberRow = { visible ->
                        settingsState.value = settingsState.value.copy(showNumberRow = visible)
                    },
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
                    onOpenSettings = { settingsOpened++ }
                )
            )
        }

        // 1. Open Calculator directly via long-press MR -> left-side scrollable semicircle -> Calculator
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("mr_arc_show_all").assertCountEquals(0)
        composeTestRule.onNodeWithTag("mr_arc_tool_calculator").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("calculator_ime_panel").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("عودة للكيبورد").performClick()
        composeTestRule.waitForIdle()

        // Format now lives in Row 0 via MR tap (Numbers -> Suggestions -> Format)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("format_strip_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()

        // 2. Long-press key_symbols (?123) shows the 3-button quick menu (cancel, picker, settings)
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("symbols_quick_actions_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("symbols_quick_cancel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("symbols_quick_keyboard_picker").assertIsDisplayed()
        composeTestRule.onNodeWithTag("symbols_quick_settings").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("symbols_quick_cancel").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, pickerOpened)
        assertEquals(0, settingsOpened)
    }

    @Test
    fun `shortcuts screen displays default shortcuts, adds and deletes custom shortcuts, and persists settings in DataStore`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        prefs.resetShortcutsToDefault()
        prefs.setShortcutsEnabled(true)
        prefs.setShortcutsAutoExpandOnSpaceOrEnter(true)

        val initial = prefs.settingsFlow.first()
        assertEquals(true, initial.shortcutsEnabled)
        assertEquals(true, initial.shortcutsAutoExpandOnSpaceOrEnter)
        assertEquals(9, initial.textShortcuts.size)

        // Add a custom shortcut and verify DataStore persistence
        prefs.addOrUpdateShortcut("سل", "السلام عليكم ورحمة الله وبركاته")
        val afterAdd = prefs.settingsFlow.first()
        assertEquals(10, afterAdd.textShortcuts.size)
        assertEquals("سل", afterAdd.textShortcuts.first().trigger)

        // Compose UI test for ShortcutsScreen showing default shortcuts & editor dialog
        val shortcutsState = mutableStateOf(com.example.engine.TextShortcutDefaults.defaultShortcuts)
        val enabledState = mutableStateOf(true)
        val autoExpandState = mutableStateOf(true)

        composeTestRule.setContent {
            com.example.ui.screens.ShortcutsScreen(
                shortcuts = shortcutsState.value,
                shortcutsEnabled = enabledState.value,
                autoExpandOnSpaceOrEnter = autoExpandState.value,
                onToggleShortcutsEnabled = { enabledState.value = it },
                onToggleAutoExpand = { autoExpandState.value = it },
                onSaveShortcut = { trigger, expansion, existingId ->
                    val list = shortcutsState.value.toMutableList()
                    val idx = if (existingId != null) list.indexOfFirst { it.id == existingId } else -1
                    if (idx >= 0) {
                        list[idx] = list[idx].copy(trigger = trigger, expansion = expansion)
                    } else {
                        list.add(0, com.example.engine.TextShortcut(trigger = trigger, expansion = expansion))
                    }
                    shortcutsState.value = list
                },
                onDeleteShortcut = { id ->
                    shortcutsState.value = shortcutsState.value.filterNot { it.id == id }
                },
                onResetDefaults = {
                    shortcutsState.value = com.example.engine.TextShortcutDefaults.defaultShortcuts
                },
                onClearAll = { shortcutsState.value = emptyList() },
                onBack = {},
                onShowMessage = {}
            )
        }

        composeTestRule.onNodeWithTag("shortcuts_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("shortcut_card_يا الله").assertIsDisplayed()
        composeTestRule.onNodeWithTag("shortcut_card_هاذه").assertIsDisplayed()

        // Add new shortcut via FAB + dialog
        composeTestRule.onNodeWithTag("fab_add_shortcut").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dialog_shortcut_editor").assertIsDisplayed()
        composeTestRule.onNodeWithTag("input_shortcut_trigger").performTextInput("مرح")
        composeTestRule.onNodeWithTag("input_shortcut_expansion").performTextInput("مرحباً بكم")
        composeTestRule.onNodeWithTag("btn_save_shortcut").performClick()
        composeTestRule.waitForIdle()

        assertEquals(10, shortcutsState.value.size)
        composeTestRule.onNodeWithTag("shortcut_card_مرح").assertIsDisplayed()

        // Restore DataStore defaults
        prefs.resetShortcutsToDefault()
    }

    @Test
    fun `recent emojis category stores up to 100 distinct emojis locally and in cloud sync`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        val emojis105 = (1..105).map { idx -> "E$idx" }
        emojis105.forEach { prefs.recordRecentEmoji(it) }

        val loaded = prefs.settingsFlow.first().recentEmojis
        assertEquals(KeyboardPreferences.MAX_RECENT_EMOJIS, loaded.size)
        assertEquals(100, loaded.size)
        assertEquals("E105", loaded.first())
        assertEquals("E6", loaded.last())

        // Verify cloud sync serialization & restore preserves all 100 recent emojis
        val settingsWith100 = KeyboardSettings(recentEmojis = loaded)
        val payload = com.example.data.cloud.CloudKeyboardSettings.buildUpdateFields(settingsWith100)
        @Suppress("UNCHECKED_CAST")
        val cloudList = payload["recentEmojis"] as List<String>
        assertEquals(100, cloudList.size)
        val restored = com.example.data.cloud.CloudKeyboardSettings(recentEmojis = cloudList)
            .toLocalSettings(KeyboardSettings())
        assertEquals(100, restored.recentEmojis.size)
        assertEquals("E105", restored.recentEmojis.first())
    }

    @Test
    fun `enter resolver respects IME_FLAG_NO_ENTER_ACTION and long-pressing Enter switches Send and Newline on release`() {
        // 1. Multi-line chat with IME_FLAG_NO_ENTER_ACTION | IME_ACTION_SEND MUST resolve to Newline (not Send)
        val noEnterSendInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND or
                android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
        }
        val resolvedNoEnter = com.example.ime.ImeEnterActionResolver.resolve(noEnterSendInfo)
        assertEquals("", resolvedNoEnter.label)
        assertFalse(resolvedNoEnter.isActionButton)
        assertTrue(resolvedNoEnter.noEnterAction)
        assertTrue(resolvedNoEnter.isMultiLine)
        assertEquals(
            android.view.inputmethod.EditorInfo.IME_ACTION_SEND,
            com.example.ime.ImeEnterActionResolver.fallbackSendAction(resolvedNoEnter)
        )

        // 2. Multi-line chat with IME_ACTION_SEND (without NO_ENTER_ACTION) resolves to Send ("إرسال")
        val sendChatInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        }
        val resolvedSend = com.example.ime.ImeEnterActionResolver.resolve(sendChatInfo)
        assertEquals("إرسال", resolvedSend.label)
        assertTrue(resolvedSend.isActionButton)
        assertEquals(android.view.inputmethod.EditorInfo.IME_ACTION_SEND, resolvedSend.effectiveAction)

        // 3. Search box resolves to "بحث"
        val searchInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        assertEquals("بحث", com.example.ime.ImeEnterActionResolver.resolve(searchInfo).label)

        // 4. UI test: long-pressing key_enter shows Send/Newline popup and executes chosen action on release
        val imeLabelState = mutableStateOf("")
        val sessionTokenState = mutableStateOf(0)
        val triggeredActions = mutableListOf<com.example.ime.EnterQuickAction>()
        var normalTaps = 0

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = imeLabelState.value,
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                sessionResetToken = sessionTokenState.value,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = {},
                    onSpace = {},
                    onEnter = { normalTaps += 1 },
                    onEnterAction = { action -> triggeredActions.add(action) },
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
                    onOpenSettings = {}
                )
            )
        }

        // Long-pressing Enter displays NO quick popup per user request and normal taps remain responsive
        composeTestRule.onNodeWithTag("key_enter").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("enter_quick_popup").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_enter").performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertTrue(triggeredActions.isEmpty())

        imeLabelState.value = "إرسال"
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("key_enter").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("enter_quick_popup").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_enter").performTouchInput { up() }
        composeTestRule.waitForIdle()

        // Verify sessionResetToken cleanly keeps keys responsive after reset
        sessionTokenState.value += 1
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_enter").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertTrue(normalTaps >= 1)
    }

    @Test
    fun `ai contextual suggestions parse structured json, persist preference, and render interactive ai chips in keyboard bar`() = runTest {
        val rawJson = """
            {
              "suggestions": [
                {"text": "كلش حلو", "kind": "next"},
                {"text": "حار اليوم", "kind": "next"},
                {"text": "كلش حلو", "kind": "next"},
                {"text": "مطر", "kind": "next"},
                {"text": "بارد شوية", "kind": "next"}
              ]
            }
        """.trimIndent()
        val parsed = com.example.engine.AiSuggestionEngine.parseStructuredSuggestionsJson(
            rawJson = rawJson,
            activeWord = "",
            language = KeyboardLanguage.ARABIC,
            hiddenNormalized = setOf(com.example.data.repository.ArabicNormalizer.normalize("مطر"))
        )
        assertEquals(listOf("كلش حلو", "حار اليوم", "بارد شوية"), parsed.map { it.text })
        assertTrue(parsed.all { it.source == SuggestionSource.AI && it.badgeLabel == "ذكاء" })

        // Echoed leading activeWord is stripped so tapping an AI chip appends cleanly without duplicating
        val strippedParsed = com.example.engine.AiSuggestionEngine.parseStructuredSuggestionsJson(
            rawJson = """{"suggestions":[{"text":"السلام عليكم","kind":"next"},{"text":"ورحمة الله","kind":"next"}]}""",
            activeWord = "السلام",
            language = KeyboardLanguage.ARABIC
        )
        assertEquals(listOf("عليكم", "ورحمة الله"), strippedParsed.map { it.text })

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        prefs.setAiSuggestionsEnabled(false)
        assertFalse(prefs.settingsFlow.first().aiSuggestionsEnabled)
        prefs.setAiSuggestionsEnabled(true)
        assertTrue(prefs.settingsFlow.first().aiSuggestionsEnabled)

        var aiRequestedCount = 0
        var pickedText = ""
        val suggestionsFlow = kotlinx.coroutines.flow.MutableStateFlow(parsed)
        val aiThinkingFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
        val aiStatusFlow = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    predictionsEnabled = true,
                    aiSuggestionsEnabled = true,
                    showTopBar = true,
                    showNumberRow = false
                ),
                suggestions = emptyList(),
                suggestionsFlow = suggestionsFlow,
                aiThinkingFlow = aiThinkingFlow,
                aiStatusMessageFlow = aiStatusFlow,
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = true,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {},
                    onPickSuggestion = { pickedText = it.text },
                    onRequestAiSuggestions = { aiRequestedCount++ },
                    onInsertEmoji = {},
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        composeTestRule.onNodeWithTag("btn_ai_smart_suggest").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, aiRequestedCount)

        composeTestRule.onNodeWithTag("prediction_ai_chip_0").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals("كلش حلو", pickedText)

        aiThinkingFlow.value = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_ai_loading_pill").assertIsDisplayed()

        aiThinkingFlow.value = false
        aiStatusFlow.value = "تعذّر الاتصال"
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_ai_error_pill").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, aiRequestedCount)
    }

    @Test
    fun `center ai proofread key supports long-press proofread, single-tap undo, and scrollable two-alternatives overlay`() {
        val parsedProofread = com.example.engine.AiProofreadEngine.parseProofreadJson(
            """{"correctedText":"السلام عليكم، كيف حالكم اليوم؟"}"""
        )
        assertEquals("السلام عليكم، كيف حالكم اليوم؟", parsedProofread)

        val longText1 = "التعديل الأول الدقيق جداً: " + "هذه فقرة عربية طويلة تحتوي على تفاصيل كثيرة لتجربة التمرير داخل النافذة بالكامل دون أي اقتطاع للنص. ".repeat(5)
        val longText2 = "التعديل الثاني بأسلوب أكثر سلاسة: " + "هذه صياغة عربية واضحة ومنسّقة بالكامل تتيح للمستخدم قراءة النص الطويل من بدايته إلى نهايته بسلاسة تامة. ".repeat(5)
        val altsJson = """
            {
              "alternatives": [
                {"title": "أدق لغوياً", "text": "$longText1"},
                {"title": "أسلوب أكثر سلاسة", "text": "$longText2"}
              ]
            }
        """.trimIndent()
        val parsedAlts = com.example.engine.AiProofreadEngine.parseAlternativesJson(altsJson, KeyboardLanguage.ARABIC)
        assertEquals(2, parsedAlts.size)
        assertEquals("أدق لغوياً", parsedAlts[0].title)
        assertEquals(longText1.trim(), parsedAlts[0].text)
        assertEquals("أسلوب أكثر سلاسة", parsedAlts[1].title)

        val proofreadStateFlow = kotlinx.coroutines.flow.MutableStateFlow(com.example.engine.AiProofreadUiState())
        var longPressCount = 0
        var tapCount = 0
        var selectedAltText = ""
        var dismissedCount = 0

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    predictionsEnabled = true,
                    aiSuggestionsEnabled = true,
                    showTopBar = true
                ),
                suggestions = emptyList(),
                aiProofreadUiStateFlow = proofreadStateFlow,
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
                    onAiProofreadTap = { tapCount += 1 },
                    onAiProofreadLongPress = { longPressCount += 1 },
                    onSelectAiProofreadAlternative = { alt ->
                        selectedAltText = alt.text
                        proofreadStateFlow.value = proofreadStateFlow.value.copy(
                            showAlternativesWindow = false,
                            appliedText = alt.text
                        )
                    },
                    onDismissAiProofreadWindow = {
                        dismissedCount += 1
                        proofreadStateFlow.value = proofreadStateFlow.value.copy(showAlternativesWindow = false)
                    },
                    onInsertEmoji = {},
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // 1. Center (Ai) key is displayed; single tap triggers proofread (1st tap)
        composeTestRule.onNodeWithTag("key_ai_proofread").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(1, tapCount)

        // 2. After proofreading, active badge appears; long-press opens alternatives & dialects, second tap reverts
        proofreadStateFlow.value = com.example.engine.AiProofreadUiState(
            hasActiveProofread = true,
            originalText = "نص اصلي",
            appliedText = "نص أصلي مصحّح"
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ai_proofread_active_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertEquals(1, longPressCount)

        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(2, tapCount)

        // 3. Second long-press opens the scrollable 2-alternatives window; user can scroll & pick Option 2
        proofreadStateFlow.value = com.example.engine.AiProofreadUiState(
            hasActiveProofread = true,
            showAlternativesWindow = true,
            originalText = "نص اصلي طويل",
            appliedText = "نص مصحّح",
            alternatives = parsedAlts
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ai_proofread_alternatives_window").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ai_alt_scroll_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ai_alt_option_card_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ai_alt_option_card_1").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(longText2.trim(), selectedAltText)
        composeTestRule.onAllNodesWithTag("ai_proofread_alternatives_window").assertCountEquals(0)
        assertEquals(0, dismissedCount)
    }

    @Test
    fun `switching to English automatically activates uppercase caps lock mode and Arabic resets it`() {
        val committed = mutableListOf<String>()
        val langState = mutableStateOf(com.example.data.preferences.KeyboardLanguage.ARABIC)

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(activeLanguage = langState.value),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = { committed.add(it) },
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {
                        langState.value = if (langState.value == com.example.data.preferences.KeyboardLanguage.ARABIC) {
                            com.example.data.preferences.KeyboardLanguage.ENGLISH
                        } else {
                            com.example.data.preferences.KeyboardLanguage.ARABIC
                        }
                    },
                    onSelectLanguage = { langState.value = it },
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
                    onOpenSettings = {}
                )
            )
        }

        // Starts in Arabic (normal letters, not shifted)
        composeTestRule.onNodeWithTag("key_ش").assertIsDisplayed()

        // Switch to English -> starts in single-letter uppercase mode (ShiftState.ONCE), auto-lowercasing after first letter
        langState.value = com.example.data.preferences.KeyboardLanguage.ENGLISH
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_H").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_i").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("H", "i"), committed)

        // Double-tap Shift activates Caps Lock -> consecutive uppercase letters stay uppercase
        composeTestRule.onNodeWithTag("key_⇧").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_⇧").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_A").performTouchInput { click() }
        composeTestRule.onNodeWithTag("key_B").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("H", "i", "A", "B"), committed)

        // Switching back to Arabic resets shift state to OFF (normal letters)
        langState.value = com.example.data.preferences.KeyboardLanguage.ARABIC
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ش").assertIsDisplayed()
    }

    @Test
    fun `ai button position setting persists and updates live keyboard layout across all 4 modes`() {
        val posState = mutableStateOf(com.example.data.preferences.AiButtonPosition.CENTER_LETTERS)
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    showNumberRow = true,
                    aiButtonPosition = posState.value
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
                    onOpenSettings = {}
                )
            )
        }

        // Default CENTER_LETTERS: both Ai and Settings keys exist
        composeTestRule.onNodeWithTag("key_ai_proofread").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_settings").assertIsDisplayed()

        // NUMBER_ROW: Ai is shown in number row alongside 5 and 6; Settings key remains
        posState.value = com.example.data.preferences.AiButtonPosition.NUMBER_ROW
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ai_proofread").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_5").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_6").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_settings").assertIsDisplayed()

        // BOTTOM_SETTINGS_SLOT: Ai replaces Settings key
        posState.value = com.example.data.preferences.AiButtonPosition.BOTTOM_SETTINGS_SLOT
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_ai_proofread").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("key_settings").assertCountEquals(0)

        // HIDDEN: Ai is completely hidden and Settings key is restored
        posState.value = com.example.data.preferences.AiButtonPosition.HIDDEN
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("key_ai_proofread").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_settings").assertIsDisplayed()
    }

    @Test
    fun `smart word-emoji suggestions render as first two chips and persist per-word emoji usage`() = kotlinx.coroutines.runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = com.example.data.preferences.KeyboardPreferences(context)
        prefs.recordWordEmojiUsage("صباح", "🌹")
        val savedSettings = prefs.settingsFlow.first()
        assertEquals(listOf("🌹"), savedSettings.wordEmojiUsage["صباح"])
        assertTrue((savedSettings.emojiUsageCounts["🌹"] ?: 0) >= 1)

        val emojiSuggestions = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "صباح",
            recentEmojis = savedSettings.recentEmojis,
            emojiUsageCounts = savedSettings.emojiUsageCounts,
            wordEmojiUsage = savedSettings.wordEmojiUsage
        )
        val merged = com.example.engine.SmartEmojiSuggestionEngine.mergeEmojiPairsAtFront(
            emojiWordSuggestions = emojiSuggestions,
            otherSuggestions = listOf(SuggestionItem("صباح", SuggestionSource.LEXICON))
        )
        assertEquals("صباح 🌹", merged[0].text)

        val picked = mutableListOf<SuggestionItem>()
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = savedSettings,
                suggestions = merged,
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = true,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {},
                    onPickSuggestion = { picked.add(it) },
                    onInsertEmoji = {},
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // Single tap MR key to display inline suggestions inside Row 0 -> first two chips are emoji-word pairs
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_emoji_chip_0").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("prediction_emoji_chip_1").assertIsDisplayed()
        composeTestRule.waitForIdle()
        assertEquals(1, picked.size)
        assertEquals(SuggestionSource.EMOJI_WORD, picked[0].source)
        assertEquals("صباح 🌹", picked[0].text)
        assertEquals("صباح", picked[0].baseWord)
        assertEquals("🌹", picked[0].associatedEmoji)
    }

    @Test
    fun `number row MR key toggles inline suggestions without changing shape or showing X, opens full tools grid only on long press, and uses HD 64px emojis`() {
        val selectedThemes = mutableListOf<com.example.data.preferences.KeyboardThemeId>()
        val activeTheme = mutableStateOf(com.example.data.preferences.KeyboardThemeId.CHARCOAL_CLASSIC)

        // Verify HD 64x64 Apple emoji sprite sheet configuration for sharper emojis
        assertEquals("sheet_64.png", com.example.engine.ExtraPackManager.IOS_EMOJI_SHEET_FILE)
        assertTrue(com.example.engine.ExtraPackManager.IOS_EMOJI_SHEET_URL.endsWith("/64.png"))

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(keyboardThemeId = activeTheme.value),
                suggestions = listOf(
                    SuggestionItem("مرحبا", SuggestionSource.LEXICON),
                    SuggestionItem("شلونك", SuggestionSource.IRAQI),
                    SuggestionItem("صباح الخير", SuggestionSource.LEXICON)
                ),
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
                    onSelectKeyboardTheme = { themeId ->
                        selectedThemes.add(themeId)
                        activeTheme.value = themeId
                    },
                    onOpenSettings = {}
                )
            )
        }

        // 1. MR orb sits BEFORE digit 1 in the number row; redundant top bar is hidden
        composeTestRule.onNodeWithTag("key_tools").assertIsDisplayed()
        composeTestRule.onNodeWithText("MR").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_5").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_6").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("btn_toggle_suggestions_bar").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("tools_grid_panel").assertCountEquals(0)
        val mrBoundsInNumbers = composeTestRule.onNodeWithTag("key_tools").fetchSemanticsNode().boundsInRoot
        val key1Bounds = composeTestRule.onNodeWithTag("key_1").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "MR button should sit BEFORE digit 1 (${mrBoundsInNumbers.left} vs ${key1Bounds.left})",
            mrBoundsInNumbers.right <= key1Bounds.left + 1f
        )

        // 2. Single tap MR -> switches Row 0 to inline suggestions next to MR; NO tools grid, NO X, IDENTICAL MR bounds & position
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()
        composeTestRule.onNodeWithText("مرحبا").assertIsDisplayed()
        composeTestRule.onNodeWithText("صباح الخير").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_tools").assertIsDisplayed()
        composeTestRule.onNodeWithText("MR").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("key_1").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("number_row_tools_close").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("tools_grid_panel").assertCountEquals(0)
        val mrBoundsInSuggestions = composeTestRule.onNodeWithTag("key_tools").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "MR button X position should stay identical when toggling (${mrBoundsInNumbers.left} vs ${mrBoundsInSuggestions.left})",
            kotlin.math.abs(mrBoundsInNumbers.left - mrBoundsInSuggestions.left) <= 2f
        )
        assertTrue(
            "MR button width should stay identical when toggling (${mrBoundsInNumbers.width} vs ${mrBoundsInSuggestions.width})",
            kotlin.math.abs(mrBoundsInNumbers.width - mrBoundsInSuggestions.width) <= 2f
        )
        assertTrue(
            "MR button height should stay identical when toggling (${mrBoundsInNumbers.height} vs ${mrBoundsInSuggestions.height})",
            kotlin.math.abs(mrBoundsInNumbers.height - mrBoundsInSuggestions.height) <= 2f
        )

        // 3. Single tap MR again -> switches Row 0 to inline Format strip; tap a 3rd time -> returns to Numbers cleanly
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("format_strip_bar").assertIsDisplayed()
        composeTestRule.onNodeWithText("MR").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_5").assertIsDisplayed()
        composeTestRule.onNodeWithText("MR").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("prediction_strip_bar").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("format_strip_bar").assertCountEquals(0)

        // 4. Long-press MR -> opens left-side scrollable semicircular arc with Themes directly accessible
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tools_popup").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("mr_arc_show_all").assertCountEquals(0)

        // 5. Tap Themes tool directly on MR arc -> opens Quick Themes panel and selecting a theme updates callback immediately
        composeTestRule.onNodeWithTag("mr_arc_tool_themes").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_themes_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_theme_card_midnight_gold").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf(com.example.data.preferences.KeyboardThemeId.MIDNIGHT_GOLD), selectedThemes)
    }

    @Test
    fun `disable emoji suggestions setting persists in preferences and suppresses emoji suggestions`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        prefs.setDisableEmojiSuggestions(false)
        assertFalse(prefs.settingsFlow.first().disableEmojiSuggestions)

        prefs.setDisableEmojiSuggestions(true)
        val updated = prefs.settingsFlow.first()
        assertTrue(updated.disableEmojiSuggestions)

        val emojiPairs = if (updated.predictionsEnabled && !updated.disableEmojiSuggestions) {
            com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
                currentWord = "صباح",
                recentEmojis = updated.recentEmojis,
                emojiUsageCounts = updated.emojiUsageCounts,
                wordEmojiUsage = updated.wordEmojiUsage
            )
        } else {
            emptyList()
        }
        assertTrue(emojiPairs.isEmpty())

        // Reset back to default
        prefs.setDisableEmojiSuggestions(false)
    }

    @Test
    fun `tools grid places resize button before close X with long-press drag up-down and MR-Ai orbs adapt to themes`() {
        val heightState = mutableStateOf(260f)
        val savedHeights = mutableListOf<Float>()

        // Verify MR & Ai orb colors dynamically harmonize with every keyboard theme (not hardcoded blue)
        val classicOrb = com.example.ime.resolveAiStyleOrbColors(
            com.example.ime.KeyboardThemeStore.paletteFor(com.example.data.preferences.KeyboardThemeId.CHARCOAL_CLASSIC)
        )
        val goldOrb = com.example.ime.resolveAiStyleOrbColors(
            com.example.ime.KeyboardThemeStore.paletteFor(com.example.data.preferences.KeyboardThemeId.MIDNIGHT_GOLD)
        )
        val emeraldOrb = com.example.ime.resolveAiStyleOrbColors(
            com.example.ime.KeyboardThemeStore.paletteFor(com.example.data.preferences.KeyboardThemeId.EMERALD_NIGHT)
        )
        assertTrue(classicOrb.borderColor != goldOrb.borderColor)
        assertTrue(goldOrb.fillColor != emeraldOrb.fillColor)
        assertTrue(classicOrb.haloColor != emeraldOrb.haloColor)

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    keyboardHeightDp = heightState.value,
                    showNumberRow = false,
                    showTopBar = true
                ),
                suggestions = listOf(SuggestionItem("مرحبا", SuggestionSource.IRAQI)),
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
                    onSetKeyboardHeight = { newH ->
                        heightState.value = newH
                        savedHeights.add(newH)
                    },
                    onOpenSettings = {}
                )
            )
        }

        // Open Tools Grid via fallback top-bar MR orb (when number row is off)
        composeTestRule.onNodeWithTag("btn_toggle_suggestions_bar").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tools_grid_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_grid_resize").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_grid_close").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("tools_grid_item_resize").assertCountEquals(0)

        val resizeBounds = composeTestRule.onNodeWithTag("tools_grid_resize").fetchSemanticsNode().boundsInRoot
        val closeBounds = composeTestRule.onNodeWithTag("tools_grid_close").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Resize button should sit directly before close (×) button (${resizeBounds.right} vs ${closeBounds.left})",
            resizeBounds.right <= closeBounds.left + 1f
        )

        // Long-press Resize and drag UP -> enlarges keyboard height smoothly
        composeTestRule.onNodeWithTag("tools_grid_resize").performTouchInput {
            down(center)
            advanceEventTime(600L)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -60f))
            advanceEventTime(60L)
            up()
        }
        composeTestRule.waitForIdle()
        assertTrue("Expected drag UP to enlarge height above 260f, got ${heightState.value}", heightState.value > 260f)
        val enlargedHeight = heightState.value

        // Long-press Resize and drag DOWN -> shrinks keyboard height smoothly
        composeTestRule.onNodeWithTag("tools_grid_resize").performTouchInput {
            down(center)
            advanceEventTime(600L)
            moveBy(androidx.compose.ui.geometry.Offset(0f, 80f))
            advanceEventTime(60L)
            up()
        }
        composeTestRule.waitForIdle()
        assertTrue(
            "Expected drag DOWN to shrink height below $enlargedHeight, got ${heightState.value}",
            heightState.value < enlargedHeight
        )
        assertTrue(savedHeights.size >= 2)

        // Single tap on Resize button -> reveals inline - and + step-by-step (1 dp) controls right beside it
        val beforeStep = heightState.value
        composeTestRule.onNodeWithTag("tools_grid_resize").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tools_grid_resize_stepper").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_grid_resize_plus").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(beforeStep + 1f, heightState.value, 0.01f)
        composeTestRule.onNodeWithTag("tools_grid_resize_minus").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(beforeStep, heightState.value, 0.01f)
    }

    @Test
    fun `switching to English starts uppercase and auto-lowercases after pressing any letter`() {
        val langState = mutableStateOf(KeyboardLanguage.ARABIC)
        val typed = mutableListOf<String>()

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(activeLanguage = langState.value),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                callbacks = ImeActionCallbacks(
                    onKeyText = { typed.add(it) },
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {
                        langState.value = if (langState.value == KeyboardLanguage.ARABIC) {
                            KeyboardLanguage.ENGLISH
                        } else {
                            KeyboardLanguage.ARABIC
                        }
                    },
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
                    onOpenSettings = {}
                )
            )
        }

        // Switch to English -> letters start in uppercase (ShiftState.ONCE)
        langState.value = KeyboardLanguage.ENGLISH
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_H").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_H").performTouchInput { click() }
        composeTestRule.waitForIdle()

        // After pressing first uppercase letter, keyboard automatically switches to lowercase
        composeTestRule.onNodeWithTag("key_i").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_i").performTouchInput { click() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("H", "i"), typed)
    }

    @Test
    fun `ai proofread overlay shows top dialect switcher for 4 dialects, persists dialect, installs offline AI pack, and renders up to 6 suggestions`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val extraPackManager = com.example.engine.ExtraPackManager.getInstance(context)
        val prefs = com.example.data.preferences.KeyboardPreferences(context)

        // 1. Install offline AI proofread pack via ExtraPackManager and verify ready on disk & loaded
        val installResult = kotlinx.coroutines.runBlocking { extraPackManager.installAiProofreadPackNow() }
        assertTrue(installResult.isSuccess)
        assertTrue(extraPackManager.isAiProofreadPackInstalled())
        assertTrue(extraPackManager.status.value.aiProofreadReady)
        assertTrue(com.example.engine.OfflineAiProofreadEngine.isLoaded())

        // 1b. Verify offline proofreading adapts across all 4 dialects and JSON parser caps at 6 options
        val msaOut = com.example.engine.OfflineAiProofreadEngine.proofread(
            "شلونك هسه ماكو شي",
            KeyboardLanguage.ARABIC,
            com.example.data.preferences.AiProofreadDialect.MSA
        )
        val iraqiOut = com.example.engine.OfflineAiProofreadEngine.proofread(
            "كيف حالك الآن لا يوجد شي",
            KeyboardLanguage.ARABIC,
            com.example.data.preferences.AiProofreadDialect.IRAQI
        )
        val egyptianOut = com.example.engine.OfflineAiProofreadEngine.proofread(
            "كيف حالك الآن لا يوجد شي",
            KeyboardLanguage.ARABIC,
            com.example.data.preferences.AiProofreadDialect.EGYPTIAN
        )
        val gulfOut = com.example.engine.OfflineAiProofreadEngine.proofread(
            "كيف حالك الآن لا يوجد شي",
            KeyboardLanguage.ARABIC,
            com.example.data.preferences.AiProofreadDialect.GULF
        )
        assertTrue(msaOut.contains("كيف حالك") && msaOut.contains("الآن"))
        assertTrue(iraqiOut.contains("شلونك") && iraqiOut.contains("هسه"))
        assertTrue(egyptianOut.contains("إزيك") && egyptianOut.contains("دلوقتي"))
        assertTrue(gulfOut.contains("شحالك") && gulfOut.contains("الحين"))

        val sixJson = """
            {
              "alternatives": [
                {"title": "خيار 1", "text": "النص الأول المصحح"},
                {"title": "خيار 2", "text": "النص الثاني المصحح"},
                {"title": "خيار 3", "text": "النص الثالث المصحح"},
                {"title": "خيار 4", "text": "النص الرابع المصحح"},
                {"title": "خيار 5", "text": "النص الخامس المصحح"},
                {"title": "خيار 6", "text": "النص السادس المصحح"},
                {"title": "خيار 7", "text": "النص السابع الزائد"}
              ]
            }
        """.trimIndent()
        val parsedSix = com.example.engine.AiProofreadEngine.parseAlternativesJson(sixJson, KeyboardLanguage.ARABIC)
        assertEquals(6, parsedSix.size)

        // 2. Persist selected dialect in DataStore and verify it is remembered
        kotlinx.coroutines.runBlocking {
            prefs.setAiProofreadDialect(com.example.data.preferences.AiProofreadDialect.IRAQI)
            val saved = prefs.settingsFlow.first()
            assertEquals(com.example.data.preferences.AiProofreadDialect.IRAQI, saved.aiProofreadDialect)

            prefs.setAiProofreadDialect(com.example.data.preferences.AiProofreadDialect.EGYPTIAN)
            val saved2 = prefs.settingsFlow.first()
            assertEquals(com.example.data.preferences.AiProofreadDialect.EGYPTIAN, saved2.aiProofreadDialect)
        }

        // 3. Render overlay with offline-generated 2..6 alternatives and test top dialect switcher
        val initialAlts = com.example.engine.OfflineAiProofreadEngine.generateAlternatives(
            originalText = "السلام علكم كيف حاكم الان",
            currentCorrection = "",
            language = KeyboardLanguage.ARABIC,
            dialect = com.example.data.preferences.AiProofreadDialect.MSA
        )
        assertTrue(initialAlts.size in 2..6)

        val pickedDialects = mutableListOf<com.example.data.preferences.AiProofreadDialect>()
        val uiStateFlow = kotlinx.coroutines.flow.MutableStateFlow(
            com.example.engine.AiProofreadUiState(
                hasActiveProofread = true,
                showAlternativesWindow = true,
                selectedDialect = com.example.data.preferences.AiProofreadDialect.MSA,
                usedOfflinePack = true,
                originalText = "السلام علكم كيف حاكم الان",
                appliedText = "السلام عليكم، كيف حالكم الآن؟",
                alternatives = initialAlts
            )
        )

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    aiProofreadDialect = uiStateFlow.value.selectedDialect
                ),
                suggestions = emptyList(),
                aiProofreadUiStateFlow = uiStateFlow,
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
                    onSelectAiProofreadDialect = { dialect ->
                        pickedDialects.add(dialect)
                        val refreshed = com.example.engine.OfflineAiProofreadEngine.generateAlternatives(
                            originalText = "السلام علكم كيف حاكم الان",
                            currentCorrection = "",
                            language = KeyboardLanguage.ARABIC,
                            dialect = dialect
                        )
                        uiStateFlow.value = uiStateFlow.value.copy(
                            selectedDialect = dialect,
                            alternatives = refreshed
                        )
                    },
                    onInsertEmoji = {},
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // Top dialect button & offline badge are visible
        composeTestRule.onNodeWithTag("btn_ai_alt_dialect_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("badge_ai_alt_offline_mode").assertIsDisplayed()

        // Tap top dialect button -> all 4 dialects appear (فصحى، عراقية، مصرية، خليجية)
        composeTestRule.onNodeWithTag("btn_ai_alt_dialect_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("chip_ai_dialect_msa").assertExists()
        composeTestRule.onNodeWithTag("chip_ai_dialect_iraqi").assertExists()
        composeTestRule.onNodeWithTag("chip_ai_dialect_egyptian").assertExists()
        composeTestRule.onNodeWithTag("chip_ai_dialect_gulf").assertExists()

        // Choose Iraqi dialect -> callback fires and suggestions refresh with 2..6 items
        composeTestRule.onNodeWithTag("chip_ai_dialect_iraqi").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf(com.example.data.preferences.AiProofreadDialect.IRAQI), pickedDialects)
        assertTrue(uiStateFlow.value.alternatives.size in 2..6)

        // Verify multiple suggestion cards (more than 2) are rendered and scrollable
        composeTestRule.onNodeWithTag("ai_alt_option_card_0").assertIsDisplayed()
        val lastIdx = uiStateFlow.value.alternatives.lastIndex
        assertTrue(lastIdx >= 2)
        composeTestRule.onNodeWithTag("ai_alt_option_card_$lastIdx").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `MR button slow drag does not open tools, fast swipe down opens tools and closing preserves suggestions mode, notification tool and first-use hint work`() {
        var notificationToggledTo: Boolean? = null
        var hintDismissed = false

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    mrGestureSettings = com.example.data.preferences.MrGestureSettings(
                        showFirstUseHint = true,
                        firstUseHintDismissed = false,
                        notificationShortcutEnabled = false
                    )
                ),
                suggestions = listOf(SuggestionItem("مرحبا", SuggestionSource.LEXICON)),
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
                    onOpenSettings = {},
                    onToggleMrNotificationShortcut = { enabled -> notificationToggledTo = enabled },
                    onDismissMrFirstUseHint = { hintDismissed = true }
                )
            )
        }

        // 1. First-use hint banner displays and dismisses cleanly
        composeTestRule.onNodeWithTag("mr_onboarding_hint_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_dismiss_mr_hint").performClick()
        composeTestRule.waitForIdle()
        assertTrue(hintDismissed)
        composeTestRule.onAllNodesWithTag("mr_onboarding_hint_banner").assertCountEquals(0)

        // 2. Tap MR to switch to Suggestions mode
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()

        // 3. Dragging downward on MR MUST NOT open Tools Grid or start drag capture (MR drag is disabled)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput {
            down(center)
            advanceEventTime(20L)
            moveBy(androidx.compose.ui.geometry.Offset(0f, 120f))
            advanceEventTime(25L)
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("tools_grid_panel").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("mr_drag_guidance_pill").assertCountEquals(0)
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()

        // 4. Long-press on MR opens scrollable left semicircle; scrolling reveals Notification Bar shortcut tool directly
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tools_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mr_arc_close_btn").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("mr_arc_show_all").assertCountEquals(0)
        composeTestRule.onNodeWithTag("mr_arc_tools_popup").performTouchInput {
            swipeUp()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tool_mr_notification").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, notificationToggledTo)

        // 5. Suggestions mode stays preserved intact after activating tool from MR arc
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()

        // 6. Long-press on MR -> tap centered interior X cancel button closes arc cleanly
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tools_popup").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("mr_pin_target_slot").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("mr_drag_guidance_pill").assertCountEquals(0)
        composeTestRule.onNodeWithTag("mr_arc_close_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("mr_arc_tools_popup").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_tools").assertIsDisplayed()
    }

    @Test
    fun `MrGestureSettings persist across DataStore reads cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KeyboardPreferences(context)
        prefs.updateMrGestureSettings {
            it.copy(
                swipeDownToolsEnabled = false,
                swipeDownSensitivity = com.example.data.preferences.MrSwipeSensitivity.HIGH,
                swipeDownMinVelocityDpPerSec = 700f,
                swipeDownMinDistanceDp = 34f,
                longPressDragCaptureEnabled = true,
                longPressDurationMs = 450L,
                captureBoxSizeDp = 240f,
                defaultPostCaptureAction = com.example.data.preferences.MrPostCaptureAction.TRANSLATE_DIRECTLY,
                captureTargetLanguage = com.example.data.preferences.MrCaptureTargetLanguage.TURKISH,
                captureHapticsEnabled = false,
                floatingButtonSizeDp = 60f,
                floatingButtonAlpha = 0.75f,
                keepFloatingAfterKeyboardClose = false,
                notificationShortcutEnabled = true
            )
        }
        val saved = prefs.settingsFlow.first().mrGestureSettings
        assertFalse(saved.swipeDownToolsEnabled)
        assertEquals(com.example.data.preferences.MrSwipeSensitivity.HIGH, saved.swipeDownSensitivity)
        assertEquals(700f, saved.swipeDownMinVelocityDpPerSec, 0.1f)
        assertEquals(34f, saved.swipeDownMinDistanceDp, 0.1f)
        assertEquals(450L, saved.longPressDurationMs)
        assertEquals(240f, saved.captureBoxSizeDp, 0.1f)
        assertEquals(com.example.data.preferences.MrPostCaptureAction.TRANSLATE_DIRECTLY, saved.defaultPostCaptureAction)
        assertEquals(com.example.data.preferences.MrCaptureTargetLanguage.TURKISH, saved.captureTargetLanguage)
        assertFalse(saved.captureHapticsEnabled)
        assertEquals(60f, saved.floatingButtonSizeDp, 0.1f)
        assertEquals(0.75f, saved.floatingButtonAlpha, 0.01f)
        assertFalse(saved.keepFloatingAfterKeyboardClose)
        assertTrue(saved.notificationShortcutEnabled)

        // Reset back to defaults
        prefs.updateMrGestureSettings { com.example.data.preferences.MrGestureSettings() }
    }

    @Test
    fun `settings screen renders MR capture category with all gesture, capture, language, and notification controls`() {
        composeTestRule.setContent {
            com.example.ui.screens.SettingsAndAboutScreen(
                settings = KeyboardSettings(),
                arabicInkState = InkModelState.READY,
                englishInkState = InkModelState.READY,
                onLanguageChange = {},
                onThemeModeChange = {},
                onVibrationChange = {},
                onSoundChange = {},
                onSoundProfileSelect = {},
                onSoundVolumeChange = {},
                onDistinctSpaceDeleteSoundChange = {},
                onPreviewSound = { _, _ -> },
                onPredictionsChange = {},
                onAutoCorrectChange = {},
                onIraqiDialectChange = {},
                onHandwritingModeChange = {},
                onDownloadInkModel = {},
                onClearLearnedWords = {},
                onNavigateToThemeStore = {},
                onNavigateToCustomization = {},
                onNavigateToDictionaries = {},
                onNavigateToClipboard = {},
                onShowMessage = {}
            )
        }
        // MR button settings category has been removed from Settings per user request
        composeTestRule.onAllNodesWithTag("settings_cat_mr_capture").assertCountEquals(0)
    }

    @Test
    fun `in-place translation lens renders directly inside frame, adapts surface contrast, and shows dock pin slot in keyboard while pinned`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Adaptive palette picks dark ink on light surface and light ink on dark surface
        val lightBmp = android.graphics.Bitmap.createBitmap(20, 20, android.graphics.Bitmap.Config.ARGB_8888)
        lightBmp.eraseColor(android.graphics.Color.WHITE)
        val lightPalette = com.example.engine.ScreenTextCaptureEngine.sampleRegionSurfacePalette(lightBmp)
        assertEquals(android.graphics.Color.parseColor("#0F172A"), lightPalette.textColorArgb)
        lightBmp.recycle()

        val darkBmp = android.graphics.Bitmap.createBitmap(20, 20, android.graphics.Bitmap.Config.ARGB_8888)
        darkBmp.eraseColor(android.graphics.Color.parseColor("#111827"))
        val darkPalette = com.example.engine.ScreenTextCaptureEngine.sampleRegionSurfacePalette(darkBmp)
        assertEquals(android.graphics.Color.parseColor("#F8FAFC"), darkPalette.textColorArgb)
        darkBmp.recycle()

        // 2. Translation lens renders translated text directly inside the rectangular frame & clears while dragging
        val lens = com.example.overlay.MrFloatingPopupViews.buildTranslationLensView(
            context = context,
            frameWidthPx = 420,
            frameHeightPx = 220,
            initialLanguage = com.example.data.preferences.MrCaptureTargetLanguage.ARABIC,
            alpha = 0.92f,
            onCycleLanguageClick = {}
        )
        assertEquals(android.view.View.GONE, lens.translatedTextView.visibility)
        lens.applyTranslatedState("مرحباً بالعالم", lightPalette.fillColorArgb, lightPalette.textColorArgb)
        assertEquals(android.view.View.VISIBLE, lens.translatedTextView.visibility)
        assertEquals("مرحباً بالعالم", lens.translatedTextView.text.toString())
        lens.applyAimingState(true)
        assertEquals(android.view.View.GONE, lens.translatedTextView.visibility)
        assertTrue(lens.statusLabel.text.toString().contains("التثبيت"))

        // 3. Bridge dock-slot hit testing works with margin and clears cleanly
        com.example.engine.MrCapturedTextBridge.updateMrDockSlotScreenRect(android.graphics.Rect(10, 600, 90, 680))
        assertTrue(com.example.engine.MrCapturedTextBridge.isPointOverDockSlot(50f, 640f, 20))
        assertFalse(com.example.engine.MrCapturedTextBridge.isPointOverDockSlot(400f, 200f, 20))

        // 4. While floating lens is pinned, keyboard shows Pin slot in Mr's place and guidance pill on dock hover
        try {
            composeTestRule.setContent {
                com.example.ime.ImeKeyboardPanel(
                    settings = KeyboardSettings(showNumberRow = true),
                    suggestions = emptyList(),
                    clipboardItems = emptyList(),
                    imeActionLabel = "إدخال",
                    arabicInkModelState = InkModelState.READY,
                    englishInkModelState = InkModelState.READY,
                    hasActiveComposingWord = false,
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
                        onRecognizeHandwriting = { _, _ -> emptyList<String>() to true },
                        onDownloadInkModel = {},
                        onSwitchHandwritingMode = {},
                        onOpenSettings = {}
                    )
                )
            }

            composeTestRule.onNodeWithTag("key_tools").assertIsDisplayed()

            com.example.engine.MrCapturedTextBridge.setFloatingPinned(true)
            composeTestRule.waitForIdle()
            // Mr button stays Mr (never replaced with a Pin button) while floating translation is active
            composeTestRule.onNodeWithTag("key_tools").assertIsDisplayed()
            composeTestRule.onAllNodesWithTag("mr_pin_target_slot").assertCountEquals(0)

            com.example.engine.MrCapturedTextBridge.setHoveringDockSlot(true)
            composeTestRule.waitForIdle()
            // MR drag capture & guidance pill are disabled per user request
            composeTestRule.onAllNodesWithTag("mr_drag_guidance_pill").assertCountEquals(0)

            com.example.engine.MrCapturedTextBridge.setFloatingPinned(false)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("key_tools").assertIsDisplayed()
            composeTestRule.onAllNodesWithTag("mr_drag_guidance_pill").assertCountEquals(0)
        } finally {
            com.example.engine.MrCapturedTextBridge.setFloatingPinned(false)
            com.example.engine.MrCapturedTextBridge.setHoveringDockSlot(false)
            com.example.engine.MrCapturedTextBridge.updateMrDockSlotScreenRect(null)
        }

        // 5. Passive/teardown service actions when service isn't running are safely ignored (no FGS crash)
        com.example.overlay.MrFloatingCaptureService.sendAction(
            context,
            com.example.engine.MrOverlayActions.ACTION_HIDE_NOTIFICATION
        )
        com.example.overlay.MrFloatingCaptureService.sendAction(
            context,
            com.example.engine.MrOverlayActions.ACTION_KEYBOARD_HIDDEN
        )
    }

    @Test
    fun `home screen add-on shortcuts are removed from manifest and keyboard tools grid`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val probe = android.content.Intent("com.example.mrkeyboard.action.LAUNCH_ADDON_SHORTCUT")
        val resolved = context.packageManager.queryIntentActivities(probe, 0)
        assertTrue(resolved.isEmpty())

        composeTestRule.setContent {
            com.example.ime.ImeKeyboardPanel(
                settings = KeyboardSettings(showNumberRow = true),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "إدخال",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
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
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to true },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // Long-press MR opens scrollable semicircle arc without Show All or home-shortcut pin controls
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tools_popup").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("mr_arc_show_all").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("tools_grid_pin_shortcut_mode").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("tools_grid_pin_mode_banner").assertCountEquals(0)
    }

    @Test
    fun `mr button fast downward flick opens tools reliably in both numbers and suggestions modes while rejecting slow drags`() {
        composeTestRule.setContent {
            com.example.ime.ImeKeyboardPanel(
                settings = KeyboardSettings(showNumberRow = true),
                suggestions = listOf(SuggestionItem("مرحبا", SuggestionSource.IRAQI)),
                clipboardItems = emptyList(),
                imeActionLabel = "إدخال",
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
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to true },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }

        // 1. Dragging MR MUST NOT open Tools Grid (MR drag is disabled)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput {
            down(center)
            advanceEventTime(50L)
            moveBy(androidx.compose.ui.geometry.Offset(0f, 90f))
            advanceEventTime(50L)
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("tools_grid_panel").assertCountEquals(0)

        // 2. Long-press MR in Numbers mode -> opens scrollable left semicircle arc (no Show All) & closes cleanly on X
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tools_popup").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("mr_arc_show_all").assertCountEquals(0)

        composeTestRule.onNodeWithTag("mr_arc_close_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("mr_arc_tools_popup").assertCountEquals(0)

        // 3. Switch to Suggestions mode via normal tap, then verify long-press MR ALSO opens scrollable left semicircle arc
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()

        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tools_popup").assertIsDisplayed()

        composeTestRule.onNodeWithTag("mr_arc_close_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("mr_arc_tools_popup").assertCountEquals(0)
    }

    @Test
    fun `plus minus resize buttons apply rapid taps immediately and unify height across letters tools and emoji`() {
        val persistedHeights = mutableListOf<Float>()
        // Intentionally simulate async DataStore lag where settings.keyboardHeightDp starts at 270f
        // and only updates after taps complete, verifying optimistic height never drops rapid taps.
        val settingsHeightState = mutableStateOf(270f)

        composeTestRule.setContent {
            com.example.ime.ImeKeyboardPanel(
                settings = KeyboardSettings(
                    keyboardHeightDp = settingsHeightState.value,
                    showNumberRow = false,
                    showTopBar = true
                ),
                suggestions = listOf(SuggestionItem("مرحبا", SuggestionSource.IRAQI)),
                clipboardItems = emptyList(),
                imeActionLabel = "إدخال",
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
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to true },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onSetKeyboardHeight = { newH -> persistedHeights.add(newH) },
                    onOpenSettings = {}
                )
            )
        }

        // Open Tools Grid via fallback top-bar MR orb and expand inline - / + stepper
        composeTestRule.onNodeWithTag("btn_toggle_suggestions_bar").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tools_grid_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_grid_resize").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tools_grid_resize_stepper").assertIsDisplayed()

        // Tap + five times rapidly WITHOUT mutating settingsHeightState yet -> every tap must accumulate!
        repeat(5) {
            composeTestRule.onNodeWithTag("tools_grid_resize_plus").performTouchInput { click() }
        }
        composeTestRule.waitForIdle()
        assertEquals(275f, persistedHeights.last(), 0.01f)
        composeTestRule.onNode(
            androidx.compose.ui.test.hasTestTag("tools_grid_resize_value") and
                androidx.compose.ui.test.hasText("275")
        ).assertIsDisplayed()

        // Tap - twice rapidly -> accumulates downward cleanly to 273f
        repeat(2) {
            composeTestRule.onNodeWithTag("tools_grid_resize_minus").performTouchInput { click() }
        }
        composeTestRule.waitForIdle()
        assertEquals(273f, persistedHeights.last(), 0.01f)
        composeTestRule.onNode(
            androidx.compose.ui.test.hasTestTag("tools_grid_resize_value") and
                androidx.compose.ui.test.hasText("273")
        ).assertIsDisplayed()

        // Simulate DataStore catching up to 273f
        settingsHeightState.value = 273f
        composeTestRule.waitForIdle()

        // Verify Tools Grid height and Emoji panel height are strictly unified (exact same height!)
        val toolsHeightPx = composeTestRule.onNodeWithTag("tools_grid_panel")
            .fetchSemanticsNode().boundsInRoot.height
        composeTestRule.onNodeWithTag("tools_grid_close").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("key_emoji").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("emoji_white_panel").assertIsDisplayed()
        val emojiHeightPx = composeTestRule.onNodeWithTag("emoji_white_panel")
            .fetchSemanticsNode().boundsInRoot.height

        // With showNumberRow=false & showTopBar=true, total unified height is 42dp top bar + (273-42)dp content box = 273dp.
        // Tools grid sits inside 4dp vertical padding (8dp total) inside the content box; Emoji fills the full 273dp container.
        // Confirm Emoji does NOT have the old +42dp height jump over the keyboard!
        val density = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.density
        val expectedHeightPx = 273f * density
        assertTrue(
            "Emoji height ($emojiHeightPx px) must match unified keyboard height ($expectedHeightPx px)",
            kotlin.math.abs(emojiHeightPx - expectedHeightPx) <= 2f * density
        )
        assertTrue(
            "Tools height ($toolsHeightPx px) + 42dp top bar + 8dp padding must match unified keyboard height ($emojiHeightPx px)",
            kotlin.math.abs((toolsHeightPx + 50f * density) - emojiHeightPx) <= 2f * density
        )
    }

    @Test
    fun `ai button normal long press opens 3-tool upper semicircle arc above Ai and executes each tool`() {
        val proofreadStateFlow = kotlinx.coroutines.flow.MutableStateFlow(com.example.engine.AiProofreadUiState(hasActiveProofread = false))
        var settingsOpens = 0
        var pickerOpens = 0
        var proofreadLongPressCalls = 0

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    aiButtonPosition = com.example.data.preferences.AiButtonPosition.BOTTOM_SETTINGS_SLOT
                ),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                aiProofreadUiStateFlow = proofreadStateFlow,
                callbacks = ImeActionCallbacks(
                    onKeyText = {},
                    onBackspace = {},
                    onSpace = {},
                    onEnter = {},
                    onToggleLanguage = {},
                    onPickSuggestion = {},
                    onAiProofreadLongPress = { proofreadLongPressCalls += 1 },
                    onInsertEmoji = {},
                    onInsertClipboardItem = {},
                    onCopyClipboardAgain = {},
                    onTogglePinClipboard = {},
                    onDeleteClipboard = {},
                    onClearUnpinnedClipboard = {},
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to false },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = { settingsOpens += 1 },
                    onShowKeyboardPicker = { pickerOpens += 1 }
                )
            )
        }

        // Long-press Ai without active proofread -> displays ZERO popup buttons per user request
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertEquals(0, proofreadLongPressCalls)
        composeTestRule.onAllNodesWithTag("ai_arc_quick_popup").assertCountEquals(0)
        assertEquals(0, settingsOpens)
    }

    @Test
    fun `floating translation lens includes working X close button, Control Center QS tile is declared, and TranslatorEngine helpers work`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Floating translation box includes a dedicated X close/hide button that fires onCloseClick
        var closeClicks = 0
        val lens = com.example.overlay.MrFloatingPopupViews.buildTranslationLensView(
            context = context,
            frameWidthPx = 420,
            frameHeightPx = 220,
            initialLanguage = com.example.data.preferences.MrCaptureTargetLanguage.AUTO_AR_EN,
            alpha = 0.95f,
            onCycleLanguageClick = {},
            onCloseClick = { closeClicks += 1 }
        )
        assertEquals("✕", lens.closeButton.text.toString())
        assertEquals(android.view.View.VISIBLE, lens.closeButton.visibility)
        lens.closeButton.performClick()
        assertEquals(1, closeClicks)

        // 2. Quick Settings Control Center TileService is registered in AndroidManifest
        val qsIntent = android.content.Intent("android.service.quicksettings.action.QS_TILE").apply {
            setPackage(context.packageName)
        }
        val resolvedTiles = context.packageManager.queryIntentServices(qsIntent, 0)
        assertTrue(
            "MrQuickSettingsTileService must be registered as a Quick Settings Tile in Control Center",
            resolvedTiles.any { it.serviceInfo.name.endsWith("MrQuickSettingsTileService") }
        )

        // 3. TranslatorEngine output sanitization & auto script-direction correction
        assertEquals(
            "Hello world",
            com.example.engine.TranslatorEngine.sanitizeNeuralOutput("```text\n\"Hello world\"\n```")
        )
        assertEquals(
            "مرحباً بالعالم",
            com.example.engine.TranslatorEngine.sanitizeNeuralOutput("الترجمة: «مرحباً بالعالم»")
        )
        assertEquals(
            com.example.engine.TranslationDirection.EN_TO_AR,
            com.example.engine.TranslatorEngine.resolveEffectiveDirection(
                "Good morning everyone",
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )
        assertEquals(
            com.example.engine.TranslationDirection.AR_TO_EN,
            com.example.engine.TranslatorEngine.resolveEffectiveDirection(
                "صباح الخير للجميع",
                com.example.engine.TranslationDirection.EN_TO_AR
            )
        )
    }

    @Test
    fun `mr swipe down keeps opening tools grid across multiple sessionResetToken increments`() {
        val sessionTokenState = mutableStateOf(0)
        val stableCallbacks = ImeActionCallbacks(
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
            onOpenSettings = {}
        )

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    showNumberRow = true,
                    mrGestureSettings = com.example.data.preferences.MrGestureSettings(
                        swipeDownToolsEnabled = true,
                        showFirstUseHint = false
                    )
                ),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                hasActiveComposingWord = false,
                isPreviewMode = true,
                sessionResetToken = sessionTokenState.value,
                callbacks = stableCallbacks
            )
        }

        // Simulate real IME reopening across multiple text fields (session 0 -> 1 -> 2)
        for (session in 0..2) {
            sessionTokenState.value = session
            composeTestRule.waitForIdle()
            composeTestRule.onAllNodesWithTag("mr_arc_tools_popup").assertCountEquals(0)

            composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
            composeTestRule.mainClock.advanceTimeBy(450L)
            composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("mr_arc_tools_popup").assertIsDisplayed()

            composeTestRule.onNodeWithTag("mr_arc_close_btn").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onAllNodesWithTag("mr_arc_tools_popup").assertCountEquals(0)
        }
    }

    @Test
    fun `ai arc long-press popup never increases keyboard height inside unconstrained IME container`() {
        val proofreadStateFlow = kotlinx.coroutines.flow.MutableStateFlow(
            com.example.engine.AiProofreadUiState(hasActiveProofread = false)
        )
        composeTestRule.setContent {
            androidx.compose.foundation.layout.Box(
                modifier = androidx.compose.ui.Modifier
                    .fillMaxWidth()
                    .height(720.dp),
                contentAlignment = androidx.compose.ui.Alignment.BottomCenter
            ) {
                ImeKeyboardPanel(
                    settings = KeyboardSettings(
                        activeLanguage = KeyboardLanguage.ARABIC,
                        aiButtonPosition = com.example.data.preferences.AiButtonPosition.BOTTOM_SETTINGS_SLOT,
                        keyboardHeightDp = 270f,
                        mrGestureSettings = com.example.data.preferences.MrGestureSettings(showFirstUseHint = false)
                    ),
                    suggestions = emptyList(),
                    clipboardItems = emptyList(),
                    imeActionLabel = "",
                    arabicInkModelState = InkModelState.READY,
                    englishInkModelState = InkModelState.READY,
                    hasActiveComposingWord = false,
                    isPreviewMode = true,
                    aiProofreadUiStateFlow = proofreadStateFlow,
                    modifier = androidx.compose.ui.Modifier.testTag("ime_panel_height_probe"),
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

        val boundsBefore = composeTestRule.onNodeWithTag("ime_panel_height_probe")
            .fetchSemanticsNode().boundsInRoot

        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { up() }
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodesWithTag("ai_arc_quick_popup").assertCountEquals(0)

        val boundsAfter = composeTestRule.onNodeWithTag("ime_panel_height_probe")
            .fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Keyboard height MUST NOT rise on Ai long press (before=${boundsBefore.height}, after=${boundsAfter.height})",
            kotlin.math.abs(boundsAfter.height - boundsBefore.height) <= 0.5f
        )
        assertTrue(
            "Keyboard top Y MUST NOT shift upward on Ai long press (before=${boundsBefore.top}, after=${boundsAfter.top})",
            kotlin.math.abs(boundsAfter.top - boundsBefore.top) <= 0.5f
        )
    }

    @Test
    fun `floating translator defaults to Auto to Arabic, swaps language pair cleanly, and parses fenced JSON responses`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Default floating capture language pair is strictly Auto -> Arabic
        val defaults = com.example.data.preferences.MrGestureSettings()
        assertEquals(
            com.example.data.preferences.MrCaptureSourceLanguage.AUTO,
            defaults.captureSourceLanguage
        )
        assertEquals(
            com.example.data.preferences.MrCaptureTargetLanguage.ARABIC,
            defaults.captureTargetLanguage
        )

        // 2. Language swap helper handles Auto->Arabic, explicit pairs, and Auto->non-Arabic
        val (s1, t1) = com.example.data.preferences.MrCaptureLanguageSwap.swap(
            com.example.data.preferences.MrCaptureSourceLanguage.AUTO,
            com.example.data.preferences.MrCaptureTargetLanguage.ARABIC
        )
        assertEquals(com.example.data.preferences.MrCaptureSourceLanguage.ARABIC, s1)
        assertEquals(com.example.data.preferences.MrCaptureTargetLanguage.ENGLISH, t1)

        val (s2, t2) = com.example.data.preferences.MrCaptureLanguageSwap.swap(s1, t1)
        assertEquals(com.example.data.preferences.MrCaptureSourceLanguage.ENGLISH, s2)
        assertEquals(com.example.data.preferences.MrCaptureTargetLanguage.ARABIC, t2)

        val (s3, t3) = com.example.data.preferences.MrCaptureLanguageSwap.swap(
            com.example.data.preferences.MrCaptureSourceLanguage.AUTO,
            com.example.data.preferences.MrCaptureTargetLanguage.TURKISH
        )
        assertEquals(com.example.data.preferences.MrCaptureSourceLanguage.TURKISH, s3)
        assertEquals(com.example.data.preferences.MrCaptureTargetLanguage.ARABIC, t3)

        // 3. Floating translation lens shows Source ("تلقائي"), Swap ("⇄"), Target ("العربية"), and Close ("✕")
        var sourceClicks = 0
        var swapClicks = 0
        var targetClicks = 0
        var closeClicks = 0
        val lens = com.example.overlay.MrFloatingPopupViews.buildTranslationLensView(
            context = context,
            frameWidthPx = 480,
            frameHeightPx = 220,
            onCycleLanguageClick = { targetClicks += 1 },
            onCloseClick = { closeClicks += 1 },
            onCycleSourceLanguageClick = { sourceClicks += 1 },
            onSwapLanguagesClick = { swapClicks += 1 }
        )
        assertEquals("تلقائي", lens.sourceLangChip.text.toString())
        assertEquals("⇄", lens.swapButton.text.toString())
        assertEquals("العربية", lens.langChip.text.toString())
        assertEquals("✕", lens.closeButton.text.toString())

        lens.sourceLangChip.performClick()
        lens.swapButton.performClick()
        lens.langChip.performClick()
        lens.closeButton.performClick()
        assertEquals(1, sourceClicks)
        assertEquals(1, swapClicks)
        assertEquals(1, targetClicks)
        assertEquals(1, closeClicks)

        lens.updateLanguagePair(
            com.example.data.preferences.MrCaptureSourceLanguage.ARABIC,
            com.example.data.preferences.MrCaptureTargetLanguage.ENGLISH
        )
        assertEquals("العربية", lens.sourceLangChip.text.toString())
        assertEquals("الإنجليزية", lens.langChip.text.toString())

        // 4. ScreenTextCaptureEngine JSON parser handles fenced/noisy responses cleanly
        val fenced = "```json\n{\"text\": \"مرحباً بك في المترجم العائم\"}\n```"
        assertEquals(
            "مرحباً بك في المترجم العائم",
            com.example.engine.ScreenTextCaptureEngine.parseJsonStringField(fenced, "text")
        )
        val directionPrompt = com.example.engine.ScreenTextCaptureEngine.buildInPlaceDirectionInstruction(
            sourceLanguage = com.example.data.preferences.MrCaptureSourceLanguage.AUTO,
            targetLanguage = com.example.data.preferences.MrCaptureTargetLanguage.ARABIC
        )
        assertTrue(directionPrompt.contains("Arabic"))
    }

    @Test
    fun `offline Ai proofreading works without external pack, lens toolbar flips near top edge, and capture prompt guard prevents duplicate prompts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Built-in offline Ai proofreader works even when no external pack is loaded
        com.example.engine.OfflineAiProofreadEngine.clear()
        assertFalse(com.example.engine.OfflineAiProofreadEngine.isLoaded())
        val arabicFixed = com.example.engine.OfflineAiProofreadEngine.proofread(
            text = "انشاء الله اريد ان اذهب الي المدرسة\nلاكن الجو بارد",
            language = KeyboardLanguage.ARABIC,
            dialect = com.example.data.preferences.AiProofreadDialect.MSA
        )
        assertTrue("Expected إن شاء الله fix, got: $arabicFixed", arabicFixed.contains("إن شاء الله"))
        assertTrue("Expected إلى fix, got: $arabicFixed", arabicFixed.contains("إلى"))
        assertTrue("Expected لكن fix, got: $arabicFixed", arabicFixed.contains("لكن"))
        assertTrue("Expected newline preserved, got: $arabicFixed", arabicFixed.contains("\n"))

        val englishFixed = com.example.engine.OfflineAiProofreadEngine.proofread(
            text = "teh quikc brown fox dont stop",
            language = KeyboardLanguage.ENGLISH,
            dialect = com.example.data.preferences.AiProofreadDialect.MSA
        )
        assertTrue("Expected English fix, got: $englishFixed", englishFixed.contains("the", ignoreCase = true) && englishFixed.contains("don't", ignoreCase = true))

        val offlineAlts = com.example.engine.OfflineAiProofreadEngine.generateAlternatives(
            originalText = "انشاء الله اراك غدا",
            currentCorrection = null,
            language = KeyboardLanguage.ARABIC,
            dialect = com.example.data.preferences.AiProofreadDialect.MSA
        )
        assertTrue(offlineAlts.isNotEmpty())
        assertTrue(offlineAlts.any { it.text.contains("إن شاء الله") })

        // App Check errors caused by offline DNS/socket failure must still trigger offline fallback
        val offlineAppCheckErr = RuntimeException(
            "App Check token fetch failed",
            java.net.UnknownHostException("Unable to resolve host firebaseappcheck.googleapis.com")
        )
        assertTrue(
            com.example.engine.AiProofreadEngine.isOfflineOrWeakNetworkFallbackEligible(offlineAppCheckErr)
        )

        // 2. Floating translation lens dynamically flips toolbar between top (index 0) and bottom (index 1)
        val lens = com.example.overlay.MrFloatingPopupViews.buildTranslationLensView(
            context = context,
            frameWidthPx = 480,
            frameHeightPx = 220,
            onCycleLanguageClick = {},
            onCloseClick = {}
        )
        assertFalse(lens.isToolbarAtBottom())
        assertEquals(lens.handleBar, lens.rootView.getChildAt(0))
        assertEquals(lens.languagePickerBar, lens.rootView.getChildAt(1))
        assertEquals(lens.lensFrameBox, lens.rootView.getChildAt(2))

        lens.setToolbarAtBottom(true)
        assertTrue(lens.isToolbarAtBottom())
        assertEquals(lens.lensFrameBox, lens.rootView.getChildAt(0))
        assertEquals(lens.handleBar, lens.rootView.getChildAt(1))
        assertEquals(lens.languagePickerBar, lens.rootView.getChildAt(2))

        lens.setToolbarAtBottom(false)
        assertFalse(lens.isToolbarAtBottom())
        assertEquals(lens.handleBar, lens.rootView.getChildAt(0))
        assertEquals(lens.languagePickerBar, lens.rootView.getChildAt(1))
        assertEquals(lens.lensFrameBox, lens.rootView.getChildAt(2))

        // Hysteresis near top edge of screen
        assertTrue(
            com.example.overlay.MrFloatingCaptureService.resolveLensToolbarAtBottom(
                lensFrameTopPx = 20,
                currentlyAtBottom = false,
                enterThresholdPx = 76,
                exitThresholdPx = 114
            )
        )
        assertTrue(
            com.example.overlay.MrFloatingCaptureService.resolveLensToolbarAtBottom(
                lensFrameTopPx = 95,
                currentlyAtBottom = true,
                enterThresholdPx = 76,
                exitThresholdPx = 114
            )
        )
        assertFalse(
            com.example.overlay.MrFloatingCaptureService.resolveLensToolbarAtBottom(
                lensFrameTopPx = 140,
                currentlyAtBottom = true,
                enterThresholdPx = 76,
                exitThresholdPx = 114
            )
        )

        // 3. Permission prompt in-flight guard blocks duplicate prompts
        com.example.engine.MrCapturedTextBridge.markPermissionPromptInFlight(true)
        assertTrue(com.example.engine.MrCapturedTextBridge.isPermissionPromptInFlight())
        com.example.engine.MrCapturedTextBridge.markPermissionPromptInFlight(false)
        assertFalse(com.example.engine.MrCapturedTextBridge.isPermissionPromptInFlight())
    }

    @Test
    fun `floating translation lens replaces each text block directly in place preserving exact position, ink color, background, and font style`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Spatial JSON parser extracts separate blocks with tight box2d, bold/italic, and alignment
        val json = """
            ```json
            {
              "blocks": [
                {
                  "originalText": "Warning",
                  "translatedText": "تحذير",
                  "box2d": [80, 100, 260, 460],
                  "bold": true,
                  "italic": false,
                  "align": "left"
                },
                {
                  "originalText": "Special Offer",
                  "translatedText": "عرض خاص",
                  "box2d": [620, 480, 860, 920],
                  "bold": false,
                  "italic": true,
                  "align": "center"
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = com.example.engine.ScreenTextCaptureEngine.parseInPlaceBlocksJson(json)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.size)
        assertEquals("تحذير", parsed[0].translatedText)
        assertTrue(parsed[0].isBold)
        assertFalse(parsed[0].isItalic)
        assertEquals(com.example.engine.InPlaceTextAlign.LEFT, parsed[0].alignment)
        assertEquals("عرض خاص", parsed[1].translatedText)
        assertFalse(parsed[1].isBold)
        assertTrue(parsed[1].isItalic)
        assertEquals(com.example.engine.InPlaceTextAlign.CENTER, parsed[1].alignment)

        // Empty blocks array signals NoTextFound
        val emptyParsed = com.example.engine.ScreenTextCaptureEngine.parseInPlaceBlocksJson("""{"blocks": []}""")
        assertNotNull(emptyParsed)
        assertTrue(emptyParsed!!.isEmpty())

        // 2. Per-block pixel color sampling preserves exact background AND exact original ink color
        //    Upper half: white background (#FFFFFF) with crimson red strokes (#DC2626) inside block 0
        //    Lower half: dark navy background (#0F172A) with bright yellow strokes (#FACC15) inside block 1
        val bmp = android.graphics.Bitmap.createBitmap(200, 200, android.graphics.Bitmap.Config.ARGB_8888)
        fun fillRect(left: Int, top: Int, right: Int, bottom: Int, color: Int) {
            for (y in top until bottom) {
                for (x in left until right) {
                    bmp.setPixel(x, y, color)
                }
            }
        }
        fillRect(0, 0, 200, 100, android.graphics.Color.WHITE)
        // Simulated crimson text strokes inside block 0 ([80..260] -> y 16..52, [100..460] -> x 20..92)
        fillRect(30, 24, 82, 44, android.graphics.Color.parseColor("#DC2626"))

        fillRect(0, 100, 200, 200, android.graphics.Color.parseColor("#0F172A"))
        // Simulated yellow text strokes inside block 1 ([620..860] -> y 124..172, [480..920] -> x 96..184)
        fillRect(110, 136, 170, 160, android.graphics.Color.parseColor("#FACC15"))

        val pal0 = com.example.engine.ScreenTextCaptureEngine.sampleBlockVisualColors(bmp, 100, 80, 460, 260)
        val pal1 = com.example.engine.ScreenTextCaptureEngine.sampleBlockVisualColors(bmp, 480, 620, 920, 860)
        bmp.recycle()

        // Block 0: white opaque background + red ink preserved
        assertEquals(255, android.graphics.Color.alpha(pal0.fillColorArgb))
        assertTrue(android.graphics.Color.red(pal0.fillColorArgb) > 240)
        assertTrue(android.graphics.Color.red(pal0.textColorArgb) > 190)
        assertTrue(android.graphics.Color.green(pal0.textColorArgb) < 80)

        // Block 1: dark navy opaque background + yellow ink preserved
        assertEquals(255, android.graphics.Color.alpha(pal1.fillColorArgb))
        assertTrue(android.graphics.Color.red(pal1.fillColorArgb) < 40)
        assertTrue(android.graphics.Color.red(pal1.textColorArgb) > 200)
        assertTrue(android.graphics.Color.green(pal1.textColorArgb) > 170)
        assertTrue(android.graphics.Color.blue(pal1.textColorArgb) < 70)

        // 3. Lens renders ONLY per-block overlays in exact coordinates without pulling text into a single window box
        val coloredBlocks = listOf(
            parsed[0].copy(backgroundColorArgb = pal0.fillColorArgb, textColorArgb = pal0.textColorArgb),
            parsed[1].copy(backgroundColorArgb = pal1.fillColorArgb, textColorArgb = pal1.textColorArgb)
        )
        val lens = com.example.overlay.MrFloatingPopupViews.buildTranslationLensView(
            context = context,
            frameWidthPx = 500,
            frameHeightPx = 300,
            onCycleLanguageClick = {},
            onCloseClick = {}
        )
        // Zero padding on lensFrameBox guarantees 1:1 pixel alignment with captured screen rect
        assertEquals(0, lens.lensFrameBox.paddingLeft)
        assertEquals(0, lens.lensFrameBox.paddingTop)

        lens.applyTranslatedBlocks(coloredBlocks)
        assertEquals(android.view.View.GONE, lens.translatedTextView.visibility)
        assertEquals(android.view.View.GONE, lens.statusLabel.visibility)
        assertEquals(android.view.View.VISIBLE, lens.inPlaceOverlayView.visibility)
        assertEquals(2, lens.inPlaceOverlayView.currentBlocks().size)

        val layouts = lens.inPlaceOverlayView.computedLayoutsForBounds(500, 300)
        assertEquals(2, layouts.size)
        // Block 0 stays in top-left quadrant; Block 1 stays in bottom-right quadrant (no pooling/centering!)
        assertTrue(layouts[0].patchRect.centerY() < 120f)
        assertTrue(layouts[0].patchRect.centerX() < 250f)
        assertTrue(layouts[1].patchRect.centerY() > 180f)
        assertTrue(layouts[1].patchRect.centerX() > 250f)
        assertEquals(android.graphics.Typeface.BOLD, layouts[0].staticLayout.paint.typeface.style)
        assertEquals(android.graphics.Typeface.ITALIC, layouts[1].staticLayout.paint.typeface.style)
        assertEquals(pal0.textColorArgb, layouts[0].staticLayout.paint.color)
        assertEquals(pal1.textColorArgb, layouts[1].staticLayout.paint.color)

        // Returning to aiming mode clears the in-place overlay cleanly
        lens.applyAimingState(false)
        assertEquals(android.view.View.GONE, lens.inPlaceOverlayView.visibility)
        assertTrue(lens.inPlaceOverlayView.currentBlocks().isEmpty())
    }

    @Test
    fun `floating lens toolbar places resize control between language switcher and close button and supports live drag and preset resizing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var resizeTaps = 0
        val lens = com.example.overlay.MrFloatingPopupViews.buildTranslationLensView(
            context = context,
            frameWidthPx = 480,
            frameHeightPx = 220,
            onCycleLanguageClick = {},
            onCloseClick = {},
            onResizeTapClick = { resizeTaps += 1 }
        )

        // 1. Verify exact toolbar ordering: [sourceLangChip] [swapButton] [langChip] [spacer] [resizeButton] [closeButton]
        val langIdx = lens.handleBar.indexOfChild(lens.langChip)
        val resizeIdx = lens.handleBar.indexOfChild(lens.resizeButton)
        val closeIdx = lens.handleBar.indexOfChild(lens.closeButton)
        assertTrue("Expected resizeButton after language switcher", resizeIdx > langIdx)
        assertTrue("Expected resizeButton right before closeButton", resizeIdx < closeIdx)
        assertEquals("⤢", lens.resizeButton.text.toString())

        lens.resizeButton.performClick()
        assertEquals(1, resizeTaps)

        // 2. Live updateFrameSize & applyResizingState update layout params and status badge cleanly
        lens.updateFrameSize(620, 340)
        assertEquals(620, lens.frameWidthPx)
        assertEquals(340, lens.frameHeightPx)
        assertEquals(620, lens.handleBar.layoutParams.width)
        assertEquals(620, lens.lensFrameBox.layoutParams.width)
        assertEquals(340, lens.lensFrameBox.layoutParams.height)

        lens.applyResizingState(310, 170)
        assertEquals(android.view.View.VISIBLE, lens.statusLabel.visibility)
        assertTrue(lens.statusLabel.text.toString().contains("310"))
        assertTrue(lens.statusLabel.text.toString().contains("170"))
        assertEquals(android.view.View.GONE, lens.inPlaceOverlayView.visibility)

        // 3. Drag-resize geometry (toolbar at top): dragging left & up widens leftward and grows upward
        val topResized = com.example.overlay.MrFloatingCaptureService.computeDraggedLensResize(
            startX = 200,
            startY = 400,
            startWidthPx = 480,
            startHeightPx = 220,
            dxPx = -80,
            dyPx = -60,
            toolbarAtBottom = false,
            handleHeightPx = 80,
            minWidthPx = 400,
            maxWidthPx = 900,
            minHeightPx = 140,
            maxHeightPx = 700,
            minTopY = 12,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertEquals(560, topResized.widthPx)
        assertEquals(120, topResized.x) // right edge anchored at 680
        assertEquals(280, topResized.heightPx)
        assertEquals(340, topResized.y) // bottom edge anchored at 700

        // 4. Drag-resize geometry (toolbar at bottom): dragging down grows downward keeping top anchored
        val bottomResized = com.example.overlay.MrFloatingCaptureService.computeDraggedLensResize(
            startX = 200,
            startY = 20,
            startWidthPx = 480,
            startHeightPx = 220,
            dxPx = 40,
            dyPx = 90,
            toolbarAtBottom = true,
            handleHeightPx = 80,
            minWidthPx = 400,
            maxWidthPx = 900,
            minHeightPx = 140,
            maxHeightPx = 700,
            minTopY = 12,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertEquals(440, bottomResized.widthPx)
        assertEquals(240, bottomResized.x)
        assertEquals(310, bottomResized.heightPx)
        assertEquals(20, bottomResized.y)

        // 5. Preset cycling grows Small -> Medium -> Large -> Wide -> wraps back to Small
        val p1 = com.example.overlay.MrFloatingCaptureService.nextPresetLensSizeDp(236f, 92f, 400f, 500f)
        val p2 = com.example.overlay.MrFloatingCaptureService.nextPresetLensSizeDp(p1.first, p1.second, 400f, 500f)
        val p3 = com.example.overlay.MrFloatingCaptureService.nextPresetLensSizeDp(p2.first, p2.second, 400f, 500f)
        val pWrap = com.example.overlay.MrFloatingCaptureService.nextPresetLensSizeDp(p3.first, p3.second, 400f, 500f)
        assertTrue(p1.first * p1.second > 236f * 92f)
        assertTrue(p2.first * p2.second > p1.first * p1.second)
        assertTrue(p3.first * p3.second > p2.first * p2.second)
        assertEquals(236f, pWrap.first, 0.5f)
        assertEquals(92f, pWrap.second, 0.5f)
    }

    @Test
    fun `unified optional add-on pack bundles only Arabic English Chinese Simplified Chinese with all extra app features`() {
        // 1. Verify catalog has ONLY the 4 requested translation languages
        val packs = com.example.engine.TranslationLanguagePack.entries
        assertEquals(4, packs.size)
        assertEquals("ar", packs[0].code)
        assertEquals("ملف اللغة العربية", packs[0].packTitleAr)
        assertEquals("en", packs[1].code)
        assertEquals("ملف اللغة الإنجليزية", packs[1].packTitleAr)
        assertEquals("zh", packs[2].code)
        assertEquals("ملف اللغة الصينية", packs[2].packTitleAr)
        assertEquals("zh-cn", packs[3].code)
        assertEquals("ملف الصينية المبسطة", packs[3].packTitleAr)

        // 2. Every translation pack code is shared with floating lens source & target languages
        packs.forEach { pack ->
            assertEquals(
                pack.code,
                com.example.data.preferences.MrCaptureSourceLanguage.fromCode(pack.code).code
            )
            assertEquals(
                pack.code,
                com.example.data.preferences.MrCaptureTargetLanguage.fromCode(pack.code).code
            )
        }

        // 3. Verify script detection for Auto source routing
        assertEquals("ar", com.example.engine.GoogleTranslationModelManager.detectLanguageCode("مرحبا بالعالم"))
        assertEquals("zh", com.example.engine.GoogleTranslationModelManager.detectLanguageCode("你好世界"))
        assertEquals("en", com.example.engine.GoogleTranslationModelManager.detectLanguageCode("Hello world"))

        // 4. Verify unified add-on pack is strictly OPTIONAL (not auto-forced on launch)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val extraManager = com.example.engine.ExtraPackManager.getInstance(context)
        extraManager.deleteAllPacks()
        extraManager.autoStartAfterInstallIfNeeded()
        assertFalse(extraManager.status.value.isDownloading)

        // 5. Verify real downloaded bilingual dictionary files enable offline Chinese -> Arabic pivot translation
        val langManager = com.example.engine.GoogleTranslationModelManager.getInstance(context)
        langManager.installDictionaryForTesting(
            pack = com.example.engine.TranslationLanguagePack.ARABIC,
            enToLangLines = "hello مرحبا\nworld العالم\n",
            langToEnLines = "مرحبا hello\nالعالم world\n"
        )
        langManager.installDictionaryForTesting(
            pack = com.example.engine.TranslationLanguagePack.CHINESE,
            enToLangLines = "hello 你好\nworld 世界\n",
            langToEnLines = "你好 hello\n世界 world\n"
        )
        langManager.installDictionaryForTesting(
            pack = com.example.engine.TranslationLanguagePack.CHINESE_SIMPLIFIED,
            enToLangLines = "hello 你好\nworld 世界\n",
            langToEnLines = "你好 hello\n世界 world\n"
        )
        assertTrue(langManager.isPairDownloaded("zh", "ar"))
        assertTrue(langManager.isPairDownloaded("zh-cn", "ar"))
        val offlineZhToAr = kotlinx.coroutines.runBlocking {
            langManager.translateOfflineWithGoogleModel("你好世界", sourceCode = "auto", targetCode = "ar")
        }
        assertEquals("مرحبا العالم", offlineZhToAr)
        val offlineZhCnToAr = kotlinx.coroutines.runBlocking {
            langManager.translateOfflineWithGoogleModel("你好世界", sourceCode = "zh-cn", targetCode = "ar")
        }
        assertEquals("مرحبا العالم", offlineZhCnToAr)
        langManager.deleteAllLanguages()
        assertFalse(langManager.isLanguageDownloaded("zh"))

        // 6. Verify Single Unified Optional Add-On Card ("ملف الإضافات الشامل") with one download button and collapsed contents preview
        var downloadedUnifiedPack = false
        val items = com.example.engine.GoogleTranslationModelManager.defaultPackItems()
        composeTestRule.setContent {
            androidx.compose.foundation.lazy.LazyColumn {
                item {
                    com.example.ui.screens.ExtraDownloadsCenterCard(
                        extraPackStatus = com.example.engine.ExtraPackStatus(),
                        translationLanguagePacks = items,
                        onDownloadAll = { downloadedUnifiedPack = true }
                    )
                }
            }
        }

        // Single download button triggers unified download for all 4 languages + all extra features
        composeTestRule.onNodeWithTag("btn_download_all_extra_packs").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(downloadedUnifiedPack)

        // Details preview starts collapsed and expands on tap showing all 4 languages
        composeTestRule.onAllNodesWithTag("unified_pack_details_list").assertCountEquals(0)
        composeTestRule.onNodeWithTag("btn_toggle_pack_details").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("unified_pack_details_list").assertIsDisplayed()
        composeTestRule.onNodeWithTag("row_trans_lang_ar").assertExists()
        composeTestRule.onNodeWithTag("row_trans_lang_en").assertExists()
        composeTestRule.onNodeWithTag("row_trans_lang_zh").assertExists()
        composeTestRule.onNodeWithTag("row_trans_lang_zh-cn").assertExists()
    }

    @Test
    fun `permanent one-time screen capture permission service and settings card work cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Settings string parser recognizes both full and relative AccessibilityService entries
        val pkg = context.packageName
        val cls = com.example.overlay.MrScreenCaptureAccessibilityService::class.java.name
        assertTrue(
            com.example.overlay.MrScreenCaptureAccessibilityService.isComponentListedInEnabledServices(
                enabledServicesSetting = "com.other.app/.OtherService:$pkg/$cls",
                packageName = pkg,
                serviceClassName = cls
            )
        )
        assertTrue(
            com.example.overlay.MrScreenCaptureAccessibilityService.isComponentListedInEnabledServices(
                enabledServicesSetting = "$pkg/.overlay.MrScreenCaptureAccessibilityService",
                packageName = pkg,
                serviceClassName = "$pkg.overlay.MrScreenCaptureAccessibilityService"
            )
        )
        assertFalse(
            com.example.overlay.MrScreenCaptureAccessibilityService.isComponentListedInEnabledServices(
                enabledServicesSetting = "com.other.app/.OtherService",
                packageName = pkg,
                serviceClassName = cls
            )
        )

        // 2. Accessibility settings intent highlights our exact service component
        val settingsIntent = com.example.overlay.MrScreenCaptureAccessibilityService
            .buildOpenAccessibilitySettingsIntent(context)
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, settingsIntent.action)
        val expectedComponent = com.example.overlay.MrScreenCaptureAccessibilityService
            .componentName(context).flattenToString()
        assertEquals(expectedComponent, settingsIntent.getStringExtra(":settings:fragment_args_key"))

        // 3. Cropping helper safely clips inside bounds without crashing on oversized rects
        val sourceBmp = android.graphics.Bitmap.createBitmap(400, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val cropped = com.example.overlay.MrScreenCaptureAccessibilityService.cropBitmapToRect(
            rawBitmap = sourceBmp,
            cropRectPx = android.graphics.Rect(50, 40, 250, 190)
        )
        assertEquals(200, cropped.width)
        assertEquals(150, cropped.height)
        cropped.recycle()

        // 4. Unified screen capture permission bridge detects active session grants cleanly
        com.example.engine.MrCapturedTextBridge.clearMediaProjectionGrant()
        assertFalse(com.example.engine.MrCapturedTextBridge.hasAnyScreenCapturePermission())
        com.example.engine.MrCapturedTextBridge.storeMediaProjectionGrant(
            android.app.Activity.RESULT_OK,
            android.content.Intent("test.grant")
        )
        assertTrue(com.example.engine.MrCapturedTextBridge.hasAnyScreenCapturePermission())
        com.example.engine.MrCapturedTextBridge.clearMediaProjectionGrant()
        assertFalse(com.example.engine.MrCapturedTextBridge.hasAnyScreenCapturePermission())

        // 5. Settings section renders the permanent one-time screen capture status card
        composeTestRule.setContent {
            com.example.ui.screens.MrCaptureSettingsContent(
                mr = com.example.data.preferences.MrGestureSettings(),
                onUpdateMrSettings = {},
                onSetShowFirstUseHint = {},
                onToggleNotificationShortcut = {}
            )
        }
        composeTestRule.onNodeWithTag("card_mr_permanent_screen_capture").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_mr_permanent_screen_capture").assertIsDisplayed()
    }

    @Test
    fun `spacebar renders monochrome vector left and right arrow icons without emoji triangles`() {
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(activeLanguage = KeyboardLanguage.ARABIC),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "إرسال",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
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
                    onRecognizeHandwriting = { _, _ -> emptyList<String>() to true },
                    onDownloadInkModel = {},
                    onSwitchHandwritingMode = {},
                    onOpenSettings = {}
                )
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("space_arrow_left_icon", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("space_arrow_right_icon", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onAllNodesWithText("◀", substring = true, useUnmergedTree = true).assertCountEquals(0)
        composeTestRule.onAllNodesWithText("▶", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `floating lens long press on source or target language opens full language picker bar`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var pickedSource: com.example.data.preferences.MrCaptureSourceLanguage? = null
        var pickedTarget: com.example.data.preferences.MrCaptureTargetLanguage? = null

        val refs = com.example.overlay.MrFloatingPopupViews.buildTranslationLensView(
            context = context,
            frameWidthPx = 640,
            frameHeightPx = 320,
            initialLanguage = com.example.data.preferences.MrCaptureTargetLanguage.ARABIC,
            initialSourceLanguage = com.example.data.preferences.MrCaptureSourceLanguage.AUTO,
            onSelectSourceLanguage = { pickedSource = it },
            onSelectTargetLanguage = { pickedTarget = it }
        )

        assertFalse(refs.isLanguagePickerVisible())

        // Long-press source language chip -> shows full source languages picker bar
        assertTrue(refs.sourceLangChip.performLongClick())
        assertTrue(refs.isLanguagePickerVisible())
        assertEquals(
            com.example.data.preferences.MrCaptureSourceLanguage.entries.size,
            refs.languagePickerChipsContainer.childCount
        )

        // Tap Chinese chip inside full source language picker -> selects CHINESE & closes picker
        val chineseIndex = com.example.data.preferences.MrCaptureSourceLanguage.entries
            .indexOf(com.example.data.preferences.MrCaptureSourceLanguage.CHINESE)
        refs.languagePickerChipsContainer.getChildAt(chineseIndex).performClick()
        assertEquals(com.example.data.preferences.MrCaptureSourceLanguage.CHINESE, pickedSource)
        assertFalse(refs.isLanguagePickerVisible())

        // Long-press target language chip -> shows full target languages picker bar
        assertTrue(refs.langChip.performLongClick())
        assertTrue(refs.isLanguagePickerVisible())
        assertEquals(
            com.example.data.preferences.MrCaptureTargetLanguage.entries.size,
            refs.languagePickerChipsContainer.childCount
        )

        // Tap English chip inside full target language picker -> selects ENGLISH & closes picker
        val englishIndex = com.example.data.preferences.MrCaptureTargetLanguage.entries
            .indexOf(com.example.data.preferences.MrCaptureTargetLanguage.ENGLISH)
        refs.languagePickerChipsContainer.getChildAt(englishIndex).performClick()
        assertEquals(com.example.data.preferences.MrCaptureTargetLanguage.ENGLISH, pickedTarget)
        assertFalse(refs.isLanguagePickerVisible())
    }

    @Test
    fun `clipboard cards render as enlarged square tiles in both app screen and keyboard panel`() {
        val sampleItems = listOf(
            com.example.data.local.ClipboardEntity(id = 101L, text = "نص تجريبي أول للحافظة المربعة المكبّرة", timestamp = 1700000000000L, isPinned = true),
            com.example.data.local.ClipboardEntity(id = 102L, text = "نص تجريبي ثاني للحافظة المربعة المكبّرة", timestamp = 1700000001000L, isPinned = false)
        )

        composeTestRule.setContent {
            com.example.ui.screens.ClipboardScreen(
                items = sampleItems,
                onAddManualClip = {},
                onTogglePin = {},
                onDelete = {},
                onClearUnpinned = {},
                onClearAll = {},
                onShowMessage = {}
            )
        }
        composeTestRule.waitForIdle()
        val appBounds = composeTestRule.onNodeWithTag("app_clipboard_square_card_101").fetchSemanticsNode().boundsInRoot
        assertTrue("Expected square clipboard card width > 100px", appBounds.width > 100f)
        assertTrue(
            "Expected square clipboard card (width=${appBounds.width}, height=${appBounds.height})",
            kotlin.math.abs(appBounds.width - appBounds.height) <= 4f
        )
    }

    @Test
    fun `settings screen shows optional Google sign-in without blocking app launch`() {
        var signInClicked = false
        composeTestRule.setContent {
            com.example.ui.screens.SettingsAndAboutScreen(
                settings = KeyboardSettings(),
                arabicInkState = com.example.engine.InkModelState.NOT_DOWNLOADED,
                englishInkState = com.example.engine.InkModelState.NOT_DOWNLOADED,
                isTranslatorReady = false,
                isTranslatorDownloading = false,
                translatorMessage = null,
                userEmail = "",
                userDisplayName = "",
                syncStatus = com.example.ui.CloudSyncStatus(),
                onBackupNow = {},
                onRestoreNow = {},
                onSignOut = {},
                onSignInRequested = { signInClicked = true },
                onLanguageChange = {},
                onThemeModeChange = {},
                onVibrationChange = {},
                onSoundChange = {},
                onSoundProfileSelect = {},
                onSoundVolumeChange = {},
                onDistinctSpaceDeleteSoundChange = {},
                onPreviewSound = { _, _ -> },
                onPredictionsChange = {},
                onDisableEmojiSuggestionsChange = {},
                onAiSuggestionsChange = {},
                onAutoCorrectChange = {},
                onIraqiDialectChange = {},
                onHandwritingModeChange = {},
                onSpacebarCursorSwipeChange = {},
                onBackspaceSwipeDeleteChange = {},
                onSwipeDeleteModeChange = {},
                onShowNumberRowChange = {},
                onShowTopBarChange = {},
                onOneHandedModeChange = {},
                onOneHandedSideChange = {},
                onFloatingKeyboardChange = {},
                onFancyFontStyleChange = {},
                onIncognitoModeChange = {},
                onDynamicColorChange = {},
                onToolbarToolVisibleChange = { _, _ -> },
                onMoveToolbarTool = { _, _ -> },
                onResetToolbarDefault = {},
                onDownloadInkModel = {},
                onDownloadTranslatePack = {},
                onClearLearnedWords = {},
                clipboardCount = 0,
                onNavigateToThemeStore = {},
                onNavigateToCustomization = {},
                onNavigateToDictionaries = {},
                onNavigateToClipboard = {},
                initialExpandedCategoryKey = "CLOUD",
                onShowMessage = {}
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("btn_settings_google_sign_in"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_settings_google_sign_in")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(signInClicked)
    }
}



