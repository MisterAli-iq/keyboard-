package com.example.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class TranslationDirection(val labelAr: String) {
    AR_TO_EN("عربي ← إنجليزي"),
    EN_TO_AR("إنجليزي ← عربي")
}

data class TranslationResult(
    val translatedText: String,
    val usedMlKit: Boolean,
    val note: String = ""
)

/**
 * Lightweight translator combining instant offline DialectMsaBridge + OfflineBilingualDictionary
 * with Firebase AI Logic neural translation (understands Iraqi/Gulf/Egyptian dialects, MSA, and English) —
 * eliminating 45 MB of native ML Kit `.so` binaries from the APK.
 */
class TranslatorEngine(private val appContext: Context? = null) {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isModelReady = MutableStateFlow(false)
    val isModelReady: StateFlow<Boolean> = _isModelReady.asStateFlow()

    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading.asStateFlow()

    private val _downloadMessage = MutableStateFlow<String?>(null)
    val downloadMessage: StateFlow<String?> = _downloadMessage.asStateFlow()

    private val translationSystemInstruction by lazy {
        content {
            text(
                "You are an ultra-fast, accurate bilingual translator between Arabic " +
                    "(including Modern Standard Arabic, Iraqi, Gulf, Egyptian, and Levantine dialects) and English. " +
                    "Preserve meaning, tone, punctuation, numbers, emojis, and line breaks faithfully. " +
                    "Return ONLY the translated text itself with no quotes, markdown, prefixes, explanations, or commentary."
            )
        }
    }

    private fun buildTranslationConfig(level: ThinkingLevel) = generationConfig {
        temperature = 0.1f
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val fastNeuralTranslator: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_PRIMARY_MODEL_NAME,
            generationConfig = buildTranslationConfig(ThinkingLevel.MINIMAL),
            systemInstruction = translationSystemInstruction
        )
    }

    private val fallbackNeuralTranslator: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FLAGSHIP_FALLBACK_MODEL_NAME,
            generationConfig = buildTranslationConfig(ThinkingLevel.LOW),
            systemInstruction = translationSystemInstruction
        )
    }

    private data class CachedTranslation(
        val result: TranslationResult,
        val isHighConfidence: Boolean
    )

    private val cacheLock = Any()
    private val translationCache = object : LinkedHashMap<String, CachedTranslation>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedTranslation>?): Boolean {
            return size > 512
        }
    }

    fun warmUp() {
        runCatching {
            fastNeuralTranslator
        }
    }

    internal fun isNetworkOnlineAndValidated(): Boolean {
        val ctx = appContext ?: return false
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }

    private fun clearCache() {
        synchronized(cacheLock) {
            translationCache.clear()
        }
    }

    fun checkModelAvailability() {
        val ctx = appContext
        val ready = if (ctx != null) {
            val googleModels = GoogleTranslationModelManager.getInstance(ctx)
            googleModels.isPairDownloaded("ar", "en") ||
                googleModels.downloadedCount() > 0 ||
                ExtraPackManager.getInstance(ctx).isLexiconPackInstalled()
        } else {
            _isModelReady.value
        }
        val changed = _isModelReady.value != ready
        _isModelReady.value = ready
        if (changed) clearCache()
    }

    /**
     * Translates [text] offline using the unified Google ML Kit downloaded language models
     * shared identically between the Floating Translation Lens and the Keyboard Instant Translator.
     */
    suspend fun translateOfflineWithSharedGoogleModels(
        text: String,
        sourceCode: String,
        targetCode: String
    ): String? {
        val ctx = appContext ?: return null
        return GoogleTranslationModelManager.getInstance(ctx).translateOfflineWithGoogleModel(
            text = text,
            sourceCode = sourceCode,
            targetCode = targetCode
        )
    }

    fun downloadOfflinePack() {
        if (_isDownloading.value) return
        val ctx = appContext
        if (ctx == null) {
            _isModelReady.value = true
            _downloadMessage.value = "حزمة الترجمة والقاموس جاهزة ✓"
            return
        }
        _isDownloading.value = true
        _downloadMessage.value = "جارٍ تنزيل حزمة الترجمة والقاموس الموسّع..."
        engineScope.launch {
            val googleModels = GoogleTranslationModelManager.getInstance(ctx)
            googleModels.downloadLanguage(TranslationLanguagePack.ARABIC)
            googleModels.downloadLanguage(TranslationLanguagePack.ENGLISH)
            val res = ExtraPackManager.getInstance(ctx).downloadLexiconPackNow()
            if (res.isSuccess) {
                _isModelReady.value = true
                clearCache()
                _downloadMessage.value = "حزمة الترجمة والقاموس الموسّع جاهزة ✓"
            } else {
                _downloadMessage.value = "تعذر التنزيل، تحقق من اتصال الإنترنت"
            }
            _isDownloading.value = false
        }
    }

    fun deleteOfflineModels() {
        appContext?.let { ctx ->
            val dir = ExtraPackManager.getInstance(ctx).lexiconDir
            if (dir.exists()) dir.deleteRecursively()
            ExtraLexiconStore.clear()
            GoogleTranslationModelManager.getInstance(ctx).deleteAllLanguages()
            ExtraPackManager.getInstance(ctx).refreshStatus()
        }
        _isModelReady.value = false
        _isDownloading.value = false
        clearCache()
        _downloadMessage.value = "تم حذف حزمة الترجمة والقاموس لتوفير المساحة"
    }

    suspend fun translate(
        input: String,
        direction: TranslationDirection
    ): TranslationResult = withContext(Dispatchers.IO) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return@withContext TranslationResult("", usedMlKit = false)
        }

        val packReady = _isModelReady.value
        val online = isNetworkOnlineAndValidated()
        val cacheKey = "${direction.name}|$packReady|$trimmed"
        synchronized(cacheLock) {
            translationCache[cacheKey]
        }?.let { cached ->
            // Never let an offline fallback poison online retries once internet is available
            if (cached.isHighConfidence || !online) {
                return@withContext cached.result
            }
        }

        // Stage 1: Repair glued run-on words (e.g. "هسهاروحللمستشفى" -> "هسه اروح للمستشفى")
        val repaired = DialectMsaBridge.repairGluedText(trimmed, direction)

        // Stage 2: Instant high-accuracy curated idiomatic expressions
        DialectMsaBridge.curatedDirectTranslation(repaired, direction)?.let { curated ->
            val result = TranslationResult(
                translatedText = curated,
                usedMlKit = packReady
            )
            synchronized(cacheLock) {
                translationCache[cacheKey] = CachedTranslation(result, isHighConfidence = true)
            }
            return@withContext result
        }

        // Stage 3: Smart neural translation via Firebase AI Logic when online
        if (online) {
            val neuralTranslated = tryNeuralTranslate(repaired, direction)
            if (!neuralTranslated.isNullOrBlank()) {
                val polished = DialectMsaBridge.postProcessTranslation(neuralTranslated, direction)
                val result = TranslationResult(
                    translatedText = polished,
                    usedMlKit = true
                )
                synchronized(cacheLock) {
                    translationCache[cacheKey] = CachedTranslation(result, isHighConfidence = true)
                }
                return@withContext result
            }
        }

        // Stage 3.5: Shared Google ML Kit On-Device Neural Translation (when user downloaded Arabic + English packs)
        val srcLangCode = if (direction == TranslationDirection.AR_TO_EN) "ar" else "en"
        val tgtLangCode = if (direction == TranslationDirection.AR_TO_EN) "en" else "ar"
        val googleOffline = translateOfflineWithSharedGoogleModels(
            text = if (direction == TranslationDirection.AR_TO_EN) DialectMsaBridge.toStandardArabic(repaired) else repaired,
            sourceCode = srcLangCode,
            targetCode = tgtLangCode
        )
        if (!googleOffline.isNullOrBlank()) {
            val polished = DialectMsaBridge.postProcessTranslation(googleOffline, direction)
            val result = TranslationResult(
                translatedText = polished,
                usedMlKit = true
            )
            synchronized(cacheLock) {
                translationCache[cacheKey] = CachedTranslation(result, isHighConfidence = true)
            }
            return@withContext result
        }

        // Stage 4: Built-in 100% offline phrase + dialect-MSA bridge + morphology engine
        val fallback = DialectMsaBridge.postProcessTranslation(
            OfflineBilingualDictionary.translate(repaired, direction),
            direction
        )
        val result = TranslationResult(
            translatedText = fallback,
            usedMlKit = false,
            note = if (packReady) "" else "ترجمة فورية محلية — يمكنك تنزيل ملفات الترجمة الاختيارية من الإعدادات"
        )
        synchronized(cacheLock) {
            translationCache[cacheKey] = CachedTranslation(result, isHighConfidence = false)
        }
        result
    }

    private suspend fun tryNeuralTranslate(
        text: String,
        direction: TranslationDirection
    ): String? {
        val targetPrompt = if (direction == TranslationDirection.AR_TO_EN) {
            "Translate the following Arabic (including any Arabic dialect such as Iraqi, Gulf, Egyptian, or Levantine) text into natural English. Return ONLY the English translation:\n$text"
        } else {
            "Translate the following English text into natural Arabic. Return ONLY the Arabic translation:\n$text"
        }

        val raw = runStreamingWithFallback(targetPrompt) ?: return null
        return sanitizeNeuralOutput(raw)
    }

    private suspend fun runStreamingWithFallback(prompt: String): String? {
        val personalKey = com.example.data.ai.PersonalGeminiConfig.getApiKey(appContext)
        if (personalKey.isNotBlank()) {
            return try {
                com.example.data.ai.PersonalGeminiClient.generateContent(
                    apiKey = personalKey,
                    prompt = prompt,
                    systemInstruction = "Ultra-fast accurate bilingual translator between Arabic (including Iraqi, Gulf, Egyptian, Levantine dialects) and English. Return ONLY the translated text.",
                    bitmap = null,
                    expectJson = false,
                    temperature = 0.1f,
                    maxOutputTokens = 1024,
                    primaryTimeoutMs = FAST_PRIMARY_TIMEOUT_MS + 3_000L,
                    fallbackTimeoutMs = FALLBACK_TIMEOUT_MS
                ).takeIf { it.isNotBlank() }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    null
                } else {
                    throw e
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Personal key translator failed", t)
                null
            }
        }
        try {
            val primaryText = withTimeout(FAST_PRIMARY_TIMEOUT_MS) {
                streamModelText(fastNeuralTranslator, prompt)
            }
            if (primaryText.isNotBlank()) return primaryText
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary translator timed out after ${FAST_PRIMARY_TIMEOUT_MS}ms; trying fallback")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || AiProofreadEngine.isCancellationThrowable(t)) {
                throw CancellationException("Translation cancelled", t)
            }
            Log.w(TAG, "Primary translator failed; trying fallback", t)
        }

        return try {
            withTimeout(FALLBACK_TIMEOUT_MS) {
                streamModelText(fallbackNeuralTranslator, prompt)
            }.takeIf { it.isNotBlank() }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Fallback translator timed out after ${FALLBACK_TIMEOUT_MS}ms")
            null
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive || AiProofreadEngine.isCancellationThrowable(t)) {
                throw CancellationException("Fallback translation cancelled", t)
            }
            Log.w(TAG, "Fallback translator failed", t)
            null
        }
    }

    private suspend fun streamModelText(model: GenerativeModel, prompt: String): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    fun release() {
        clearCache()
    }

    companion object {
        private const val TAG = "TranslatorEngine"
        private const val FAST_PRIMARY_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val FLAGSHIP_FALLBACK_MODEL_NAME = "gemini-4-hydrogen"
        private const val FAST_PRIMARY_TIMEOUT_MS = 6_500L
        private const val FALLBACK_TIMEOUT_MS = 9_000L

        internal fun sanitizeNeuralOutput(raw: String): String? {
            var cleaned = raw.trim()
            if (cleaned.startsWith("```")) {
                cleaned = cleaned
                    .removePrefix("```")
                    .substringAfter('\n', cleaned)
                    .removeSuffix("```")
                    .trim()
            }
            cleaned = cleaned
                .removePrefix("Translation:")
                .removePrefix("translation:")
                .removePrefix("الترجمة:")
                .trim()
                .trim('"', '«', '»', '\u201C', '\u201D')
                .trim()
            return cleaned.takeIf { it.isNotBlank() }
        }

        /**
         * Detects if [text] is strictly written in the opposite script to [requested]
         * (e.g. purely English text when AR_TO_EN is active, or purely Arabic when EN_TO_AR is active),
         * so full-text / word translation never stalls returning unchanged text.
         */
        fun resolveEffectiveDirection(
            text: String,
            requested: TranslationDirection
        ): TranslationDirection {
            val hasArabic = text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }
            val hasLatin = text.any { it in 'A'..'Z' || it in 'a'..'z' }
            return when {
                requested == TranslationDirection.AR_TO_EN && !hasArabic && hasLatin -> TranslationDirection.EN_TO_AR
                requested == TranslationDirection.EN_TO_AR && hasArabic && !hasLatin -> TranslationDirection.AR_TO_EN
                else -> requested
            }
        }
    }
}

object OfflineBilingualDictionary {
    private val diacriticsRegex = Regex("[\u064B-\u065F\u0670]")

    private val arToEnPhrases = mapOf(
        "السلام عليكم" to "Peace be upon you",
        "وعليكم السلام" to "And upon you be peace",
        "صباح الخير" to "Good morning",
        "صباح النور" to "Good morning",
        "مساء الخير" to "Good evening",
        "مساء النور" to "Good evening",
        "تصبح على خير" to "Good night",
        "كيف حالك" to "How are you?",
        "شلونك" to "How are you?",
        "شلونكم" to "How are you all?",
        "شخبارك" to "How are you doing?",
        "الحمد لله" to "Thank God",
        "شكراً جزيلاً" to "Thank you very much",
        "شكرا جزيلا" to "Thank you very much",
        "شكراً" to "Thank you",
        "شكرا" to "Thank you",
        "ممنون" to "Thank you",
        "عفواً" to "You're welcome",
        "عفوا" to "You're welcome",
        "من فضلك" to "Please",
        "لو سمحت" to "Excuse me",
        "آسف" to "Sorry",
        "اسف" to "Sorry",
        "أهلاً وسهلاً" to "Welcome",
        "اهلا وسهلا" to "Welcome",
        "اهلا" to "Hello",
        "أهلاً" to "Hello",
        "هلو" to "Hello",
        "مرحبا" to "Hello",
        "مرحباً" to "Hello",
        "مع السلامة" to "Goodbye",
        "في أمان الله" to "Goodbye",
        "إن شاء الله" to "God willing",
        "ان شاء الله" to "God willing",
        "ما شاء الله" to "MashaAllah",
        "الله يوفقك" to "May God bless you",
        "الله يحفظك" to "May God protect you",
        "تفضل" to "Here you go",
        "تدلل" to "You're very welcome",
        "على راسي" to "With pleasure",
        "عاشو" to "Well done",
        "شكو ماكو" to "What's up?",
        "كل عام وانت بخير" to "Happy holiday",
        "رمضان كريم" to "Ramadan Kareem",
        "عيد مبارك" to "Eid Mubarak",
        "أحبك" to "I love you",
        "احبك" to "I love you",
        "أنا بخير" to "I am fine",
        "انا بخير" to "I am fine",
        "أراك لاحقاً" to "See you later",
        "اراك لاحقا" to "See you later",
        "لا بأس" to "No problem",
        "ما في مشكلة" to "No problem",
        "ماكو مشكلة" to "No problem",
        "تعبان شوية" to "a little tired",
        "في الطريق" to "on the way",
        "بالطريق" to "on the way",
        "في البيت" to "at home",
        "في العمل" to "at work",
        "بالشغل" to "at work",
        "من أين أنت" to "Where are you from?",
        "ما اسمك" to "What is your name?",
        "اسمي" to "My name is",
        "أهلاً بك" to "Welcome",
        "سعيد بلقائك" to "Nice to meet you",
        "بالتوفيق" to "Good luck",
        "ما الأخبار" to "What is the news?",
        "ما الأمر" to "What is the matter?",
        "أين أنت" to "Where are you?",
        "أين أنتِ" to "Where are you?",
        "ما بك" to "What is wrong with you?",
        "ما أخبارك" to "How are you doing?",
        "ماذا تفعل" to "What are you doing?",
        "لا أعرف" to "I don't know",
        "لا أعلم" to "I don't know",
        "أرسل لي" to "Send me",
        "أرسلت لك" to "I sent you",
        "اتصل بي" to "Call me",
        "أتصل بك" to "I will call you",
        "أشتاق إليك" to "I miss you",
        "بكل سرور" to "With pleasure",
        "على الرحب" to "You're welcome",
        "شكراً لك" to "Thank you",
        "جيد جداً" to "Very good",
        "ما زلت" to "I am still",
        "قلت لي" to "You told me",
        "قلت لك" to "I told you",
        "يا صديقي" to "My friend",
        "كيف حالكم" to "How are you all?",
        "لا يوجد" to "There is no"
    )

    private val arToEnWords = mapOf(
        "نعم" to "yes",
        "اي" to "yes",
        "إي" to "yes",
        "لا" to "no",
        "ماكو" to "there is no",
        "أكو" to "there is",
        "اكو" to "there is",
        "يوجد" to "there is",
        "هسه" to "now",
        "الآن" to "now",
        "الان" to "now",
        "اليوم" to "today",
        "باجر" to "tomorrow",
        "غداً" to "tomorrow",
        "غدا" to "tomorrow",
        "أمس" to "yesterday",
        "امس" to "yesterday",
        "البارحة" to "yesterday",
        "صباح" to "morning",
        "مساء" to "evening",
        "ليل" to "night",
        "نهار" to "day",
        "بيت" to "house",
        "منزل" to "home",
        "غرفة" to "room",
        "باب" to "door",
        "شارع" to "street",
        "مدينة" to "city",
        "بلد" to "country",
        "عمل" to "work",
        "شغل" to "work",
        "مشروع" to "project",
        "اجتماع" to "meeting",
        "مدرسة" to "school",
        "جامعة" to "university",
        "مستشفى" to "hospital",
        "مطار" to "airport",
        "مطعم" to "restaurant",
        "سوق" to "market",
        "ماء" to "water",
        "مي" to "water",
        "طعام" to "food",
        "أكل" to "food",
        "اكل" to "food",
        "خبز" to "bread",
        "شاي" to "tea",
        "جاي" to "tea",
        "قهوة" to "coffee",
        "حليب" to "milk",
        "عصير" to "juice",
        "صديق" to "friend",
        "صديقي" to "my friend",
        "عائلة" to "family",
        "أخي" to "my brother",
        "اخي" to "my brother",
        "خوي" to "my brother",
        "أختي" to "my sister",
        "اختي" to "my sister",
        "أمي" to "my mother",
        "امي" to "my mother",
        "أبي" to "my father",
        "ابي" to "my father",
        "أخ" to "brother",
        "أخت" to "sister",
        "ولد" to "boy",
        "بنت" to "girl",
        "شخص" to "person",
        "ناس" to "people",
        "سيارة" to "car",
        "طائرة" to "plane",
        "هاتف" to "phone",
        "موبايل" to "mobile",
        "حاسوب" to "computer",
        "كمبيوتر" to "computer",
        "برنامج" to "app",
        "تطبيق" to "application",
        "إنترنت" to "internet",
        "انترنت" to "internet",
        "شبكة" to "network",
        "رسالة" to "message",
        "صورة" to "photo",
        "فيديو" to "video",
        "صوت" to "sound",
        "ملف" to "file",
        "كتاب" to "book",
        "قلم" to "pen",
        "ورقة" to "paper",
        "كلمة" to "word",
        "جملة" to "sentence",
        "لغة" to "language",
        "عربي" to "Arabic",
        "إنجليزي" to "English",
        "انجليزي" to "English",
        "وقت" to "time",
        "ساعة" to "hour",
        "دقيقة" to "minute",
        "ثانية" to "second",
        "أسبوع" to "week",
        "اسبوع" to "week",
        "شهر" to "month",
        "سنة" to "year",
        "جميل" to "beautiful",
        "حلو" to "nice",
        "رائع" to "great",
        "زين" to "good",
        "جيد" to "good",
        "ممتاز" to "excellent",
        "تمام" to "okay",
        "حسنا" to "okay",
        "حسناً" to "okay",
        "خوش" to "good",
        "سيء" to "bad",
        "كبير" to "big",
        "صغير" to "small",
        "طويل" to "long",
        "قصير" to "short",
        "كثير" to "many",
        "قليل" to "little",
        "جديد" to "new",
        "قديم" to "old",
        "سريع" to "fast",
        "بطيء" to "slow",
        "سهل" to "easy",
        "صعب" to "hard",
        "مهم" to "important",
        "ممكن" to "possible",
        "أكيد" to "sure",
        "اكيد" to "sure",
        "صحيح" to "correct",
        "خطأ" to "wrong",
        "خطا" to "wrong",
        "سعيد" to "happy",
        "فرحان" to "happy",
        "حزين" to "sad",
        "تعبان" to "tired",
        "مشغول" to "busy",
        "جاهز" to "ready",
        "أين" to "where",
        "وين" to "where",
        "متى" to "when",
        "شوكت" to "when",
        "لماذا" to "why",
        "ليش" to "why",
        "كيف" to "how",
        "شلون" to "how",
        "ماذا" to "what",
        "شنو" to "what",
        "من" to "from",
        "منو" to "who",
        "كم" to "how much",
        "شكد" to "how much",
        "هنا" to "here",
        "هناك" to "there",
        "إلى" to "to",
        "الى" to "to",
        "في" to "in",
        "على" to "on",
        "مع" to "with",
        "عن" to "about",
        "بعد" to "after",
        "قبل" to "before",
        "و" to "and",
        "أو" to "or",
        "او" to "or",
        "لكن" to "but",
        "لأن" to "because",
        "لان" to "because",
        "بغداد" to "Baghdad",
        "العراق" to "Iraq",
        "أنا" to "I",
        "انا" to "I",
        "أنت" to "you",
        "انت" to "you",
        "هو" to "he",
        "هي" to "she",
        "نحن" to "we",
        "هم" to "they",
        "هذا" to "this",
        "هذه" to "this",
        "ذلك" to "that",
        "أريد" to "I want",
        "اريد" to "I want",
        "أحتاج" to "I need",
        "احتاج" to "I need",
        "أحب" to "I love",
        "احب" to "I love",
        "أعرف" to "I know",
        "اعرف" to "I know",
        "أفهم" to "I understand",
        "افهم" to "I understand",
        "أكتب" to "write",
        "اكتب" to "write",
        "أقرأ" to "read",
        "اقرا" to "read",
        "أرسل" to "send",
        "ارسل" to "send",
        "اتصل" to "call",
        "ساعدني" to "help me",
        "مساعدة" to "help",
        "تعال" to "come",
        "روح" to "go",
        "اذهب" to "go",
        "انتظر" to "wait",
        "لحظة" to "a moment",
        "اسم" to "name",
        "رقم" to "number",
        "مال" to "money",
        "سعر" to "price",
        "شمس" to "sun",
        "قمر" to "moon",
        "حب" to "love",
        "سلام" to "peace",
        "خير" to "good",
        "حياة" to "life",
        "أذهب" to "I go",
        "اروح" to "I go",
        "نذهب" to "we go",
        "نروح" to "we go",
        "تذهب" to "you go",
        "تروح" to "you go",
        "آتي" to "I come",
        "اجي" to "I come",
        "يأتي" to "comes",
        "نأتي" to "we come",
        "أراك" to "I see you",
        "اشوفك" to "I see you",
        "تساعدني" to "help me",
        "متعب" to "tired",
        "منزعج" to "upset",
        "أرز" to "rice",
        "مرق" to "stew",
        "انظر" to "look",
        "أرني" to "show me",
        "قل" to "say",
        "أخبرني" to "tell me",
        "إذن" to "so",
        "أيضاً" to "also",
        "جالس" to "sitting",
        "كان" to "was",
        "قلبي" to "my heart",
        "قلب" to "heart",
        "لاحقاً" to "later",
        "هيا" to "let's go",
        "حقاً" to "really",
        "يكفي" to "enough",
        "قليلاً" to "a little",
        "كثيراً" to "a lot",
        "جداً" to "very",
        "هكذا" to "like this",
        "ليس" to "not",
        "انتبه" to "be careful",
        "أحسنت" to "well done",
        "ممتن" to "grateful",
        "مسكين" to "poor",
        "معاً" to "together",
        "ملل" to "boredom",
        "فعلت" to "did",
        "انتهى" to "finished",
        "انتهيت" to "I finished",
        "أعلم" to "I know",
        "مَن" to "who",
        "عزيزي" to "my dear",
        "طبيعي" to "normal",
        "عند" to "at",
        "عندك" to "with you",
        "عندي" to "I have",
        "بخير" to "fine",
        "أمر" to "matter",
        "جميل جداً" to "very beautiful"
    )

    private val enToArPhrases = mapOf(
        "hello" to "مرحباً",
        "hi" to "أهلاً",
        "good morning" to "صباح الخير",
        "good evening" to "مساء الخير",
        "good night" to "تصبح على خير",
        "how are you" to "كيف حالك",
        "how are you doing" to "كيف حالك",
        "i am fine" to "أنا بخير",
        "i'm fine" to "أنا بخير",
        "i am good" to "أنا بخير",
        "thank you very much" to "شكراً جزيلاً",
        "thank you" to "شكراً لك",
        "thanks" to "شكراً",
        "you're welcome" to "عفواً",
        "you are welcome" to "عفواً",
        "please" to "من فضلك",
        "sorry" to "آسف",
        "i am sorry" to "أنا آسف",
        "excuse me" to "لو سمحت",
        "goodbye" to "مع السلامة",
        "bye" to "وداعاً",
        "see you later" to "أراك لاحقاً",
        "see you" to "أراك لاحقاً",
        "nice to meet you" to "سعيد بلقائك",
        "i love you" to "أحبك",
        "what's up" to "شكو ماكو",
        "whats up" to "شكو ماكو",
        "no problem" to "لا مشكلة",
        "good luck" to "بالتوفيق",
        "god willing" to "إن شاء الله",
        "on my way" to "في الطريق",
        "on the way" to "في الطريق",
        "at home" to "في البيت",
        "at work" to "في العمل",
        "i want" to "أريد",
        "i need" to "أحتاج",
        "i know" to "أعرف",
        "i don't know" to "لا أعرف",
        "i understand" to "أفهم",
        "help me" to "ساعدني",
        "what is your name" to "ما اسمك",
        "my name is" to "اسمي",
        "where are you" to "أين أنت",
        "call me" to "اتصل بي",
        "send me" to "أرسل لي",
        "there is" to "يوجد",
        "how much" to "كم السعر"
    )

    private val enToArWords = mapOf(
        "yes" to "نعم",
        "no" to "لا",
        "ok" to "تمام",
        "okay" to "حسناً",
        "and" to "و",
        "or" to "أو",
        "but" to "لكن",
        "because" to "لأن",
        "in" to "في",
        "on" to "على",
        "at" to "عند",
        "to" to "إلى",
        "from" to "من",
        "with" to "مع",
        "about" to "عن",
        "for" to "لـ",
        "of" to "من",
        "the" to "",
        "a" to "",
        "an" to "",
        "is" to "هو",
        "are" to "هم",
        "am" to "أكون",
        "i" to "أنا",
        "you" to "أنت",
        "he" to "هو",
        "she" to "هي",
        "we" to "نحن",
        "they" to "هم",
        "this" to "هذا",
        "that" to "ذلك",
        "here" to "هنا",
        "there" to "هناك",
        "good" to "جيد",
        "great" to "رائع",
        "nice" to "جميل",
        "beautiful" to "جميل",
        "excellent" to "ممتاز",
        "bad" to "سيء",
        "big" to "كبير",
        "small" to "صغير",
        "new" to "جديد",
        "old" to "قديم",
        "fast" to "سريع",
        "slow" to "بطيء",
        "easy" to "سهل",
        "hard" to "صعب",
        "important" to "مهم",
        "possible" to "ممكن",
        "sure" to "أكيد",
        "ready" to "جاهز",
        "busy" to "مشغول",
        "tired" to "تعبان",
        "today" to "اليوم",
        "tomorrow" to "غداً",
        "yesterday" to "أمس",
        "now" to "الآن",
        "time" to "وقت",
        "hour" to "ساعة",
        "minute" to "دقيقة",
        "week" to "أسبوع",
        "month" to "شهر",
        "year" to "سنة",
        "work" to "عمل",
        "home" to "بيت",
        "house" to "منزل",
        "room" to "غرفة",
        "door" to "باب",
        "street" to "شارع",
        "city" to "مدينة",
        "country" to "بلد",
        "project" to "مشروع",
        "meeting" to "اجتماع",
        "friend" to "صديق",
        "family" to "عائلة",
        "brother" to "أخ",
        "sister" to "أخت",
        "mother" to "أم",
        "father" to "أب",
        "water" to "ماء",
        "food" to "طعام",
        "bread" to "خبز",
        "tea" to "شاي",
        "coffee" to "قهوة",
        "milk" to "حليب",
        "juice" to "عصير",
        "car" to "سيارة",
        "phone" to "هاتف",
        "mobile" to "موبايل",
        "computer" to "حاسوب",
        "app" to "تطبيق",
        "internet" to "إنترنت",
        "message" to "رسالة",
        "photo" to "صورة",
        "video" to "فيديو",
        "sound" to "صوت",
        "file" to "ملف",
        "word" to "كلمة",
        "sentence" to "جملة",
        "language" to "لغة",
        "arabic" to "العربية",
        "english" to "الإنجليزية",
        "school" to "مدرسة",
        "university" to "جامعة",
        "hospital" to "مستشفى",
        "airport" to "مطار",
        "restaurant" to "مطعم",
        "market" to "سوق",
        "where" to "أين",
        "when" to "متى",
        "why" to "لماذا",
        "how" to "كيف",
        "what" to "ماذا",
        "who" to "من",
        "iraq" to "العراق",
        "baghdad" to "بغداد",
        "love" to "حب",
        "peace" to "سلام",
        "welcome" to "أهلاً وسهلاً",
        "wait" to "انتظر",
        "come" to "تعال",
        "go" to "اذهب",
        "write" to "اكتب",
        "read" to "اقرأ",
        "send" to "أرسل",
        "call" to "اتصل",
        "want" to "أريد",
        "need" to "أحتاج",
        "know" to "أعرف",
        "understand" to "أفهم",
        "book" to "كتاب",
        "pen" to "قلم",
        "paper" to "ورقة",
        "sun" to "شمس",
        "moon" to "قمر",
        "night" to "ليل",
        "day" to "يوم",
        "morning" to "صباح",
        "evening" to "مساء",
        "happy" to "سعيد",
        "sad" to "حزين",
        "name" to "اسم",
        "number" to "رقم",
        "money" to "مال",
        "price" to "سعر",
        "help" to "مساعدة",
        "life" to "حياة"
    )

    private fun normalizeArabicToken(token: String): String {
        return token.replace(diacriticsRegex, "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .trim()
    }

    private val mergedArToEnPhrases: Map<String, String> by lazy {
        HashMap<String, String>(ExtendedBilingualLexicon.arToEnPhrases.size + arToEnPhrases.size + 32).apply {
            putAll(ExtendedBilingualLexicon.arToEnPhrases)
            putAll(arToEnPhrases)
        }
    }

    private val normalizedArToEnPhrases: Map<String, String> by lazy {
        HashMap<String, String>(mergedArToEnPhrases.size + 32).apply {
            ExtendedBilingualLexicon.arToEnPhrases.forEach { (k, v) ->
                put(normalizeArabicToken(k), v)
            }
            arToEnPhrases.forEach { (k, v) ->
                put(normalizeArabicToken(k), v)
            }
        }
    }

    private val mergedEnToArPhrases: Map<String, String> by lazy {
        HashMap<String, String>(ExtendedBilingualLexicon.enToArPhrases.size + enToArPhrases.size + 32).apply {
            putAll(ExtendedBilingualLexicon.enToArPhrases)
            putAll(enToArPhrases)
        }
    }

    private val mergedArToEnWords: Map<String, String> by lazy {
        HashMap<String, String>(ExtendedBilingualLexicon.arToEnWords.size + arToEnWords.size + 64).apply {
            putAll(ExtendedBilingualLexicon.arToEnWords)
            putAll(arToEnWords)
        }
    }

    private val normalizedArToEnWords: Map<String, String> by lazy {
        HashMap<String, String>(mergedArToEnWords.size + 64).apply {
            ExtendedBilingualLexicon.arToEnWords.forEach { (k, v) ->
                put(normalizeArabicToken(k), v)
            }
            arToEnWords.forEach { (k, v) ->
                put(normalizeArabicToken(k), v)
            }
        }
    }

    private val mergedEnToArWords: Map<String, String> by lazy {
        HashMap<String, String>(ExtendedBilingualLexicon.enToArWords.size + enToArWords.size + 64).apply {
            putAll(ExtendedBilingualLexicon.enToArWords)
            putAll(enToArWords)
        }
    }

    fun warmUp() {
        mergedArToEnPhrases.size
        normalizedArToEnPhrases.size
        mergedEnToArPhrases.size
        mergedArToEnWords.size
        normalizedArToEnWords.size
        mergedEnToArWords.size
        DialectMsaBridge.warmUp()
    }

    private fun lookupArBase(base: String): String? {
        mergedArToEnWords[base]?.let { return it }
        normalizedArToEnWords[normalizeArabicToken(base)]?.let { return it }
        DialectSynonymCatalog.translateArabicToEnglish(base)?.let { return it }
        return null
    }

    private fun lookupArWord(token: String): String? {
        mergedArToEnWords[token]?.let { return it }
        mergedArToEnPhrases[token]?.let { return it }

        val noTashkeel = token.replace(diacriticsRegex, "")
        mergedArToEnWords[noTashkeel]?.let { return it }
        mergedArToEnPhrases[noTashkeel]?.let { return it }

        DialectSynonymCatalog.translateArabicToEnglish(token)?.let { return it }

        val normalized = normalizeArabicToken(noTashkeel)
        normalizedArToEnWords[normalized]?.let { return it }
        normalizedArToEnPhrases[normalized]?.let { return it }

        // Handle common Arabic prefixes: لل، بال، وال، كال، ال، و، ب، ل، س
        if (noTashkeel.startsWith("لل") && noTashkeel.length > 4) {
            lookupArBase(noTashkeel.substring(2))?.let { return "to the $it" }
        }
        if (noTashkeel.startsWith("بال") && noTashkeel.length > 4) {
            lookupArBase(noTashkeel.substring(3))?.let { return "at the $it" }
        }
        if (noTashkeel.startsWith("وال") && noTashkeel.length > 4) {
            lookupArBase(noTashkeel.substring(3))?.let { return "and the $it" }
        }
        if (noTashkeel.startsWith("كال") && noTashkeel.length > 4) {
            lookupArBase(noTashkeel.substring(3))?.let { return "like the $it" }
        }
        if (noTashkeel.startsWith("ال") && noTashkeel.length > 3) {
            lookupArBase(noTashkeel.substring(2))?.let { return "the $it" }
        }
        if (noTashkeel.startsWith("و") && noTashkeel.length > 2) {
            lookupArBase(noTashkeel.substring(1))?.let { return "and $it" }
        }
        if (noTashkeel.startsWith("ب") && noTashkeel.length > 3) {
            lookupArBase(noTashkeel.substring(1))?.let { return "with $it" }
        }
        if (noTashkeel.startsWith("ل") && noTashkeel.length > 3) {
            lookupArBase(noTashkeel.substring(1))?.let { return "for $it" }
        }
        if (noTashkeel.startsWith("س") && noTashkeel.length > 4) {
            lookupArBase(noTashkeel.substring(1))?.let {
                return if (it.startsWith("I ")) "I will ${it.removePrefix("I ")}" else "will $it"
            }
        }

        // Handle Arabic possessive/object suffixes (ـي، ـك، ـه، ـها، ـنا، ـكم، ـهم)
        if (noTashkeel.length >= 4) {
            val suffixRules = listOf(
                "هم" to "their",
                "كم" to "your",
                "نا" to "our",
                "ها" to "her",
                "ي" to "my",
                "ك" to "your",
                "ه" to "his"
            )
            for ((suffix, possessive) in suffixRules) {
                if (noTashkeel.endsWith(suffix) && noTashkeel.length - suffix.length >= 2) {
                    val stem = noTashkeel.dropLast(suffix.length)
                    val taaStem = if (stem.endsWith("ت")) stem.dropLast(1) + "ة" else stem
                    val hit = lookupArBase(stem) ?: lookupArBase(taaStem)
                    if (hit != null && !hit.contains(' ')) {
                        return "$possessive $hit"
                    }
                }
            }
        }

        return null
    }

    private fun lookupEnWord(lowerToken: String): String? {
        mergedEnToArWords[lowerToken]?.let { return it }
        DialectSynonymCatalog.findEnglishConcepts(lowerToken).firstOrNull()?.msa?.firstOrNull()?.let { return it }

        if (lowerToken.endsWith("ies") && lowerToken.length > 4) {
            val singular = lowerToken.dropLast(3) + "y"
            mergedEnToArWords[singular]?.let { return it }
        }
        if (lowerToken.endsWith("es") && lowerToken.length > 4) {
            val singular = lowerToken.dropLast(2)
            mergedEnToArWords[singular]?.let { return it }
        }
        if (lowerToken.endsWith("s") && lowerToken.length > 3) {
            val singular = lowerToken.dropLast(1)
            mergedEnToArWords[singular]?.let { return it }
            DialectSynonymCatalog.findEnglishConcepts(singular).firstOrNull()?.msa?.firstOrNull()?.let { return it }
        }
        if (lowerToken.endsWith("ied") && lowerToken.length > 4) {
            val stem = lowerToken.dropLast(3) + "y"
            mergedEnToArWords[stem]?.let { return it }
        }
        if (lowerToken.endsWith("ed") && lowerToken.length > 4) {
            val stem = lowerToken.dropLast(2)
            mergedEnToArWords[stem]?.let { return it }
            mergedEnToArWords[stem + "e"]?.let { return it }
        }
        if (lowerToken.endsWith("ing") && lowerToken.length > 5) {
            val stem = lowerToken.dropLast(3)
            mergedEnToArWords[stem]?.let { return it }
            mergedEnToArWords[stem + "e"]?.let { return it }
            if (stem.length >= 3 && stem.last() == stem[stem.length - 2]) {
                mergedEnToArWords[stem.dropLast(1)]?.let { return it }
            }
            DialectSynonymCatalog.findEnglishConcepts(stem).firstOrNull()?.msa?.firstOrNull()?.let { return it }
        }
        if (lowerToken.endsWith("ly") && lowerToken.length > 4) {
            val stem = lowerToken.dropLast(2)
            mergedEnToArWords[stem]?.let { return it }
        }
        return null
    }

    private val dialectTokensInDictionary = setOf(
        "هسه", "شلون", "شلونك", "شلونكم", "شخبارك", "ماكو", "اكو", "أكو", "باجر",
        "شوكت", "وين", "ليش", "شنو", "منو", "شكد", "خوش", "فرحان", "تعبان",
        "جاي", "مي", "شغل", "خوي", "اي", "إي", "هلو", "تدلل", "عاشو", "زين",
        "بالشغل", "بالطريق", "هواية", "شوية", "ماشي", "يله", "يلا", "كافي",
        "اكلك", "احجي", "صبلي", "انجب", "نخابرك", "اخابر", "ماريد",
        "اروح", "تروح", "نروح", "اجي", "اشوفك"
    )

    fun allArabicLexiconWords(): Set<String> {
        return (mergedArToEnWords.keys.filterNot { it in dialectTokensInDictionary } +
            DialectSynonymCatalog.allMsaSingleWords)
            .toSet()
    }

    fun allEnglishLexiconWords(): Set<String> {
        return mergedEnToArWords.keys.toSet()
    }

    fun isKnownPhraseOrWord(text: String, direction: TranslationDirection): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        return when (direction) {
            TranslationDirection.AR_TO_EN ->
                mergedArToEnPhrases.containsKey(clean) ||
                    normalizedArToEnPhrases.containsKey(normalizeArabicToken(clean)) ||
                    DialectSynonymCatalog.translateArabicToEnglish(clean) != null ||
                    lookupArWord(clean) != null
            TranslationDirection.EN_TO_AR -> {
                val lower = clean.lowercase()
                mergedEnToArPhrases.containsKey(lower) ||
                    DialectSynonymCatalog.findEnglishConcepts(lower).isNotEmpty() ||
                    lookupEnWord(lower) != null
            }
        }
    }

    fun translate(text: String, direction: TranslationDirection): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val repaired = DialectMsaBridge.repairGluedText(trimmed, direction)
        return repaired.split('\n').joinToString("\n") { line ->
            translateLine(line, direction)
        }
    }

    private fun lookupArPhrase(candidate: String): String? {
        mergedArToEnPhrases[candidate]?.let { return it }
        normalizedArToEnPhrases[normalizeArabicToken(candidate)]?.let { return it }
        DialectSynonymCatalog.translateArabicToEnglish(candidate)?.let { return it }
        return null
    }

    private fun translateLine(line: String, direction: TranslationDirection): String {
        val clean = line.trim()
        if (clean.isEmpty()) return ""

        when (direction) {
            TranslationDirection.AR_TO_EN -> {
                lookupArPhrase(clean)?.let { return it }

                // Check dialect-normalized MSA sentence for exact multi-word phrase hit
                val msaClean = DialectMsaBridge.toStandardArabic(clean)
                if (msaClean != clean) {
                    lookupArPhrase(msaClean)?.let { return it }
                }

                val tokens = clean.split(Regex("\\s+"))
                val out = mutableListOf<String>()
                var matchedAny = false
                var i = 0
                while (i < tokens.size) {
                    var matchedSpan = false
                    for (span in minOf(5, tokens.size - i) downTo 2) {
                        val candidate = tokens.subList(i, i + span).joinToString(" ")
                            .trim('،', '؟', '.', '!', ':', '"', '\'')
                        val phraseHit = lookupArPhrase(candidate)
                            ?: DialectMsaBridge.toStandardArabic(candidate)
                                .takeIf { it != candidate }
                                ?.let { lookupArPhrase(it) }
                        if (phraseHit != null) {
                            out.add(phraseHit)
                            matchedAny = true
                            i += span
                            matchedSpan = true
                            break
                        }
                    }
                    if (matchedSpan) continue

                    val rawToken = tokens[i]
                    val leadingPunct = rawToken.takeWhile { it in "(\"«" }
                    val trailingPunct = rawToken.takeLastWhile { it in "،؟.!:,;)\"»" }
                        .replace('،', ',')
                        .replace('؟', '?')
                    val core = rawToken.trim('،', '؟', '.', '!', ':', ';', '(', ')', '"', '«', '»')
                    val wordHit = if (core.isNotEmpty()) {
                        lookupArWord(core) ?: DialectMsaBridge.toStandardArabic(core)
                            .takeIf { it != core }
                            ?.let { bridged ->
                                lookupArPhrase(bridged) ?: bridged.split(' ')
                                    .mapNotNull { part -> lookupArWord(part) }
                                    .takeIf { it.isNotEmpty() }
                                    ?.joinToString(" ")
                            }
                    } else null
                    if (wordHit != null) {
                        matchedAny = true
                        out.add(leadingPunct + wordHit + trailingPunct)
                    } else {
                        out.add(rawToken)
                    }
                    i++
                }
                return if (matchedAny) out.filter { it.isNotEmpty() }.joinToString(" ") else clean
            }

            TranslationDirection.EN_TO_AR -> {
                val lowerLine = clean.lowercase().trimEnd('?', '!', '.')
                mergedEnToArPhrases[lowerLine]?.let { return it }
                DialectSynonymCatalog.findEnglishConcepts(lowerLine).firstOrNull()?.msa?.firstOrNull()?.let { return it }
                val tokens = clean.split(Regex("\\s+"))
                val out = mutableListOf<String>()
                var matchedAny = false
                var i = 0
                while (i < tokens.size) {
                    var matchedSpan = false
                    for (span in minOf(5, tokens.size - i) downTo 2) {
                        val candidate = tokens.subList(i, i + span).joinToString(" ")
                            .lowercase()
                            .trim(',', '?', '.', '!', ':', ';', '"', '\'')
                        val phraseHit = mergedEnToArPhrases[candidate]
                            ?: DialectSynonymCatalog.findEnglishConcepts(candidate).firstOrNull()?.msa?.firstOrNull()
                        if (phraseHit != null) {
                            out.add(phraseHit)
                            matchedAny = true
                            i += span
                            matchedSpan = true
                            break
                        }
                    }
                    if (matchedSpan) continue

                    val rawToken = tokens[i]
                    val leadingPunct = rawToken.takeWhile { it in "(\"" }
                    val trailingPunct = rawToken.takeLastWhile { it in ",?.!:;)\"" }
                        .replace(',', '،')
                        .replace('?', '؟')
                    val core = rawToken.trim(',', '?', '.', '!', ':', ';', '(', ')', '"').lowercase()
                    val wordHit = if (core.isNotEmpty()) lookupEnWord(core) else null
                    if (wordHit != null) {
                        matchedAny = true
                        if (wordHit.isNotEmpty()) {
                            out.add(leadingPunct + wordHit + trailingPunct)
                        }
                    } else {
                        out.add(rawToken)
                    }
                    i++
                }
                return if (matchedAny) out.filter { it.isNotEmpty() }.joinToString(" ") else clean
            }
        }
    }
}

data class WrittenWordTarget(
    val word: String,
    val deleteLengthBeforeCursor: Int,
    val trailingSpace: String,
    val fromComposing: Boolean
)

object TranslationTextHelper {
    fun extractWrittenWord(composing: String, beforeCursor: String): WrittenWordTarget? {
        if (composing.isNotBlank()) {
            return WrittenWordTarget(
                word = composing.trim(),
                deleteLengthBeforeCursor = composing.length,
                trailingSpace = "",
                fromComposing = true
            )
        }
        val currentLine = beforeCursor.substringAfterLast('\n')
        if (currentLine.isBlank()) return null

        val trimmedEnd = currentLine.trimEnd()
        val trailingCount = currentLine.length - trimmedEnd.length
        val trailingSpace = if (trailingCount > 0) currentLine.substring(trimmedEnd.length) else ""
        val lastWord = trimmedEnd.substringAfterLast(' ')
            .trimStart('،', '؛', '.', '!', '؟', '?', ',', ':', '"', '\'', '(', '«')
        if (lastWord.isBlank()) return null

        val idx = trimmedEnd.lastIndexOf(lastWord)
        val deleteCount = (trimmedEnd.length - idx) + trailingCount
        return WrittenWordTarget(
            word = lastWord,
            deleteLengthBeforeCursor = deleteCount,
            trailingSpace = trailingSpace,
            fromComposing = false
        )
    }
}
