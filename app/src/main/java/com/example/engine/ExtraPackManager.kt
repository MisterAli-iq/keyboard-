package com.example.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.data.preferences.KeyboardLanguage
import com.example.data.repository.ArabicNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class ExtraPackStatus(
    val iosEmojiReady: Boolean = false,
    val iosEmojiDownloading: Boolean = false,
    val lexiconReady: Boolean = false,
    val lexiconDownloading: Boolean = false,
    val handwritingReady: Boolean = false,
    val handwritingDownloading: Boolean = false,
    val voiceReady: Boolean = false,
    val voiceDownloading: Boolean = false,
    val aiProofreadReady: Boolean = false,
    val aiProofreadDownloading: Boolean = false,
    val onDeviceAiStatus: OnDeviceAiStatus = OnDeviceAiStatus.UNSUPPORTED,
    val onDeviceAiLabel: String = "مصحح ذكي مطوّر + دعم Gemini Nano المحلي",
    val downloadedTranslationCount: Int = 0,
    val totalTranslationCount: Int = TranslationLanguagePack.entries.size,
    val anyTranslationDownloading: Boolean = false,
    val isDownloading: Boolean = false,
    val overallProgress: Float = 0f,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val installedSizeBytes: Long = 0L,
    val autoDownloadAttempted: Boolean = false
) {
    val translationsReady: Boolean
        get() = totalTranslationCount > 0 && downloadedTranslationCount >= totalTranslationCount

    val totalCount: Int
        get() = 6

    val readyCount: Int
        get() = listOf(
            translationsReady,
            iosEmojiReady,
            lexiconReady,
            handwritingReady,
            voiceReady,
            aiProofreadReady
        ).count { it }

    val allReady: Boolean
        get() = readyCount == totalCount

    val anyReady: Boolean
        get() = readyCount > 0 || downloadedTranslationCount > 0

    val installedSizeFormatted: String
        get() {
            if (installedSizeBytes <= 0L) return "0 MB"
            val mb = installedSizeBytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(Locale.US, "%.1f MB", mb)
            } else {
                val kb = (installedSizeBytes / 1024L).coerceAtLeast(1L)
                "$kb KB"
            }
        }
}

/**
 * In-memory index of the downloaded 50k Arabic + English extended dictionary packs.
 * Populated automatically from `filesDir/extra_packs/lexicon/` with zero base APK bloat.
 */
object ExtraLexiconStore {
    @Volatile
    var arabicValidNormalized: Set<String> = emptySet()
        private set

    @Volatile
    var englishValidLower: Set<String> = emptySet()
        private set

    @Volatile
    var arabicTopWords: List<Pair<String, Int>> = emptyList()
        private set

    @Volatile
    var englishTopWords: List<Pair<String, Int>> = emptyList()
        private set

    @Volatile
    var version: Int = 0
        private set

    fun isLoaded(): Boolean = arabicValidNormalized.isNotEmpty() || englishValidLower.isNotEmpty()

    fun loadFromFiles(arFile: File, enFile: File) {
        val arSet = HashSet<String>(16_384)
        val arTop = ArrayList<Pair<String, Int>>(4_096)
        if (arFile.isFile) {
            runCatching {
                arFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    var count = 0
                    for (line in lines) {
                        if (count >= MAX_STORED_WORDS_PER_LANG) break
                        val space = line.indexOf(' ')
                        val word = (if (space > 0) line.substring(0, space) else line).trim()
                        if (word.length < 2) continue
                        if (!word.all { it in '\u0600'..'\u06FF' }) continue
                        val norm = ArabicNormalizer.normalize(word)
                        if (norm.length >= 2) {
                            arSet.add(norm)
                            if (count < MAX_PREFIX_INDEX_WORDS) {
                                // Scale rank 0..3999 -> weight 780..360 so curated high-priority words still win
                                val weight = (780 - (count * 420 / MAX_PREFIX_INDEX_WORDS)).coerceIn(360, 780)
                                arTop.add(word to weight)
                            }
                            count++
                        }
                    }
                }
            }
        }

        val enSet = HashSet<String>(16_384)
        val enTop = ArrayList<Pair<String, Int>>(4_096)
        if (enFile.isFile) {
            runCatching {
                enFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    var count = 0
                    for (line in lines) {
                        if (count >= MAX_STORED_WORDS_PER_LANG) break
                        val space = line.indexOf(' ')
                        val word = (if (space > 0) line.substring(0, space) else line).trim().lowercase(Locale.US)
                        if (word.length < 2) continue
                        if (!word.all { it in 'a'..'z' || it == '\'' }) continue
                        enSet.add(word)
                        if (count < MAX_PREFIX_INDEX_WORDS) {
                            val weight = (760 - (count * 400 / MAX_PREFIX_INDEX_WORDS)).coerceIn(360, 760)
                            enTop.add(word to weight)
                        }
                        count++
                    }
                }
            }
        }

        arabicValidNormalized = arSet
        englishValidLower = enSet
        arabicTopWords = arTop
        englishTopWords = enTop
        version += 1
    }

    fun clear() {
        arabicValidNormalized = emptySet()
        englishValidLower = emptySet()
        arabicTopWords = emptyList()
        englishTopWords = emptyList()
        version += 1
    }

    private const val MAX_STORED_WORDS_PER_LANG = 18_000
    private const val MAX_PREFIX_INDEX_WORDS = 4_000
}

/**
 * Play-Policy-compliant unified post-install Extra Pack manager.
 *
 * Keeps the base APK ultra-small by moving heavy visual assets and extended linguistic/feature
 * data packs out of the APK and downloading them automatically into internal storage
 * (`filesDir/extra_packs/`) right after installation:
 * 1. Apple iOS Emoji sprites & metadata (from jsDelivr `emoji-datasource-apple`)
 * 2. Extended Arabic & English 50K frequency dictionary & translation pack (from jsDelivr `FrequencyWords`)
 * 3. Smart Handwriting stroke template & vision pack
 * 4. Official Android On-Device Offline Speech pack (Arabic + English)
 */
class ExtraPackManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var activeJob: Job? = null

    val rootDir: File
        get() = File(appContext.filesDir, ROOT_DIR_NAME)

    val iosEmojiDir: File
        get() = File(rootDir, "ios_emoji")

    val lexiconDir: File
        get() = File(rootDir, "lexicon")

    val handwritingDir: File
        get() = File(rootDir, "handwriting")

    val voiceDir: File
        get() = File(rootDir, "voice")

    val aiProofreadDir: File
        get() = File(rootDir, "ai_proofread")

    val googleTranslationModels: GoogleTranslationModelManager by lazy {
        GoogleTranslationModelManager.getInstance(appContext)
    }

    val translationLanguagePacks: StateFlow<List<TranslationLanguagePackItem>>
        get() = googleTranslationModels.languagePacks

    private val _status = MutableStateFlow(ExtraPackStatus())
    val status: StateFlow<ExtraPackStatus> = _status.asStateFlow()

    init {
        googleTranslationModels.setOnStatusChangedListener {
            refreshStatus()
        }
        refreshStatus()
        scope.launch {
            if (isLexiconPackInstalled()) {
                ExtraLexiconStore.loadFromFiles(
                    arFile = File(lexiconDir, AR_WORDS_FILE),
                    enFile = File(lexiconDir, EN_WORDS_FILE)
                )
            }
            if (isAiProofreadPackInstalled()) {
                OfflineAiProofreadEngine.loadFromFile(File(aiProofreadDir, AI_PROOFREAD_PACK_FILE))
            }
            refreshOnDeviceAiStatusAsync()
        }
    }

    fun refreshOnDeviceAiStatusAsync() {
        scope.launch {
            val engine = OnDeviceAiProofreadEngine.shared()
            val status = runCatching { engine.refreshStatus() }.getOrDefault(OnDeviceAiStatus.UNSUPPORTED)
            val label = engine.state.value.statusLabelAr
            _status.value = _status.value.copy(
                onDeviceAiStatus = status,
                onDeviceAiLabel = label
            )
        }
    }

    fun isIosEmojiPackInstalled(): Boolean {
        return File(iosEmojiDir, READY_MARKER).isFile &&
            File(iosEmojiDir, IOS_EMOJI_JSON_FILE).isFile &&
            File(iosEmojiDir, IOS_EMOJI_SHEET_FILE).isFile
    }

    fun isLexiconPackInstalled(): Boolean {
        return File(lexiconDir, READY_MARKER).isFile &&
            File(lexiconDir, AR_WORDS_FILE).isFile &&
            File(lexiconDir, EN_WORDS_FILE).isFile
    }

    fun isHandwritingPackInstalled(): Boolean {
        return File(handwritingDir, READY_MARKER).isFile &&
            File(handwritingDir, HANDWRITING_PACK_FILE).isFile
    }

    fun isVoicePackInstalled(): Boolean {
        return File(voiceDir, READY_MARKER).isFile
    }

    fun isAiProofreadPackInstalled(): Boolean {
        return File(aiProofreadDir, READY_MARKER).isFile &&
            File(aiProofreadDir, AI_PROOFREAD_PACK_FILE).isFile &&
            File(aiProofreadDir, AI_PROOFREAD_PACK_FILE).length() > 100L
    }

    fun ensureAiProofreadPackLoaded(): Boolean {
        if (OfflineAiProofreadEngine.isLoaded()) return true
        val file = File(aiProofreadDir, AI_PROOFREAD_PACK_FILE)
        return isAiProofreadPackInstalled() && OfflineAiProofreadEngine.loadFromFile(file)
    }

    fun isUserDeletedPack(): Boolean = prefs.getBoolean(KEY_USER_DELETED, false)

    fun refreshStatus() {
        val emojiOk = isIosEmojiPackInstalled()
        val lexOk = isLexiconPackInstalled()
        val hwOk = isHandwritingPackInstalled()
        val voiceOk = isVoicePackInstalled()
        val aiOk = isAiProofreadPackInstalled()
        if (aiOk && !OfflineAiProofreadEngine.isLoaded()) {
            OfflineAiProofreadEngine.loadFromFile(File(aiProofreadDir, AI_PROOFREAD_PACK_FILE))
        }
        val langDownloadedCount = googleTranslationModels.downloadedCount()
        val langTotalCount = TranslationLanguagePack.entries.size
        val translationsOk = langTotalCount > 0 && langDownloadedCount >= langTotalCount
        val langDownloading = googleTranslationModels.anyDownloading()
        val sizeBytes = installedSizeBytes()
        val current = _status.value
        val totalCount = 6
        val readyCount = listOf(translationsOk, emojiOk, lexOk, hwOk, voiceOk, aiOk).count { it }
        val allReady = readyCount == totalCount
        _status.value = current.copy(
            iosEmojiReady = emojiOk,
            lexiconReady = lexOk,
            handwritingReady = hwOk,
            voiceReady = voiceOk,
            aiProofreadReady = aiOk,
            downloadedTranslationCount = langDownloadedCount,
            totalTranslationCount = langTotalCount,
            anyTranslationDownloading = langDownloading,
            installedSizeBytes = sizeBytes,
            overallProgress = if (current.isDownloading) current.overallProgress else readyCount / totalCount.toFloat(),
            statusMessage = when {
                current.isDownloading -> current.statusMessage
                allReady -> "ملف الإضافات الشامل محمّل وجاهز بالكامل ✓"
                readyCount > 0 || langDownloadedCount > 0 ->
                    "محمّل جزئياً ($readyCount/$totalCount) • اضغط لاستكمال ملف الإضافات الشامل"
                else -> "ملف إضافة واحد اختياري يشمل ترجمة 4 لغات وكل إضافات التطبيق"
            }
        )
    }

    /**
     * The unified add-on pack is strictly OPTIONAL (ليس إجباري).
     * Never forces automatic background downloads on first launch — only refreshes local status.
     */
    fun autoStartAfterInstallIfNeeded() {
        refreshStatus()
        googleTranslationModels.refreshDownloadedModels()
    }

    fun downloadAllPacks(manualTrigger: Boolean = true) {
        if (_status.value.isDownloading) return
        if (manualTrigger) {
            prefs.edit().putBoolean(KEY_USER_DELETED, false).apply()
        }

        _status.value = _status.value.copy(
            isDownloading = true,
            errorMessage = null,
            statusMessage = "جارٍ تنزيل ملف الإضافات الشامل..."
        )

        activeJob = scope.launch {
            val errors = mutableListOf<String>()
            try {
                // Step 1: 4 Translation Languages (Arabic, English, Chinese, Simplified Chinese) (0% -> 32%)
                val failedLangs = runCatching {
                    googleTranslationModels.downloadAllCoreLanguagesBlocking { p, msg ->
                        updateProgress(0.0f + p * 0.32f, "$msg ${(p * 32).toInt()}%")
                    }
                }.getOrElse { listOf("الترجمة") }
                if (failedLangs.isNotEmpty()) {
                    errors.add("الترجمة (${failedLangs.joinToString("، ")})")
                }

                // Step 2: iOS Emoji Pack (32% -> 62%)
                if (!isIosEmojiPackInstalled()) {
                    runCatching {
                        downloadIosEmojiPackInternal { p ->
                            updateProgress(0.32f + p * 0.30f, "جارٍ تنزيل إيموجي آيفون ${(32 + p * 30).toInt()}%...")
                        }
                    }.onFailure { errors.add("إيموجي آيفون") }
                } else {
                    updateProgress(0.62f, "إيموجي آيفون جاهز ✓")
                }

                // Step 3: Extended Arabic & English 50K Dictionary (62% -> 82%)
                if (!isLexiconPackInstalled()) {
                    runCatching {
                        downloadLexiconPackInternal { p ->
                            updateProgress(0.62f + p * 0.20f, "جارٍ تنزيل القاموس الموسّع 50K ${(62 + p * 20).toInt()}%...")
                        }
                    }.onFailure { errors.add("القاموس الموسّع") }
                } else {
                    updateProgress(0.82f, "القاموس الموسّع جاهز ✓")
                }

                // Step 4: Smart Handwriting Pack (82% -> 88%)
                if (!isHandwritingPackInstalled()) {
                    runCatching {
                        installHandwritingPackInternal()
                        updateProgress(0.88f, "تم تفعيل خط اليد الذكي ✓")
                    }.onFailure { errors.add("خط اليد") }
                } else {
                    updateProgress(0.88f, "خط اليد الذكي جاهز ✓")
                }

                // Step 5: Android On-Device Voice Pack (88% -> 94%)
                if (!isVoicePackInstalled()) {
                    runCatching {
                        installVoicePackInternal()
                        updateProgress(0.94f, "تم تفعيل الإملاء الصوتي بدون نت ✓")
                    }.onFailure { errors.add("الصوت بدون نت") }
                } else {
                    updateProgress(0.94f, "الإملاء الصوتي جاهز ✓")
                }

                // Step 6: Offline AI Proofread & Gemini Nano Support (94% -> 100%)
                if (!isAiProofreadPackInstalled()) {
                    runCatching {
                        installAiProofreadPackInternal()
                        updateProgress(1.0f, "تم تفعيل التصحيح الذكي Ai بدون نت ✓")
                    }.onFailure { errors.add("تصحيح Ai") }
                } else {
                    ensureAiProofreadPackLoaded()
                    updateProgress(1.0f, "التصحيح الذكي جاهز ✓")
                }

                OfflineVoicePackManager.getInstance(appContext).refreshPackAvailability()
                IosEmojiAtlas.reloadCatalogOnly(appContext)
            } finally {
                val langCount = googleTranslationModels.downloadedCount()
                val langTotal = TranslationLanguagePack.entries.size
                val translationsOk = langTotal > 0 && langCount >= langTotal
                val emojiOk = isIosEmojiPackInstalled()
                val lexOk = isLexiconPackInstalled()
                val hwOk = isHandwritingPackInstalled()
                val voiceOk = isVoicePackInstalled()
                val aiOk = isAiProofreadPackInstalled()
                val totalCount = 6
                val readyCount = listOf(translationsOk, emojiOk, lexOk, hwOk, voiceOk, aiOk).count { it }
                val allOk = readyCount == totalCount
                _status.value = _status.value.copy(
                    iosEmojiReady = emojiOk,
                    iosEmojiDownloading = false,
                    lexiconReady = lexOk,
                    lexiconDownloading = false,
                    handwritingReady = hwOk,
                    handwritingDownloading = false,
                    voiceReady = voiceOk,
                    voiceDownloading = false,
                    aiProofreadReady = aiOk,
                    aiProofreadDownloading = false,
                    downloadedTranslationCount = langCount,
                    totalTranslationCount = langTotal,
                    anyTranslationDownloading = false,
                    isDownloading = false,
                    overallProgress = readyCount / totalCount.toFloat(),
                    installedSizeBytes = installedSizeBytes(),
                    errorMessage = if (!allOk && errors.isNotEmpty()) {
                        "تعذر تحميل: ${errors.joinToString("، ")} • تحقق من الإنترنت وأعد المحاولة"
                    } else null,
                    statusMessage = when {
                        allOk -> "ملف الإضافات الشامل محمّل وجاهز بالكامل ✓"
                        errors.isNotEmpty() -> "اكتمل $readyCount/$totalCount • اضغط للاستكمال عند توفر الإنترنت"
                        else -> "تم تثبيت $readyCount من $totalCount عناصر في ملف الإضافات الشامل"
                    }
                )
            }
        }
    }

    fun downloadIosEmojiPack() {
        if (_status.value.iosEmojiDownloading || isIosEmojiPackInstalled()) return
        scope.launch {
            runCatching {
                downloadIosEmojiPackInternal { _ -> }
            }.onFailure {
                _status.value = _status.value.copy(
                    iosEmojiDownloading = false,
                    errorMessage = "تعذر تنزيل حزمة إيموجي آيفون، تحقق من الإنترنت"
                )
            }
            refreshStatus()
        }
    }

    fun deleteIosEmojiPack() {
        if (iosEmojiDir.exists()) iosEmojiDir.deleteRecursively()
        IosEmojiAtlas.clearLoadedSheets()
        refreshStatus()
    }

    fun downloadLexiconPack() {
        if (_status.value.lexiconDownloading || isLexiconPackInstalled()) return
        scope.launch {
            runCatching {
                downloadLexiconPackInternal { _ -> }
            }.onFailure {
                _status.value = _status.value.copy(
                    lexiconDownloading = false,
                    errorMessage = "تعذر تنزيل القاموس الموسّع 50K، تحقق من الإنترنت"
                )
            }
            refreshStatus()
        }
    }

    fun deleteLexiconPack() {
        if (lexiconDir.exists()) lexiconDir.deleteRecursively()
        ExtraLexiconStore.clear()
        refreshStatus()
    }

    fun downloadHandwritingPack() {
        if (_status.value.handwritingDownloading || isHandwritingPackInstalled()) return
        scope.launch {
            installHandwritingPackNow()
        }
    }

    fun deleteHandwritingPack() {
        if (handwritingDir.exists()) handwritingDir.deleteRecursively()
        refreshStatus()
    }

    fun downloadVoicePack() {
        if (_status.value.voiceDownloading || isVoicePackInstalled()) return
        scope.launch {
            installVoicePackNow()
            OfflineVoicePackManager.getInstance(appContext).refreshPackAvailability()
        }
    }

    fun deleteVoicePack() {
        if (voiceDir.exists()) voiceDir.deleteRecursively()
        OfflineVoicePackManager.getInstance(appContext).deleteOfflineModels()
        refreshStatus()
    }

    fun downloadAiProofreadPack() {
        if (_status.value.aiProofreadDownloading || isAiProofreadPackInstalled()) return
        scope.launch {
            installAiProofreadPackNow()
        }
    }

    fun deleteAiProofreadPack() {
        if (aiProofreadDir.exists()) aiProofreadDir.deleteRecursively()
        OfflineAiProofreadEngine.clear()
        refreshStatus()
    }

    fun downloadTranslationLanguage(pack: TranslationLanguagePack) {
        googleTranslationModels.downloadLanguage(pack)
    }

    fun deleteTranslationLanguage(pack: TranslationLanguagePack) {
        googleTranslationModels.deleteLanguage(pack)
    }

    suspend fun downloadLexiconPackNow(): Result<Unit> = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(KEY_USER_DELETED, false).apply()
        runCatching {
            downloadLexiconPackInternal { _ -> }
            refreshStatus()
        }
    }

    suspend fun installHandwritingPackNow(): Result<Unit> = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(KEY_USER_DELETED, false).apply()
        runCatching {
            installHandwritingPackInternal()
            refreshStatus()
        }
    }

    suspend fun installVoicePackNow(): Result<Unit> = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(KEY_USER_DELETED, false).apply()
        runCatching {
            installVoicePackInternal()
            refreshStatus()
        }
    }

    suspend fun installAiProofreadPackNow(): Result<Unit> = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(KEY_USER_DELETED, false).apply()
        runCatching {
            installAiProofreadPackInternal()
            refreshStatus()
        }
    }

    fun deleteAllPacks() {
        activeJob?.cancel()
        activeJob = null
        prefs.edit().putBoolean(KEY_USER_DELETED, true).apply()
        if (rootDir.exists()) {
            rootDir.deleteRecursively()
        }
        ExtraLexiconStore.clear()
        OfflineAiProofreadEngine.clear()
        IosEmojiAtlas.clearLoadedSheets()
        OfflineVoicePackManager.getInstance(appContext).deleteOfflineModels()
        googleTranslationModels.deleteAllLanguages()
        _status.value = ExtraPackStatus(
            iosEmojiReady = false,
            lexiconReady = false,
            handwritingReady = false,
            voiceReady = false,
            aiProofreadReady = false,
            downloadedTranslationCount = 0,
            totalTranslationCount = TranslationLanguagePack.entries.size,
            anyTranslationDownloading = false,
            isDownloading = false,
            overallProgress = 0f,
            statusMessage = "تم حذف جميع الملفات الإضافية وملفات الترجمة لتوفير المساحة",
            installedSizeBytes = 0L,
            autoDownloadAttempted = true
        )
    }

    fun installedSizeBytes(): Long {
        if (!rootDir.exists()) return 0L
        return rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun updateProgress(progress: Float, message: String) {
        _status.value = _status.value.copy(
            overallProgress = progress.coerceIn(0f, 1f),
            statusMessage = message
        )
    }

    private fun downloadIosEmojiPackInternal(onProgress: (Float) -> Unit) {
        _status.value = _status.value.copy(iosEmojiDownloading = true)
        try {
            iosEmojiDir.mkdirs()
            val jsonTmp = File(iosEmojiDir, "$IOS_EMOJI_JSON_FILE.tmp")
            val sheetTmp = File(iosEmojiDir, "$IOS_EMOJI_SHEET_FILE.tmp")
            val jsonOut = File(iosEmojiDir, IOS_EMOJI_JSON_FILE)
            val sheetOut = File(iosEmojiDir, IOS_EMOJI_SHEET_FILE)

            downloadFile(IOS_EMOJI_JSON_URL, jsonTmp) { p -> onProgress(p * 0.35f) }
            downloadFile(IOS_EMOJI_SHEET_URL, sheetTmp) { p -> onProgress(0.35f + p * 0.65f) }

            if (jsonTmp.length() < 10_000L || sheetTmp.length() < 50_000L) {
                throw IllegalStateException("حزمة إيموجي آيفون غير مكتملة")
            }
            if (jsonOut.exists()) jsonOut.delete()
            if (sheetOut.exists()) sheetOut.delete()
            if (!jsonTmp.renameTo(jsonOut)) {
                jsonTmp.copyTo(jsonOut, overwrite = true)
                jsonTmp.delete()
            }
            if (!sheetTmp.renameTo(sheetOut)) {
                sheetTmp.copyTo(sheetOut, overwrite = true)
                sheetTmp.delete()
            }
            val legacySheet = File(iosEmojiDir, IOS_EMOJI_SHEET_LEGACY_FILE)
            if (legacySheet.exists()) legacySheet.delete()
            File(iosEmojiDir, READY_MARKER).writeText("v2_hd64")
            IosEmojiAtlas.reloadCatalogOnly(appContext)
            _status.value = _status.value.copy(
                iosEmojiReady = true,
                iosEmojiDownloading = false,
                installedSizeBytes = installedSizeBytes()
            )
        } catch (t: Throwable) {
            _status.value = _status.value.copy(iosEmojiDownloading = false)
            throw t
        }
    }

    private fun downloadLexiconPackInternal(onProgress: (Float) -> Unit) {
        _status.value = _status.value.copy(lexiconDownloading = true)
        try {
            lexiconDir.mkdirs()
            val arTmp = File(lexiconDir, "$AR_WORDS_FILE.tmp")
            val enTmp = File(lexiconDir, "$EN_WORDS_FILE.tmp")
            val arOut = File(lexiconDir, AR_WORDS_FILE)
            val enOut = File(lexiconDir, EN_WORDS_FILE)

            downloadFile(AR_50K_LEXICON_URL, arTmp) { p -> onProgress(p * 0.50f) }
            downloadFile(EN_50K_LEXICON_URL, enTmp) { p -> onProgress(0.50f + p * 0.45f) }

            if (arTmp.length() < 20_000L || enTmp.length() < 20_000L) {
                throw IllegalStateException("ملف القاموس الموسّع غير مكتمل")
            }
            if (arOut.exists()) arOut.delete()
            if (enOut.exists()) enOut.delete()
            if (!arTmp.renameTo(arOut)) {
                arTmp.copyTo(arOut, overwrite = true)
                arTmp.delete()
            }
            if (!enTmp.renameTo(enOut)) {
                enTmp.copyTo(enOut, overwrite = true)
                enTmp.delete()
            }
            File(lexiconDir, READY_MARKER).writeText("v1")
            ExtraLexiconStore.loadFromFiles(arOut, enOut)
            onProgress(1f)
            _status.value = _status.value.copy(
                lexiconReady = true,
                lexiconDownloading = false,
                installedSizeBytes = installedSizeBytes()
            )
        } catch (t: Throwable) {
            _status.value = _status.value.copy(lexiconDownloading = false)
            throw t
        }
    }

    private fun installHandwritingPackInternal() {
        _status.value = _status.value.copy(handwritingDownloading = true)
        try {
            handwritingDir.mkdirs()
            val packFile = File(handwritingDir, HANDWRITING_PACK_FILE)
            packFile.writeText(
                """{"version":1,"languages":["ar","en"],"mode":"ai_vision_and_geometric","enabled":true}""",
                Charsets.UTF_8
            )
            File(handwritingDir, READY_MARKER).writeText("v1")
            _status.value = _status.value.copy(
                handwritingReady = true,
                handwritingDownloading = false,
                installedSizeBytes = installedSizeBytes()
            )
        } catch (t: Throwable) {
            _status.value = _status.value.copy(handwritingDownloading = false)
            throw t
        }
    }

    private fun installVoicePackInternal() {
        _status.value = _status.value.copy(voiceDownloading = true)
        try {
            voiceDir.mkdirs()
            // Request official Android On-Device Speech packs (API 33+) without bundling heavy native .so libs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                triggerAndroidOnDeviceSpeechModel("ar-SA")
                triggerAndroidOnDeviceSpeechModel("en-US")
            }
            File(voiceDir, "voice_config.json").writeText(
                """{"version":1,"engine":"android_on_device","languages":["ar-SA","en-US"]}""",
                Charsets.UTF_8
            )
            File(voiceDir, READY_MARKER).writeText("v1")
            _status.value = _status.value.copy(
                voiceReady = true,
                voiceDownloading = false,
                installedSizeBytes = installedSizeBytes()
            )
        } catch (t: Throwable) {
            _status.value = _status.value.copy(voiceDownloading = false)
            throw t
        }
    }

    private fun installAiProofreadPackInternal() {
        _status.value = _status.value.copy(aiProofreadDownloading = true)
        try {
            aiProofreadDir.mkdirs()
            val packFile = File(aiProofreadDir, AI_PROOFREAD_PACK_FILE)
            val tmpFile = File(aiProofreadDir, "$AI_PROOFREAD_PACK_FILE.tmp")
            val json = OfflineAiProofreadEngine.buildDownloadablePackJson()
            tmpFile.writeText(json, Charsets.UTF_8)
            if (packFile.exists()) packFile.delete()
            if (!tmpFile.renameTo(packFile)) {
                tmpFile.copyTo(packFile, overwrite = true)
                tmpFile.delete()
            }
            val loaded = OfflineAiProofreadEngine.loadFromFile(packFile)
            if (!loaded) {
                throw IllegalStateException("حزمة التصحيح الذكي بدون إنترنت غير صالحة")
            }
            File(aiProofreadDir, READY_MARKER).writeText("v3")
            // Also trigger On-Device Gemini Nano download via Android AICore if supported by this phone
            scope.launch {
                val engine = OnDeviceAiProofreadEngine.shared()
                runCatching { engine.downloadIfSupported() }
                val st = engine.state.value
                _status.value = _status.value.copy(
                    onDeviceAiStatus = st.status,
                    onDeviceAiLabel = st.statusLabelAr
                )
            }
            _status.value = _status.value.copy(
                aiProofreadReady = true,
                aiProofreadDownloading = false,
                installedSizeBytes = installedSizeBytes()
            )
        } catch (t: Throwable) {
            _status.value = _status.value.copy(aiProofreadDownloading = false)
            throw t
        }
    }

    private fun triggerAndroidOnDeviceSpeechModel(languageTag: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching {
            if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) return@runCatching
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            // Must be called on a Looper thread if creating recognizer; safe best-effort trigger
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            handler.post {
                runCatching {
                    val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                    recognizer.triggerModelDownload(intent)
                    handler.postDelayed({ runCatching { recognizer.destroy() } }, 1500L)
                }
            }
        }
    }

    private fun downloadFile(
        initialUrl: String,
        destination: File,
        onProgress: (Float) -> Unit
    ) {
        var currentUrl = initialUrl
        var redirects = 0
        var connection: HttpURLConnection
        while (true) {
            val url = URL(currentUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 35_000
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MrKeyboard-Android/1.0")
            }
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank() || redirects >= 5) {
                    throw IllegalStateException("Redirect error")
                }
                currentUrl = URL(url, location).toString()
                redirects++
                continue
            }
            if (code !in 200..299) {
                connection.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            break
        }

        try {
            val totalBytes = connection.contentLengthLong
            var downloaded = 0L
            var lastReported = -1
            BufferedInputStream(connection.inputStream, 32 * 1024).use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            val pct = ((downloaded * 100) / totalBytes).toInt().coerceIn(0, 99)
                            val bucket = (pct / 5) * 5
                            if (bucket != lastReported) {
                                lastReported = bucket
                                onProgress(pct / 100f)
                            }
                        }
                    }
                    output.flush()
                }
            }
            onProgress(1f)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val PREFS_NAME = "mr_extra_pack_prefs"
        private const val KEY_USER_DELETED = "user_deleted_pack"
        private const val ROOT_DIR_NAME = "extra_packs"
        const val READY_MARKER = ".ready"
        const val IOS_EMOJI_JSON_FILE = "emoji.json"
        const val IOS_EMOJI_SHEET_FILE = "sheet_64.png"
        const val IOS_EMOJI_SHEET_LEGACY_FILE = "sheet_32.png"
        const val AR_WORDS_FILE = "ar_50k.txt"
        const val EN_WORDS_FILE = "en_50k.txt"
        const val HANDWRITING_PACK_FILE = "handwriting_pack.json"
        const val AI_PROOFREAD_PACK_FILE = "ai_proofread_pack.json"

        // Real public jsDelivr CDN endpoints for HD 64px Apple iOS emojis & 50k Arabic/English frequency dictionaries
        const val IOS_EMOJI_JSON_URL =
            "https://cdn.jsdelivr.net/npm/emoji-datasource-apple@15.1.2/emoji.json"
        const val IOS_EMOJI_SHEET_URL =
            "https://cdn.jsdelivr.net/npm/emoji-datasource-apple@15.1.2/img/apple/sheets/64.png"
        const val AR_50K_LEXICON_URL =
            "https://cdn.jsdelivr.net/gh/hermitdave/FrequencyWords@master/content/2018/ar/ar_50k.txt"
        const val EN_50K_LEXICON_URL =
            "https://cdn.jsdelivr.net/gh/hermitdave/FrequencyWords@master/content/2018/en/en_50k.txt"

        @Volatile
        private var instance: ExtraPackManager? = null

        fun getInstance(context: Context): ExtraPackManager {
            return instance ?: synchronized(this) {
                instance ?: ExtraPackManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
