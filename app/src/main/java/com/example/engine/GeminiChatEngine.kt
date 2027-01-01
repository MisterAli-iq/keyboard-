package com.example.engine

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.data.ai.PersonalGeminiClient
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.KeyboardLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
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
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@Immutable
data class GeminiChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

@Immutable
data class GeminiChatScreenContext(
    val summary: String = "",
    val lastIncomingMessage: String = "",
    val transcript: String = ""
) {
    val isPresent: Boolean
        get() = summary.isNotBlank() || lastIncomingMessage.isNotBlank() || transcript.isNotBlank()
}

@Immutable
data class GeminiChatUiState(
    val isOpen: Boolean = false,
    val isExpanded: Boolean = false,
    val messages: List<GeminiChatMessage> = emptyList(),
    val isResponding: Boolean = false,
    val screenContext: GeminiChatScreenContext = GeminiChatScreenContext(),
    val selectedDialect: AiProofreadDialect = AiProofreadDialect.IRAQI,
    val errorMessage: String? = null
)

sealed interface GeminiChatTurnResult {
    data class Success(val replyText: String) : GeminiChatTurnResult
    data class Error(val message: String, val isTimeout: Boolean = false) : GeminiChatTurnResult
}

/**
 * Stateful multi-turn Google Gemini conversational chatbot engine powered by Firebase AI Logic
 * (`Firebase.ai` `startChat` + `sendMessageStream`):
 * - Primary model: `gemini-4-hydrogen` (`ThinkingLevel.LOW`).
 * - Automatic split-timeout failover (`25s` primary -> `35s` fallback) to `gemini-3.5-flash-lite`
 *   (`ThinkingLevel.MINIMAL`) on transient timeout/429/503 errors.
 * - Maintains multi-turn conversation memory and seamlessly incorporates scanned screen chat
 *   context so users can ask Gemini to draft custom replies, explain messages, translate,
 *   summarize, or answer any question right inside the keyboard.
 */
class GeminiChatEngine internal constructor(
    private val chatStreamRunner: (suspend (history: List<Pair<String, String>>, prompt: String, onPartial: (String) -> Unit) -> String)? = null,
    private val appContext: Context? = null
) {
    constructor(context: Context? = null) : this(
        chatStreamRunner = null,
        appContext = context?.applicationContext
    )

    private val systemPrompt = """
        أنت روبوت محادثة ذكي متطور من نوع جيمناي (Google Gemini) مدمج داخل لوحة مفاتيح «Mr. Keyboard».
        مهمتك مساعدة المستخدم داخل أي تطبيق محادثة أو كتابة بذكاء فائق وسرعة ووضوح:
        1. إذا كان هناك سياق محادثة ممسوحة من الشاشة، افهمها بدقة عالية (فرّق بدقة بين كلام «الطرف الآخر» وكلام «أنت»)، واكتب للمستخدم الرد المطلوب جاهزاً للإرسال مباشرةً بدون مقدمات طويلة أو علامات تنصيص زائدة، وبنفس اللهجة المطلوبة (بأولوية خاصة للهجة العراقية الأصيلة عندما يطلبها المستخدم، مع إتقان الفصحى والخليجية والمصرية والسورية).
        2. إذا سألك المستخدم سؤالاً عاماً أو طلب تلخيصاً أو ترجمةً أو كتابة رسالة أو إيميل أو فكرة، أجب بذكاء جيمناي الكامل وبشكل مرتب وواضح ومباشر ومناسب لشاشة الهاتف.
        3. إذا طلب المستخدم صياغة رسالة أو رد ليرسله، اعطِ النص الجاهز للنسخ والإدراج مباشرة بأسلوب طبيعي بشري غير آلي.
    """.trimIndent()

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.72f
                topP = 0.94f
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemPrompt) }
        )

    private val primaryChatModel: GenerativeModel by lazy {
        createChatModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.MINIMAL)
    }

    private val fallbackChatModel: GenerativeModel by lazy {
        createChatModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.LOW)
    }

    private val historyLock = Any()
    private val turnHistory = ArrayList<Pair<String, String>>(MAX_HISTORY_TURNS)

    fun clearConversation() {
        synchronized(historyLock) {
            turnHistory.clear()
        }
    }

    fun historySize(): Int = synchronized(historyLock) { turnHistory.size }

    suspend fun sendMessageStream(
        userMessage: String,
        dialect: AiProofreadDialect,
        keyboardLanguage: KeyboardLanguage,
        screenContext: GeminiChatScreenContext = GeminiChatScreenContext(),
        onPartialText: (String) -> Unit
    ): GeminiChatTurnResult {
        val cleanMessage = userMessage.trim()
        if (cleanMessage.isEmpty()) {
            return GeminiChatTurnResult.Error("اكتب سؤالك أو طلبك لجيمناي أولاً.")
        }

        val snapshotHistory = synchronized(historyLock) { turnHistory.toList() }
        val enrichedPrompt = buildTurnPrompt(
            userMessage = cleanMessage,
            dialect = dialect,
            keyboardLanguage = keyboardLanguage,
            screenContext = screenContext,
            isFirstTurn = snapshotHistory.isEmpty()
        )

        // Honor 3-way AI execution mode (LOCAL_ONLY / AUTO_LOCAL_FIRST / CLOUD_FIRST)
        if (chatStreamRunner == null) {
            val localLlm = appContext?.let { LocalLlmModelManager.getInstance(it) } ?: LocalLlmModelManager.loadedOrNull()
            val mode = localLlm?.getExecutionMode() ?: com.example.data.preferences.AiExecutionMode.AUTO_LOCAL_FIRST
            if (mode != com.example.data.preferences.AiExecutionMode.CLOUD_FIRST && localLlm != null && localLlm.isReadyToRun()) {
                val localReply = runCatching {
                    localLlm.generateChatStream(
                        history = snapshotHistory,
                        prompt = enrichedPrompt,
                        systemInstruction = systemPrompt,
                        preferFast = false,
                        onPartialText = onPartialText
                    )
                }.getOrNull()?.trim()
                if (!localReply.isNullOrBlank()) {
                    synchronized(historyLock) {
                        turnHistory.add("user" to enrichedPrompt)
                        turnHistory.add("model" to localReply)
                        while (turnHistory.size > MAX_HISTORY_TURNS) {
                            turnHistory.removeAt(0)
                        }
                    }
                    return GeminiChatTurnResult.Success(localReply)
                }
            }
            if (mode == com.example.data.preferences.AiExecutionMode.LOCAL_ONLY) {
                return GeminiChatTurnResult.Error("الوضع المحلي فقط مفعّل: نزّل نموذج الذكاء المحلي من الإعدادات لبدء الدردشة بدون نت.")
            }
        }

        return try {
            val reply = when {
                chatStreamRunner != null ->
                    chatStreamRunner.invoke(snapshotHistory, enrichedPrompt, onPartialText)
                else -> {
                    val sdkHistory: List<Content> = snapshotHistory.map { (role, text) ->
                        content(role) { text(text) }
                    }
                    runWithSplitTimeoutFailover(
                        primary = primaryChatModel,
                        fallback = fallbackChatModel
                    ) { model ->
                        val chat = model.startChat(history = sdkHistory)
                        val accumulated = StringBuilder()
                        chat.sendMessageStream(enrichedPrompt).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                accumulated.append(delta)
                                onPartialText(accumulated.toString())
                            }
                        }
                        accumulated.toString()
                    }
                }
            }.trim()

            if (reply.isBlank()) {
                GeminiChatTurnResult.Error("لم يُرجع جيمناي إجابة، حاول مرة أخرى.")
            } else {
                synchronized(historyLock) {
                    turnHistory.add("user" to enrichedPrompt)
                    turnHistory.add("model" to reply)
                    while (turnHistory.size > MAX_HISTORY_TURNS) {
                        turnHistory.removeAt(0)
                    }
                }
                GeminiChatTurnResult.Success(reply)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Gemini chat turn timed out", e)
            GeminiChatTurnResult.Error("انتهت مهلة رد جيمناي، تحقق من الإنترنت وحاول مجدداً.", isTimeout = true)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || isCancellationThrowable(t)) {
                throw CancellationException("Gemini chat turn cancelled", t)
            }
            if (chatStreamRunner == null) {
                val localLlm = LocalLlmModelManager.loadedOrNull()
                if (localLlm != null && localLlm.isReadyToRun()) {
                    val localReply = runCatching {
                        localLlm.generateChatStream(
                            history = snapshotHistory,
                            prompt = enrichedPrompt,
                            systemInstruction = systemPrompt,
                            onPartialText = onPartialText
                        )
                    }.getOrNull()?.trim()
                    if (!localReply.isNullOrBlank()) {
                        synchronized(historyLock) {
                            turnHistory.add("user" to enrichedPrompt)
                            turnHistory.add("model" to localReply)
                            while (turnHistory.size > MAX_HISTORY_TURNS) {
                                turnHistory.removeAt(0)
                            }
                        }
                        return GeminiChatTurnResult.Success(localReply)
                    }
                }
            }
            Log.e(TAG, "Gemini chat turn failed", t)
            GeminiChatTurnResult.Error(friendlyErrorMessage(t))
        }
    }

    private suspend fun runWithSplitTimeoutFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> String
    ): String {
        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini chat model timed out; failing over to $FALLBACK_MODEL", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || !shouldFallback(t)) {
                throw t
            }
            Log.w(TAG, "Primary Gemini chat model hit transient error (${t.javaClass.simpleName}); failing over to $FALLBACK_MODEL")
            withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        }
    }

    private fun shouldFallback(t: Throwable): Boolean {
        if (t is CancellationException && t !is TimeoutCancellationException) return false
        if (t is TimeoutCancellationException || t is RequestTimeoutException || t is QuotaExceededException) {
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

    private fun friendlyErrorMessage(t: Throwable): String {
        return PersonalGeminiClient.diagnoseArabicError(
            t = t,
            fallbackAr = "تعذّر الحصول على رد من جيمناي، حاول مجدداً.",
            includeKeyHint = true
        )
    }

    companion object {
        private const val TAG = "GeminiChatEngine"
        internal const val PRIMARY_MODEL = "gemini-3.5-flash-lite"
        internal const val FALLBACK_MODEL = "gemini-4-hydrogen"
        private const val PRIMARY_TIMEOUT_MS = 12_000L
        private const val FALLBACK_TIMEOUT_MS = 22_000L
        private const val MAX_HISTORY_TURNS = 16

        internal fun buildTurnPrompt(
            userMessage: String,
            dialect: AiProofreadDialect,
            keyboardLanguage: KeyboardLanguage,
            screenContext: GeminiChatScreenContext,
            isFirstTurn: Boolean
        ): String {
            val sb = StringBuilder()
            if (screenContext.isPresent && isFirstTurn) {
                sb.appendLine("[سياق المحادثة الممسوحة من الشاشة]")
                if (screenContext.summary.isNotBlank()) {
                    sb.appendLine("الملخص: ${screenContext.summary}")
                }
                if (screenContext.lastIncomingMessage.isNotBlank()) {
                    sb.appendLine("آخر رسالة من الطرف الآخر: ${screenContext.lastIncomingMessage}")
                }
                if (screenContext.transcript.isNotBlank()) {
                    sb.appendLine("نص المحادثة:\n${screenContext.transcript}")
                }
                sb.appendLine("[نهاية سياق الشاشة]")
                sb.appendLine()
            }
            val dialectHint = when (dialect) {
                AiProofreadDialect.IRAQI -> "اللهجة العراقية الأصيلة (إذا كان الطلب صياغة رد أو رسالة عربية)"
                AiProofreadDialect.MSA -> "العربية الفصحى السلسة"
                AiProofreadDialect.GULF -> "اللهجة الخليجية الطبيعية"
                AiProofreadDialect.EGYPTIAN -> "اللهجة المصرية الطبيعية"
                AiProofreadDialect.SYRIAN -> "اللهجة السورية الشامية الطبيعية"
            }
            sb.appendLine("اللغة المفضلة: ${if (keyboardLanguage == KeyboardLanguage.ENGLISH) "English or Arabic matching request" else "العربية ($dialectHint)"}")
            sb.append("طلب المستخدم: ").append(userMessage)
            return sb.toString()
        }
    }
}
