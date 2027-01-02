package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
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
import com.google.firebase.ai.type.ResponseStoppedException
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
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
data class AiSmartReplySession(
    val conversationSummary: String,
    val lastIncomingMessage: String,
    val detectedLanguage: String,
    val dialect: AiProofreadDialect,
    val replies: List<AiProofreadAlternative>,
    val appliedReplyText: String = "",
    val conversationTranscript: String = "",
    val usedOfflinePack: Boolean = false,
    val tier: AiProofreadTier = AiProofreadTier.CLOUD
)

sealed interface AiSmartReplyResult {
    data class Success(
        val conversationSummary: String,
        val lastIncomingMessage: String,
        val detectedLanguage: String,
        val replies: List<AiProofreadAlternative>,
        val conversationTranscript: String = "",
        val usedOfflinePack: Boolean = false,
        val tier: AiProofreadTier = AiProofreadTier.CLOUD
    ) : AiSmartReplyResult

    data object NoConversationFound : AiSmartReplyResult

    data class Error(val message: String, val isTimeout: Boolean = false) : AiSmartReplyResult
}

/**
 * Advanced multimodal Google Gemini conversation-understanding & smart-reply engine powered by
 * Firebase AI Logic (`Firebase.ai`):
 * - Primary model: `gemini-4-hydrogen` (`ThinkingLevel.LOW`, `maxOutputTokens = 8192`) for deep
 *   visual chat reading (both Arabic RTL and English LTR apps), accurate speaker separation
 *   (read-receipt checkmarks + bubble tint + chronological bottom-to-top ordering), and authentic
 *   dialect fluency (with deep Iraqi Arabic focus).
 * - Automatic split-timeout failover (`25s` primary -> `35s` fallback) to `gemini-3.5-flash-lite`
 *   (`ThinkingLevel.MINIMAL`, `maxOutputTokens = 8192`) on transient timeout/rate-limit/5xx errors.
 * - Uses streaming (`generateContentStream`) + structured JSON schema (`Schema.obj`) with
 *   transparent error propagation (never returns fabricated mock replies).
 */
class AiSmartReplyEngine internal constructor(
    private val visionRunner: (suspend (Bitmap, String) -> String)? = null,
    private val textRunner: (suspend (String) -> String)? = null,
    private val appContext: Context? = null
) {
    constructor(context: Context? = null) : this(
        visionRunner = null,
        textRunner = null,
        appContext = context?.applicationContext
    )

    private val systemPromptText = """
        You are Google Gemini conversational intelligence inside an Arabic/English Android keyboard ("Mr. Keyboard").
        Your specialty is reading mobile chat screenshots (WhatsApp, Telegram, Instagram, Messenger, Snapchat, SMS, X, Facebook, TikTok, email),
        accurately distinguishing who said what in BOTH Arabic RTL and English LTR layouts, deeply understanding the entire conversation flow,
        tone, relationship, questions, emotions, jokes, and subtext, and crafting natural, human-sounding, ready-to-send replies.
        You have exceptional mastery of Iraqi Arabic (اللهجة العراقية) alongside Modern Standard Arabic (الفصحى),
        Gulf (الخليجية), Egyptian (المصرية), and Syrian Levantine (السورية الشامية) dialects.
        Never sound robotic, translated, stiff, or generic. Write exactly like a real native speaker texting.
        Always respond strictly in the requested JSON schema.
    """.trimIndent()

    private val screenReplySchema = Schema.obj(
        properties = mapOf(
            "hasConversation" to Schema.boolean(
                "true if ANY readable message, chat text, comment, post, caption, DM, or text that can be replied to is visible on screen; false ONLY if the screen is blank or has zero readable text."
            ),
            "focusedScreenTexts" to Schema.array(
                items = Schema.string("Concise chat turn labeled 'الطرف الآخر: <text>' or 'أنت: <text>'."),
                description = "Up to 5 most recent readable messages from top to bottom (newest last)."
            ),
            "conversationSummary" to Schema.string(
                "One short Arabic sentence explaining what the other person said/asked."
            ),
            "lastIncomingMessage" to Schema.string(
                "The exact latest incoming message(s) or question from the OTHER person that the user should reply to (copied accurately)."
            ),
            "detectedLanguage" to Schema.string(
                "Primary language of the conversation: 'ar', 'en', or 'mixed'."
            ),
            "replies" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string("Very short 1-2 word Arabic tone label, e.g. طبيعي، ودود، مختصر، مؤدب، متفاعل."),
                        "text" to Schema.string("The complete ready-to-send reply message matching the requested dialect naturally.")
                    )
                ),
                description = "5 distinct, natural, context-aware replies directly answering the other person's message."
            )
        ),
        optionalProperties = listOf("focusedScreenTexts", "detectedLanguage")
    )

    private val dialectRepliesSchema = Schema.obj(
        properties = mapOf(
            "replies" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string("Very short 1-2 word Arabic tone label, e.g. طبيعي، ودود، مختصر، مؤدب، متفاعل."),
                        "text" to Schema.string("The complete ready-to-send reply message in the exact target dialect.")
                    )
                ),
                description = "5 distinct, natural, context-aware replies in the exact target dialect."
            )
        )
    )

    private val primaryVisionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                temperature = 0.55f
                topP = 0.92f
                maxOutputTokens = 4096
                responseMimeType = "application/json"
                responseSchema = screenReplySchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content { text(systemPromptText) }
        )
    }

    private val fallbackVisionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                temperature = 0.55f
                topP = 0.92f
                maxOutputTokens = 4096
                responseMimeType = "application/json"
                responseSchema = screenReplySchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = content { text(systemPromptText) }
        )
    }

    private val primaryDialectModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                temperature = 0.72f
                topP = 0.92f
                maxOutputTokens = 2048
                responseMimeType = "application/json"
                responseSchema = dialectRepliesSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content { text(systemPromptText) }
        )
    }

    private val fallbackDialectModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                temperature = 0.72f
                topP = 0.92f
                maxOutputTokens = 4096
                responseMimeType = "application/json"
                responseSchema = dialectRepliesSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = content { text(systemPromptText) }
        )
    }

    private val plainReplyModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                temperature = 0.55f
                topP = 0.92f
                maxOutputTokens = 1536
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text(
                    "You are Google Gemini inside an Arabic/English Android keyboard (Mr. Keyboard). " +
                        "Read mobile chats accurately (both Arabic RTL and English LTR) and write natural, native-sounding replies. " +
                        "Always follow the exact simple line format requested (SUMMARY / LAST / REPLY)."
                )
            }
        )
    }

    private val dialectCacheLock = Any()
    private val dialectReplyCache = object : LinkedHashMap<String, List<AiProofreadAlternative>>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<AiProofreadAlternative>>?): Boolean {
            return size > 24
        }
    }

    /**
     * Captures full conversational context from a screen screenshot and/or on-demand extracted
     * visible screen text, returning 5 natural, ready-to-send replies in the requested [dialect].
     *
     * Hybrid reliability:
     * - When both screenshot and [visibleScreenText] are available, sends both so Gemini has exact
     *   UTF-8 wording PLUS visual bubble color/checkmarks.
     * - When the screenshot is null or solid-black (`FLAG_SECURE` protected chat), automatically
     *   falls back to analyzing [visibleScreenText] directly.
     * - If structured JSON output fails to parse or stops early, falls back to a schema-free
     *   plain-text Gemini call (`plainReplyModel`) so Arabic quotes/emojis never break smart replies.
     */
    suspend fun analyzeScreenAndSuggestReplies(
        screenBitmap: Bitmap?,
        dialect: AiProofreadDialect,
        keyboardLanguage: KeyboardLanguage,
        visibleScreenText: String = ""
    ): AiSmartReplyResult {
        val cleanVisibleText = visibleScreenText.trim()
        val usableBitmap = when {
            screenBitmap == null -> null
            visionRunner != null -> screenBitmap
            isBitmapBlankOrBlack(screenBitmap) -> {
                Log.w(TAG, "Captured screenshot is blank/black (likely FLAG_SECURE); using visible text fallback if present.")
                null
            }
            else -> screenBitmap
        }

        if (usableBitmap == null && cleanVisibleText.isBlank()) {
            return AiSmartReplyResult.Error(
                "تعذّر قراءة المحادثة لأن التطبيق الحالي محمي ضد التصوير (شاشة محمية)، فعّل خدمة مساعدة الشاشة من الإعدادات أو جرّب محادثة أخرى."
            )
        }

        // Honor 3-way AI execution mode (LOCAL_ONLY / AUTO_LOCAL_FIRST / CLOUD_FIRST)
        var localFailureReason: String? = null
        if (visionRunner == null && textRunner == null) {
            val mode = resolveLocalLlm()?.getExecutionMode()
                ?: com.example.data.preferences.AiExecutionMode.AUTO_LOCAL_FIRST
            if (mode != com.example.data.preferences.AiExecutionMode.CLOUD_FIRST) {
                if (cleanVisibleText.isNotBlank()) {
                    val (localResult, failReason) = tryLocalLlmScreenReply(
                        visibleScreenText = cleanVisibleText,
                        dialect = dialect,
                        keyboardLanguage = keyboardLanguage
                    )
                    if (localResult != null) return localResult
                    localFailureReason = failReason
                } else {
                    localFailureReason = "لم يُقرأ نص من الشاشة — فعّل «Mr. Keyboard — قراءة الشاشة والترجمة (إذن دائم)» من إمكانية الوصول للعمل محلياً بدون نت."
                }
            }
            if (mode == com.example.data.preferences.AiExecutionMode.LOCAL_ONLY) {
                return AiSmartReplyResult.Error(
                    localFailureReason ?: "الوضع المحلي فقط مفعّل: نزّل نموذج الذكاء المحلي وفعّل خدمة قراءة الشاشة للرد بدون نت."
                )
            }
        }

        val targetMaxSidePx = resolveVisionMaxSidePx(hasVisibleText = cleanVisibleText.isNotBlank())
        val scaledBitmap = usableBitmap?.let { scaleBitmapForVision(it, targetMaxSidePx) }
        val shouldRecycleScaled = scaledBitmap != null && scaledBitmap !== usableBitmap
        val prompt = buildScreenAnalysisPrompt(
            dialect = dialect,
            keyboardLanguage = keyboardLanguage,
            visibleScreenText = cleanVisibleText,
            hasScreenshotImage = scaledBitmap != null
        )

        return try {
            val rawJson = try {
                when {
                    scaledBitmap != null && visionRunner != null ->
                        visionRunner.invoke(scaledBitmap, prompt)
                    scaledBitmap == null && textRunner != null ->
                        textRunner.invoke(prompt)
                    else -> {
                        val input = content {
                            if (scaledBitmap != null) {
                                image(scaledBitmap)
                            }
                            text(prompt)
                        }
                        runWithSplitTimeoutFailover(
                            primary = primaryVisionModel,
                            fallback = fallbackVisionModel
                        ) { model ->
                            streamModelText(model, input)
                        }
                    }
                }
            } catch (stopped: ResponseStoppedException) {
                if (visionRunner != null || textRunner != null) throw stopped
                Log.w(TAG, "Structured vision JSON stopped early; trying schema-free plain-text Gemini fallback.", stopped)
                return runPlainTextScreenFallbackSafely(
                    scaledBitmap = scaledBitmap,
                    dialect = dialect,
                    keyboardLanguage = keyboardLanguage,
                    visibleScreenText = cleanVisibleText
                )
            }

            if (rawJson.isBlank()) {
                if (visionRunner == null && textRunner == null) {
                    return runPlainTextScreenFallbackSafely(
                        scaledBitmap = scaledBitmap,
                        dialect = dialect,
                        keyboardLanguage = keyboardLanguage,
                        visibleScreenText = cleanVisibleText
                    )
                }
                return AiSmartReplyResult.Error("لم يُرجع جيمناي ردوداً مقترحة.")
            }

            val parsed = parseScreenReplyJson(rawJson)
            if (parsed is AiSmartReplyResult.Error && visionRunner == null && textRunner == null) {
                Log.w(TAG, "Structured JSON parsing failed; retrying with schema-free plain-text Gemini fallback.")
                runPlainTextScreenFallbackSafely(
                    scaledBitmap = scaledBitmap,
                    dialect = dialect,
                    keyboardLanguage = keyboardLanguage,
                    visibleScreenText = cleanVisibleText
                )
            } else {
                parsed
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (visionRunner == null && textRunner == null && cleanVisibleText.isNotBlank()) {
                val (localResult, _) = tryLocalLlmScreenReply(
                    visibleScreenText = cleanVisibleText,
                    dialect = dialect,
                    keyboardLanguage = keyboardLanguage
                )
                if (localResult != null) return localResult
            }
            Log.w(TAG, "Smart reply vision request timed out", e)
            AiSmartReplyResult.Error("انتهت مهلة تحليل المحادثة، تحقق من سرعة الإنترنت وحاول مجدداً.", isTimeout = true)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || isCancellationThrowable(t)) {
                throw CancellationException("Smart reply screen analysis cancelled", t)
            }
            if (visionRunner == null && textRunner == null && cleanVisibleText.isNotBlank()) {
                val (localResult, _) = tryLocalLlmScreenReply(
                    visibleScreenText = cleanVisibleText,
                    dialect = dialect,
                    keyboardLanguage = keyboardLanguage
                )
                if (localResult != null) return localResult
            }
            Log.e(TAG, "Smart reply vision analysis failed", t)
            val diag = friendlyErrorMessage(t, "تعذّر فهم المحادثة واقتراح الردود.")
            val combined = if (!localFailureReason.isNullOrBlank() && cleanVisibleText.isBlank()) {
                "$diag\n($localFailureReason)"
            } else {
                diag
            }
            AiSmartReplyResult.Error(combined)
        } finally {
            if (shouldRecycleScaled && scaledBitmap != null) {
                runCatching { scaledBitmap.recycle() }
            }
        }
    }

    private suspend fun runPlainTextScreenFallbackSafely(
        scaledBitmap: Bitmap?,
        dialect: AiProofreadDialect,
        keyboardLanguage: KeyboardLanguage,
        visibleScreenText: String
    ): AiSmartReplyResult {
        return try {
            runPlainTextScreenFallback(scaledBitmap, dialect, keyboardLanguage, visibleScreenText)
        } catch (ce: CancellationException) {
            if (ce is TimeoutCancellationException && currentCoroutineContext().isActive) {
                if (visibleScreenText.isNotBlank()) {
                    val (localResult, _) = tryLocalLlmScreenReply(visibleScreenText, dialect, keyboardLanguage)
                    if (localResult != null) return localResult
                }
                AiSmartReplyResult.Error("انتهت مهلة تحليل المحادثة، تحقق من الإنترنت أو فعّل الوضع المحلي.", isTimeout = true)
            } else {
                throw ce
            }
        } catch (t: Throwable) {
            if (visibleScreenText.isNotBlank()) {
                val (localResult, _) = tryLocalLlmScreenReply(visibleScreenText, dialect, keyboardLanguage)
                if (localResult != null) return localResult
            }
            AiSmartReplyResult.Error(friendlyErrorMessage(t, "تعذّر فهم المحادثة واقتراح الردود."))
        }
    }

    private suspend fun runPlainTextScreenFallback(
        scaledBitmap: Bitmap?,
        dialect: AiProofreadDialect,
        keyboardLanguage: KeyboardLanguage,
        visibleScreenText: String
    ): AiSmartReplyResult {
        val plainPrompt = buildPlainTextScreenFallbackPrompt(
            dialect = dialect,
            keyboardLanguage = keyboardLanguage,
            visibleScreenText = visibleScreenText,
            hasScreenshotImage = scaledBitmap != null
        )
        val input = content {
            if (scaledBitmap != null) {
                image(scaledBitmap)
            }
            text(plainPrompt)
        }
        val rawPlain = withTimeout(FALLBACK_TIMEOUT_MS) {
            streamModelText(plainReplyModel, input)
        }
        return parsePlainTextRepliesFallback(rawPlain, visibleScreenText)
    }

    /**
     * Fast text-only regeneration when the user switches dialects (العراقية / الفصحى / الخليجية /
     * المصرية / السورية) or taps "توليد ردود أخرى" inside the smart-reply overlay window.
     */
    suspend fun regenerateRepliesForDialect(
        conversationSummary: String,
        lastIncomingMessage: String,
        detectedLanguage: String,
        dialect: AiProofreadDialect,
        keyboardLanguage: KeyboardLanguage,
        bypassCache: Boolean = false,
        conversationTranscript: String = ""
    ): AiAlternativesResult {
        val summaryClean = conversationSummary.trim()
        val incomingClean = lastIncomingMessage.trim()
        val transcriptClean = conversationTranscript.trim()
        if (summaryClean.isEmpty() && incomingClean.isEmpty() && transcriptClean.isEmpty()) {
            return AiAlternativesResult.Error("لا توجد محادثة محفوظة بعد؛ اضغط مسح الشاشة أولاً.")
        }

        val cacheKey = "${dialect.code}|${keyboardLanguage.code}|$summaryClean|$incomingClean"
        if (!bypassCache) {
            synchronized(dialectCacheLock) {
                dialectReplyCache[cacheKey]
            }?.let { cached ->
                return AiAlternativesResult.Success(
                    alternatives = cached,
                    usedOfflinePack = false,
                    tier = AiProofreadTier.CLOUD
                )
            }
        }

        val prompt = buildDialectRegenerationPrompt(
            conversationSummary = summaryClean,
            lastIncomingMessage = incomingClean,
            detectedLanguage = detectedLanguage,
            dialect = dialect,
            keyboardLanguage = keyboardLanguage,
            freshVariation = bypassCache,
            conversationTranscript = transcriptClean
        )

        // Honor 3-way AI execution mode (LOCAL_ONLY / AUTO_LOCAL_FIRST / CLOUD_FIRST)
        var localDialectError: String? = null
        if (textRunner == null) {
            val localLlm = resolveLocalLlm()
            val mode = localLlm?.getExecutionMode() ?: com.example.data.preferences.AiExecutionMode.AUTO_LOCAL_FIRST
            if (mode != com.example.data.preferences.AiExecutionMode.CLOUD_FIRST) {
                if (localLlm != null) {
                    val localPrompt = buildCompactLocalDialectPrompt(
                        lastIncoming = incomingClean.ifBlank { summaryClean },
                        dialect = dialect
                    )
                    val localRes = localLlm.generateTextWithResult(
                        prompt = localPrompt,
                        systemInstruction = "أنت مساعد ردود عربية قصير ومباشر.",
                        temperature = 0.65,
                        maxOutputTokens = 256,
                        preferFast = false
                    )
                    val localRaw = localRes.getOrNull()
                    if (!localRaw.isNullOrBlank()) {
                        val lines = parseFlexibleReplyLines(localRaw)
                        if (lines.isNotEmpty()) {
                            return AiAlternativesResult.Success(
                                alternatives = lines.mapIndexed { idx, txt ->
                                    AiProofreadAlternative(title = "رد محلي ${idx + 1}", text = txt)
                                },
                                usedOfflinePack = true,
                                tier = AiProofreadTier.ON_DEVICE_LLM
                            )
                        }
                        localDialectError = "لم يلتزم النموذج المحلي بصيغة الردود؛ أعد المحاولة أو استخدم النسخة الكاملة."
                    } else {
                        localDialectError = localRes.exceptionOrNull()?.message
                    }
                } else {
                    localDialectError = "محرك الذكاء المحلي غير متاح حالياً."
                }
            }
            if (mode == com.example.data.preferences.AiExecutionMode.LOCAL_ONLY) {
                return AiAlternativesResult.Error(
                    localDialectError ?: "الوضع المحلي فقط مفعّل: نزّل نموذج الذكاء المحلي من الإعدادات لتوليد الردود بدون نت."
                )
            }
        }

        return try {
            val rawJson = when {
                textRunner != null -> textRunner.invoke(prompt)
                else -> {
                    val input = content { text(prompt) }
                    runWithSplitTimeoutFailover(
                        primary = primaryDialectModel,
                        fallback = fallbackDialectModel
                    ) { model ->
                        streamModelText(model, input)
                    }
                }
            }

            if (rawJson.isBlank()) {
                return AiAlternativesResult.Error("لم يُرجع جيمناي ردوداً لهذه اللهجة.")
            }

            val parsed = parseRepliesArrayJson(rawJson)
            if (parsed.isEmpty()) {
                AiAlternativesResult.Error("تعذّرت قراءة الردود المقترحة.")
            } else {
                synchronized(dialectCacheLock) {
                    dialectReplyCache[cacheKey] = parsed
                }
                AiAlternativesResult.Success(
                    alternatives = parsed,
                    usedOfflinePack = false,
                    tier = AiProofreadTier.CLOUD
                )
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Smart reply dialect regeneration timed out", e)
            AiAlternativesResult.Error("انتهت مهلة توليد الردود، حاول مجدداً.", isTimeout = true)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || isCancellationThrowable(t)) {
                throw CancellationException("Smart reply dialect regeneration cancelled", t)
            }
            if (textRunner == null) {
                val localLlm = resolveLocalLlm()
                if (localLlm != null && localLlm.isReadyToRun()) {
                    val localPrompt = buildCompactLocalDialectPrompt(
                        lastIncoming = incomingClean.ifBlank { summaryClean },
                        dialect = dialect
                    )
                    val localRaw = localLlm.generateTextWithResult(
                        prompt = localPrompt,
                        systemInstruction = "أنت مساعد ردود عربية قصير ومباشر.",
                        temperature = 0.65,
                        maxOutputTokens = 256,
                        preferFast = false
                    ).getOrNull()
                    if (!localRaw.isNullOrBlank()) {
                        val lines = parseFlexibleReplyLines(localRaw)
                        if (lines.isNotEmpty()) {
                            return AiAlternativesResult.Success(
                                alternatives = lines.mapIndexed { idx, txt ->
                                    AiProofreadAlternative(title = "رد محلي ${idx + 1}", text = txt)
                                },
                                usedOfflinePack = true,
                                tier = AiProofreadTier.ON_DEVICE_LLM
                            )
                        }
                    }
                }
            }
            Log.e(TAG, "Smart reply dialect regeneration failed", t)
            AiAlternativesResult.Error(friendlyErrorMessage(t, "تعذّر توليد ردود بهذه اللهجة."))
        }
    }

    private fun resolveLocalLlm(): LocalLlmModelManager? =
        appContext?.let { LocalLlmModelManager.getInstance(it) } ?: LocalLlmModelManager.loadedOrNull()

    private suspend fun tryLocalLlmScreenReply(
        visibleScreenText: String,
        dialect: AiProofreadDialect,
        keyboardLanguage: KeyboardLanguage
    ): Pair<AiSmartReplyResult.Success?, String?> {
        val localLlm = resolveLocalLlm()
            ?: return null to "محرك الذكاء المحلي غير متاح حالياً."
        val compactPrompt = buildCompactLocalScreenReplyPrompt(
            visibleScreenText = visibleScreenText,
            dialect = dialect,
            keyboardLanguage = keyboardLanguage
        )
        val result = localLlm.generateTextWithResult(
            prompt = compactPrompt,
            systemInstruction = "أنت مساعد ردود ذكي ومختصر. أجب بـ 4 ردود جاهزة للإرسال فقط، كل رد في سطر.",
            temperature = 0.55,
            maxOutputTokens = 280,
            preferFast = false
        )
        val raw = result.getOrNull()
            ?: return null to (result.exceptionOrNull()?.message ?: "تعذّر تشغيل النموذج المحلي على هذا الهاتف.")
        val parsed = parsePlainTextRepliesFallback(raw, visibleScreenText)
        return when (parsed) {
            is AiSmartReplyResult.Success -> parsed.copy(
                usedOfflinePack = true,
                tier = AiProofreadTier.ON_DEVICE_LLM
            ) to null
            else -> {
                val flex = parseFlexibleReplyLines(raw)
                if (flex.isNotEmpty()) {
                    val lastLine = visibleScreenText.lineSequence().lastOrNull { it.isNotBlank() }?.take(100).orEmpty()
                    val defaultTitles = listOf("طبيعي", "ودود", "مختصر", "مؤدب", "متفاعل")
                    AiSmartReplyResult.Success(
                        conversationSummary = lastLine.ifBlank { "ردود محلية سريعة" },
                        lastIncomingMessage = lastLine,
                        detectedLanguage = "ar",
                        replies = flex.take(5).mapIndexed { idx, txt ->
                            AiProofreadAlternative(
                                title = defaultTitles.getOrElse(idx) { "رد ${idx + 1}" },
                                text = txt
                            )
                        },
                        conversationTranscript = visibleScreenText.trim(),
                        usedOfflinePack = true,
                        tier = AiProofreadTier.ON_DEVICE_LLM
                    ) to null
                } else {
                    null to "أعاد النموذج المحلي نصاً غير واضح، اضغط «↻ تحسين» أو جرّب النسخة الكاملة (1.5B)."
                }
            }
        }
    }

    private suspend fun streamModelText(model: GenerativeModel, input: com.google.firebase.ai.type.Content): String {
        val buffer = StringBuilder()
        model.generateContentStream(input).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private suspend fun runWithSplitTimeoutFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> String
    ): String {
        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                block(primary)
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException && currentCoroutineContext().isActive) {
                Log.w(TAG, "Primary model ($PRIMARY_MODEL) timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL")
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    block(fallback)
                }
            } else {
                throw e
            }
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || !shouldFallback(t)) {
                throw t
            }
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) transient error (${t.javaClass.simpleName}); failing over to $FALLBACK_MODEL")
            withTimeout(FALLBACK_TIMEOUT_MS) {
                block(fallback)
            }
        }
    }

    private fun shouldFallback(t: Throwable): Boolean {
        if (t is CancellationException && t !is TimeoutCancellationException) return false
        if (t is TimeoutCancellationException || t is RequestTimeoutException || t is QuotaExceededException || t is ResponseStoppedException) {
            return true
        }
        if (t is ServerException) {
            val msg = t.message.orEmpty()
            if (msg.contains("400") || msg.contains("403") || msg.contains("PERMISSION_DENIED") || msg.contains("INVALID_ARGUMENT")) {
                return false
            }
            return true
        }
        val msg = t.message.orEmpty().lowercase()
        return msg.contains("429") || msg.contains("503") || msg.contains("504") ||
            msg.contains("unavailable") || msg.contains("overloaded") || msg.contains("resource_exhausted")
    }

    private fun isCancellationThrowable(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is CancellationException && cur !is TimeoutCancellationException) return true
            if (cur.javaClass.simpleName.contains("Cancellation", ignoreCase = true)) return true
            cur = cur.cause
        }
        return false
    }

    private fun friendlyErrorMessage(t: Throwable, fallback: String): String {
        return PersonalGeminiClient.diagnoseArabicError(
            t = t,
            fallbackAr = fallback,
            includeKeyHint = true
        )
    }

    companion object {
        private const val TAG = "AiSmartReplyEngine"
        internal const val PRIMARY_MODEL = "gemini-3.5-flash-lite"
        internal const val FALLBACK_MODEL = "gemini-4-hydrogen"
        private const val PRIMARY_TIMEOUT_MS = 10_000L
        private const val FALLBACK_TIMEOUT_MS = 14_000L
        internal const val MAX_VISION_SIDE_PX = 960
        internal const val MAX_HYBRID_VISION_SIDE_PX = 768

        internal fun buildCompactLocalScreenReplyPrompt(
            visibleScreenText: String,
            dialect: AiProofreadDialect,
            keyboardLanguage: KeyboardLanguage
        ): String {
            // Keep only the last 10 readable lines (~800 chars max) so 0.6B/1.5B CPUs respond fast!
            val trimmedChat = visibleScreenText.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
                .takeLast(10)
                .joinToString("\n")
                .takeLast(800)
            val langLine = if (keyboardLanguage == KeyboardLanguage.ENGLISH) {
                "اكتب الردود بالإنجليزية إن كانت المحادثة إنجليزية، وإلا بلهجة ${dialect.labelAr}."
            } else {
                "اكتب الردود بلهجة ${dialect.labelAr} طبيعية ومختصرة."
            }
            return """
                آخر رسائل المحادثة:
                $trimmedChat

                $langLine
                أعطني 4 ردود قصيرة ومباشرة جاهزة للإرسال للطرف الآخر، كل رد في سطر مستقل بدون ترقيم أو شرح.
            """.trimIndent()
        }

        internal fun buildCompactLocalDialectPrompt(
            lastIncoming: String,
            dialect: AiProofreadDialect
        ): String {
            val snippet = lastIncoming.trim().take(280)
            return """
                الرسالة: "$snippet"
                اكتب 4 ردود قصيرة ومختلفة بلهجة ${dialect.labelAr}، كل رد في سطر مستقل بدون ترقيم أو شرح.
            """.trimIndent()
        }

        internal fun parseFlexibleReplyLines(raw: String): List<String> =
            raw.lineSequence()
                .map { line ->
                    line.trim()
                        .replace(Regex("^(REPLY|رد|SUMMARY|الملخص|LAST|آخر رسالة)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("^[-•*\\d.)\\-]+\\s*"), "")
                        .removeSurrounding("\"")
                        .removeSurrounding("«", "»")
                        .trim()
                }
                .filter { it.length in 2..160 && !it.startsWith("{") && !it.startsWith("}") }
                .distinct()
                .take(5)
                .toList()

        private const val DIRECT_SCREEN_JSON_CONTRACT =
            "\n\nReturn ONLY a valid JSON object matching this exact structure (no markdown):\n" +
                """{"hasConversation":true,"focusedScreenTexts":["الطرف الآخر: ..."],"conversationSummary":"...","lastIncomingMessage":"...","detectedLanguage":"ar","replies":[{"title":"طبيعي","text":"..."}]}"""

        private const val DIRECT_REPLIES_JSON_CONTRACT =
            "\n\nReturn ONLY a valid JSON object matching this exact structure (no markdown):\n" +
                """{"replies":[{"title":"طبيعي","text":"..."}]}"""

        internal fun resolveVisionMaxSidePx(hasVisibleText: Boolean): Int =
            if (hasVisibleText) MAX_HYBRID_VISION_SIDE_PX else MAX_VISION_SIDE_PX

        /**
         * Detects solid-black / completely empty frames (commonly produced by `FLAG_SECURE`
         * protected chats like Telegram Secret Chats or DRM screens) using a fast grid sample.
         */
        internal fun isBitmapBlankOrBlack(bitmap: Bitmap): Boolean {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0 || bitmap.isRecycled) return true

            val startX = (w * 0.08f).roundToInt().coerceIn(0, w - 1)
            val endX = (w * 0.92f).roundToInt().coerceIn(startX, w - 1)
            val startY = (h * 0.08f).roundToInt().coerceIn(0, h - 1)
            val endY = (h * 0.92f).roundToInt().coerceIn(startY, h - 1)

            val cols = 8
            val rows = 12
            val stepX = ((endX - startX).coerceAtLeast(1) / cols).coerceAtLeast(1)
            val stepY = ((endY - startY).coerceAtLeast(1) / rows).coerceAtLeast(1)

            var nonTransparent = 0
            var minLuma = 255
            var maxLuma = 0
            val colorBuckets = HashSet<Int>(16)

            var y = startY
            while (y <= endY) {
                var x = startX
                while (x <= endX) {
                    val pixel = bitmap.getPixel(x, y)
                    val a = (pixel ushr 24) and 0xFF
                    if (a > 12) {
                        nonTransparent += 1
                        val r = (pixel ushr 16) and 0xFF
                        val g = (pixel ushr 8) and 0xFF
                        val b = pixel and 0xFF
                        val luma = (299 * r + 587 * g + 114 * b) / 1000
                        if (luma < minLuma) minLuma = luma
                        if (luma > maxLuma) maxLuma = luma
                        val bucket = ((r shr 5) shl 6) or ((g shr 5) shl 3) or (b shr 5)
                        colorBuckets.add(bucket)
                        if (colorBuckets.size > 2 && maxLuma > 20 && (maxLuma - minLuma) > 12) {
                            return false
                        }
                    }
                    x += stepX
                }
                y += stepY
            }

            if (nonTransparent == 0) return true
            if (maxLuma <= 14) return true
            return (maxLuma - minLuma) <= 4 && colorBuckets.size <= 1
        }

        /**
         * Computes a crop rectangle covering ONLY the visible app viewport ABOVE the on-screen keyboard.
         * Uses a conservative minimum top threshold (42% of screen height) so floating keyboards or
         * OEM window-coordinate quirks never accidentally crop away the conversation bubbles.
         * Returns `null` (full screen) if the keyboard bounds are unavailable or suspect.
         */
        fun computeChatViewportCropRect(
            screenWidthPx: Int,
            screenHeightPx: Int,
            keyboardTopYOnScreenPx: Int
        ): Rect? {
            if (screenWidthPx <= 0 || screenHeightPx <= 0) return null
            val minReasonableTop = (screenHeightPx * 0.42f).roundToInt()
            val maxReasonableTop = screenHeightPx - 120
            if (keyboardTopYOnScreenPx !in minReasonableTop..maxReasonableTop) {
                return null
            }
            return Rect(0, 0, screenWidthPx, keyboardTopYOnScreenPx)
        }

        internal fun scaleBitmapForVision(source: Bitmap, maxSidePx: Int = MAX_VISION_SIDE_PX): Bitmap {
            val w = source.width
            val h = source.height
            if (w <= 0 || h <= 0) return source
            val longest = max(w, h)
            if (longest <= maxSidePx) return source
            val ratio = maxSidePx.toFloat() / longest.toFloat()
            val targetW = (w * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(source, targetW, targetH, true)
        }

        internal fun dialectStyleInstructions(dialect: AiProofreadDialect): String = when (dialect) {
            AiProofreadDialect.IRAQI -> """
                TARGET DIALECT: Authentic Iraqi Arabic (اللهجة العراقية الأصيلة — أولوية قصوى).
                CRITICAL IRAQI FLUENCY GUIDELINES:
                - Write like a real native Iraqi person texting naturally on WhatsApp/Telegram — warm, spontaneous, clear, and genuinely Iraqi (NOT stiff MSA with one Iraqi word glued on, and NOT exaggerated caricature).
                - Use natural Iraqi grammar & particles where they fit organically:
                  * Present continuous: «دا- / جاي» (مثلاً: دا أجي، جاي أشوف، دا أشتغل).
                  * Future: «راح» (مثلاً: راح أدزلك، راح أمرلك، هسه راح أشوفه).
                  * Core vocabulary: «هسه، شلونك/شلونكم، شكو ماكو، اكو/ماكو، شنو، ليش، وين، كلش، هوايه، زين، خوش، باچر، البارحة، مو، دز/دزيت، چان/كان، يلا».
                  * Warm polite Iraqi expressions (only when contextually natural!): «عاشت إيدك، تدلل، على راسي، بلا زحمة، ممنون منك، الله يحفظك، تمام حبيبي / تمام عيوني (للأصدقاء المقربين فقط)، إن شاء الله خير، ماكو مشكلة، فدوة لإيدك، الله يعافيك، يمعود (في السياق العفوي فقط)».
                - Match the social register of the screenshot:
                  * Close friends/family -> warm, affectionate, relaxed Baghdadi/Iraqi tone.
                  * Work/strangers/formal -> respectful, polite Iraqi (e.g., «حياك الله، عاشت إيدك، بلا زحمة عليك، إن شاء الله أرتبها، على راسي»).
                - Never mix Egyptian («إزيك، دلوقتي، عايز»), Gulf («شحالك، الحين، أبغى»), or Syrian («هلق، شو، بدي») words into Iraqi replies.
            """.trimIndent()

            AiProofreadDialect.MSA -> """
                TARGET DIALECT: Clean Modern Standard Arabic (العربية الفصحى السلسة والمعاصرة).
                - Write clear, natural, modern Arabic suitable for polite texting and professional messaging.
                - Avoid archaic or overly stiff phrasing; keep replies natural, concise, and warm.
                - No colloquial dialect words.
            """.trimIndent()

            AiProofreadDialect.GULF -> """
                TARGET DIALECT: Authentic Gulf Arabic (اللهجة الخليجية الطبيعية).
                - Use natural Gulf chat expressions where fitting: «حياك الله، شحالك، شخبارك، الحين، ما فيه، أبغى، وش، وايد، زين، باجر، لا هنت، يعطيك العافية، أبشر، تسلم، ما قصرت، إن شاء الله، على خير».
                - Match the warmth and formality of the visible chat. Do not mix Iraqi, Egyptian, or Syrian words.
            """.trimIndent()

            AiProofreadDialect.EGYPTIAN -> """
                TARGET DIALECT: Authentic Egyptian Arabic (اللهجة المصرية الطبيعية).
                - Use natural Egyptian chat phrasing where fitting: «إزيك، عامل إيه، دلوقتي، مفيش، عايز، إيه، ليه، فين، كويس، أوي، كتير، بكرة، مش، ماشي، حاضر، تسلم إيدك، ربنا يخليك، تمام يا غالي، ولا يهمك، إن شاء الله».
                - Match the warmth and formality of the visible chat. Do not mix Iraqi, Gulf, or Syrian words.
            """.trimIndent()

            AiProofreadDialect.SYRIAN -> """
                TARGET DIALECT: Authentic Syrian Levantine Arabic (اللهجة السورية الشامية الطبيعية).
                - Use natural Syrian/Damascene chat expressions where fitting: «كيفك/كيفكن، شو الأخبار، هلق، ما في، بدي، شو، ليش، وين، منيح، كتير، بكرا، امبارح، مو، ماشي، تكرم عينك، يسلمو إيديك، يعطيك العافية، ولا يهمك، على عيني، يا أهلاً، إن شاء الله».
                - Match the warmth and formality of the visible chat. Do not mix Iraqi, Egyptian, or Gulf words.
            """.trimIndent()
        }

        internal fun buildScreenAnalysisPrompt(
            dialect: AiProofreadDialect,
            keyboardLanguage: KeyboardLanguage,
            visibleScreenText: String = "",
            hasScreenshotImage: Boolean = true
        ): String {
            val dialectRules = dialectStyleInstructions(dialect)
            val langHint = if (keyboardLanguage == KeyboardLanguage.ENGLISH) {
                "If the visible chat is purely in English, reply in natural conversational English unless Arabic dialect is clearly part of the chat; if the chat is Arabic or mixed Arabic/English, strictly use the target Arabic dialect below."
            } else {
                "Write all replies in Arabic strictly following the target dialect below (unless the entire chat on screen is exclusively in another language like English, in which case reply naturally in that language or Arabic if appropriate)."
            }
            val cleanText = visibleScreenText.trim()
            val accessibilityBlock = if (cleanText.isNotBlank()) {
                val intro = if (hasScreenshotImage) {
                    """
                    EXACT VISIBLE SCREEN TEXT EXTRACTED DIRECTLY FROM THE ACTIVE APP WINDOW (top = oldest, bottom = newest; [يمين]/[وسط]/[يسار] indicates horizontal position on screen):
                    Use this exact text together with the screenshot so you NEVER misread any Arabic/English word, name, number, or small font! Use the screenshot's bubble colors and checkmarks (`✓`/`✓✓`) to confirm who is "أنت" vs "الطرف الآخر".
                    """.trimIndent()
                } else {
                    """
                    EXACT VISIBLE SCREEN TEXT EXTRACTED DIRECTLY FROM THE ACTIVE APP WINDOW (top = oldest, bottom = newest; [يمين]/[وسط]/[يسار] indicates horizontal position on screen):
                    Note: No screenshot image was available (protected screen), so rely carefully on this exact chronological text and alignment tags to understand the conversation and reply to the other person's newest message(s) at the bottom!
                    """.trimIndent()
                }
                "\n$intro\n---\n$cleanText\n---\n"
            } else {
                ""
            }
            return """
                Carefully examine the visible app screen and deeply understand the conversation so you can write smart replies on behalf of the phone's owner (المستخدم / "أنت").
                $accessibilityBlock
                STRICT TEXT FOCUS RULES:
                - FOCUS EXCLUSIVELY on readable conversation content: chat bubbles, quoted/replied-to messages, voice-note labels, comments, captions, posts, DMs, or emails.
                - COMPLETELY IGNORE any on-screen keyboard if visible, phone status bar (clock/battery/signal), app top/bottom chrome, timestamps alone, and decorative buttons.
                - READ IN CHRONOLOGICAL ORDER FROM TOP TO BOTTOM (the messages closest to the BOTTOM are the NEWEST and most important!).

                CRITICAL ARABIC RTL & ENGLISH LTR SPEAKER DETECTION (DO NOT MIX UP WHO SENT WHAT!):
                - NEVER blindly guess speaker by left/right alone because Arabic RTL apps (WhatsApp, Telegram, Messenger, Instagram in Arabic UI) mirror alignment!
                - **USER'S OWN SENT MESSAGES («أنت»)**: Look for **delivery/read checkmarks (`✓`, `✓✓`, blue ticks, "تمت القراءة", "Seen", "Delivered")** inside or beside the bubble, AND/OR **accent/colored bubbles (green, teal, blue, purple)**! Even if on the left in Arabic RTL or on the right in LTR, checkmarks + colored bubble = the USER's own message!
                - **OTHER PERSON'S INCOMING MESSAGES («الطرف الآخر»)**: Bubbles **WITHOUT checkmarks**, usually **white/light-grey (light mode) or dark-grey/charcoal (dark mode)**, or showing the other person's name/avatar!
                - If there is a quoted reply inside a bubble, understand which previous message is being answered!

                STEP-BY-STEP TASK:
                1. Extract the last 2–8 visible messages chronologically into `focusedScreenTexts` as concise strings prefixed with `الطرف الآخر: ` or `أنت: ` (word-for-word accurate so you never miss any name, number, time, place, question, or emotion!).
                2. Understand the EXACT conversational intent:
                   - If the newest message(s) at the bottom are from «الطرف الآخر», craft replies that directly answer THEIR latest question/statement/emotion while respecting the earlier context above!
                   - If the user already sent the very last message, craft helpful natural follow-ups that continue the thread appropriately!
                   - Even a single short greeting («هلا»، «السلام عليكم»، «وينك»، «شكو ماكو»), a social media comment, a post, or a short DM IS a valid conversation — set `hasConversation = true` and generate great replies!
                   - Set `hasConversation = false` ONLY if the screen is completely blank, a wallpaper, or contains zero readable message/post/text to reply to.
                3. Write a crisp Arabic `conversationSummary` (1–2 short sentences describing what the other person said/wants) and copy the exact latest incoming message(s) into `lastIncomingMessage`.
                4. Craft EXACTLY 5 distinct, natural, ready-to-send replies directly responding to the conversation:
                   - Reply 1 (title: "طبيعي"): The single best, most natural direct response (clear and tap-ready for the suggestion strip).
                   - Reply 2 (title: "ودود"): Warm, friendly, emotionally resonant reply.
                   - Reply 3 (title: "مختصر"): Short, punchy, quick-tap reply (2–6 words, ideal for the suggestion strip!).
                   - Reply 4 (title: "مؤدب"): Respectful, gracious, considerate reply.
                   - Reply 5 (title: "متفاعل"): Engaging reply that keeps the conversation flowing (thoughtful follow-up question or next step).
                5. Keep replies concise and chat-ready (usually 3 to 20 words each, NO quotation marks, NO explanations, NO numbering inside `text`).

                $langHint

                $dialectRules
            """.trimIndent()
        }

        internal fun buildPlainTextScreenFallbackPrompt(
            dialect: AiProofreadDialect,
            keyboardLanguage: KeyboardLanguage,
            visibleScreenText: String,
            hasScreenshotImage: Boolean
        ): String {
            val dialectRules = dialectStyleInstructions(dialect)
            val textBlock = if (visibleScreenText.isNotBlank()) {
                "\nExtracted visible chat text (oldest top, newest bottom):\n$visibleScreenText\n"
            } else {
                ""
            }
            val sourceNote = if (hasScreenshotImage) {
                "Read the chat screenshot (ignoring keyboard/status bar; newest messages are at the bottom; bubbles with ✓✓ or colored fill are the user's own sent messages)."
            } else {
                "Read the extracted chat text below (newest messages are at the bottom)."
            }
            return """
                $sourceNote$textBlock
                User keyboard language: ${keyboardLanguage.name}
                Respond ONLY with these exact lines (no JSON, no markdown, no extra commentary):
                SUMMARY: <short 1-sentence Arabic summary of the conversation>
                LAST: <latest message from the other person>
                REPLY: <natural direct reply>
                REPLY: <warm friendly reply>
                REPLY: <short 2-6 word quick reply>
                REPLY: <polite respectful reply>
                REPLY: <engaging follow-up reply>

                $dialectRules
            """.trimIndent()
        }

        internal fun parsePlainTextRepliesFallback(
            raw: String,
            fallbackTranscript: String = ""
        ): AiSmartReplyResult {
            val cleaned = stripCodeFences(raw).trim()
            if (cleaned.isBlank()) {
                return AiSmartReplyResult.Error("لم يُرجع جيمناي ردوداً مقترحة.")
            }
            // In case the model still returned JSON, handle it directly
            if (cleaned.startsWith("{")) {
                val asJson = parseScreenReplyJson(cleaned)
                if (asJson is AiSmartReplyResult.Success) return asJson
            }

            var summary = ""
            var lastIncoming = ""
            val defaultTitles = listOf("طبيعي", "ودود", "مختصر", "مؤدب", "متفاعل", "بديل")
            val seen = HashSet<String>()
            val replies = ArrayList<AiProofreadAlternative>(5)
            val fallbackLines = ArrayList<String>()

            cleaned.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isBlank()) return@forEach
                val upper = line.uppercase()
                when {
                    upper.startsWith("SUMMARY:") || line.startsWith("الملخص:") -> {
                        summary = sanitizeReplyText(line.substringAfter(':'))
                    }
                    upper.startsWith("LAST:") || line.startsWith("آخر رسالة:") -> {
                        lastIncoming = sanitizeReplyText(line.substringAfter(':'))
                    }
                    upper.startsWith("REPLY:") || line.startsWith("رد:") -> {
                        val candidate = sanitizeReplyText(line.substringAfter(':'))
                        if (candidate.isNotBlank() && seen.add(candidate.lowercase())) {
                            val title = defaultTitles.getOrElse(replies.size) { "رد ${replies.size + 1}" }
                            replies.add(AiProofreadAlternative(title = title, text = candidate))
                        }
                    }
                    else -> {
                        val stripped = sanitizeReplyText(
                            line.replace(Regex("^([\\-•*]|\\d+[.)\\-])\\s*"), "")
                        )
                        if (stripped.length >= 2) {
                            fallbackLines.add(stripped)
                        }
                    }
                }
            }

            if (replies.isEmpty() && fallbackLines.isNotEmpty()) {
                for (line in fallbackLines) {
                    if (seen.add(line.lowercase())) {
                        val title = defaultTitles.getOrElse(replies.size) { "رد ${replies.size + 1}" }
                        replies.add(AiProofreadAlternative(title = title, text = line))
                        if (replies.size >= 5) break
                    }
                }
            }

            if (replies.isEmpty()) {
                return AiSmartReplyResult.NoConversationFound
            }

            val resolvedLast = lastIncoming.ifBlank {
                fallbackTranscript.lineSequence().lastOrNull { it.isNotBlank() }?.take(120) ?: summary
            }
            return AiSmartReplyResult.Success(
                conversationSummary = summary.ifBlank { resolvedLast.ifBlank { "تم فهم المحادثة" } },
                lastIncomingMessage = resolvedLast,
                detectedLanguage = "ar",
                replies = replies.take(5),
                conversationTranscript = fallbackTranscript.trim()
            )
        }

        internal fun buildDialectRegenerationPrompt(
            conversationSummary: String,
            lastIncomingMessage: String,
            detectedLanguage: String,
            dialect: AiProofreadDialect,
            keyboardLanguage: KeyboardLanguage,
            freshVariation: Boolean,
            conversationTranscript: String = ""
        ): String {
            val dialectRules = dialectStyleInstructions(dialect)
            val variationNote = if (freshVariation) {
                "Generate FRESH, creative new phrasings distinct from obvious clichés while staying 100% relevant to the conversation."
            } else {
                "Craft natural, realistic, ready-to-send replies tailored to this exact conversation."
            }
            val transcriptBlock = if (conversationTranscript.isNotBlank()) {
                "\nRecent conversation transcript (top=oldest, bottom=newest):\n$conversationTranscript\n"
            } else {
                ""
            }
            return """
                You are crafting smart conversation replies on behalf of the user ("أنت") replying to the other person ("الطرف الآخر") in a mobile chat.
                Conversation summary: $conversationSummary
                Latest incoming message to reply to: $lastIncomingMessage$transcriptBlock
                Detected conversation language: $detectedLanguage
                User keyboard language: ${keyboardLanguage.name}

                $variationNote
                Produce EXACTLY 5 distinct, ready-to-send replies:
                1. "طبيعي" (direct & natural)
                2. "ودود" (warm & friendly)
                3. "مختصر" (short quick reply, 2–6 words)
                4. "مؤدب" (polite & respectful)
                5. "متفاعل" (engaging follow-up)
                No quotation marks, no meta-commentary, no numbering inside `text`.

                $dialectRules
            """.trimIndent()
        }

        internal fun parseScreenReplyJson(raw: String): AiSmartReplyResult {
            val jsonCandidate = extractJsonObjectCandidate(raw)
            val json = runCatching { JSONObject(jsonCandidate) }.getOrNull()
                ?: return AiSmartReplyResult.Error("تعذّرت قراءة استجابة جيمناي، حاول مجدداً.")

            val hasConversation = json.optBoolean("hasConversation", true)
            val summary = sanitizeReplyText(json.optString("conversationSummary", ""))
            val lastIncoming = sanitizeReplyText(json.optString("lastIncomingMessage", ""))
            val detectedLang = json.optString("detectedLanguage", "ar").trim().ifBlank { "ar" }
            val transcriptLines = buildList {
                val arr = json.optJSONArray("focusedScreenTexts")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val line = sanitizeReplyText(arr.optString(i, ""))
                        if (line.isNotBlank()) add(line)
                    }
                }
            }
            val transcript = transcriptLines.joinToString("\n")
            val replies = parseRepliesFromJsonObject(json)

            // Never discard valid generated replies if Gemini conservatively flagged hasConversation=false
            if (replies.isEmpty() || (!hasConversation && summary.isBlank() && lastIncoming.isBlank() && transcriptLines.isEmpty())) {
                return AiSmartReplyResult.NoConversationFound
            }

            val resolvedLastIncoming = lastIncoming.ifBlank {
                transcriptLines.lastOrNull { it.startsWith("الطرف الآخر") }
                    ?.substringAfter(':')
                    ?.trim()
                    ?.ifBlank { null }
                    ?: transcriptLines.lastOrNull()
                    ?: summary
            }
            return AiSmartReplyResult.Success(
                conversationSummary = summary.ifBlank { resolvedLastIncoming.take(100) },
                lastIncomingMessage = resolvedLastIncoming,
                detectedLanguage = detectedLang,
                replies = replies,
                conversationTranscript = transcript
            )
        }

        internal fun parseRepliesArrayJson(raw: String): List<AiProofreadAlternative> {
            val jsonCandidate = extractJsonObjectCandidate(raw)
            val json = runCatching { JSONObject(jsonCandidate) }.getOrNull() ?: return emptyList()
            return parseRepliesFromJsonObject(json)
        }

        private fun parseRepliesFromJsonObject(json: JSONObject): List<AiProofreadAlternative> {
            val arr = json.optJSONArray("replies") ?: return emptyList()
            val seen = HashSet<String>()
            val out = ArrayList<AiProofreadAlternative>(arr.length())
            val defaultTitles = listOf("طبيعي", "ودود", "مختصر", "مؤدب", "متفاعل", "بديل")
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = sanitizeReplyText(obj.optString("text", ""))
                if (text.isBlank()) continue
                val normKey = text.lowercase().replace(Regex("\\s+"), " ")
                if (!seen.add(normKey)) continue
                val title = sanitizeReplyText(obj.optString("title", ""))
                    .ifBlank { defaultTitles.getOrElse(out.size) { "رد ${out.size + 1}" } }
                out.add(AiProofreadAlternative(title = title, text = text))
                if (out.size >= 6) break
            }
            return out
        }

        private fun extractJsonObjectCandidate(raw: String): String {
            val trimmed = stripCodeFences(raw)
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
        }

        private fun stripCodeFences(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("```")) return trimmed
            val firstNewline = trimmed.indexOf('\n')
            val withoutStart = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
            return withoutStart.removeSuffix("```").trim()
        }

        internal fun sanitizeReplyText(raw: String): String {
            return raw.trim()
                .removePrefix("\"")
                .removeSuffix("\"")
                .removePrefix("«")
                .removeSuffix("»")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
