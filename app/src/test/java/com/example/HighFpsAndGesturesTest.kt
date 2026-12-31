package com.example

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.example.data.preferences.AiButtonPosition
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.MrGestureSettings
import com.example.data.preferences.MrRowDisplayOption
import com.example.engine.InkModelState
import com.example.engine.SoundKeyKind
import com.example.ime.DisplayRefreshRateHelper
import com.example.ime.ImeActionCallbacks
import com.example.ime.ImeKeyboardPanel
import com.example.ime.KeyType
import com.example.ime.NumberRowContentMode
import com.example.ime.TouchDownFeedbackDeduplicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HighFpsAndGesturesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun baseCallbacks(
        onKeyText: (String) -> Unit = {},
        onKeyTouchDown: (KeyType) -> Unit = {},
        onMoveCursor: (Int, Int) -> Unit = { _, _ -> },
        onSelectAll: () -> Unit = {},
        onCopySelection: () -> Unit = {},
        onPasteFromSystem: () -> Unit = {},
        onCut: () -> Unit = {},
        onInsertQuickText: (String) -> Unit = {},
        onSetKeyboardHeight: (Float) -> Unit = {},
        onOpenSettings: () -> Unit = {},
        onShowKeyboardPicker: () -> Unit = {},
        onSetShowTopBar: (Boolean) -> Unit = {},
        onSetShowNumberRow: (Boolean) -> Unit = {},
        onSetMrRowDisplayOptions: (List<MrRowDisplayOption>) -> Unit = {}
    ) = ImeActionCallbacks(
        onKeyText = onKeyText,
        onKeyTouchDown = onKeyTouchDown,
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
        onMoveCursor = onMoveCursor,
        onSelectAll = onSelectAll,
        onCopySelection = onCopySelection,
        onPasteFromSystem = onPasteFromSystem,
        onCut = onCut,
        onInsertQuickText = onInsertQuickText,
        onSetKeyboardHeight = onSetKeyboardHeight,
        onOpenSettings = onOpenSettings,
        onShowKeyboardPicker = onShowKeyboardPicker,
        onSetShowTopBar = onSetShowTopBar,
        onSetShowNumberRow = onSetShowNumberRow,
        onSetMrRowDisplayOptions = onSetMrRowDisplayOptions
    )

    @Test
    fun `display refresh rate helper picks highest refresh mode at matching resolution and deduplicator prevents double feedback`() {
        val modes = listOf(
            DisplayRefreshRateHelper.DisplayModeSpec(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 60f),
            DisplayRefreshRateHelper.DisplayModeSpec(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 120f),
            DisplayRefreshRateHelper.DisplayModeSpec(modeId = 3, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 144f)
        )
        val chosen = DisplayRefreshRateHelper.selectHighestRefreshRateMode(modes, 1080, 2400)
        assertEquals(2, chosen?.modeId)
        assertEquals(120f, chosen?.refreshRate ?: 0f, 0.01f)
        assertNull(DisplayRefreshRateHelper.selectHighestRefreshRateMode(emptyList(), 1080, 2400))

        var fakeClock = 1000L
        val dedup = TouchDownFeedbackDeduplicator(windowMs = 200L, clockMs = { fakeClock })
        dedup.recordTouchDown(SoundKeyKind.NORMAL)
        fakeClock = 1045L
        assertTrue(dedup.consumeIfAlreadyPlayedOnTouchDown(SoundKeyKind.NORMAL))
        assertFalse(dedup.consumeIfAlreadyPlayedOnTouchDown(SoundKeyKind.NORMAL))
        dedup.recordTouchDown(SoundKeyKind.SPACE)
        assertFalse(dedup.consumeIfAlreadyPlayedOnTouchDown(SoundKeyKind.DELETE))
        fakeClock = 1500L
        assertFalse(dedup.consumeIfAlreadyPlayedOnTouchDown(SoundKeyKind.SPACE))
        assertEquals(SoundKeyKind.DELETE, TouchDownFeedbackDeduplicator.soundKindForKeyType(KeyType.DELETE))
        assertEquals(SoundKeyKind.SPACE, TouchDownFeedbackDeduplicator.soundKindForKeyType(KeyType.SPACE))
        assertEquals(SoundKeyKind.NORMAL, TouchDownFeedbackDeduplicator.soundKindForKeyType(KeyType.CHAR))
    }

    @Test
    fun `mr tap cycles numbers to suggestions to scrollable format strip with all controls and fires instant touch down`() {
        assertEquals(NumberRowContentMode.SUGGESTIONS, NumberRowContentMode.NUMBERS.next())
        assertEquals(NumberRowContentMode.FORMAT, NumberRowContentMode.SUGGESTIONS.next())
        assertEquals(NumberRowContentMode.NUMBERS, NumberRowContentMode.FORMAT.next())

        val cursorMoves = mutableListOf<Pair<Int, Int>>()
        var selectAllCount = 0
        var copyCount = 0
        var pasteCount = 0
        var cutCount = 0
        val insertedTexts = mutableListOf<String>()
        val heights = mutableListOf<Float>()
        val touchDownTypes = mutableListOf<KeyType>()

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    showNumberRow = true,
                    mrGestureSettings = MrGestureSettings(showFirstUseHint = false)
                ),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "إدخال",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                isPreviewMode = true,
                callbacks = baseCallbacks(
                    onKeyTouchDown = { touchDownTypes.add(it) },
                    onMoveCursor = { dx, dy -> cursorMoves.add(dx to dy) },
                    onSelectAll = { selectAllCount += 1 },
                    onCopySelection = { copyCount += 1 },
                    onPasteFromSystem = { pasteCount += 1 },
                    onCut = { cutCount += 1 },
                    onInsertQuickText = { insertedTexts.add(it) },
                    onSetKeyboardHeight = { heights.add(it) }
                )
            )
        }

        // Starts in Numbers mode
        composeTestRule.onNodeWithTag("key_1").assertIsDisplayed()

        // Tap 1: Numbers -> Suggestions
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()
        assertTrue(touchDownTypes.contains(KeyType.TOOLS))

        // Tap 2: Suggestions -> Format strip
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("format_strip_bar").assertIsDisplayed()

        // Exercise direction & clipboard buttons + scroll to brackets & height controls
        val formatBar = composeTestRule.onNodeWithTag("format_strip_bar")
        listOf(
            "format_strip_right",
            "format_strip_left",
            "format_strip_up",
            "format_strip_down",
            "format_strip_select_all",
            "format_strip_copy",
            "format_strip_paste",
            "format_strip_cut",
            "format_strip_guillemets",
            "format_strip_height_up"
        ).forEach { tag ->
            formatBar.performScrollToNode(hasTestTag(tag))
            composeTestRule.onNodeWithTag(tag).performClick()
            composeTestRule.waitForIdle()
        }

        assertEquals(listOf(1 to 0, -1 to 0, 0 to -1, 0 to 1), cursorMoves)
        assertEquals(1, selectAllCount)
        assertEquals(1, copyCount)
        assertEquals(1, pasteCount)
        assertEquals(1, cutCount)
        assertTrue(insertedTexts.contains("«»"))
        assertTrue(heights.isNotEmpty())

        // Tap 3: Format -> Numbers
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("key_1").assertIsDisplayed()
    }

    @Test
    fun `mr long press opens left-side scrollable semicircle from MR through letter alef to 123 without show all button and opens max-4 row customizer`() {
        val persistedMrOptions = mutableListOf<List<MrRowDisplayOption>>()

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    showNumberRow = true,
                    mrGestureSettings = MrGestureSettings(showFirstUseHint = false)
                ),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                isPreviewMode = true,
                callbacks = baseCallbacks(
                    onSetMrRowDisplayOptions = { persistedMrOptions.add(it) }
                )
            )
        }

        // Capture keyboard landmarks (MR top-left, letter ا middle, ?123 bottom-left)
        val mrBounds = composeTestRule.onNodeWithTag("key_tools").fetchSemanticsNode().boundsInRoot
        val alefBounds = composeTestRule.onNodeWithTag("key_ا").fetchSemanticsNode().boundsInRoot
        val symbolsBounds = composeTestRule.onNodeWithTag("key_symbols").fetchSemanticsNode().boundsInRoot

        // Long-press MR opens left-side vertical scrollable semicircle with NO Show All button
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.onNodeWithTag("key_tools").performTouchInput { up() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("mr_arc_tools_popup").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mr_arc_close_btn").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("mr_arc_show_all").assertCountEquals(0)

        // Verify left-side vertical semicircle geometry: MR (top-left) -> letter ا (middle apex) -> ?123 (bottom-left)
        val topNode = composeTestRule.onNodeWithTag("mr_arc_tool_handwriting").fetchSemanticsNode().boundsInRoot
        val midNode = composeTestRule.onNodeWithTag("mr_arc_tool_calculator").fetchSemanticsNode().boundsInRoot
        val bottomNode = composeTestRule.onNodeWithTag("mr_arc_tool_fancy_font").fetchSemanticsNode().boundsInRoot
        val closeNode = composeTestRule.onNodeWithTag("mr_arc_close_btn").fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Middle apex node must bulge RIGHTWARD past top and bottom nodes (midX=${midNode.center.x}, topX=${topNode.center.x}, bottomX=${bottomNode.center.x})",
            midNode.center.x > topNode.center.x + 20f && midNode.center.x > bottomNode.center.x + 20f
        )
        assertTrue(
            "Top node starts near MR and bottom node ends near ?123 (topY=${topNode.center.y}, midY=${midNode.center.y}, bottomY=${bottomNode.center.y})",
            topNode.center.y < midNode.center.y && midNode.center.y < bottomNode.center.y
        )
        assertTrue(
            "Middle apex X should align close to Arabic letter ا (midX=${midNode.center.x}, alefX=${alefBounds.center.x})",
            abs(midNode.center.x - alefBounds.center.x) < 120f
        )
        assertTrue(
            "Top & bottom arc ends stay on the left side near MR and ?123 (mrX=${mrBounds.center.x}, symX=${symbolsBounds.center.x})",
            topNode.center.x < alefBounds.center.x && bottomNode.center.x < alefBounds.center.x
        )
        assertTrue(
            "Interior X cancel button sits inside the left hollow between top & bottom and left of apex",
            closeNode.center.x < midNode.center.x &&
                closeNode.center.y > topNode.center.y &&
                closeNode.center.y < bottomNode.center.y
        )

        // Scroll upward along the semicircle to reveal the remaining tools + MR row customizer tool
        composeTestRule.onAllNodesWithTag("mr_arc_tool_customize_mr_row").assertCountEquals(0)
        composeTestRule.onNodeWithTag("mr_arc_tools_popup").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_arc_tool_mr_notification").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mr_arc_tool_customize_mr_row").assertIsDisplayed()

        // Tap MR row customizer tool -> opens simplified edit-only customization window (max 4 tools)
        composeTestRule.onNodeWithTag("mr_arc_tool_customize_mr_row").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mr_row_customize_dialog").assertIsDisplayed()
        composeTestRule.onNode(hasTestTag("mr_row_customize_counter") and hasText("3 / 4", substring = true))
            .assertIsDisplayed()

        // Add a 4th item (Calculator) -> succeeds (4 / 4)
        composeTestRule.onNodeWithTag("mr_row_customize_list")
            .performScrollToNode(hasTestTag("mr_row_option_calculator"))
        composeTestRule.onNodeWithTag("mr_row_option_calculator").performClick()
        composeTestRule.waitForIdle()
        assertEquals(4, persistedMrOptions.last().size)
        assertTrue(persistedMrOptions.last().contains(MrRowDisplayOption.CALCULATOR))

        // Attempt to add a 5th item (Themes) -> blocked at max 4 and shows limit warning!
        composeTestRule.onNodeWithTag("mr_row_customize_list")
            .performScrollToNode(hasTestTag("mr_row_option_themes"))
        composeTestRule.onNodeWithTag("mr_row_option_themes").performClick()
        composeTestRule.waitForIdle()
        assertEquals(4, persistedMrOptions.last().size)
        assertFalse(persistedMrOptions.last().contains(MrRowDisplayOption.THEMES))
        composeTestRule.onNodeWithTag("mr_row_customize_limit_hint").assertIsDisplayed()

        // Remove Format so selection becomes [NUMBERS, SUGGESTIONS, CALCULATOR]
        composeTestRule.onNodeWithTag("mr_row_customize_list")
            .performScrollToNode(hasTestTag("mr_row_option_format"))
        composeTestRule.onNodeWithTag("mr_row_option_format").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            listOf(MrRowDisplayOption.NUMBERS, MrRowDisplayOption.SUGGESTIONS, MrRowDisplayOption.CALCULATOR),
            persistedMrOptions.last()
        )

        // Close customization dialog & verify MR tap cycles through custom selection (Suggestions -> Calculator!)
        composeTestRule.onNodeWithTag("mr_row_customize_done").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("mr_row_customize_dialog").assertCountEquals(0)

        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("prediction_strip_bar").assertIsDisplayed()

        composeTestRule.onNodeWithTag("key_tools").performTouchInput { click() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("calculator_ime_panel").assertIsDisplayed()
    }

    @Test
    fun `spacebar pull up opens format keeping spacebar in same spot to return and never remembers format after keyboard exit`() {
        val sessionResetTokenState = mutableIntStateOf(0)

        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    showNumberRow = true,
                    mrGestureSettings = MrGestureSettings(showFirstUseHint = false)
                ),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                isPreviewMode = true,
                sessionResetToken = sessionResetTokenState.intValue,
                callbacks = baseCallbacks()
            )
        }

        val initialSpaceBounds = composeTestRule.onNodeWithTag("key_space").fetchSemanticsNode().boundsInRoot

        // 1. Swipe UP on Spacebar -> opens Format panel with Spacebar retained at the same bottom spot
        composeTestRule.onNodeWithTag("key_space").performTouchInput {
            down(center)
            moveBy(Offset(0f, -120f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("format_ime_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("format_spacebar_return").assertIsDisplayed()

        val formatSpaceBounds = composeTestRule.onNodeWithTag("format_spacebar_return").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Format Spacebar must stay horizontally aligned with keyboard Spacebar (initialX=${initialSpaceBounds.center.x}, formatX=${formatSpaceBounds.center.x})",
            abs(formatSpaceBounds.center.x - initialSpaceBounds.center.x) < 40f
        )

        // 2. Swipe UP again on Format's same-spot Spacebar -> returns cleanly back to normal keyboard!
        composeTestRule.onNodeWithTag("format_spacebar_return").performTouchInput {
            down(center)
            moveBy(Offset(0f, -120f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("format_ime_panel").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_space").assertIsDisplayed()

        // 3. Re-open Format via Spacebar pull-up, then simulate exiting & reopening keyboard -> Format MUST NOT be remembered!
        composeTestRule.onNodeWithTag("key_space").performTouchInput {
            down(center)
            moveBy(Offset(0f, -120f))
            up()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("format_ime_panel").assertIsDisplayed()

        sessionResetTokenState.intValue += 1
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("format_ime_panel").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_space").assertIsDisplayed()
    }

    @Test
    fun `long pressing spacebar, enter, symbols 123, and ai displays zero popup buttons`() {
        composeTestRule.setContent {
            ImeKeyboardPanel(
                settings = KeyboardSettings(
                    activeLanguage = KeyboardLanguage.ARABIC,
                    showNumberRow = true,
                    showTopBar = true,
                    aiButtonPosition = AiButtonPosition.BOTTOM_SETTINGS_SLOT,
                    mrGestureSettings = MrGestureSettings(showFirstUseHint = false)
                ),
                suggestions = emptyList(),
                clipboardItems = emptyList(),
                imeActionLabel = "إرسال",
                arabicInkModelState = InkModelState.READY,
                englishInkModelState = InkModelState.READY,
                isPreviewMode = true,
                callbacks = baseCallbacks()
            )
        }

        // 1. Spacebar long-press -> zero popups
        composeTestRule.onNodeWithTag("key_space").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("space_cursor_swipe_pill").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("alt_chars_popup").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_space").performTouchInput { up() }
        composeTestRule.waitForIdle()

        // 2. Enter/Send long-press -> zero enter_quick_popup
        composeTestRule.onNodeWithTag("key_enter").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("enter_quick_popup").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_enter").performTouchInput { up() }
        composeTestRule.waitForIdle()

        // 3. ?123 long-press -> zero symbols_quick_actions_popup
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("symbols_quick_actions_popup").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_symbols").performTouchInput { up() }
        composeTestRule.waitForIdle()

        // 4. Ai long-press (no active proofread) -> zero ai_arc_quick_popup
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("ai_arc_quick_popup").assertCountEquals(0)
        composeTestRule.onNodeWithTag("key_ai_proofread").performTouchInput { up() }
        composeTestRule.waitForIdle()
    }
}
