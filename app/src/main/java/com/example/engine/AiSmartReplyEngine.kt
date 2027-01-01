package com.example.engine

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import androidx.compose.runtime.Immutable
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
    val conversationTranscript: String = ""
)

sealed interface AiSmartReplyResult {
    data class Success(
        val conversationSummary: String,
        val lastIncomingMessage: String,
        val detectedLanguage: String,
        val replies: List<AiProofreadAlternative>,
        val conversationTranscript: String = ""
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
    private val textRunner: (suspend (String) -> String)? = null
) {
    constructor() : this(visionRunner = null, textRunner = null)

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
                items = Schema.string("Concise chronological chat turn labeled 'الطرف الآخر: <text>' or 'أنت: <text>' (or raw visible text snippet)."),
                description = "Up to 8 most recent readable messages from top to bottom (newest last), ignoring keyboard keys, status bar, and UI icons."
            ),
            "conversationSummary" to Schema.string(
                "Concise Arabic summary (1-2 short sentences) explaining what the other person said/asked and the exact tone of the chat."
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
                maxOutputTokens = 8192
                responseMimeType = "application/json"
                responseSchema = screenReplySchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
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
                maxOutputTokens = 8192
                responseMimeType = "application/json"
                responseSchema = screenReplySchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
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
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content { text(systemPromptText) }
        )
    }

    private val dialectCacheLock = Any()
    private val dialectReplyCache = object : LinkedHashMap<String, List<AiProofreadAlternative>>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<AiProofreadAlternative>>?): Boolean {
            return size > 24
        }
    }

    /**
     * Captures full conversational context from a screen screenshot and returns 5 natural,
     * ready-to-send replies in the requested [dialect] (defaulting to authentic Iraqi Arabic when preferred).
     */
    suspend fun analyzeScreenAndSuggestReplies(
        screenBitmap: Bitmap,
        dialect: AiProofreadDialect,
        keyboardLanguage: KeyboardLanguage
    ): AiSmartReplyResult {
        val scaledBitmap = scaleBitmapForVision(screenBitmap, MAX_VISION_SIDE_PX)
        val shouldRecycleScaled = scaledBitmap !== screenBitmap
        val prompt = buildScreenAnalysisPrompt(dialect, keyboardLanguage)

        return try {
            val rawJson = if (visionRunner != null) {
                visionRunner.invoke(scaledBitmap, prompt)
            } else {
                val input = content {
                    image(scaledBitmap)
                    text(prompt)
                }
                runWithSplitTimeoutFailover(
                    primary = primaryVisionModel,
                    fallback = fallbackVisionModel
                ) { model ->
                    streamModelText(model, input)
                }
            }

            if (rawJson.isBlank()) {
                return AiSmartReplyResult.Error("لم يُرجع جيمناي ردوداً مقترحة.")
            }

            parseScreenReplyJson(rawJson)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Smart reply vision request timed out", e)
            AiSmartReplyResult.Error("انتهت مهلة تحليل المحادثة، تحقق من سرعة الإنترنت وحاول مجدداً.", isTimeout = true)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || isCancellationThrowable(t)) {
                throw CancellationException("Smart reply screen analysis cancelled", t)
            }
            Log.e(TAG, "Smart reply vision analysis failed", t)
            AiSmartReplyResult.Error(friendlyErrorMessage(t, "تعذّر فهم المحادثة واقتراح الردود."))
        } finally {
            if (shouldRecycleScaled) {
                runCatching { scaledBitmap.recycle() }
            }
        }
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

        return try {
            val rawJson = if (textRunner != null) {
                textRunner.invoke(prompt)
            } else {
                val input = content { text(prompt) }
                runWithSplitTimeoutFailover(
                    primary = primaryDialectModel,
                    fallback = fallbackDialectModel
                ) { model ->
                    streamModelText(model, input)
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
            Log.e(TAG, "Smart reply dialect regeneration failed", t)
            AiAlternativesResult.Error(friendlyErrorMessage(t, "تعذّر توليد ردود بهذه اللهجة."))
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
        var cur: Throwable? = t
        while (cur != null) {
            when (cur) {
                is UnknownHostException -> return "لا يوجد اتصال بالإنترنت حالياً."
                is SocketTimeoutException, is RequestTimeoutException -> return "الإنترنت بطيء جداً، حاول مجدداً."
                is QuotaExceededException -> return "الخدمة مشغولة مؤقتاً، جرّب بعد قليل."
                is IOException -> return "تعذّر الاتصال بالإنترنت، تحقق من الشبكة."
                is UnknownException, is ServerException -> {
                    val m = cur.message.orEmpty()
                    if (m.contains("AppCheck", ignoreCase = true) || m.contains("403") || m.contains("PERMISSION_DENIED")) {
                        return "يلزم تفعيل اتصال تطبيق Firebase App Check على هذا الجهاز."
                    }
                    if (m.contains("429") || m.contains("RESOURCE_EXHAUSTED")) {
                        return "تم الوصول للحد المؤقت، حاول بعد لحظات."
                    }
                }
            }
            cur = cur.cause
        }
        return fallback
    }

    companion object {
        private const val TAG = "AiSmartReplyEngine"
        internal const val PRIMARY_MODEL = "gemini-4-hydrogen"
        internal const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val MAX_VISION_SIDE_PX = 1600

        /**
         * Computes a crop rectangle covering ONLY the visible app viewport ABOVE the on-screen keyboard.
         * Excluding the bottom keyboard prevents Gemini from wasting visual resolution on keyboard keys
         * or accidentally reading key labels/suggestions instead of the actual conversation.
         * Returns `null` (full screen) if the keyboard bounds are unavailable or invalid.
         */
        fun computeChatViewportCropRect(
            screenWidthPx: Int,
            screenHeightPx: Int,
            keyboardTopYOnScreenPx: Int
        ): Rect? {
            if (screenWidthPx <= 0 || screenHeightPx <= 0) return null
            val minReasonableTop = (screenHeightPx * 0.25f).roundToInt()
            val maxReasonableTop = screenHeightPx - 80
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
            keyboardLanguage: KeyboardLanguage
        ): String {
            val dialectRules = dialectStyleInstructions(dialect)
            val langHint = if (keyboardLanguage == KeyboardLanguage.ENGLISH) {
                "If the visible chat is purely in English, reply in natural conversational English unless Arabic dialect is clearly part of the chat; if the chat is Arabic or mixed Arabic/English, strictly use the target Arabic dialect below."
            } else {
                "Write all replies in Arabic strictly following the target dialect below (unless the entire chat on screen is exclusively in another language like English, in which case reply naturally in that language or Arabic if appropriate)."
            }
            return """
                Carefully examine the visible app screen and deeply understand the conversation so you can write smart replies on behalf of the phone's owner (المستخدم / "أنت").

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
