package com.example.engine

import android.content.Context
import android.util.Log
import com.example.data.ai.PersonalGeminiClient
import com.example.data.preferences.KeyboardLanguage
import com.example.data.repository.ArabicNormalizer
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

sealed interface AiSuggestionResult {
    data class Success(
        val suggestions: List<SuggestionItem>,
        val fromCache: Boolean = false
    ) : AiSuggestionResult

    data class Error(
        val message: String,
        val isTimeout: Boolean = false
    ) : AiSuggestionResult
}

/**
 * Context-aware AI keyboard suggestion engine powered by Firebase AI Logic (`Firebase.ai`).
 * Understands full sentence meaning, active partial word, language (Arabic / English),
 * and dialect (Iraqi colloquial vs Modern Standard Arabic) to produce natural completions,
 * contextual corrections, and smart next-word / short-phrase predictions.
 */
class AiSuggestionEngine(
    private val appContext: Context? = null
) {

    private val suggestionSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "suggestions" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "text" to Schema.string(
                                description = "A single word or short natural continuation (1-3 words max) matching the user's exact language and dialect"
                            ),
                            "kind" to Schema.enumeration(
                                values = listOf("complete", "next", "correction"),
                                description = "complete = finishes the currently typed partial word; next = predicts the next word or short phrase after a space; correction = fixes a contextual spelling mistake in the current word"
                            )
                        )
                    ),
                    description = "Up to 4 highly relevant, context-understanding keyboard suggestions ordered from most likely to least likely"
                )
            )
        )
    }

    private val sharedSystemInstruction by lazy {
        content {
            text(
                """
                You are an ultra-smart mobile keyboard prediction engine modeled on Google Search Autocomplete inside Mr. Keyboard.
                Your job is to deeply understand the meaning, intent, real-world entities, trending/popular phrases, and everyday context of what the user is typing, and suggest the most accurate, widely-used NEXT words or short continuations (1 to 3 words max) that will be APPENDED right after the user's current text.
                Rules:
                1. ALWAYS suggest words or short continuations that come AFTER the user's current word/text (the app keeps the current word and appends the tapped AI suggestion after it with a space). NEVER repeat the current word or words before it.
                2. Think like Google Search Autocomplete in Iraq & the Arab world (and English when typing English):
                   - Prioritize famous real-world entities, names, and trending everyday collocations (e.g. after "رحمة" -> "رياض", "الله", "والديك"; after "كاظم" -> "الساهر"; after "سعر الدولار" -> "اليوم", "في بغداد"; after "ريال" -> "مدريد"; after "الذكاء" -> "الاصطناعي").
                   - Match the user's exact language and dialect (natural Iraqi Arabic when Iraqi dialect is active, crisp Modern Standard Arabic for MSA, natural English for English).
                3. NEVER return random, disconnected, or meaningless filler words. Every suggestion must be a genuinely useful, natural completion of the sentence or search phrase, under 32 characters, with no explanations, quotes, or numbering.
                4. Return between 2 and 4 distinct, non-duplicate suggestions ordered from most popular/likely to least likely.
                """.trimIndent()
            )
        }
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = suggestionSchema
        maxOutputTokens = 4096
        temperature = 0.35f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildConfig(level),
            systemInstruction = sharedSystemInstruction
        )

    // Primary flagship model (gemini-4-hydrogen with ThinkingLevel.LOW — never MINIMAL)
    private val primaryModel: GenerativeModel by lazy {
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    // Ultra-fast interactive model & automatic transient fallback (gemini-3.5-flash-lite with MINIMAL)
    private val fastFallbackModel: GenerativeModel by lazy {
        createModel(modelName = FAST_FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private val cacheLock = Any()
    private val responseCache = object : LinkedHashMap<String, List<SuggestionItem>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SuggestionItem>>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    /**
     * Generates context-understanding suggestions via Firebase AI Logic with streaming and split-timeout failover.
     *
     * @param deepMode When true (explicit AI tap or in-app tester), uses `gemini-4-hydrogen` (`ThinkingLevel.LOW`)
     *   first with failover to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`).
     *   When false (automatic real-time typing), uses `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`)
     *   for minimum keystroke latency with failover to `gemini-4-hydrogen` (`ThinkingLevel.LOW`).
     */
    suspend fun suggestForContext(
        textBeforeCursor: String,
        currentWord: String,
        language: KeyboardLanguage,
        iraqiDialectEnabled: Boolean,
        hiddenNormalized: Set<String> = emptySet(),
        deepMode: Boolean = false,
        bypassCache: Boolean = false
    ): AiSuggestionResult {
        val cleanContext = textBeforeCursor.takeLast(MAX_CONTEXT_CHARS).trimStart()
        val cleanWord = currentWord.trim()
        if (cleanContext.isBlank() && cleanWord.isBlank()) {
            return AiSuggestionResult.Success(emptyList(), fromCache = true)
        }

        val cacheKey = buildCacheKey(cleanContext, cleanWord, language, iraqiDialectEnabled, deepMode)
        if (!bypassCache) {
            val cached = synchronized(cacheLock) { responseCache[cacheKey] }
            if (cached != null) {
                val filtered = filterHiddenSuggestions(cached, hiddenNormalized)
                return AiSuggestionResult.Success(filtered, fromCache = true)
            }
        }

        val prompt = buildContextualPrompt(
            textBeforeCursor = cleanContext,
            currentWord = cleanWord,
            language = language,
            iraqiDialectEnabled = iraqiDialectEnabled
        )

        // Honor 3-way AI execution mode (LOCAL_ONLY / AUTO_LOCAL_FIRST / CLOUD_FIRST)
        val localLlm = appContext?.let { LocalLlmModelManager.getInstance(it) } ?: LocalLlmModelManager.loadedOrNull()
        val mode = localLlm?.getExecutionMode() ?: com.example.data.preferences.AiExecutionMode.AUTO_LOCAL_FIRST
        if (mode != com.example.data.preferences.AiExecutionMode.CLOUD_FIRST && localLlm != null && localLlm.isReadyToRun()) {
            val localRaw = runCatching {
                localLlm.generateText(
                    prompt = prompt + "\nأعد 3 إكمالات أو كلمات تالية فقط، كل اقتراح في سطر مستقل بدون ترقيم أو مقدمات.",
                    systemInstruction = "أنت محرك إكمال تلقائي عربي وإنجليزي ذكي. أعد الاقتراحات القصيرة فقط بدون شرح.",
                    temperature = 0.35,
                    maxOutputTokens = 128,
                    preferFast = true
                )
            }.getOrNull()
            if (!localRaw.isNullOrBlank()) {
                val localItems = localRaw.lines()
                    .map { it.trim().replace(Regex("^[-•*\\d.)]+\\s*"), "").removeSurrounding("\"").trim() }
                    .filter { it.length in 2..36 }
                    .distinct()
                    .take(4)
                    .map { SuggestionItem(text = it, source = SuggestionSource.AI) }
                if (localItems.isNotEmpty()) {
                    synchronized(cacheLock) {
                        responseCache[cacheKey] = localItems
                    }
                    return AiSuggestionResult.Success(
                        suggestions = filterHiddenSuggestions(localItems, hiddenNormalized),
                        fromCache = false
                    )
                }
            }
        }
        if (mode == com.example.data.preferences.AiExecutionMode.LOCAL_ONLY) {
            return AiSuggestionResult.Error("الوضع المحلي فقط مفعّل: نزّل نموذج الذكاء المحلي من الإعدادات.")
        }

        return try {
            val firstModel = if (deepMode) primaryModel else fastFallbackModel
            val secondModel = if (deepMode) fastFallbackModel else primaryModel
            val firstTimeout = if (deepMode) PRIMARY_TIMEOUT_MS else LIVE_PRIMARY_TIMEOUT_MS
            val secondTimeout = if (deepMode) FALLBACK_TIMEOUT_MS else LIVE_FALLBACK_TIMEOUT_MS

            val rawJson = runWithFallback(
                first = firstModel,
                second = secondModel,
                firstTimeoutMs = firstTimeout,
                secondTimeoutMs = secondTimeout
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

            if (rawJson.isBlank()) {
                return AiSuggestionResult.Error("لم يُرجع الذكاء الاصطناعي اقتراحات لهذا السياق.")
            }

            val parsed = parseStructuredSuggestionsJson(
                rawJson = rawJson,
                activeWord = cleanWord,
                language = language,
                hiddenNormalized = emptySet()
            )
            if (parsed.isNotEmpty()) {
                synchronized(cacheLock) {
                    responseCache[cacheKey] = parsed
                }
            }
            AiSuggestionResult.Success(
                suggestions = filterHiddenSuggestions(parsed, hiddenNormalized),
                fromCache = false
            )
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "AI suggestion request timed out after fallback attempt", e)
            AiSuggestionResult.Error(
                message = "انتهت مهلة الاتصال بالذكاء الاصطناعي. حاول مجدداً.",
                isTimeout = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || AiProofreadEngine.isCancellationThrowable(t)) {
                throw CancellationException("AI suggestion request cancelled", t)
            }
            Log.w(TAG, "AI suggestion generation failed", t)
            AiSuggestionResult.Error(
                message = PersonalGeminiClient.diagnoseArabicError(
                    t = t,
                    fallbackAr = "تعذّر الحصول على اقتراحات الذكاء الاصطناعي.",
                    includeKeyHint = true
                )
            )
        }
    }

    fun clearCache() {
        synchronized(cacheLock) {
            responseCache.clear()
        }
    }

    private suspend fun <T> runWithFallback(
        first: GenerativeModel,
        second: GenerativeModel,
        firstTimeoutMs: Long,
        secondTimeoutMs: Long,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(firstTimeoutMs) { block(first) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out after ${firstTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!currentCoroutineContext().isActive || AiProofreadEngine.isCancellationThrowable(e)) {
                throw CancellationException("Primary AI suggestion stream cancelled", e)
            }
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary AI model hit transient error; falling back", e)
        }
        return withTimeout(secondTimeoutMs) { block(second) }
    }

    companion object {
        private const val TAG = "AiSuggestionEngine"
        private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
        private const val FAST_FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val LIVE_PRIMARY_TIMEOUT_MS = 12_000L
        private const val LIVE_FALLBACK_TIMEOUT_MS = 20_000L
        private const val MAX_CONTEXT_CHARS = 240
        private const val MAX_CACHE_ENTRIES = 80
        private const val MAX_AI_SUGGESTIONS = 4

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
            "deadline exceeded"
        )

        internal fun isTransientAiFailure(e: Exception): Boolean {
            if (AiProofreadEngine.isCancellationThrowable(e)) return false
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

        internal fun buildCacheKey(
            textBeforeCursor: String,
            currentWord: String,
            language: KeyboardLanguage,
            iraqiDialectEnabled: Boolean,
            deepMode: Boolean
        ): String {
            val normCtx = ArabicNormalizer.normalize(textBeforeCursor.takeLast(140))
            val normWord = ArabicNormalizer.normalize(currentWord)
            return "${language.code}|${if (iraqiDialectEnabled) 1 else 0}|${if (deepMode) 1 else 0}|$normCtx|$normWord"
        }

        fun buildContextualPrompt(
            textBeforeCursor: String,
            currentWord: String,
            language: KeyboardLanguage,
            iraqiDialectEnabled: Boolean
        ): String {
            val langDesc = if (language == KeyboardLanguage.ARABIC) {
                if (iraqiDialectEnabled) "Arabic (supports Iraqi colloquial dialect & Modern Standard Arabic)"
                else "Modern Standard Arabic"
            } else {
                "English"
            }
            val modeDesc = if (currentWord.isNotEmpty()) {
                "The user's latest word is `$currentWord`. Suggest 3-4 natural NEXT words or short 2-3 word continuations that come AFTER `$currentWord` (do NOT repeat `$currentWord`; tapping a suggestion appends it after `$currentWord`)."
            } else {
                "User finished the previous word and paused after a space. Suggest 3-4 natural next words or very short 2-3 word continuations that fit the exact meaning of the sentence."
            }
            return buildString {
                append("Language: ").append(langDesc).append('\n')
                append("Text before cursor: \"").append(textBeforeCursor.takeLast(MAX_CONTEXT_CHARS)).append("\"\n")
                append("Active word: \"").append(currentWord).append("\"\n")
                append("Task: ").append(modeDesc)
            }
        }

        /**
         * Parses raw JSON returned by Gemini's structured `responseSchema` directly via `JSONObject`
         * (without regex or markdown fence stripping).
         */
        fun parseStructuredSuggestionsJson(
            rawJson: String,
            activeWord: String,
            language: KeyboardLanguage,
            hiddenNormalized: Set<String> = emptySet()
        ): List<SuggestionItem> {
            val trimmedJson = rawJson.trim()
            if (trimmedJson.isEmpty()) return emptyList()
            val root = JSONObject(trimmedJson)
            val arr = root.optJSONArray("suggestions") ?: return emptyList()

            val badge = if (language == KeyboardLanguage.ARABIC) "ذكاء" else "AI"
            val cleanActive = activeWord.trim()
            val normActive = ArabicNormalizer.normalize(cleanActive)
            val results = ArrayList<SuggestionItem>(MAX_AI_SUGGESTIONS)
            val seen = HashSet<String>()

            for (i in 0 until arr.length()) {
                if (results.size >= MAX_AI_SUGGESTIONS) break
                val itemObj = arr.optJSONObject(i) ?: continue
                var text = itemObj.optString("text", "")
                    .replace('\n', ' ')
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .trim('"', '«', '»', '`')
                if (text.isEmpty() || text.length > 36) continue

                // Since tapping an AI suggestion keeps the active word and appends after it,
                // strip a redundant leading "<activeWord> " if the model echoed the active word.
                if (cleanActive.isNotEmpty() && text.contains(' ')) {
                    val firstToken = text.substringBefore(' ')
                    if (firstToken.equals(cleanActive, ignoreCase = true) ||
                        (normActive.isNotEmpty() && ArabicNormalizer.normalize(firstToken) == normActive)
                    ) {
                        text = text.substringAfter(' ').trim()
                    }
                }
                if (text.isEmpty() || text.length > 36) continue

                val normText = ArabicNormalizer.normalize(text)
                if (normText.isEmpty()) continue
                if (hiddenNormalized.contains(normText)) continue
                // Skip exact duplicate of the already typed word so tapping never repeats it
                if (normActive.isNotEmpty() && normText == normActive) continue
                if (!seen.add(normText)) continue

                val kind = itemObj.optString("kind", "next")
                results.add(
                    SuggestionItem(
                        text = text,
                        source = SuggestionSource.AI,
                        isCorrection = kind == "correction",
                        badgeLabel = badge
                    )
                )
            }
            return results
        }

        fun filterHiddenSuggestions(
            items: List<SuggestionItem>,
            hiddenNormalized: Set<String>
        ): List<SuggestionItem> {
            if (hiddenNormalized.isEmpty()) return items
            return items.filterNot { hiddenNormalized.contains(ArabicNormalizer.normalize(it.text)) }
        }

        /**
         * Merges context-understanding AI suggestions into the local suggestions list:
         * - Exact active text shortcut (if present) stays at position 0.
         * - AI context suggestions appear immediately after so the user sees intelligent context
         *   predictions first without losing instant local/learned/dialect words.
         * - Deduplicates by normalized form.
         */
        fun mergeAiWithLocalSuggestions(
            localSuggestions: List<SuggestionItem>,
            aiSuggestions: List<SuggestionItem>,
            maxTotal: Int = 16
        ): List<SuggestionItem> {
            if (aiSuggestions.isEmpty()) return localSuggestions
            val result = ArrayList<SuggestionItem>(maxTotal)
            val seen = HashSet<String>()

            fun addIfNew(item: SuggestionItem) {
                if (result.size >= maxTotal) return
                val key = if (item.source == SuggestionSource.EMOJI_WORD) {
                    "ew|${ArabicNormalizer.normalize(item.baseWord)}|${EmojiSkinToneHelper.baseEmojiFor(item.associatedEmoji)}"
                } else {
                    "txt|${ArabicNormalizer.normalize(item.text)}"
                }
                if (key.isNotEmpty() && seen.add(key)) {
                    result.add(item)
                }
            }

            // 1. Keep exact text shortcut match first
            localSuggestions.filter { it.source == SuggestionSource.SHORTCUT }.forEach(::addIfNew)
            // 2. Keep the top 2 smart <word> <emoji> suggestions right at the front
            localSuggestions.filter { it.source == SuggestionSource.EMOJI_WORD }.take(2).forEach(::addIfNew)
            // 3. Context-aware AI suggestions next
            aiSuggestions.forEach(::addIfNew)
            // 4. Remaining local dictionary / Iraqi / learned suggestions
            localSuggestions.filterNot {
                it.source == SuggestionSource.SHORTCUT || it.source == SuggestionSource.EMOJI_WORD
            }.forEach(::addIfNew)

            return result
        }
    }
}
