package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * Stores an optional, user-entered personal Gemini API key locally on the device.
 *
 * - Default mode (empty key): All AI features use Firebase AI Logic (`Firebase.ai`) seamlessly.
 * - Personal key mode (optional): When a user installs the APK directly on a physical phone
 *   (e.g. from GitHub Releases) where Firebase App Check / reCAPTCHA Enterprise attestation may
 *   fail on sideloaded builds, entering a free personal Gemini API key from Google AI Studio
 *   routes Gemini requests directly over HTTPS so Smart Reply, Gemini Chat, Proofread, and AI
 *   suggestions work reliably on every phone.
 */
object PersonalGeminiConfig {
    private const val PREFS_NAME = "mr_personal_ai_prefs"
    private const val KEY_GEMINI_API_KEY = "personal_gemini_api_key"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cachedApiKey: String = ""

    @Volatile
    private var initialized: Boolean = false

    private val _hasPersonalKey = MutableStateFlow(false)
    val hasPersonalKeyFlow: StateFlow<Boolean> = _hasPersonalKey.asStateFlow()

    private val _maskedKey = MutableStateFlow("")
    val maskedKeyFlow: StateFlow<String> = _maskedKey.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        val stored = prefs(ctx).getString(KEY_GEMINI_API_KEY, "").orEmpty().trim()
        cachedApiKey = stored
        initialized = true
        _hasPersonalKey.value = stored.isNotBlank()
        _maskedKey.value = maskKey(stored)
    }

    fun getApiKey(context: Context? = null): String {
        if (!initialized && context != null) {
            init(context)
        } else if (!initialized && appContext != null) {
            init(appContext!!)
        }
        return cachedApiKey
    }

    fun hasPersonalApiKey(context: Context? = null): Boolean = getApiKey(context).isNotBlank()

    fun setApiKey(context: Context?, rawKey: String) {
        val cleaned = rawKey.replace(Regex("\\s+"), "").trim()
        val ctx = context?.applicationContext ?: appContext
        if (ctx != null) {
            appContext = ctx
            prefs(ctx).edit().putString(KEY_GEMINI_API_KEY, cleaned).commit()
        }
        cachedApiKey = cleaned
        initialized = true
        _hasPersonalKey.value = cleaned.isNotBlank()
        _maskedKey.value = maskKey(cleaned)
    }

    fun clearApiKey(context: Context? = null) {
        setApiKey(context, "")
    }

    fun maskedKeyPreview(context: Context? = null): String = maskKey(getApiKey(context))

    internal fun resetForTests() {
        cachedApiKey = ""
        initialized = false
        appContext = null
        _hasPersonalKey.value = false
        _maskedKey.value = ""
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    internal fun maskKey(key: String): String {
        val clean = key.trim()
        if (clean.isEmpty()) return ""
        if (clean.length <= 10) return "••••" + clean.takeLast(3)
        return clean.take(6) + "••••••" + clean.takeLast(4)
    }
}

class PersonalGeminiHttpException(
    val statusCode: Int,
    val apiStatus: String,
    val apiMessage: String
) : IOException("Gemini REST HTTP $statusCode ($apiStatus): $apiMessage")

/**
 * Zero-dependency HTTPS client (`HttpURLConnection`) for optional direct user-key Gemini API calls
 * plus unified, transparent Arabic error diagnostics shared by all AI engines.
 */
object PersonalGeminiClient {
    private const val TAG = "PersonalGeminiClient"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    internal const val DIRECT_PRIMARY_MODEL = "gemini-2.5-flash-lite"
    internal const val DIRECT_FALLBACK_MODEL = "gemini-2.5-flash"

    suspend fun generateContent(
        apiKey: String,
        prompt: String,
        systemInstruction: String? = null,
        bitmap: Bitmap? = null,
        expectJson: Boolean = false,
        temperature: Float = 0.55f,
        maxOutputTokens: Int = 2048,
        primaryTimeoutMs: Long = 16_000L,
        fallbackTimeoutMs: Long = 24_000L
    ): String {
        val parts = JSONArray()
        if (bitmap != null) {
            val base64Jpeg = withContext(Dispatchers.Default) {
                encodeBitmapToJpegBase64(bitmap)
            }
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", base64Jpeg)
                )
            )
        }
        parts.put(JSONObject().put("text", prompt))

        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", parts)
        )

        val body = buildRequestBody(
            contents = contents,
            systemInstruction = systemInstruction,
            expectJson = expectJson,
            temperature = temperature,
            maxOutputTokens = maxOutputTokens
        )

        return executeWithModelFailover(
            apiKey = apiKey,
            requestBody = body,
            primaryTimeoutMs = primaryTimeoutMs,
            fallbackTimeoutMs = fallbackTimeoutMs
        )
    }

    suspend fun generateChat(
        apiKey: String,
        history: List<Pair<String, String>>,
        prompt: String,
        systemInstruction: String,
        temperature: Float = 0.72f,
        maxOutputTokens: Int = 2048,
        primaryTimeoutMs: Long = 16_000L,
        fallbackTimeoutMs: Long = 24_000L
    ): String {
        val contents = JSONArray()
        history.forEach { (role, text) ->
            val apiRole = if (role.equals("model", ignoreCase = true)) "model" else "user"
            contents.put(
                JSONObject()
                    .put("role", apiRole)
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
        )

        val body = buildRequestBody(
            contents = contents,
            systemInstruction = systemInstruction,
            expectJson = false,
            temperature = temperature,
            maxOutputTokens = maxOutputTokens
        )

        return executeWithModelFailover(
            apiKey = apiKey,
            requestBody = body,
            primaryTimeoutMs = primaryTimeoutMs,
            fallbackTimeoutMs = fallbackTimeoutMs
        )
    }

    /**
     * Runs a live lightweight connectivity probe so users can verify whether Gemini works on
     * their phone (either via their personal Gemini API key or via automatic Firebase AI Logic).
     */
    suspend fun testConnection(context: Context): Result<String> {
        val personalKey = PersonalGeminiConfig.getApiKey(context)
        return try {
            if (personalKey.isNotBlank()) {
                val reply = generateContent(
                    apiKey = personalKey,
                    prompt = "أجب بكلمة واحدة فقط: متصل",
                    expectJson = false,
                    temperature = 0.0f,
                    maxOutputTokens = 32,
                    primaryTimeoutMs = 12_000L,
                    fallbackTimeoutMs = 15_000L
                ).trim()
                if (reply.isNotBlank()) {
                    Result.success("تم الاتصال بنجاح عبر مفتاح Gemini الشخصي ✓")
                } else {
                    Result.failure(IOException("استجابة فارغة من خادم جيمناي."))
                }
            } else {
                configureAppCheck(context, null)
                val model = Firebase.ai.generativeModel(
                    modelName = "gemini-3.5-flash-lite",
                    generationConfig = generationConfig {
                        temperature = 0.0f
                        maxOutputTokens = 32
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = ThinkingLevel.MINIMAL
                        }
                    }
                )
                val text = withTimeout(12_000L) {
                    model.generateContent("أجب بكلمة واحدة فقط: متصل").text.orEmpty().trim()
                }
                if (text.isNotBlank()) {
                    Result.success("تم الاتصال بنجاح عبر Firebase AI التلقائي ✓")
                } else {
                    Result.failure(IOException("استجابة فارغة من Firebase AI."))
                }
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Result.failure(IOException("انتهت مهلة اختبار الاتصال — تحقق من الإنترنت وحاول مجدداً."))
            } else {
                throw e
            }
        } catch (t: Throwable) {
            Result.failure(
                IOException(
                    diagnoseArabicError(
                        t = t,
                        fallbackAr = "تعذّر الاتصال بخدمة جيمناي.",
                        includeKeyHint = true
                    )
                )
            )
        }
    }

    private fun buildRequestBody(
        contents: JSONArray,
        systemInstruction: String?,
        expectJson: Boolean,
        temperature: Float,
        maxOutputTokens: Int
    ): String {
        val root = JSONObject()
        if (!systemInstruction.isNullOrBlank()) {
            root.put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction))
                )
            )
        }
        root.put("contents", contents)
        val genConfig = JSONObject()
            .put("temperature", temperature.toDouble())
            .put("maxOutputTokens", maxOutputTokens)
        if (expectJson) {
            genConfig.put("responseMimeType", "application/json")
        }
        root.put("generationConfig", genConfig)
        return root.toString()
    }

    private suspend fun executeWithModelFailover(
        apiKey: String,
        requestBody: String,
        primaryTimeoutMs: Long,
        fallbackTimeoutMs: Long
    ): String {
        return try {
            withTimeout(primaryTimeoutMs) {
                withContext(Dispatchers.IO) {
                    postGenerateContent(DIRECT_PRIMARY_MODEL, apiKey, requestBody, primaryTimeoutMs.toInt())
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Direct primary model ($DIRECT_PRIMARY_MODEL) timed out; falling back to $DIRECT_FALLBACK_MODEL")
            withTimeout(fallbackTimeoutMs) {
                withContext(Dispatchers.IO) {
                    postGenerateContent(DIRECT_FALLBACK_MODEL, apiKey, requestBody, fallbackTimeoutMs.toInt())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || !shouldFailoverDirectModel(t)) {
                throw t
            }
            Log.w(TAG, "Direct primary model ($DIRECT_PRIMARY_MODEL) failed (${t.message}); falling back to $DIRECT_FALLBACK_MODEL")
            withTimeout(fallbackTimeoutMs) {
                withContext(Dispatchers.IO) {
                    postGenerateContent(DIRECT_FALLBACK_MODEL, apiKey, requestBody, fallbackTimeoutMs.toInt())
                }
            }
        }
    }

    private fun shouldFailoverDirectModel(t: Throwable): Boolean {
        if (t is PersonalGeminiHttpException) {
            return t.statusCode == 404 || t.statusCode == 429 || t.statusCode in 500..599
        }
        return t is SocketTimeoutException
    }

    private fun postGenerateContent(
        model: String,
        apiKey: String,
        requestBody: String,
        timeoutMs: Int
    ): String {
        val url = URL("$BASE_URL/$model:generateContent")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs.coerceIn(6_000, 15_000)
            readTimeout = timeoutMs.coerceIn(10_000, 28_000)
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            conn.outputStream.use { out ->
                out.write(requestBody.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawResponse = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                val parsedErr = parseApiError(rawResponse)
                throw PersonalGeminiHttpException(
                    statusCode = code,
                    apiStatus = parsedErr.first,
                    apiMessage = parsedErr.second
                )
            }
            return extractTextFromResponse(rawResponse)
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseApiError(rawBody: String): Pair<String, String> {
        return runCatching {
            val errObj = JSONObject(rawBody).optJSONObject("error")
            val status = errObj?.optString("status").orEmpty()
            val message = errObj?.optString("message").orEmpty()
            status to message
        }.getOrElse {
            "" to rawBody.take(160).trim()
        }
    }

    internal fun extractTextFromResponse(rawBody: String): String {
        val root = JSONObject(rawBody)
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val content = first.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) sb.append(text)
        }
        return sb.toString().trim()
    }

    private fun encodeBitmapToJpegBase64(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /**
     * Converts any Firebase AI Logic or Direct Gemini REST exception into a clear, actionable
     * Arabic diagnostic message — never swallowing real App Check, region, or API-key failures
     * behind an opaque generic fallback.
     */
    fun diagnoseArabicError(
        t: Throwable,
        fallbackAr: String,
        includeKeyHint: Boolean = true
    ): String {
        val messages = ArrayList<String>(4)
        var cur: Throwable? = t
        var depth = 0
        while (cur != null && depth < 8) {
            when (cur) {
                is PersonalGeminiHttpException -> {
                    val low = "${cur.apiStatus} ${cur.apiMessage}".lowercase()
                    return when {
                        cur.statusCode == 400 && ("api key" in low || "api_key_invalid" in low) ->
                            "مفتاح Gemini الشخصي غير صالح — تأكد من نسخه بشكل كامل في الإعدادات ← الذكاء."
                        "location is not supported" in low || "failed_precondition" in low ->
                            "خدمة جيمناي غير مدعومة في منطقتك بدون VPN — شغّل VPN وحاول مجدداً."
                        cur.statusCode == 401 || cur.statusCode == 403 ->
                            "تم رفض مفتاح Gemini الشخصي (${cur.statusCode}) — أنشئ مفتاحاً جديداً من AI Studio."
                        cur.statusCode == 429 || "resource_exhausted" in low || "quota" in low ->
                            "تم الوصول للحد المجاني المؤقت (429)، انتظر ثوانٍ وحاول مجدداً."
                        cur.statusCode in 500..599 ->
                            "خادم جيمناي مشغول مؤقتاً (HTTP ${cur.statusCode})، حاول بعد لحظات."
                        else -> {
                            val snippet = cur.apiMessage.trim().take(72)
                            if (snippet.isNotBlank()) {
                                "$fallbackAr (HTTP ${cur.statusCode}: $snippet)"
                            } else {
                                "$fallbackAr (HTTP ${cur.statusCode})"
                            }
                        }
                    }
                }
                is UnknownHostException -> return "لا يوجد اتصال بالإنترنت حالياً."
                is SocketTimeoutException, is RequestTimeoutException, is TimeoutCancellationException ->
                    return "الاتصال بطيء جداً أو انتهت المهلة، حاول مجدداً."
                is QuotaExceededException -> return "الخدمة مشغولة مؤقتاً (حد الطلبات)، جرّب بعد قليل."
                is ResponseStoppedException -> return "توقّف تحليل المحادثة مؤقتاً، حاول مجدداً."
            }
            val msg = cur.message?.trim().orEmpty()
            if (msg.isNotEmpty()) {
                messages.add(msg)
            }
            cur = cur.cause
            depth++
        }

        val combined = messages.joinToString(" | ")
        val lower = combined.lowercase()

        if ("appcheck" in lower || "app check" in lower || "recaptcha" in lower ||
            "attestation" in lower || "integrity" in lower ||
            "403" in lower || "permission_denied" in lower || "unauthorized" in lower
        ) {
            return if (includeKeyHint && !PersonalGeminiConfig.hasPersonalApiKey()) {
                "تعذّر التحقق من أمان الجهاز (App Check) على هذا الهاتف. أضف مفتاح Gemini المجاني من الإعدادات ← الذكاء لتشغيله فوراً."
            } else {
                "تعذّر التحقق من أمان الجهاز (App Check)، تأكد من اتصال الإنترنت."
            }
        }

        if ("location is not supported" in lower || "failed_precondition" in lower || "country" in lower && "not supported" in lower) {
            return "خدمة جيمناي غير مدعومة في منطقتك الحالية — شغّل VPN وحاول مجدداً."
        }

        if ("429" in lower || "resource_exhausted" in lower || "quota" in lower) {
            return "تم الوصول للحد المؤقت لطلبات جيمناي، حاول بعد لحظات."
        }

        if ("unable to resolve host" in lower || "failed to connect" in lower || "network is unreachable" in lower) {
            return "لا يوجد اتصال بالإنترنت حالياً، تحقق من الشبكة."
        }

        if ("400" in lower || "invalid_argument" in lower) {
            return "تعذّر إرسال الطلب للتحليل (400)، حاول مجدداً."
        }

        // Check for IOException anywhere in cause chain after checking specific HTTP/AppCheck strings
        var ioScan: Throwable? = t
        var ioDepth = 0
        while (ioScan != null && ioDepth < 8) {
            if (ioScan is IOException) {
                return "تعذّر الاتصال بالإنترنت، تحقق من الشبكة."
            }
            ioScan = ioScan.cause
            ioDepth++
        }

        // Expose a clean short diagnostic reason instead of swallowing unexpected failures silently
        val informative = messages.firstOrNull {
            !it.equals("Something unexpected happened.", ignoreCase = true) && it.length >= 4
        }?.replace(Regex("\\s+"), " ")?.take(72)

        return if (!informative.isNullOrBlank()) {
            if (includeKeyHint && !PersonalGeminiConfig.hasPersonalApiKey()) {
                "$fallbackAr ($informative) — يمكنك إضافة مفتاح Gemini الشخصي من الإعدادات ← الذكاء."
            } else {
                "$fallbackAr ($informative)"
            }
        } else if (includeKeyHint && !PersonalGeminiConfig.hasPersonalApiKey()) {
            "$fallbackAr — إذا تكررت المشكلة على الهاتف، أضف مفتاح Gemini المجاني من الإعدادات ← الذكاء."
        } else {
            fallbackAr
        }
    }
}
