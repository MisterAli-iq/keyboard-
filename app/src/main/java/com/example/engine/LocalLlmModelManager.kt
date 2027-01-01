package com.example.engine

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.StatFs
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Downloadable standalone on-device LLM variants (both verified public unauthenticated HTTP 200).
 */
enum class LocalLlmModelVariant(
    val id: String,
    val displayNameAr: String,
    val shortLabelAr: String,
    val fileName: String,
    val downloadUrl: String,
    val expectedSizeBytes: Long,
    val minValidSizeBytes: Long,
    val recommendedRamAr: String
) {
    FULL_QWEN25_1_5B(
        id = "qwen25_1_5b",
        displayNameAr = "Qwen 2.5 (1.5B) الكامل",
        shortLabelAr = "الكامل (1.49 GB)",
        fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        expectedSizeBytes = 1_597_922_856L,
        minValidSizeBytes = 1_000_000_000L,
        recommendedRamAr = "ذاكرة 6GB+"
    ),
    LITE_QWEN3_0_6B(
        id = "qwen3_0_6b",
        displayNameAr = "Qwen 3 (0.6B) الخفيف",
        shortLabelAr = "الخفيف (585 MB)",
        fileName = "Qwen3-0.6B.litertlm",
        downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm",
        expectedSizeBytes = 613_722_264L,
        minValidSizeBytes = 400_000_000L,
        recommendedRamAr = "ذاكرة 3–4GB+"
    );

    companion object {
        fun fromId(id: String?): LocalLlmModelVariant =
            entries.firstOrNull { it.id == id } ?: FULL_QWEN25_1_5B
    }
}

/**
 * One-tap quick rewrite styles powered by the local LLM (with smart offline fallback).
 */
enum class LocalRewriteStyle(
    val id: String,
    val labelAr: String,
    val instructionAr: String
) {
    FORMAL("formal", "رسمي", "أعد صياغة النص التالي بأسلوب رسمي مهذب وواضح بالعربية الفصحى."),
    FRIENDLY("friendly", "ودي", "أعد صياغة النص التالي بأسلوب ودي ولطيف وطبيعي."),
    SHORT("short", "مختصر", "اختصر النص التالي إلى جملة واضحة ومباشرة بدون فقدان المعنى."),
    IRAQI("iraqi", "عراقي", "أعد صياغة النص التالي بلهجة عراقية طبيعية ومهذبة كما يتكلم العراقيون."),
    GULF("gulf", "خليجي", "أعد صياغة النص التالي بلهجة خليجية طبيعية ومهذبة."),
    EGYPTIAN("egyptian", "مصري", "أعد صياغة النص التالي بلهجة مصرية طبيعية ومهذبة.")
}

/**
 * Target languages supported for local contextual smart translation.
 */
enum class LocalTranslateTarget(
    val code: String,
    val labelAr: String,
    val instructionAr: String
) {
    ENGLISH("en", "إنجليزية طبيعية", "ترجم النص التالي (ولو كان بلهجة عراقية أو عامية) إلى إنجليزية طبيعية ومفهومة وليست حرفية."),
    ARABIC_IRAQI("ar-iq", "عراقية مفهومة", "ترجم النص التالي إلى لهجة عراقية طبيعية وواضحة."),
    ARABIC_MSA("ar", "عربية فصحى", "ترجم النص التالي إلى عربية فصحى سليمة وطبيعية."),
    CHINESE_SIMPLIFIED("zh-cn", "صينية مبسطة", "ترجم النص التالي إلى اللغة الصينية المبسطة بشكل طبيعي.")
}

/**
 * Status snapshot for the standalone downloadable on-device LLM ("نموذج الذكاء المحلي").
 * Completely independent from [ExtraPackManager] ("ملف الإضافات الشامل").
 */
data class LocalLlmStatus(
    val selectedVariant: LocalLlmModelVariant = LocalLlmModelVariant.FULL_QWEN25_1_5B,
    val installedVariants: Set<LocalLlmModelVariant> = emptySet(),
    val modelName: String = LocalLlmModelVariant.FULL_QWEN25_1_5B.displayNameAr,
    val isInstalled: Boolean = false,
    val isEnabled: Boolean = true,
    val autoUnloadIdleEnabled: Boolean = true,
    val isDeviceSupported: Boolean = true,
    val isDownloading: Boolean = false,
    val isInitializing: Boolean = false,
    val isLoaded: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = LocalLlmModelVariant.FULL_QWEN25_1_5B.expectedSizeBytes,
    val speedBytesPerSec: Long = 0L,
    val canResume: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val progress: Float
        get() = when {
            isInstalled -> 1f
            totalBytes <= 0L -> 0f
            else -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        }

    val downloadedFormatted: String
        get() = LocalLlmModelManager.formatBytes(downloadedBytes)

    val totalFormatted: String
        get() = LocalLlmModelManager.formatBytes(totalBytes)

    val speedFormatted: String
        get() = if (speedBytesPerSec > 0L) {
            "${LocalLlmModelManager.formatBytes(speedBytesPerSec)}/ث"
        } else {
            ""
        }

    val isReadyForInference: Boolean
        get() = isInstalled && isEnabled && isDeviceSupported
}

/**
 * Result returned by the on-device quick AI tools (rewrite, summarize, smart translate).
 */
data class LocalAiToolResult(
    val outputText: String,
    val usedLocalLlm: Boolean,
    val badgeAr: String
)

/**
 * Manages independent, downloadable full & lite on-device LLMs powered by Google AI Edge LiteRT-LM.
 *
 * Variants:
 * - `Qwen 2.5 (1.5B)` Q8 `.litertlm` (~1.49 GB, best quality for 6GB+ RAM)
 * - `Qwen 3 (0.6B)` `.litertlm` (~585 MB, light & fast for 3–4GB+ RAM)
 *
 * Features:
 * - Zero API keys, zero App Check, zero internet after download
 * - HTTP Range resumable download, pause, cancel, delete, enable/disable toggle
 * - Auto-unload from RAM after 60 seconds of inactivity to save battery & memory
 * - One-tap style rewrite, 2-line conversation summarizer, and contextual Iraqi/Arabic translator
 * - Safe 64-bit ABI & Direct-Boot guards so app launch never crashes on any Android device
 */
class LocalLlmModelManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engineMutex = Mutex()
    private val downloadLock = Any()

    @Volatile
    private var downloadJob: Job? = null

    @Volatile
    private var idleUnloadJob: Job? = null

    @Volatile
    private var activeEngine: Engine? = null

    @Volatile
    private var activeEngineVariant: LocalLlmModelVariant? = null

    @Volatile
    private var nativeLibLoadResult: Boolean? = null

    @Volatile
    private var lastLoadErrorAr: String? = null

    private val nativeLibLock = Any()

    private fun prefs(): SharedPreferences? = runCatching {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }.getOrNull()

    val modelDir: File
        get() = File(appContext.filesDir, DIR_NAME)

    private val cacheDir: File
        get() = File(appContext.cacheDir, CACHE_DIR_NAME)

    fun modelFileFor(variant: LocalLlmModelVariant): File = File(modelDir, variant.fileName)
    fun partialFileFor(variant: LocalLlmModelVariant): File = File(modelDir, "${variant.fileName}.part")

    val modelFile: File
        get() = modelFileFor(selectedVariant())

    val partialFile: File
        get() = partialFileFor(selectedVariant())

    private val _status = MutableStateFlow(LocalLlmStatus())
    val status: StateFlow<LocalLlmStatus> = _status.asStateFlow()

    init {
        runCatching { refreshStatus() }
            .onFailure { Log.w(TAG, "Deferred LocalLlm status refresh safely", it) }
    }

    fun isDeviceSupported64Bit(): Boolean = runCatching {
        Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
    }.getOrDefault(true)

    fun selectedVariant(): LocalLlmModelVariant =
        LocalLlmModelVariant.fromId(prefs()?.getString(KEY_SELECTED_VARIANT, LocalLlmModelVariant.FULL_QWEN25_1_5B.id))

    fun selectVariant(variant: LocalLlmModelVariant) {
        if (downloadJob?.isActive == true && selectedVariant() != variant) {
            pauseDownload()
        }
        prefs()?.edit()?.putString(KEY_SELECTED_VARIANT, variant.id)?.apply()
        if (activeEngineVariant != null && activeEngineVariant != variant) {
            scope.launch { unloadEngine() }
        }
        refreshStatus()
    }

    fun isInstalled(variant: LocalLlmModelVariant = selectedVariant()): Boolean = runCatching {
        val file = modelFileFor(variant)
        file.isFile && file.length() >= variant.minValidSizeBytes
    }.getOrDefault(false)

    fun installedVariants(): Set<LocalLlmModelVariant> =
        LocalLlmModelVariant.entries.filter { isInstalled(it) }.toSet()

    fun isEnabled(): Boolean = prefs()?.getBoolean(KEY_ENABLED, true) ?: true

    fun isAutoUnloadIdleEnabled(): Boolean = prefs()?.getBoolean(KEY_AUTO_UNLOAD_IDLE, true) ?: true

    fun getExecutionMode(): com.example.data.preferences.AiExecutionMode =
        com.example.data.preferences.AiExecutionMode.fromCode(
            prefs()?.getString(KEY_EXECUTION_MODE, com.example.data.preferences.AiExecutionMode.AUTO_LOCAL_FIRST.code)
        )

    fun setExecutionMode(mode: com.example.data.preferences.AiExecutionMode) {
        prefs()?.edit()?.putString(KEY_EXECUTION_MODE, mode.code)?.apply()
    }

    fun isReadyToRun(): Boolean =
        isDeviceSupported64Bit() && isEnabled() && (isInstalled(selectedVariant()) || installedVariants().isNotEmpty())

    private fun resolveBestInstalledVariant(preferFast: Boolean = false): LocalLlmModelVariant? {
        val installed = installedVariants()
        if (installed.isEmpty()) return null
        if (installed.size > 1) {
            return if (preferFast) {
                LocalLlmModelVariant.LITE_QWEN3_0_6B.takeIf { it in installed } ?: selectedVariant()
            } else {
                LocalLlmModelVariant.FULL_QWEN25_1_5B.takeIf { it in installed } ?: selectedVariant()
            }
        }
        val selected = selectedVariant()
        return if (selected in installed) selected else installed.first()
    }

    fun setEnabled(enabled: Boolean) {
        prefs()?.edit()?.putBoolean(KEY_ENABLED, enabled)?.apply()
        if (!enabled) {
            scope.launch { unloadEngine() }
        }
        refreshStatus()
    }

    fun setAutoUnloadIdleEnabled(enabled: Boolean) {
        prefs()?.edit()?.putBoolean(KEY_AUTO_UNLOAD_IDLE, enabled)?.apply()
        if (!enabled) {
            idleUnloadJob?.cancel()
            idleUnloadJob = null
        } else if (activeEngine != null) {
            scheduleIdleUnload()
        }
        refreshStatus()
    }

    fun refreshStatus() {
        val variant = selectedVariant()
        val installedSet = installedVariants()
        val installed = installedSet.contains(variant)
        val pFile = partialFileFor(variant)
        val mFile = modelFileFor(variant)
        val partialBytes = if (!installed && pFile.isFile) pFile.length() else 0L
        val storedTotal = (prefs()?.getLong(totalBytesKey(variant), variant.expectedSizeBytes) ?: variant.expectedSizeBytes)
            .coerceAtLeast(if (installed) mFile.length() else variant.expectedSizeBytes)
        val currentlyDownloading = downloadJob?.isActive == true
        val prev = _status.value

        _status.value = prev.copy(
            selectedVariant = variant,
            installedVariants = installedSet,
            modelName = variant.displayNameAr,
            isInstalled = installed,
            isEnabled = isEnabled(),
            autoUnloadIdleEnabled = isAutoUnloadIdleEnabled(),
            isDeviceSupported = isDeviceSupported64Bit(),
            isDownloading = currentlyDownloading,
            isLoaded = activeEngine != null && activeEngineVariant == variant && installed,
            downloadedBytes = when {
                installed -> mFile.length()
                currentlyDownloading -> prev.downloadedBytes.coerceAtLeast(partialBytes)
                else -> partialBytes
            },
            totalBytes = if (installed) mFile.length() else storedTotal,
            canResume = !installed && partialBytes > 0L,
            speedBytesPerSec = if (currentlyDownloading) prev.speedBytesPerSec else 0L
        )
    }

    fun startDownload(variant: LocalLlmModelVariant = selectedVariant()) {
        if (!isDeviceSupported64Bit()) {
            _status.value = _status.value.copy(
                errorMessage = "هذا الجهاز يعمل بمعمارية 32-بت ولا يدعم محرك الذكاء المحلي؛ استخدم الذكاء السحابي أو Gemini Nano."
            )
            return
        }
        synchronized(downloadLock) {
            if (selectedVariant() != variant) {
                prefs()?.edit()?.putString(KEY_SELECTED_VARIANT, variant.id)?.apply()
            }
            if (downloadJob?.isActive == true || isInstalled(variant)) return
            downloadJob = scope.launch {
                runResumableDownload(variant)
            }
        }
    }

    fun pauseDownload() {
        synchronized(downloadLock) {
            downloadJob?.cancel()
            downloadJob = null
        }
        val variant = selectedVariant()
        val pFile = partialFileFor(variant)
        val partialBytes = if (pFile.isFile) pFile.length() else 0L
        _status.value = _status.value.copy(
            isDownloading = false,
            speedBytesPerSec = 0L,
            downloadedBytes = partialBytes,
            canResume = partialBytes > 0L,
            statusMessage = if (partialBytes > 0L) {
                "تم إيقاف التنزيل مؤقتاً (${formatBytes(partialBytes)}) • يمكنك الاستكمال في أي وقت"
            } else {
                null
            },
            errorMessage = null
        )
    }

    fun deleteModel(variant: LocalLlmModelVariant = selectedVariant()) {
        synchronized(downloadLock) {
            downloadJob?.cancel()
            downloadJob = null
        }
        scope.launch {
            if (activeEngineVariant == variant) {
                unloadEngine()
            }
            runCatching { modelFileFor(variant).delete() }
            runCatching { partialFileFor(variant).delete() }
            if (installedVariants().isEmpty()) {
                runCatching { cacheDir.deleteRecursively() }
            }
            prefs()?.edit()?.remove(totalBytesKey(variant))?.apply()
            refreshStatus()
            _status.value = _status.value.copy(
                statusMessage = "تم حذف ${variant.displayNameAr} وتوفير المساحة.",
                errorMessage = null
            )
        }
    }

    private suspend fun runResumableDownload(variant: LocalLlmModelVariant) {
        try {
            if (!modelDir.exists()) modelDir.mkdirs()

            val pFile = partialFileFor(variant)
            val existingBytes = if (pFile.isFile) pFile.length() else 0L
            val requiredFreeBytes = (variant.expectedSizeBytes - existingBytes).coerceAtLeast(150L * 1024L * 1024L) +
                FREE_SPACE_BUFFER_BYTES
            val availableBytes = availableStorageBytes(modelDir)
            if (availableBytes in 1 until requiredFreeBytes) {
                _status.value = _status.value.copy(
                    isDownloading = false,
                    speedBytesPerSec = 0L,
                    errorMessage = "المساحة الحرة غير كافية. المطلوب نحو ${formatBytes(requiredFreeBytes)}، والمتاح ${formatBytes(availableBytes)}."
                )
                return
            }

            _status.value = _status.value.copy(
                selectedVariant = variant,
                modelName = variant.displayNameAr,
                isDownloading = true,
                downloadedBytes = existingBytes,
                totalBytes = variant.expectedSizeBytes,
                canResume = existingBytes > 0L,
                errorMessage = null,
                statusMessage = if (existingBytes > 0L) {
                    "جارٍ استكمال تنزيل ${variant.displayNameAr}..."
                } else {
                    "جارٍ الاتصال بخادم ${variant.displayNameAr}..."
                }
            )

            var connection: HttpURLConnection? = null
            var resumeOffset = existingBytes

            try {
                connection = openRedirectedConnection(variant.downloadUrl, resumeOffset)
                val code = connection.responseCode

                if (code == HttpURLConnection.HTTP_PARTIAL) {
                    // Range honored — append to partial file.
                } else if (code == HttpURLConnection.HTTP_OK) {
                    resumeOffset = 0L
                    if (pFile.exists()) pFile.delete()
                } else if (code == 416 && resumeOffset >= variant.minValidSizeBytes) {
                    finalizeDownloadedFile(variant, resumeOffset)
                    return
                } else {
                    throw IllegalStateException("استجابة غير متوقعة من الخادم (HTTP $code)")
                }

                val contentLength = connection.contentLengthLong
                val totalBytes = when {
                    code == HttpURLConnection.HTTP_PARTIAL && contentLength > 0L -> resumeOffset + contentLength
                    contentLength > 0L -> contentLength
                    else -> variant.expectedSizeBytes
                }
                prefs()?.edit()?.putLong(totalBytesKey(variant), totalBytes)?.apply()

                _status.value = _status.value.copy(
                    totalBytes = totalBytes,
                    downloadedBytes = resumeOffset,
                    statusMessage = "جارٍ تنزيل ${variant.displayNameAr}..."
                )

                val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                var downloaded = resumeOffset
                var lastEmitTime = System.currentTimeMillis()
                var bytesSinceEmit = 0L

                BufferedInputStream(connection.inputStream, DOWNLOAD_BUFFER_SIZE).use { input ->
                    FileOutputStream(pFile, resumeOffset > 0L).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            bytesSinceEmit += read

                            val now = System.currentTimeMillis()
                            val elapsedMs = now - lastEmitTime
                            if (elapsedMs >= 450L) {
                                val speed = if (elapsedMs > 0L) (bytesSinceEmit * 1000L) / elapsedMs else 0L
                                _status.value = _status.value.copy(
                                    isDownloading = true,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                    speedBytesPerSec = speed,
                                    canResume = true,
                                    statusMessage = "جارٍ التنزيل: ${formatBytes(downloaded)} من ${formatBytes(totalBytes)}"
                                )
                                lastEmitTime = now
                                bytesSinceEmit = 0L
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded < variant.minValidSizeBytes) {
                    throw IllegalStateException("اكتمل التنزيل بحجم أصغر من المتوقع (${formatBytes(downloaded)}). أعد المحاولة.")
                }

                finalizeDownloadedFile(variant, downloaded)
            } finally {
                connection?.disconnect()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Local LLM download failed for ${variant.id}", t)
            val partialBytes = runCatching { partialFileFor(variant).let { if (it.isFile) it.length() else 0L } }.getOrDefault(0L)
            _status.value = _status.value.copy(
                isDownloading = false,
                speedBytesPerSec = 0L,
                downloadedBytes = partialBytes,
                canResume = partialBytes > 0L,
                statusMessage = null,
                errorMessage = "تعذّر إكمال التنزيل: ${t.localizedMessage ?: "تحقق من اتصال الإنترنت"}. يمكنك الاستكمال لاحقاً."
            )
        } finally {
            synchronized(downloadLock) {
                downloadJob = null
            }
        }
    }

    private fun finalizeDownloadedFile(variant: LocalLlmModelVariant, finalSize: Long) {
        val mFile = modelFileFor(variant)
        val pFile = partialFileFor(variant)
        if (mFile.exists()) mFile.delete()
        val moved = pFile.renameTo(mFile)
        if (!moved) {
            pFile.copyTo(mFile, overwrite = true)
            pFile.delete()
        }
        val actualSize = if (mFile.isFile) mFile.length() else finalSize
        prefs()?.edit()?.putLong(totalBytesKey(variant), actualSize)?.apply()
        refreshStatus()
        _status.value = _status.value.copy(
            statusMessage = "تم تحميل ${variant.displayNameAr} بنجاح وهو جاهز للعمل بدون نت ✓",
            errorMessage = null
        )
    }

    private fun openRedirectedConnection(urlString: String, rangeStart: Long): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 45_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MrKeyboard-Android/1.5")
                if (rangeStart > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStart-")
                }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("رابط إعادة التوجيه فارغ")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("تجاوز حد إعادة التوجيه أثناء الاتصال بالخادم")
    }

    private fun availableStorageBytes(dir: File): Long = runCatching {
        StatFs(dir.absolutePath).availableBytes
    }.getOrDefault(-1L)

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        if (!isAutoUnloadIdleEnabled()) return
        idleUnloadJob = scope.launch(Dispatchers.Default) {
            delay(IDLE_UNLOAD_TIMEOUT_MS)
            if (activeEngine != null) {
                Log.i(TAG, "Auto-unloading idle local LLM engine to save RAM & battery.")
                unloadEngine()
            }
        }
    }

    suspend fun ensureEngineLoaded(preferFast: Boolean = false): Engine? = withContext(Dispatchers.Default) {
        if (!isReadyToRun()) return@withContext null
        val targetVariant = resolveBestInstalledVariant(preferFast) ?: return@withContext null
        activeEngine?.let { existing ->
            if (activeEngineVariant == targetVariant) {
                idleUnloadJob?.cancel()
                return@withContext existing
            }
        }

        engineMutex.withLock {
            activeEngine?.let { existing ->
                if (activeEngineVariant == targetVariant) return@withLock existing
                runCatching { existing.close() }
                activeEngine = null
                activeEngineVariant = null
            }
            if (!isReadyToRun()) return@withLock null
            _status.value = _status.value.copy(
                isInitializing = true,
                statusMessage = "جارٍ إيقاظ الذكاء المحلي (${targetVariant.shortLabelAr})..."
            )
            return@withLock try {
                if (!ensureNativeLibraryLoaded()) {
                    val err = lastLoadErrorAr ?: "تعذّر تحميل محرك الذكاء المحلي (المكتبة الأصلية غير متاحة على هذا الجهاز)."
                    _status.value = _status.value.copy(
                        isInitializing = false,
                        isLoaded = false,
                        errorMessage = err
                    )
                    return@withLock null
                }
                if (!cacheDir.exists()) cacheDir.mkdirs()
                runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }
                val config = EngineConfig(
                    modelPath = modelFileFor(targetVariant).absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = cacheDir.absolutePath
                )
                val engine = Engine(config).apply {
                    initialize()
                }
                activeEngine = engine
                activeEngineVariant = targetVariant
                lastLoadErrorAr = null
                _status.value = _status.value.copy(
                    isInitializing = false,
                    isLoaded = true,
                    errorMessage = null,
                    statusMessage = "${targetVariant.displayNameAr} جاهز ✓"
                )
                engine
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize LiteRT-LM engine", t)
                val msg = "تعذّر تشغيل النموذج المحلي على هذا الجهاز: ${t.localizedMessage ?: "الذاكرة غير كافية"}"
                lastLoadErrorAr = msg
                _status.value = _status.value.copy(
                    isInitializing = false,
                    isLoaded = false,
                    errorMessage = msg
                )
                null
            }
        }
    }

    /**
     * Checks whether LiteRT-LM native libraries are loadable on this device's CPU ABI.
     */
    fun checkNativeLibraryAvailable(): Boolean = ensureNativeLibraryLoaded()

    fun getLastLoadErrorAr(): String? = lastLoadErrorAr

    /**
     * Pre-loads `LiteRt` and `litertlm_jni` via [System.loadLibrary] BEFORE touching any
     * `com.google.ai.edge.litertlm.*` class. This prevents `NativeLibraryLoader.load()` from
     * probing `nativeCheckLoaded()` while unloaded (which logs an ART `E/` "No implementation
     * found" error even when caught) and guards against genuine link errors.
     */
    private fun ensureNativeLibraryLoaded(): Boolean {
        nativeLibLoadResult?.let { return it }
        synchronized(nativeLibLock) {
            nativeLibLoadResult?.let { return it }
            val loaded = try {
                // Load shared runtime dependency first so older Android linkers resolve DT_NEEDED cleanly.
                runCatching { System.loadLibrary("LiteRt") }
                System.loadLibrary("litertlm_jni")
                true
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to load native library litertlm_jni", t)
                lastLoadErrorAr = "تعذّر تحميل محرك الذكاء المحلي على هذا المعالج (${Build.SUPPORTED_ABIS.firstOrNull() ?: "غير معروف"})."
                false
            }
            nativeLibLoadResult = loaded
            return loaded
        }
    }

    suspend fun unloadEngine() = withContext(Dispatchers.Default) {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        engineMutex.withLock {
            runCatching { activeEngine?.close() }
            activeEngine = null
            activeEngineVariant = null
            _status.value = _status.value.copy(isLoaded = false, isInitializing = false)
        }
    }

    suspend fun generateTextWithResult(
        prompt: String,
        systemInstruction: String = "",
        temperature: Double = 0.55,
        maxOutputTokens: Int = 512,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        preferFast: Boolean = false
    ): Result<String> = withContext(Dispatchers.Default) {
        if (!isDeviceSupported64Bit()) {
            return@withContext Result.failure(IllegalStateException("معالج الهاتف 32-بت ولا يدعم المحرك المحلي."))
        }
        if (!isEnabled()) {
            return@withContext Result.failure(IllegalStateException("النموذج المحلي موقوف حالياً من الإعدادات."))
        }
        if (installedVariants().isEmpty()) {
            return@withContext Result.failure(IllegalStateException("لم يتم تحميل نموذج الذكاء المحلي بعد من الإعدادات."))
        }
        val engine = ensureEngineLoaded(preferFast = preferFast)
            ?: return@withContext Result.failure(
                IllegalStateException(lastLoadErrorAr ?: "تعذّر تجهيز محرك الذكاء المحلي على الهاتف.")
            )
        return@withContext try {
            withTimeout(timeoutMs) {
                val convConfig = ConversationConfig(
                    systemInstruction = systemInstruction.trim().takeIf { it.isNotEmpty() }?.let { Contents.of(it) },
                    samplerConfig = SamplerConfig(
                        topK = 24,
                        topP = 0.9,
                        temperature = temperature.coerceIn(0.0, 1.5),
                        seed = 0
                    ),
                    maxOutputToken = maxOutputTokens.coerceIn(64, 2048)
                )
                engine.createConversation(convConfig).use { conversation ->
                    val buffer = StringBuilder()
                    conversation.sendMessageAsync(prompt).collect { chunk ->
                        val piece = extractMessageText(chunk)
                        if (piece.isNotEmpty()) {
                            buffer.append(piece)
                        }
                    }
                    val cleaned = stripReasoningTags(buffer.toString()).trim()
                    if (cleaned.isNotEmpty()) {
                        Result.success(cleaned)
                    } else {
                        Result.failure(IllegalStateException("أعاد النموذج المحلي استجابة فارغة."))
                    }
                }
            }
        } catch (ce: CancellationException) {
            if (ce is kotlinx.coroutines.TimeoutCancellationException) {
                Result.failure(IllegalStateException("انتهت مهلة التوليد المحلي (${timeoutMs / 1000} ث) — جرّب النسخة الأخف (0.6B)."))
            } else {
                throw ce
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Local LLM generation failed", t)
            Result.failure(IllegalStateException("تعذّر التوليد المحلي: ${t.localizedMessage ?: "الذاكرة غير كافية"}"))
        } finally {
            scheduleIdleUnload()
        }
    }

    @Suppress("DEPRECATION")
    suspend fun generateText(
        prompt: String,
        systemInstruction: String = "",
        temperature: Double = 0.55,
        maxOutputTokens: Int = 512,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        preferFast: Boolean = false
    ): String? = generateTextWithResult(
        prompt = prompt,
        systemInstruction = systemInstruction,
        temperature = temperature,
        maxOutputTokens = maxOutputTokens,
        timeoutMs = timeoutMs,
        preferFast = preferFast
    ).getOrNull()

    @Suppress("DEPRECATION")
    suspend fun generateChatStream(
        history: List<Pair<String, String>>,
        prompt: String,
        systemInstruction: String,
        temperature: Double = 0.65,
        maxOutputTokens: Int = 768,
        timeoutMs: Long = DEFAULT_CHAT_TIMEOUT_MS,
        preferFast: Boolean = false,
        onPartialText: (String) -> Unit
    ): String? = withContext(Dispatchers.Default) {
        val engine = ensureEngineLoaded(preferFast = preferFast) ?: return@withContext null
        return@withContext try {
            withTimeout(timeoutMs) {
                val initialMessages = buildList {
                    history.takeLast(MAX_LOCAL_HISTORY_TURNS).forEach { (role, text) ->
                        if (text.isBlank()) return@forEach
                        if (role.equals("model", ignoreCase = true) || role.equals("assistant", ignoreCase = true)) {
                            add(Message.model(text))
                        } else {
                            add(Message.user(text))
                        }
                    }
                }
                val convConfig = ConversationConfig(
                    systemInstruction = systemInstruction.trim().takeIf { it.isNotEmpty() }?.let { Contents.of(it) },
                    initialMessages = initialMessages,
                    samplerConfig = SamplerConfig(
                        topK = 28,
                        topP = 0.92,
                        temperature = temperature.coerceIn(0.0, 1.5),
                        seed = 0
                    ),
                    maxOutputToken = maxOutputTokens.coerceIn(64, 2048)
                )
                engine.createConversation(convConfig).use { conversation ->
                    val rawBuffer = StringBuilder()
                    var lastEmittedLen = 0
                    conversation.sendMessageAsync(prompt).collect { chunk ->
                        val piece = extractMessageText(chunk)
                        if (piece.isNotEmpty()) {
                            rawBuffer.append(piece)
                            val cleaned = stripReasoningTags(rawBuffer.toString())
                            if (cleaned.length > lastEmittedLen) {
                                lastEmittedLen = cleaned.length
                                onPartialText(cleaned)
                            }
                        }
                    }
                    val finalText = stripReasoningTags(rawBuffer.toString()).trim()
                    if (finalText.isNotEmpty() && lastEmittedLen == 0) {
                        onPartialText(finalText)
                    }
                    finalText.ifBlank { null }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Local LLM chat stream failed", t)
            null
        } finally {
            scheduleIdleUnload()
        }
    }

    /**
     * One-tap style rewrite (رسمي / ودي / مختصر / عراقي / خليجي / مصري).
     * Uses the downloaded local LLM when ready, or a crisp offline heuristic fallback otherwise.
     */
    suspend fun rewriteInStyle(text: String, style: LocalRewriteStyle): LocalAiToolResult {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return LocalAiToolResult("", false, "أدخل نصاً أولاً")
        }
        if (isReadyToRun()) {
            val out = generateText(
                prompt = "${style.instructionAr}\nأعد النص المُعاد صياغته فقط بدون شرح أو علامات تنصيص:\n$clean",
                systemInstruction = "أنت مساعد كتابة عربي ذكي. أعد الصياغة المطلوبة فقط بدون مقدمات.",
                temperature = 0.45,
                maxOutputTokens = 384
            )
            if (!out.isNullOrBlank()) {
                val polished = out.trim().removeSurrounding("\"").removeSurrounding("«", "»").trim()
                val variantName = activeEngineVariant?.shortLabelAr ?: selectedVariant().shortLabelAr
                return LocalAiToolResult(polished, true, "ذكاء محلي • $variantName")
            }
        }
        val fallback = fallbackRewriteInStyle(clean, style)
        return LocalAiToolResult(fallback, false, "صياغة محلية سريعة (بدون النموذج الكامل)")
    }

    /**
     * Summarizes a long conversation or paragraph into 2 crisp Arabic lines locally.
     */
    suspend fun summarizeConversation(text: String): LocalAiToolResult {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return LocalAiToolResult("", false, "أدخل نص المحادثة أولاً")
        }
        if (isReadyToRun()) {
            val out = generateText(
                prompt = "لخّص المحادثة أو النص التالي في سطرين فقط باللغة العربية الواضحة بدون مقدمات:\n$clean",
                systemInstruction = "أنت ملخص محادثات ذكي. أعد خلاصة دقيقة من سطرين فقط.",
                temperature = 0.3,
                maxOutputTokens = 256
            )
            if (!out.isNullOrBlank()) {
                val variantName = activeEngineVariant?.shortLabelAr ?: selectedVariant().shortLabelAr
                return LocalAiToolResult(out.trim(), true, "تلخيص محلي • $variantName")
            }
        }
        val fallback = fallbackSummarizeTwoLines(clean)
        return LocalAiToolResult(fallback, false, "تلخيص محلي سريع (بدون النموذج الكامل)")
    }

    /**
     * Contextual smart translation (e.g. colloquial Iraqi Arabic -> natural English).
     */
    suspend fun contextualTranslate(text: String, target: LocalTranslateTarget): LocalAiToolResult {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return LocalAiToolResult("", false, "أدخل نصاً للترجمة أولاً")
        }
        if (isReadyToRun()) {
            val out = generateText(
                prompt = "${target.instructionAr}\nأعد الترجمة فقط بدون أي شرح أو مقدمات:\n$clean",
                systemInstruction = "أنت مترجم محترف يتقن اللهجات العربية (خصوصاً العراقية) والإنجليزية والصينية.",
                temperature = 0.25,
                maxOutputTokens = 384
            )
            if (!out.isNullOrBlank()) {
                val cleaned = out.trim().removeSurrounding("\"").removeSurrounding("«", "»").trim()
                val variantName = activeEngineVariant?.shortLabelAr ?: selectedVariant().shortLabelAr
                return LocalAiToolResult(cleaned, true, "ترجمة ذكية محلية • $variantName")
            }
        }
        return LocalAiToolResult(
            outputText = clean,
            usedLocalLlm = false,
            badgeAr = "نزّل أحد النموذجين المحليين لتفعيل الترجمة بالسياق بدون نت"
        )
    }

    private fun extractMessageText(message: Message): String {
        val parts = message.contents.contents
        if (parts.isEmpty()) return ""
        val sb = StringBuilder()
        for (part in parts) {
            if (part is Content.Text) {
                sb.append(part.text)
            }
        }
        return sb.toString()
    }

    private fun totalBytesKey(variant: LocalLlmModelVariant): String = "local_llm_total_${variant.id}"

    companion object {
        private const val TAG = "LocalLlmModelManager"
        private const val PREFS_NAME = "mr_keyboard_local_llm"
        private const val KEY_ENABLED = "local_llm_enabled"
        private const val KEY_AUTO_UNLOAD_IDLE = "local_llm_auto_unload_idle"
        private const val KEY_SELECTED_VARIANT = "local_llm_selected_variant"
        private const val KEY_EXECUTION_MODE = "local_llm_execution_mode"

        const val DIR_NAME = "local_llm"
        private const val CACHE_DIR_NAME = "local_llm_cache"
        const val MODEL_DISPLAY_NAME = "Qwen 2.5 (1.5B) الكامل"
        const val MODEL_FILE_NAME = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
        const val MODEL_DOWNLOAD_URL =
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/$MODEL_FILE_NAME"

        const val EXPECTED_SIZE_BYTES = 1_597_922_856L
        const val MIN_VALID_MODEL_BYTES = 1_000_000_000L
        const val IDLE_UNLOAD_TIMEOUT_MS = 60_000L
        private const val FREE_SPACE_BUFFER_BYTES = 200L * 1024L * 1024L
        private const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
        private const val MAX_REDIRECTS = 6
        private const val DEFAULT_TIMEOUT_MS = 45_000L
        private const val DEFAULT_CHAT_TIMEOUT_MS = 65_000L
        private const val MAX_LOCAL_HISTORY_TURNS = 4

        private val THINK_TAG_REGEX = Regex("<think>.*?</think>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val UNCLOSED_THINK_REGEX = Regex("<think>.*$", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

        fun stripReasoningTags(raw: String): String {
            if (!raw.contains("<think", ignoreCase = true)) return raw
            return raw.replace(THINK_TAG_REGEX, "").replace(UNCLOSED_THINK_REGEX, "")
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            if (gb >= 1.0) {
                return String.format(Locale.US, "%.2f GB", gb)
            }
            val mb = bytes / (1024.0 * 1024.0)
            if (mb >= 1.0) {
                return String.format(Locale.US, "%.0f MB", mb)
            }
            val kb = (bytes / 1024L).coerceAtLeast(1L)
            return "$kb KB"
        }

        /**
         * Fast deterministic 2-line summary fallback when no offline LLM model is downloaded yet.
         */
        fun fallbackSummarizeTwoLines(text: String): String {
            val clean = text.trim()
            if (clean.isEmpty()) return ""
            val segments = clean
                .split(Regex("[\\n.!؟?!؛]+"))
                .map { it.trim() }
                .filter { it.length >= 6 }
                .distinct()
            return when {
                segments.isEmpty() -> clean.take(140)
                segments.size == 1 -> segments.first().take(140)
                else -> "${segments.first().take(110)}\n${segments.last().take(110)}"
            }
        }

        /**
         * Fast deterministic rewrite fallback when no offline LLM model is downloaded yet.
         */
        fun fallbackRewriteInStyle(text: String, style: LocalRewriteStyle): String {
            val clean = text.trim()
            if (clean.isEmpty()) return ""
            return when (style) {
                LocalRewriteStyle.FORMAL -> "تحية طيبة، $clean."
                LocalRewriteStyle.FRIENDLY -> "أهلاً يا غالي، $clean 😊"
                LocalRewriteStyle.SHORT -> clean.split(Regex("[\\n.!؟]+")).firstOrNull()?.trim()?.take(90) ?: clean.take(90)
                LocalRewriteStyle.IRAQI -> "هلا عيني، $clean"
                LocalRewriteStyle.GULF -> "حياك الله، $clean"
                LocalRewriteStyle.EGYPTIAN -> "أهلاً بيك، $clean"
            }
        }

        @Volatile
        private var instance: LocalLlmModelManager? = null

        fun getInstance(context: Context): LocalLlmModelManager {
            return instance ?: synchronized(this) {
                instance ?: LocalLlmModelManager(context.applicationContext).also { instance = it }
            }
        }

        fun loadedOrNull(): LocalLlmModelManager? = instance
    }
}
