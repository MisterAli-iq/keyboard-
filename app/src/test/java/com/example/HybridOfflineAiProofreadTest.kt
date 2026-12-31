package com.example

import com.example.data.local.PersonalWordEntity
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.KeyboardLanguage
import com.example.data.repository.PredictionDictionarySnapshot
import com.example.engine.AiProofreadEngine
import com.example.engine.AiProofreadTier
import com.example.engine.OfflineAiProofreadEngine
import com.example.engine.OfflineSmartSpellEngine
import com.example.engine.OnDeviceAiProofreadEngine
import com.example.engine.OnDeviceAiStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridOfflineAiProofreadTest {

    @Test
    fun `smart offline engine fixes glued negation, 3-char transposition, Arabic-Latin glue, and ض-ظ`() {
        val raw = "لماذا عند عدم توفر انترنت لاصحح زرAi ملث عندما يكون نت"
        val corrected = OfflineAiProofreadEngine.proofread(
            text = raw,
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )

        assertTrue("Expected 'لا يصحح' in: $corrected", corrected.contains("لا يصحح"))
        assertTrue("Expected 'زر Ai' separated in: $corrected", corrected.contains("زر Ai"))
        assertTrue("Expected 'مثل' in: $corrected", corrected.contains("مثل"))
        assertTrue("Expected 'إنترنت' in: $corrected", corrected.contains("إنترنت"))
    }

    @Test
    fun `smart offline engine fixes Arabic ض-ظ and fuzzy keyboard typos`() {
        val raw = "لاتضهر الحافضه تبطيق ذالك"
        val corrected = OfflineAiProofreadEngine.proofread(
            text = raw,
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )

        assertTrue("Expected 'لا تظهر' in: $corrected", corrected.contains("لا تظهر"))
        assertTrue("Expected 'الحافظة' in: $corrected", corrected.contains("الحافظة"))
        assertTrue("Expected 'تطبيق' in: $corrected", corrected.contains("تطبيق"))
        assertTrue("Expected 'ذلك' in: $corrected", corrected.contains("ذلك"))
    }

    @Test
    fun `smart offline engine splits glued English words and fixes transpositions`() {
        val raw = "howareyou teh mesage becuase"
        val corrected = OfflineAiProofreadEngine.proofread(
            text = raw,
            language = KeyboardLanguage.ENGLISH,
            dialect = AiProofreadDialect.MSA
        )

        assertTrue("Expected 'How are you' in: $corrected", corrected.startsWith("How are you"))
        assertTrue("Expected 'the message' in: $corrected", corrected.contains("the message"))
        assertTrue("Expected 'because' in: $corrected", corrected.contains("because"))
    }

    @Test
    fun `smart offline engine respects user personal vocabulary and avoids corrupting custom names`() {
        OfflineSmartSpellEngine.updateUserVocabulary(
            PredictionDictionarySnapshot(
                iraqiWords = emptyList(),
                personalWords = listOf(PersonalWordEntity(word = "بغدادنا", normalizedWord = "بغدادنا")),
                learnedWords = emptyList()
            )
        )
        val corrected = OfflineAiProofreadEngine.proofread(
            text = "مرحبا بغدادنا",
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )
        assertTrue("Expected custom personal word preserved in: $corrected", corrected.contains("بغدادنا"))
        OfflineSmartSpellEngine.updateUserVocabulary(
            PredictionDictionarySnapshot(emptyList(), emptyList(), emptyList())
        )
    }

    @Test
    fun `on-device Gemini Nano engine collaborates with Smart Offline pre-clean and post-polish`() = runBlocking {
        var capturedPrompt = ""
        val fakeBackend = object : OnDeviceAiProofreadEngine.OnDevicePromptBackend {
            override suspend fun checkStatus(): OnDeviceAiStatus = OnDeviceAiStatus.READY
            override suspend fun download(onProgress: (Long) -> Unit): Boolean = true
            override suspend fun warmup() {}
            override suspend fun generateText(prompt: String, temperature: Float, maxOutputTokens: Int): String {
                capturedPrompt = prompt
                return if (prompt.contains("صياغتين")) {
                    "لماذا لا يصحح زر Ai بدون إنترنت بنفس الدقة؟\nكيف نجعل التصحيح ممتازاً بدون إنترنت؟"
                } else {
                    "لماذا لا يصحح زر Ai بدون إنترنت مثل وجود النت؟"
                }
            }
            override fun close() {}
        }

        val onDevice = OnDeviceAiProofreadEngine(customBackend = fakeBackend)
        assertEquals(OnDeviceAiStatus.READY, onDevice.refreshStatus())

        val smartDraft = OfflineAiProofreadEngine.proofread(
            text = "لماذا لاصحح زرAi ملث النت",
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )
        val nanoRes = onDevice.proofread(
            originalText = "لماذا لاصحح زرAi ملث النت",
            smartPreCleaned = smartDraft,
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )
        assertNotNull(nanoRes)
        assertTrue("Gemini Nano should receive smart pre-cleaned text", capturedPrompt.contains("لا يصحح"))

        val polished = OfflineAiProofreadEngine.polishOnDeviceAiOutput(
            aiText = nanoRes!!,
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )
        assertTrue(polished.contains("لا يصحح"))
        assertTrue(polished.contains("زر Ai"))

        val alts = onDevice.generateAlternatives(
            originalText = "لماذا لاصحح زرAi ملث النت",
            currentCorrection = polished,
            language = KeyboardLanguage.ARABIC,
            dialect = AiProofreadDialect.MSA
        )
        assertEquals(2, alts.size)
        assertFalse(alts.first().text.isBlank())
    }

    @Test
    fun `on-device engine gracefully falls back to UNSUPPORTED without crashing when AICore absent`() = runBlocking {
        val fakeUnsupported = object : OnDeviceAiProofreadEngine.OnDevicePromptBackend {
            override suspend fun checkStatus(): OnDeviceAiStatus = OnDeviceAiStatus.UNSUPPORTED
            override suspend fun download(onProgress: (Long) -> Unit): Boolean = false
            override suspend fun warmup() {}
            override suspend fun generateText(prompt: String, temperature: Float, maxOutputTokens: Int): String? = null
            override fun close() {}
        }
        val onDevice = OnDeviceAiProofreadEngine(customBackend = fakeUnsupported)
        assertEquals(OnDeviceAiStatus.UNSUPPORTED, onDevice.refreshStatus())
        assertEquals(
            null,
            onDevice.proofread("لاصحح", "لا يصحح", KeyboardLanguage.ARABIC, AiProofreadDialect.MSA)
        )
        assertEquals("بدون نت • مصحح ذكي", AiProofreadTier.SMART_OFFLINE.badgeAr)
        assertEquals("بدون نت • Gemini Nano + مصحح ذكي", AiProofreadTier.ON_DEVICE_HYBRID.badgeAr)
    }
}
