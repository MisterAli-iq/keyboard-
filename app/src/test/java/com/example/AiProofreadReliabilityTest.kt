package com.example

import android.os.Build
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.SurroundingText
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.KeyboardLanguage
import com.example.engine.AiAlternativesResult
import com.example.engine.AiProofreadEngine
import com.example.engine.AiProofreadResult
import com.example.engine.AiProofreadTier
import com.example.engine.OnDeviceAiProofreadEngine
import com.example.engine.OnDeviceAiStatus
import com.example.ime.AiProofreadEditorHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiProofreadReliabilityTest {

    @Test
    fun `same-editor onStartInput restart preserves active proofread job and session while switching editors resets`() {
        val whatsappEditor = AiProofreadEditorHelper.EditorIdentity("com.whatsapp", 101, EditorInfo.TYPE_CLASS_TEXT)
        val telegramEditor = AiProofreadEditorHelper.EditorIdentity("org.telegram.messenger", 101, EditorInfo.TYPE_CLASS_TEXT)
        val otherField = AiProofreadEditorHelper.EditorIdentity("com.whatsapp", 202, EditorInfo.TYPE_CLASS_TEXT)

        assertTrue(
            "Restarting input on same editor during active proofread must NOT cancel AI job/session",
            AiProofreadEditorHelper.shouldPreserveProofreadStateOnRestart(
                restarting = true,
                previousEditor = whatsappEditor,
                incomingEditor = whatsappEditor,
                hasActiveJobOrSession = true,
                isWithinReplaceGuard = false
            )
        )
        assertTrue(
            "Replace guard window on same editor must preserve proofread session",
            AiProofreadEditorHelper.shouldPreserveProofreadStateOnRestart(
                restarting = false,
                previousEditor = whatsappEditor,
                incomingEditor = whatsappEditor,
                hasActiveJobOrSession = true,
                isWithinReplaceGuard = true
            )
        )
        assertFalse(
            "Switching to another app must reset proofread state",
            AiProofreadEditorHelper.shouldPreserveProofreadStateOnRestart(
                restarting = true,
                previousEditor = whatsappEditor,
                incomingEditor = telegramEditor,
                hasActiveJobOrSession = true,
                isWithinReplaceGuard = true
            )
        )
        assertFalse(
            "Switching to another field in same app must reset proofread state",
            AiProofreadEditorHelper.shouldPreserveProofreadStateOnRestart(
                restarting = true,
                previousEditor = whatsappEditor,
                incomingEditor = otherField,
                hasActiveJobOrSession = true,
                isWithinReplaceGuard = true
            )
        )
        assertFalse(
            "No active job/session should not preserve stale state",
            AiProofreadEditorHelper.shouldPreserveProofreadStateOnRestart(
                restarting = true,
                previousEditor = whatsappEditor,
                incomingEditor = whatsappEditor,
                hasActiveJobOrSession = false,
                isWithinReplaceGuard = true
            )
        )
    }

    @Test
    fun `readAllEditorText steps down large cursor caps, honors positive hintMaxChars, and falls back to recent context`() {
        val view = EditText(ApplicationProvider.getApplicationContext())

        // 1. Strict InputConnection rejecting > 4000 chars and returning null for extracted/surrounding text
        val strictCappedIc = object : BaseInputConnection(view, false) {
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? = null
            override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence? {
                return if (length > 4_000) null else "انشاء الله "
            }
            override fun getSelectedText(flags: Int): CharSequence? = null
            override fun getTextAfterCursor(length: Int, flags: Int): CharSequence? {
                return if (length > 4_000) null else "بخير"
            }
        }
        assertEquals(
            "انشاء الله بخير",
            AiProofreadEditorHelper.readAllEditorText(strictCappedIc)
        )

        // 2. Editor requiring positive hintMaxChars in ExtractedTextRequest
        val extractedHintIc = object : BaseInputConnection(view, false) {
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? {
                if (request == null || request.hintMaxChars <= 0) return null
                return ExtractedText().apply { text = "مرحبا بكم" }
            }
        }
        assertEquals(
            "مرحبا بكم",
            AiProofreadEditorHelper.readAllEditorText(extractedHintIc)
        )

        // 3. Editor blocking all reads -> falls back to recentContextBuffer
        val opaqueIc = object : BaseInputConnection(view, false) {
            override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? = null
            override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence? = null
            override fun getSelectedText(flags: Int): CharSequence? = null
            override fun getTextAfterCursor(length: Int, flags: Int): CharSequence? = null
        }
        assertEquals(
            "السلام عليكم",
            AiProofreadEditorHelper.readAllEditorText(opaqueIc, fallbackRecentContext = "  السلام عليكم  ")
        )
    }

    @Test
    fun `replaceAllEditorText runs selectAll outside beginBatchEdit on opaque editors and avoids selectAll when cursor spans are readable`() {
        val view = EditText(ApplicationProvider.getApplicationContext())

        // 1. Opaque editor (no readable spans) -> must invoke selectAll OUTSIDE beginBatchEdit
        var inBatchEdit = false
        var selectAllCalled = false
        var selectAllCalledInsideBatch = false
        var committedText: String? = null
        val opaqueIc = object : BaseInputConnection(view, false) {
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? = null
            override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence? = null
            override fun getSelectedText(flags: Int): CharSequence? = null
            override fun getTextAfterCursor(length: Int, flags: Int): CharSequence? = null
            override fun beginBatchEdit(): Boolean {
                inBatchEdit = true
                return true
            }
            override fun endBatchEdit(): Boolean {
                inBatchEdit = false
                return true
            }
            override fun performContextMenuAction(id: Int): Boolean {
                if (id == android.R.id.selectAll) {
                    selectAllCalled = true
                    if (inBatchEdit) selectAllCalledInsideBatch = true
                }
                return true
            }
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                committedText = text?.toString()
                return true
            }
        }

        assertTrue(AiProofreadEditorHelper.replaceAllEditorText(opaqueIc, "النص المصحح"))
        assertTrue("Expected selectAll fallback on opaque editor", selectAllCalled)
        assertFalse("selectAll MUST NOT be called inside beginBatchEdit()", selectAllCalledInsideBatch)
        assertEquals("النص المصحح", committedText)

        // 2. Normal editor with readable spans -> deletes surrounding text without triggering selectAll popup
        var normalSelectAllCalled = false
        var deletedBefore = -1
        var deletedAfter = -1
        var normalCommitted: String? = null
        val normalIc = object : BaseInputConnection(view, false) {
            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SurroundingText("انشاء الله", 5, 5, 0)
                } else null
            }
            override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence = "انشاء"
            override fun getSelectedText(flags: Int): CharSequence? = null
            override fun getTextAfterCursor(length: Int, flags: Int): CharSequence = " الله"
            override fun performContextMenuAction(id: Int): Boolean {
                if (id == android.R.id.selectAll) normalSelectAllCalled = true
                return true
            }
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                deletedBefore = beforeLength
                deletedAfter = afterLength
                return true
            }
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                normalCommitted = text?.toString()
                return true
            }
        }

        assertTrue(AiProofreadEditorHelper.replaceAllEditorText(normalIc, "إن شاء الله"))
        assertFalse("Readable editor should replace via deleteSurroundingText without ActionMode selectAll", normalSelectAllCalled)
        assertEquals(5, deletedBefore)
        assertEquals(5, deletedAfter)
        assertEquals("إن شاء الله", normalCommitted)
    }

    @Test
    fun `cloud HTTP 403 and App Check errors rescue with local hybrid proofreader while cloud failover stays strict`() = runBlocking {
        // Strict cloud-to-cloud failover rule: 403/App Check is NOT a transient cloud failure
        assertFalse(AiProofreadEngine.isTransientAiFailure(RuntimeException("HTTP 403 App Check token is invalid")))
        assertFalse(AiProofreadEngine.isTransientAiFailure(RuntimeException("HTTP 401 Unauthorized")))
        assertFalse(AiProofreadEngine.isOfflineOrWeakNetworkFallbackEligible(RuntimeException("HTTP 403 App Check token is invalid")))

        val unsupportedLocalBackend = object : OnDeviceAiProofreadEngine.OnDevicePromptBackend {
            override suspend fun checkStatus(): OnDeviceAiStatus = OnDeviceAiStatus.UNSUPPORTED
            override suspend fun download(onProgress: (Long) -> Unit): Boolean = false
            override suspend fun warmup() {}
            override suspend fun generateText(prompt: String, temperature: Float, maxOutputTokens: Int): String? = null
            override fun close() {}
        }
        val onDevice = OnDeviceAiProofreadEngine(unsupportedLocalBackend)

        val engine = AiProofreadEngine(
            appContext = null,
            onDeviceEngine = onDevice,
            cloudProofreadRunner = {
                throw RuntimeException("HTTP 403 App Check token is invalid on sideloaded APK")
            },
            cloudAlternativesRunner = {
                throw RuntimeException("HTTP 403 App Check token is invalid on sideloaded APK")
            },
            onlineCheckOverride = { true }
        )

        val res = engine.proofreadFullText(
            originalText = "انشاء الله اذهب الى المدرسة لكن الجو حار",
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )
        assertTrue("Expected local hybrid rescue instead of failure, got $res", res is AiProofreadResult.Success)
        val success = res as AiProofreadResult.Success
        assertTrue(success.usedOfflinePack)
        assertEquals(AiProofreadTier.SMART_OFFLINE, success.tier)
        assertTrue("Expected corrected إن شاء الله, got: ${success.correctedText}", success.correctedText.contains("إن شاء الله"))
        assertTrue("Expected corrected إلى, got: ${success.correctedText}", success.correctedText.contains("إلى"))

        val alts = engine.generateAlternatives(
            originalText = "انشاء الله اراك غدا",
            currentCorrection = "إن شاء الله أراك غداً",
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )
        assertTrue("Expected local alternatives rescue, got $alts", alts is AiAlternativesResult.Success)
        assertTrue((alts as AiAlternativesResult.Success).alternatives.isNotEmpty())
    }

    @Test
    fun `hanging AICore checkStatus times out swiftly and falls back to UNSUPPORTED`() = runBlocking {
        val hangingBackend = object : OnDeviceAiProofreadEngine.OnDevicePromptBackend {
            override suspend fun checkStatus(): OnDeviceAiStatus {
                delay(15_000L)
                return OnDeviceAiStatus.READY
            }
            override suspend fun download(onProgress: (Long) -> Unit): Boolean = false
            override suspend fun warmup() {}
            override suspend fun generateText(prompt: String, temperature: Float, maxOutputTokens: Int): String? = null
            override fun close() {}
        }
        val engine = OnDeviceAiProofreadEngine(hangingBackend)
        val start = System.currentTimeMillis()
        val status = engine.refreshStatus()
        val elapsed = System.currentTimeMillis() - start

        assertEquals(OnDeviceAiStatus.UNSUPPORTED, status)
        assertTrue("Expected fast timeout under 4s, took ${elapsed}ms", elapsed < 4_000L)
    }
}
