package com.example.engine

import android.os.Build
import android.util.Log
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.KeyboardLanguage
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout

enum class OnDeviceAiStatus {
    CHECKING,
    READY,
    DOWNLOADABLE,
    DOWNLOADING,
    UNSUPPORTED
}

data class OnDeviceAiState(
    val status: OnDeviceAiStatus = OnDeviceAiStatus.UNSUPPORTED,
    val bytesDownloaded: Long = 0L,
    val statusLabelAr: String = "المصحح المحلي الذكي نشط"
)

/**
 * On-device Generative AI engine backed by Google ML Kit GenAI Prompt API (Gemini Nano via AICore).
 *
 * Works strictly offline with zero APK size bloat (model weights are managed by Android AICore).
 * On devices below API 26 or without AICore/Gemini Nano hardware support, gracefully reports
 * [OnDeviceAiStatus.UNSUPPORTED] so [AiProofreadEngine] seamlessly uses [OfflineAiProofreadEngine]
 * + [OfflineSmartSpellEngine].
 */
class OnDeviceAiProofreadEngine(
    private val customBackend: OnDevicePromptBackend? = null
) {
    interface OnDevicePromptBackend {
        suspend fun checkStatus(): OnDeviceAiStatus
        suspend fun download(onProgress: (Long) -> Unit): Boolean
        suspend fun warmup()
        suspend fun generateText(prompt: String, temperature: Float, maxOutputTokens: Int): String?
        fun close()
    }

    private val backend: OnDevicePromptBackend by lazy {
        customBackend ?: MlKitGeminiNanoBackend()
    }

    private val _state = MutableStateFlow(OnDeviceAiState())
    val state: StateFlow<OnDeviceAiState> = _state.asStateFlow()

    @Volatile
    private var lastCheckedStatus: OnDeviceAiStatus? = null

    fun isReady(): Boolean = _state.value.status == OnDeviceAiStatus.READY

    suspend fun refreshStatus(): OnDeviceAiStatus {
        val status = try {
            withTimeout(ON_DEVICE_STATUS_TIMEOUT_MS) {
                backend.checkStatus()
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "On-device AICore status check timed out; using universal Smart Offline engine")
            OnDeviceAiStatus.UNSUPPORTED
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "On-device AICore status check failed; using universal Smart Offline engine", t)
            OnDeviceAiStatus.UNSUPPORTED
        }
        lastCheckedStatus = status
        _state.value = _state.value.copy(
            status = status,
            statusLabelAr = labelFor(status)
        )
        return status
    }

    suspend fun warmUpIfReady() {
        val status = lastCheckedStatus ?: refreshStatus()
        if (status == OnDeviceAiStatus.READY) {
            runCatching { backend.warmup() }
        }
    }

    /**
     * Triggers on-device Gemini Nano download via Android AICore when supported and downloadable.
     * Returns true if ready after completion, false if unsupported or failed.
     */
    suspend fun downloadIfSupported(): Boolean {
        val status = refreshStatus()
        if (status == OnDeviceAiStatus.READY) return true
        if (status != OnDeviceAiStatus.DOWNLOADABLE && status != OnDeviceAiStatus.DOWNLOADING) {
            return false
        }
        _state.value = _state.value.copy(
            status = OnDeviceAiStatus.DOWNLOADING,
            statusLabelAr = "جارٍ تنزيل نموذج الذكاء الاصطناعي المحلي (Gemini Nano)..."
        )
        val ok = runCatching {
            backend.download { bytes ->
                _state.value = _state.value.copy(
                    status = OnDeviceAiStatus.DOWNLOADING,
                    bytesDownloaded = bytes,
                    statusLabelAr = if (bytes > 0L) {
                        val mb = bytes / (1024 * 1024)
                        "جارٍ تنزيل Gemini Nano (${mb} MB)..."
                    } else {
                        "جارٍ تنزيل نموذج الذكاء الاصطناعي المحلي..."
                    }
                )
            }
        }.getOrDefault(false)

        val finalStatus = if (ok) OnDeviceAiStatus.READY else refreshStatus()
        lastCheckedStatus = finalStatus
        _state.value = _state.value.copy(
            status = finalStatus,
            statusLabelAr = labelFor(finalStatus)
        )
        if (finalStatus == OnDeviceAiStatus.READY) {
            runCatching { backend.warmup() }
        }
        return finalStatus == OnDeviceAiStatus.READY
    }

    /**
     * Runs contextual offline proofreading with On-Device Gemini Nano when ready,
     * taking both the original text and the smart local pre-cleaned draft so both engines
     * collaborate for maximum accuracy.
     */
    suspend fun proofread(
        originalText: String,
        smartPreCleaned: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): String? {
        val status = lastCheckedStatus ?: refreshStatus()
        if (status != OnDeviceAiStatus.READY) return null
        if (originalText.length > MAX_ON_DEVICE_INPUT_CHARS) return null

        val prompt = buildOnDeviceProofreadPrompt(originalText, smartPreCleaned, language, dialect)
        return try {
            val raw = withTimeout(ON_DEVICE_PROOFREAD_TIMEOUT_MS) {
                backend.generateText(
                    prompt = prompt,
                    temperature = 0.15f,
                    maxOutputTokens = 256
                )
            }
            sanitizeOnDeviceProofreadOutput(raw, originalText)
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "On-device AI proofread timed out; keeping smart offline correction", e)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "On-device AI proofread failed; keeping smart offline correction", t)
            null
        }
    }

    /**
     * Generates contextual offline rewrite alternatives using On-Device Gemini Nano when ready.
     */
    suspend fun generateAlternatives(
        originalText: String,
        currentCorrection: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): List<AiProofreadAlternative> {
        val status = lastCheckedStatus ?: refreshStatus()
        if (status != OnDeviceAiStatus.READY) return emptyList()
        if (originalText.length > MAX_ON_DEVICE_INPUT_CHARS) return emptyList()

        val prompt = buildOnDeviceAlternativesPrompt(originalText, currentCorrection, language, dialect)
        return try {
            val raw = withTimeout(ON_DEVICE_ALT_TIMEOUT_MS) {
                backend.generateText(
                    prompt = prompt,
                    temperature = 0.35f,
                    maxOutputTokens = 256
                )
            } ?: return emptyList()
            parseOnDeviceAlternatives(raw, originalText, language)
        } catch (e: TimeoutCancellationException) {
            emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "On-device AI alternatives failed", t)
            emptyList()
        }
    }

    fun close() {
        runCatching { backend.close() }
    }

    private fun buildOnDeviceProofreadPrompt(
        originalText: String,
        smartPreCleaned: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): String {
        val isArabic = originalText.any { it in '\u0600'..'\u06FF' } || language == KeyboardLanguage.ARABIC
        return if (isArabic) {
            val dialectHint = when (dialect) {
                AiProofreadDialect.MSA -> "العربية الفصحى السليمة"
                AiProofreadDialect.IRAQI -> "اللهجة العراقية الطبيعية"
                AiProofreadDialect.EGYPTIAN -> "اللهجة المصرية الطبيعية"
                AiProofreadDialect.GULF -> "اللهجة الخليجية الطبيعية"
                AiProofreadDialect.SYRIAN -> "اللهجة السورية الشامية الطبيعية"
            }
            "صحح الأخطاء الإملائية والنحوية فقط في النص التالي بأسلوب $dialectHint مع الحفاظ على المعنى الأصلي كاملاً بدون شرح أو إضافات. أعد النص المصحح فقط:\n$smartPreCleaned"
        } else {
            "Proofread and fix spelling and grammar errors in this text while keeping the exact meaning. Return ONLY the corrected text with no commentary:\n$smartPreCleaned"
        }
    }

    private fun buildOnDeviceAlternativesPrompt(
        originalText: String,
        currentCorrection: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): String {
        val isArabic = originalText.any { it in '\u0600'..'\u06FF' } || language == KeyboardLanguage.ARABIC
        val base = currentCorrection.ifBlank { originalText }
        return if (isArabic) {
            "اكتب صياغتين مختلفتين وطبيعيتين للجملة التالية بـ${dialect.labelAr} (سطر واحد لكل صياغة بدون ترقيم أو شرح):\n$base"
        } else {
            "Rewrite this message in 2 distinct natural ways (one polite, one concise). Output ONLY 2 lines with no numbering or labels:\n$base"
        }
    }

    internal fun sanitizeOnDeviceProofreadOutput(raw: String?, originalText: String): String? {
        val cleaned = raw
            ?.trim()
            ?.removePrefix("\"")?.removeSuffix("\"")
            ?.removePrefix("«")?.removeSuffix("»")
            ?.trim()
            ?: return null
        if (cleaned.isEmpty()) return null
        // Reject hallucinated multi-paragraph chatter or truncated fragments
        if (cleaned.length < (originalText.trim().length * 0.45f).toInt().coerceAtLeast(2)) return null
        if (cleaned.length > (originalText.trim().length * 2.4f).toInt().coerceAtLeast(120)) return null
        val lower = cleaned.lowercase()
        if (lower.startsWith("sure,") || lower.startsWith("here is") || lower.startsWith("corrected:")) {
            val afterColon = cleaned.substringAfter(':', "").trim()
            if (afterColon.isNotEmpty()) return afterColon
        }
        return cleaned
    }

    private fun parseOnDeviceAlternatives(
        raw: String,
        originalText: String,
        language: KeyboardLanguage
    ): List<AiProofreadAlternative> {
        val isArabic = originalText.any { it in '\u0600'..'\u06FF' } || language == KeyboardLanguage.ARABIC
        val labels = if (isArabic) {
            listOf("صياغة ذكية محلية", "أسلوب طبيعي بديل", "صياغة محلية مختصرة")
        } else {
            listOf("On-Device Natural", "On-Device Concise", "On-Device Polished")
        }
        return raw.lines()
            .map { line ->
                line.trim()
                    .replace(Regex("^[-*•\\d]+[.)\\s-]+"), "")
                    .trim('"', '«', '»', ' ')
            }
            .filter { it.length >= 3 && it.length <= (originalText.length * 2.5f).toInt().coerceAtLeast(140) }
            .distinct()
            .take(3)
            .mapIndexed { idx, text ->
                AiProofreadAlternative(
                    title = labels.getOrElse(idx) { labels.last() },
                    text = text
                )
            }
    }

    private fun labelFor(status: OnDeviceAiStatus): String = when (status) {
        OnDeviceAiStatus.READY -> "Gemini Nano المحلي جاهز + المصحح الذكي ✓"
        OnDeviceAiStatus.DOWNLOADABLE -> "Gemini Nano متاح للتنزيل على هذا الجهاز"
        OnDeviceAiStatus.DOWNLOADING -> "جارٍ تنزيل Gemini Nano المحلي..."
        OnDeviceAiStatus.CHECKING -> "جارٍ فحص دعم الذكاء المحلي..."
        OnDeviceAiStatus.UNSUPPORTED -> "المصحح المحلي الذكي نشط (الجهاز لا يدعم Gemini Nano)"
    }

    private class MlKitGeminiNanoBackend : OnDevicePromptBackend {
        @Volatile
        private var client: GenerativeModel? = null

        private fun getOrCreateClient(): GenerativeModel? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
            return client ?: synchronized(this) {
                client ?: runCatching { Generation.getClient() }.getOrNull()?.also { client = it }
            }
        }

        override suspend fun checkStatus(): OnDeviceAiStatus {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return OnDeviceAiStatus.UNSUPPORTED
            val model = getOrCreateClient() ?: return OnDeviceAiStatus.UNSUPPORTED
            return when (runCatching { model.checkStatus() }.getOrDefault(FeatureStatus.UNAVAILABLE)) {
                FeatureStatus.AVAILABLE -> OnDeviceAiStatus.READY
                FeatureStatus.DOWNLOADABLE -> OnDeviceAiStatus.DOWNLOADABLE
                FeatureStatus.DOWNLOADING -> OnDeviceAiStatus.DOWNLOADING
                else -> OnDeviceAiStatus.UNSUPPORTED
            }
        }

        override suspend fun download(onProgress: (Long) -> Unit): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val model = getOrCreateClient() ?: return false
            var completed = false
            model.download().collect { dl ->
                when (dl) {
                    is DownloadStatus.DownloadStarted -> onProgress(0L)
                    is DownloadStatus.DownloadProgress -> onProgress(dl.totalBytesDownloaded)
                    DownloadStatus.DownloadCompleted -> completed = true
                    is DownloadStatus.DownloadFailed -> {
                        Log.w(TAG, "Gemini Nano download failed: ${dl.e.message}")
                        completed = false
                    }
                }
            }
            return completed
        }

        override suspend fun warmup() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            runCatching { getOrCreateClient()?.warmup() }
        }

        override suspend fun generateText(
            prompt: String,
            temperature: Float,
            maxOutputTokens: Int
        ): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
            val model = getOrCreateClient() ?: return null
            val request = generateContentRequest(TextPart(prompt)) {
                this.temperature = temperature
                this.maxOutputTokens = maxOutputTokens
                this.candidateCount = 1
            }
            val response = model.generateContent(request)
            return response.candidates.firstOrNull()?.text
        }

        override fun close() {
            synchronized(this) {
                runCatching { client?.close() }
                client = null
            }
        }
    }

    companion object {
        private const val TAG = "OnDeviceAiProofread"
        private const val ON_DEVICE_STATUS_TIMEOUT_MS = 1_500L
        private const val ON_DEVICE_PROOFREAD_TIMEOUT_MS = 5_000L
        private const val ON_DEVICE_ALT_TIMEOUT_MS = 6_000L
        private const val MAX_ON_DEVICE_INPUT_CHARS = 1_200

        @Volatile
        private var sharedInstance: OnDeviceAiProofreadEngine? = null

        fun shared(): OnDeviceAiProofreadEngine {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: OnDeviceAiProofreadEngine().also { sharedInstance = it }
            }
        }
    }
}
