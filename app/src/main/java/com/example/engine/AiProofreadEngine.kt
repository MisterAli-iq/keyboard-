package com.example.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.data.ai.PersonalGeminiClient
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.KeyboardLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class AiProofreadTier(val badgeAr: String) {
    CLOUD("ذكاء سحابي"),
    ON_DEVICE_LLM("بدون نت • نموذج Qwen المحلي"),
    ON_DEVICE_HYBRID("بدون نت • Gemini Nano + مصحح ذكي"),
    SMART_OFFLINE("بدون نت • مصحح ذكي")
}

@Immutable
data class AiProofreadAlternative(
    val title: String,
    val text: String
)

@Immutable
data class AiProofreadSession(
    val originalText: String,
    val appliedText: String,
    val dialect: AiProofreadDialect = AiProofreadDialect.MSA,
    val usedOfflinePack: Boolean = false,
    val tier: AiProofreadTier = if (usedOfflinePack) AiProofreadTier.SMART_OFFLINE else AiProofreadTier.CLOUD,
    val alternatives: List<AiProofreadAlternative> = emptyList()
)

enum class AiOverlayMode {
    PROOFREAD,
    SMART_REPLY
}

@Immutable
data class AiProofreadUiState(
    val mode: AiOverlayMode = AiOverlayMode.PROOFREAD,
    val isProofreading: Boolean = false,
    val isScanningScreen: Boolean = false,
    val hasActiveProofread: Boolean = false,
    val hasActiveSmartReply: Boolean = false,
    val showAlternativesWindow: Boolean = false,
    val isLoadingAlternatives: Boolean = false,
    val selectedDialect: AiProofreadDialect = AiProofreadDialect.MSA,
    val usedOfflinePack: Boolean = false,
    val tier: AiProofreadTier = if (usedOfflinePack) AiProofreadTier.SMART_OFFLINE else AiProofreadTier.CLOUD,
    val alternatives: List<AiProofreadAlternative> = emptyList(),
    val appliedText: String = "",
    val originalText: String = "",
    val conversationSummary: String = "",
    val alternativesError: String? = null
)

sealed interface AiProofreadResult {
    data class Success(
        val correctedText: String,
        val usedOfflinePack: Boolean = false,
        val tier: AiProofreadTier = if (usedOfflinePack) AiProofreadTier.SMART_OFFLINE else AiProofreadTier.CLOUD
    ) : AiProofreadResult

    data class Error(val message: String, val isTimeout: Boolean = false) : AiProofreadResult
}

sealed interface AiAlternativesResult {
    data class Success(
        val alternatives: List<AiProofreadAlternative>,
        val usedOfflinePack: Boolean = false,
        val tier: AiProofreadTier = if (usedOfflinePack) AiProofreadTier.SMART_OFFLINE else AiProofreadTier.CLOUD
    ) : AiAlternativesResult

    data class Error(val message: String, val isTimeout: Boolean = false) : AiAlternativesResult
}

/**
 * 3-tier hybrid full-text AI proofreader and 4-dialect (MSA / Iraqi / Egyptian / Gulf)
 * 2-to-6 alternative-rewrite generator:
 * 1. Online: Firebase AI Logic (`Firebase.ai`) cloud Gemini models.
 * 2. Offline Hybrid: On-Device Gemini Nano (ML Kit GenAI Prompt API via AICore) paired with
 *    [OfflineAiProofreadEngine] + [OfflineSmartSpellEngine] pre-cleaning and post-polishing.
 * 3. Offline Universal: Upgraded [OfflineAiProofreadEngine] + [OfflineSmartSpellEngine]
 *    (glued-word splitting, keyboard-proximity Damerau-Levenshtein, 50K lexicon & user words).
 */
class AiProofreadEngine internal constructor(
    private val appContext: Context? = null,
    private val onDeviceEngine: OnDeviceAiProofreadEngine = OnDeviceAiProofreadEngine.shared(),
    private val cloudProofreadRunner: (suspend (String) -> String)? = null,
    private val cloudAlternativesRunner: (suspend (String) -> String)? = null,
    private val onlineCheckOverride: (() -> Boolean)? = null
) {
    constructor() : this(null, OnDeviceAiProofreadEngine.shared(), null, null, null)
    constructor(appContext: Context?) : this(appContext, OnDeviceAiProofreadEngine.shared(), null, null, null)
    constructor(
        appContext: Context?,
        onDeviceEngine: OnDeviceAiProofreadEngine
    ) : this(appContext, onDeviceEngine, null, null, null)

    private val proofreadSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "correctedText" to Schema.string(
                    description = "The complete accurately corrected text in the requested dialect/language with original meaning and line breaks preserved."
                )
            )
        )
    }

    private val alternativesSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "alternatives" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string(
                                description = "Short 2-4 word style label in the text's language"
                            ),
                            "text" to Schema.string(
                                description = "Complete alternative corrected and rewritten text in the requested dialect"
                            )
                        )
                    ),
                    description = "Between 2 and 6 distinct, natural, high-precision corrected and rephrased versions in the requested dialect."
                )
            )
        )
    }

    private val proofreadSystemInstruction by lazy {
        content {
            text(
                """
                Expert Arabic & English keyboard proofreader supporting 4 Arabic dialects:
                - MSA (الفصحى)
                - Iraqi (اللهجة العراقية)
                - Egyptian (اللهجة المصرية)
                - Gulf (اللهجة الخليجية)
                Fix spelling, typos, hamza, missing letters, and grammar accurately while respecting the requested dialect when the text is Arabic.
                Keep proper names, numbers, emojis, exact intent, and line breaks intact.
                Return ONLY the complete corrected text in JSON field `correctedText` with no commentary.
                """.trimIndent()
            )
        }
    }

    private val alternativesSystemInstruction by lazy {
        content {
            text(
                """
                Expert Arabic & English editor fluent in Modern Standard Arabic (فصحى), Iraqi (عراقية), Egyptian (مصرية), and Gulf (خليجية) dialects.
                Given the original text, primary correction, and requested target dialect, return between 2 and 6 DISTINCT complete revisions in JSON `alternatives` (aim for 4 to 6 diverse options whenever possible, minimum 2):
                - Faithful spelling & grammar correction in the requested dialect
                - Natural smooth phrasing in the requested dialect
                - Polite & respectful phrasing in the requested dialect
                - Concise & direct phrasing in the requested dialect
                - Warm & expressive phrasing in the requested dialect
                - Balanced/polished revision in the requested dialect
                Every Arabic revision MUST authentically match the requested dialect. Preserve full meaning, proper names, numbers, emojis, and line breaks. Give each item a concise 2-4 word `title` in the text's language. Return JSON only.
                """.trimIndent()
            )
        }
    }

    private fun buildProofreadConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = proofreadSchema
        maxOutputTokens = 4096
        temperature = 0.15f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildAlternativesConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = alternativesSchema
        maxOutputTokens = 4096
        temperature = 0.45f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    // Ultra-fast primary model (gemini-3.5-flash-lite with MINIMAL thinking) for near-instant keyboard UX
    private val fastPrimaryProofreadModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_PRIMARY_MODEL_NAME,
            generationConfig = buildProofreadConfig(ThinkingLevel.MINIMAL),
            systemInstruction = proofreadSystemInstruction
        )
    }

    // Flagship automatic fallback (gemini-4-hydrogen with LOW thinking — never MINIMAL)
    private val fallbackProofreadModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FLAGSHIP_FALLBACK_MODEL_NAME,
            generationConfig = buildProofreadConfig(ThinkingLevel.LOW),
            systemInstruction = proofreadSystemInstruction
        )
    }

    private val fastPrimaryAlternativesModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_PRIMARY_MODEL_NAME,
            generationConfig = buildAlternativesConfig(ThinkingLevel.MINIMAL),
            systemInstruction = alternativesSystemInstruction
        )
    }

    private val fallbackAlternativesModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FLAGSHIP_FALLBACK_MODEL_NAME,
            generationConfig = buildAlternativesConfig(ThinkingLevel.LOW),
            systemInstruction = alternativesSystemInstruction
        )
    }

    private data class CachedProofread(
        val text: String,
        val usedOfflinePack: Boolean,
        val tier: AiProofreadTier
    )

    private data class CachedAlternatives(
        val items: List<AiProofreadAlternative>,
        val usedOfflinePack: Boolean,
        val tier: AiProofreadTier
    )

    private val cacheLock = Any()
    private val proofreadCache = object : LinkedHashMap<String, CachedProofread>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedProofread>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }
    private val alternativesCache = object : LinkedHashMap<String, CachedAlternatives>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAlternatives>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    /**
     * Safely initializes the lazy Firebase AI model instances off the UI thread after App Check setup
     * so the very first long-press on (Ai) avoids SDK/client cold-start overhead.
     */
    fun warmUp() {
        runCatching {
            fastPrimaryProofreadModel
            fastPrimaryAlternativesModel
            ensureOfflinePackReady()
        }
    }

    suspend fun warmUpOnDevice() {
        runCatching { onDeviceEngine.warmUpIfReady() }
    }

    fun close() {
        runCatching { onDeviceEngine.close() }
    }

    private fun ensureOfflinePackReady(): Boolean {
        if (!OfflineAiProofreadEngine.isLoaded()) {
            val ctx = appContext
            if (ctx != null) {
                runCatching {
                    ExtraPackManager.getInstance(ctx.applicationContext).ensureAiProofreadPackLoaded()
                }
            }
        }
        // OfflineAiProofreadEngine + OfflineSmartSpellEngine always work on 100% of devices
        // even before any external pack is downloaded, so offline Ai proofreading never fails.
        return true
    }

    internal fun isNetworkOnlineAndValidated(): Boolean {
        onlineCheckOverride?.let { return it() }
        val ctx = appContext ?: return true
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }

    private suspend fun tryOfflineProofread(
        originalText: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): AiProofreadResult.Success? {
        if (!ensureOfflinePackReady()) return null
        // Step 1: Smart local pre-clean (glued-word splitting, keyboard-proximity fuzzy fixes, 50K lexicon)
        val smartDraft = OfflineAiProofreadEngine.proofread(
            text = originalText,
            language = language,
            dialect = dialect
        )
        if (smartDraft.isBlank()) return null

        // Step 1.5: Standalone downloaded full local LLM (works on all Android phones, zero keys)
        val localLlm = appContext?.let { LocalLlmModelManager.getInstance(it) } ?: LocalLlmModelManager.loadedOrNull()
        if (localLlm != null && localLlm.isReadyToRun()) {
            val llmPrompt = buildProofreadPrompt(originalText, language, dialect)
            val llmOutput = runCatching {
                localLlm.generateText(
                    prompt = llmPrompt,
                    systemInstruction = "أنت مدقق لغوي محترف. أعد النص المصحّح فقط بدون أي شرح أو مقدمات أو علامات تنصيص.",
                    temperature = 0.25,
                    maxOutputTokens = 512,
                    preferFast = true
                )
            }.getOrNull()
            if (!llmOutput.isNullOrBlank()) {
                val cleanedLlm = llmOutput.trim().removeSurrounding("\"").removeSurrounding("«", "»").trim()
                if (cleanedLlm.isNotBlank()) {
                    return AiProofreadResult.Success(
                        correctedText = cleanedLlm,
                        usedOfflinePack = true,
                        tier = AiProofreadTier.ON_DEVICE_LLM
                    )
                }
            }
        }

        // Step 2: Collaborate with On-Device Gemini Nano when ready on supported devices
        val nanoOutput = runCatching {
            onDeviceEngine.proofread(
                originalText = originalText,
                smartPreCleaned = smartDraft,
                language = language,
                dialect = dialect
            )
        }.getOrNull()

        if (!nanoOutput.isNullOrBlank()) {
            val polished = OfflineAiProofreadEngine.polishOnDeviceAiOutput(
                aiText = nanoOutput,
                language = language,
                dialect = dialect
            ).ifBlank { nanoOutput }
            return AiProofreadResult.Success(
                correctedText = polished,
                usedOfflinePack = true,
                tier = AiProofreadTier.ON_DEVICE_HYBRID
            )
        }

        // Step 3: Universal Smart Offline result (works on all Android devices)
        return AiProofreadResult.Success(
            correctedText = smartDraft,
            usedOfflinePack = true,
            tier = AiProofreadTier.SMART_OFFLINE
        )
    }

    private suspend fun tryOfflineAlternatives(
        originalText: String,
        currentCorrection: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): AiAlternativesResult.Success? {
        if (!ensureOfflinePackReady()) return null
        val smartItems = OfflineAiProofreadEngine.generateAlternatives(
            originalText = originalText,
            currentCorrection = currentCorrection,
            language = language,
            dialect = dialect
        )
        val nanoItems = runCatching {
            onDeviceEngine.generateAlternatives(
                originalText = originalText,
                currentCorrection = currentCorrection,
                language = language,
                dialect = dialect
            )
        }.getOrDefault(emptyList())

        val combined = LinkedHashMap<String, AiProofreadAlternative>()
        for (item in nanoItems) {
            val polished = OfflineAiProofreadEngine.polishOnDeviceAiOutput(item.text, language, dialect)
                .ifBlank { item.text }
            val key = polished.replace(" ", "").lowercase()
            combined.putIfAbsent(key, item.copy(text = polished))
        }
        for (item in smartItems) {
            val key = item.text.replace(" ", "").lowercase()
            combined.putIfAbsent(key, item)
        }

        val finalItems = combined.values.take(MAX_ALTERNATIVES)
        val usedHybrid = nanoItems.isNotEmpty()
        return if (finalItems.isNotEmpty()) {
            AiAlternativesResult.Success(
                alternatives = finalItems,
                usedOfflinePack = true,
                tier = if (usedHybrid) AiProofreadTier.ON_DEVICE_HYBRID else AiProofreadTier.SMART_OFFLINE
            )
        } else {
            null
        }
    }

    suspend fun proofreadFullText(
        originalText: String,
        language: KeyboardLanguage,
        iraqiDialectEnabled: Boolean = true,
        dialect: AiProofreadDialect = if (iraqiDialectEnabled) AiProofreadDialect.IRAQI else AiProofreadDialect.MSA,
        bypassCache: Boolean = false
    ): AiProofreadResult {
        val cleaned = originalText.trim()
        if (cleaned.isEmpty()) {
            return AiProofreadResult.Error("اكتب نصاً أولاً لتصحيحه بالذكاء الاصطناعي.")
        }

        val online = isNetworkOnlineAndValidated()
        val cacheKey = buildProofreadCacheKey(originalText, language, dialect)
        if (!bypassCache) {
            val cached = synchronized(cacheLock) { proofreadCache[cacheKey] }
            if (cached != null && cached.text.isNotBlank() && (!cached.usedOfflinePack || !online)) {
                return AiProofreadResult.Success(
                    correctedText = cached.text,
                    usedOfflinePack = cached.usedOfflinePack,
                    tier = cached.tier
                )
            }
        }

        // Honor 3-way AI execution mode (LOCAL_ONLY / AUTO_LOCAL_FIRST / CLOUD_FIRST)
        if (cloudProofreadRunner == null) {
            val mode = (appContext?.let { LocalLlmModelManager.getInstance(it) } ?: LocalLlmModelManager.loadedOrNull())
                ?.getExecutionMode() ?: com.example.data.preferences.AiExecutionMode.AUTO_LOCAL_FIRST
            if (mode != com.example.data.preferences.AiExecutionMode.CLOUD_FIRST) {
                tryOfflineProofread(originalText, language, dialect)?.let { offlineRes ->
                    synchronized(cacheLock) {
                        proofreadCache[cacheKey] = CachedProofread(offlineRes.correctedText, true, offlineRes.tier)
                    }
                    return offlineRes
                }
                if (mode == com.example.data.preferences.AiExecutionMode.LOCAL_ONLY || !online) {
                    return AiProofreadResult.Error(OFFLINE_PACK_MISSING_MSG)
                }
            } else if (!online) {
                tryOfflineProofread(originalText, language, dialect)?.let { offlineRes ->
                    synchronized(cacheLock) {
                        proofreadCache[cacheKey] = CachedProofread(offlineRes.correctedText, true, offlineRes.tier)
                    }
                    return offlineRes
                }
                return AiProofreadResult.Error(OFFLINE_PACK_MISSING_MSG)
            }
        }

        val prompt = buildProofreadPrompt(
            originalText = originalText,
            language = language,
            dialect = dialect
        )

        return try {
            val rawJson = when {
                cloudProofreadRunner != null -> cloudProofreadRunner.invoke(prompt)
                else -> {
                    runWithFallback(
                        primary = fastPrimaryProofreadModel,
                        fallback = fallbackProofreadModel
                    ) { model ->
                        val buffer = StringBuilder()
                        model.generateContentStream(prompt).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                buffer.append(delta)
                            }
                        }
                        buffer.toString()
                    }
                }
            }

            if (rawJson.isBlank()) {
                return tryOfflineProofread(originalText, language, dialect)
                    ?: AiProofreadResult.Error("لم يُرجع الذكاء الاصطناعي نصاً مصححاً.")
            }

            val corrected = parseProofreadJson(rawJson)
            if (corrected.isNullOrBlank()) {
                tryOfflineProofread(originalText, language, dialect)
                    ?: AiProofreadResult.Error("تعذّرت قراءة النص المصحح من الذكاء الاصطناعي.")
            } else {
                synchronized(cacheLock) {
                    proofreadCache[cacheKey] = CachedProofread(corrected, false, AiProofreadTier.CLOUD)
                }
                AiProofreadResult.Success(
                    correctedText = corrected,
                    usedOfflinePack = false,
                    tier = AiProofreadTier.CLOUD
                )
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "AI full-text proofread timed out (weak internet); checking offline AI pack", e)
            tryOfflineProofread(originalText, language, dialect) ?: AiProofreadResult.Error(
                message = "الإنترنت ضعيف ولم يتم تنزيل حزمة التصحيح بدون نت بعد. نزّلها من الإعدادات.",
                isTimeout = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || isCancellationThrowable(t)) {
                throw CancellationException("Proofread request cancelled", t)
            }
            // Log every cloud failure explicitly for diagnostics, then rescue with the real
            // local hybrid engine (On-Device Gemini Nano + 50K Smart Offline proofreader) so
            // devices without App Check attestation / Play Services / regional cloud access
            // still proofread accurately instead of leaving the (Ai) button non-functional.
            Log.e(TAG, "Cloud AI full-text proofread failed; rescuing with local hybrid engine", t)
            tryOfflineProofread(originalText, language, dialect)?.let { offlineRes ->
                synchronized(cacheLock) {
                    proofreadCache[cacheKey] = CachedProofread(offlineRes.correctedText, true, offlineRes.tier)
                }
                return offlineRes
            }
            AiProofreadResult.Error(
                message = friendlyErrorMessage(t, "تعذّر تصحيح النص بالذكاء الاصطناعي.")
            )
        }
    }

    suspend fun generateTwoAlternatives(
        originalText: String,
        currentCorrection: String,
        language: KeyboardLanguage,
        iraqiDialectEnabled: Boolean = true,
        dialect: AiProofreadDialect = if (iraqiDialectEnabled) AiProofreadDialect.IRAQI else AiProofreadDialect.MSA,
        bypassCache: Boolean = false,
        silent: Boolean = false
    ): AiAlternativesResult = generateAlternatives(
        originalText = originalText,
        currentCorrection = currentCorrection,
        language = language,
        dialect = dialect,
        bypassCache = bypassCache,
        silent = silent
    )

    suspend fun generateAlternatives(
        originalText: String,
        currentCorrection: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect = AiProofreadDialect.MSA,
        bypassCache: Boolean = false,
        silent: Boolean = false
    ): AiAlternativesResult {
        if (originalText.isBlank() && currentCorrection.isBlank()) {
            return AiAlternativesResult.Error("لا يوجد نص لتوليد اقتراحات تعديل له.")
        }

        val online = isNetworkOnlineAndValidated()
        val cacheKey = buildAlternativesCacheKey(originalText, currentCorrection, language, dialect)
        if (!bypassCache) {
            val cached = synchronized(cacheLock) { alternativesCache[cacheKey] }
            if (cached != null && cached.items.isNotEmpty() && (!cached.usedOfflinePack || !online)) {
                return AiAlternativesResult.Success(
                    alternatives = cached.items,
                    usedOfflinePack = cached.usedOfflinePack,
                    tier = cached.tier
                )
            }
        }

        // Honor 3-way AI execution mode (LOCAL_ONLY / AUTO_LOCAL_FIRST / CLOUD_FIRST)
        if (cloudAlternativesRunner == null) {
            val mode = (appContext?.let { LocalLlmModelManager.getInstance(it) } ?: LocalLlmModelManager.loadedOrNull())
                ?.getExecutionMode() ?: com.example.data.preferences.AiExecutionMode.AUTO_LOCAL_FIRST
            if (mode != com.example.data.preferences.AiExecutionMode.CLOUD_FIRST) {
                tryOfflineAlternatives(originalText, currentCorrection, language, dialect)?.let { offlineRes ->
                    synchronized(cacheLock) {
                        alternativesCache[cacheKey] = CachedAlternatives(offlineRes.alternatives, true, offlineRes.tier)
                    }
                    return offlineRes
                }
                if (mode == com.example.data.preferences.AiExecutionMode.LOCAL_ONLY || !online) {
                    return AiAlternativesResult.Error(OFFLINE_PACK_MISSING_MSG)
                }
            } else if (!online) {
                tryOfflineAlternatives(originalText, currentCorrection, language, dialect)?.let { offlineRes ->
                    synchronized(cacheLock) {
                        alternativesCache[cacheKey] = CachedAlternatives(offlineRes.alternatives, true, offlineRes.tier)
                    }
                    return offlineRes
                }
                return AiAlternativesResult.Error(OFFLINE_PACK_MISSING_MSG)
            }
        }

        val prompt = buildAlternativesPrompt(
            originalText = originalText,
            currentCorrection = currentCorrection,
            language = language,
            dialect = dialect
        )

        return try {
            val rawJson = when {
                cloudAlternativesRunner != null -> cloudAlternativesRunner.invoke(prompt)
                else -> {
                    runWithFallback(
                        primary = fastPrimaryAlternativesModel,
                        fallback = fallbackAlternativesModel
                    ) { model ->
                        val buffer = StringBuilder()
                        model.generateContentStream(prompt).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                buffer.append(delta)
                            }
                        }
                        buffer.toString()
                    }
                }
            }

            if (rawJson.isBlank()) {
                return tryOfflineAlternatives(originalText, currentCorrection, language, dialect)
                    ?: AiAlternativesResult.Error("لم يُرجع الذكاء الاصطناعي اقتراحات تعديل.")
            }

            val items = parseAlternativesJson(rawJson, language = language)
            if (items.isEmpty()) {
                tryOfflineAlternatives(originalText, currentCorrection, language, dialect)
                    ?: AiAlternativesResult.Error("تعذّرت قراءة اقتراحات التعديل.")
            } else {
                synchronized(cacheLock) {
                    alternativesCache[cacheKey] = CachedAlternatives(items, false, AiProofreadTier.CLOUD)
                }
                AiAlternativesResult.Success(
                    alternatives = items,
                    usedOfflinePack = false,
                    tier = AiProofreadTier.CLOUD
                )
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (!silent) {
                Log.w(TAG, "AI alternatives timed out (weak internet); checking offline AI pack", e)
            }
            tryOfflineAlternatives(originalText, currentCorrection, language, dialect) ?: AiAlternativesResult.Error(
                message = "الإنترنت ضعيف • نزّل حزمة (تصحيح Ai بدون نت) من الإعدادات للعمل الفوري.",
                isTimeout = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || isCancellationThrowable(t)) {
                throw CancellationException("Alternatives request cancelled", t)
            }
            if (!silent) {
                Log.e(TAG, "Cloud AI alternatives failed; rescuing with local hybrid engine", t)
            }
            tryOfflineAlternatives(originalText, currentCorrection, language, dialect)?.let { offlineRes ->
                synchronized(cacheLock) {
                    alternativesCache[cacheKey] = CachedAlternatives(offlineRes.alternatives, true, offlineRes.tier)
                }
                return offlineRes
            }
            AiAlternativesResult.Error(
                message = friendlyErrorMessage(t, "تعذّر توليد اقتراحات التعديل بالذكاء الاصطناعي.")
            )
        }
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(FAST_PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Fast primary proofread model timed out after ${FAST_PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!currentCoroutineContext().isActive || isCancellationThrowable(e)) {
                throw CancellationException("Primary AI stream cancelled", e)
            }
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Fast primary proofread model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    companion object {
        private const val TAG = "AiProofreadEngine"
        private const val FAST_PRIMARY_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val FLAGSHIP_FALLBACK_MODEL_NAME = "gemini-4-hydrogen"
        private const val FAST_PRIMARY_TIMEOUT_MS = 7_500L
        private const val FALLBACK_TIMEOUT_MS = 10_000L
        private const val MAX_CACHE_ENTRIES = 36
        const val MIN_ALTERNATIVES = 2
        const val MAX_ALTERNATIVES = 6

        private const val OFFLINE_PACK_MISSING_MSG =
            "لا يوجد اتصال بالإنترنت • نزّل حزمة (تصحيح Ai بدون نت) من الملف الإضافي في الإعدادات للعمل بدون إنترنت."

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
            "timeout",
            "timed out",
            "unable to resolve host",
            "failed to connect",
            "network is unreachable",
            "connection reset",
            "software caused connection abort",
            "no address associated"
        )

        internal fun buildProofreadCacheKey(
            originalText: String,
            language: KeyboardLanguage,
            dialect: AiProofreadDialect
        ): String = "${language.code}|${dialect.code}|${originalText.trim()}"

        internal fun buildProofreadCacheKey(
            originalText: String,
            language: KeyboardLanguage,
            iraqiDialectEnabled: Boolean
        ): String = buildProofreadCacheKey(
            originalText = originalText,
            language = language,
            dialect = if (iraqiDialectEnabled) AiProofreadDialect.IRAQI else AiProofreadDialect.MSA
        )

        internal fun buildAlternativesCacheKey(
            originalText: String,
            currentCorrection: String,
            language: KeyboardLanguage,
            dialect: AiProofreadDialect
        ): String = "${language.code}|${dialect.code}|${originalText.trim()}|${currentCorrection.trim()}"

        internal fun buildAlternativesCacheKey(
            originalText: String,
            currentCorrection: String,
            language: KeyboardLanguage,
            iraqiDialectEnabled: Boolean
        ): String = buildAlternativesCacheKey(
            originalText = originalText,
            currentCorrection = currentCorrection,
            language = language,
            dialect = if (iraqiDialectEnabled) AiProofreadDialect.IRAQI else AiProofreadDialect.MSA
        )

        internal fun isCancellationThrowable(t: Throwable): Boolean {
            var cur: Throwable? = t
            var depth = 0
            while (cur != null && depth < 12) {
                if (cur is CancellationException) return true
                cur = cur.cause
                depth++
            }
            return false
        }

        /**
         * Determines whether a failure is due to offline state, weak/slow internet,
         * or transient transport/availability failure where falling back to the downloaded
         * offline AI pack is appropriate. Never falls back on HTTP 400/401/403 or App Check errors.
         */
        internal fun isOfflineOrWeakNetworkFallbackEligible(t: Throwable): Boolean {
            if (isCancellationThrowable(t)) return false
            // First scan the full cause chain for concrete offline/network/timeout causes
            // (including App Check token fetches failing due to offline DNS/socket errors).
            var scan: Throwable? = t
            var scanDepth = 0
            while (scan != null && scanDepth < 10) {
                val msg = scan.message.orEmpty().lowercase()
                if (scan is UnknownHostException ||
                    scan is SocketTimeoutException ||
                    scan is IOException ||
                    scan is TimeoutCancellationException ||
                    scan is RequestTimeoutException ||
                    scan is QuotaExceededException ||
                    "unable to resolve host" in msg ||
                    "failed to connect" in msg ||
                    "network is unreachable" in msg ||
                    "no address associated" in msg ||
                    "connection reset" in msg ||
                    "timed out" in msg ||
                    "timeout" in msg ||
                    "offline" in msg
                ) {
                    return true
                }
                scan = scan.cause
                scanDepth++
            }
            var cur: Throwable? = t
            var depth = 0
            while (cur != null && depth < 10) {
                val msg = cur.message.orEmpty().lowercase()
                if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                    return false
                }
                if (cur is Exception && isTransientAiFailure(cur)) {
                    return true
                }
                cur = cur.cause
                depth++
            }
            return false
        }

        private fun friendlyErrorMessage(t: Throwable, fallbackAr: String): String {
            return PersonalGeminiClient.diagnoseArabicError(
                t = t,
                fallbackAr = fallbackAr,
                includeKeyHint = true
            )
        }

        internal fun isTransientAiFailure(e: Exception): Boolean {
            if (isCancellationThrowable(e)) return false
            if (e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            if (e is UnknownException) {
                val message = (e.message.orEmpty() + " " + e.cause?.message.orEmpty()).lowercase()
                if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                    return false
                }
                return true
            }
            if (e is ServerException) {
                val message = e.message.orEmpty().lowercase()
                if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                    return false
                }
                return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                    TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
            }
            return false
        }

        fun buildProofreadPrompt(
            originalText: String,
            language: KeyboardLanguage,
            dialect: AiProofreadDialect
        ): String {
            val langHint = if (language == KeyboardLanguage.ARABIC) {
                "Arabic — Target Dialect: ${dialect.englishPromptName}"
            } else {
                "English (if Arabic text is present, use ${dialect.englishPromptName})"
            }
            return buildString {
                append("Lang: ").append(langHint).append('\n')
                append("Correct accurately:\n")
                append(originalText)
            }
        }

        fun buildProofreadPrompt(
            originalText: String,
            language: KeyboardLanguage,
            iraqiDialectEnabled: Boolean
        ): String = buildProofreadPrompt(
            originalText = originalText,
            language = language,
            dialect = if (iraqiDialectEnabled) AiProofreadDialect.IRAQI else AiProofreadDialect.MSA
        )

        fun buildAlternativesPrompt(
            originalText: String,
            currentCorrection: String,
            language: KeyboardLanguage,
            dialect: AiProofreadDialect
        ): String {
            val langHint = if (language == KeyboardLanguage.ARABIC) {
                "Arabic — Target Dialect: ${dialect.englishPromptName}"
            } else {
                "English (if Arabic text is present, use ${dialect.englishPromptName})"
            }
            return buildString {
                append("Lang: ").append(langHint).append('\n')
                append("Original:\n").append(originalText).append("\n\n")
                append("Primary correction:\n").append(currentCorrection).append("\n\n")
                append("Provide 2 to 6 distinct complete revisions in ")
                append(dialect.englishPromptName)
                append(" (prefer 4 to 6 diverse high-quality options when available).")
            }
        }

        fun buildAlternativesPrompt(
            originalText: String,
            currentCorrection: String,
            language: KeyboardLanguage,
            iraqiDialectEnabled: Boolean
        ): String = buildAlternativesPrompt(
            originalText = originalText,
            currentCorrection = currentCorrection,
            language = language,
            dialect = if (iraqiDialectEnabled) AiProofreadDialect.IRAQI else AiProofreadDialect.MSA
        )

        fun parseProofreadJson(rawJson: String): String? {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return null
            val root = JSONObject(trimmed)
            val text = root.optString("correctedText", "").trim()
            return text.ifEmpty { null }
        }

        fun parseAlternativesJson(
            rawJson: String,
            language: KeyboardLanguage = KeyboardLanguage.ARABIC
        ): List<AiProofreadAlternative> {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()
            val root = JSONObject(trimmed)
            val arr = root.optJSONArray("alternatives") ?: return emptyList()
            val results = ArrayList<AiProofreadAlternative>(MAX_ALTERNATIVES)
            val seen = HashSet<String>()
            val isArabic = language == KeyboardLanguage.ARABIC
            val defaultArabicTitles = listOf(
                "تصحيح إملائي دقيق",
                "صياغة أكثر سلاسة",
                "أسلوب لبق ومهذّب",
                "صياغة مختصرة ومباشرة",
                "أسلوب ودي وتعبيري",
                "صياغة واضحة ومتوازنة"
            )
            val defaultEnglishTitles = listOf(
                "Accurate Correction",
                "Smoother Phrasing",
                "Polite & Professional",
                "Concise & Direct",
                "Warm & Friendly",
                "Polished Revision"
            )

            for (i in 0 until arr.length()) {
                if (results.size >= MAX_ALTERNATIVES) break
                val itemObj = arr.optJSONObject(i) ?: continue
                val text = itemObj.optString("text", "").trim()
                if (text.isEmpty()) continue
                if (!seen.add(text)) continue
                val idx = results.size
                val defaultTitle = if (isArabic) {
                    defaultArabicTitles.getOrElse(idx) { "اقتراح ${idx + 1}" }
                } else {
                    defaultEnglishTitles.getOrElse(idx) { "Option ${idx + 1}" }
                }
                val title = itemObj.optString("title", "").trim().ifEmpty { defaultTitle }
                results.add(AiProofreadAlternative(title = title, text = text))
            }
            return results
        }
    }
}
