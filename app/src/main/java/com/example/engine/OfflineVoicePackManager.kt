package com.example.engine

import android.content.Context
import android.os.Build
import android.speech.SpeechRecognizer
import com.example.data.preferences.KeyboardLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Lightweight offline voice pack manager backed by Android's built-in On-Device SpeechRecognizer
 * and ExtraPackManager — zero heavy native Vosk/JNA `.so` binaries in the APK.
 */
class OfflineVoicePackManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    private val voiceRootDir: File
        get() = File(File(appContext.filesDir, "extra_packs"), "voice")

    private val _isArabicReady = MutableStateFlow(false)
    val isArabicReady: StateFlow<Boolean> = _isArabicReady.asStateFlow()

    private val _isEnglishReady = MutableStateFlow(false)
    val isEnglishReady: StateFlow<Boolean> = _isEnglishReady.asStateFlow()

    private val _isPackReady = MutableStateFlow(false)
    val isPackReady: StateFlow<Boolean> = _isPackReady.asStateFlow()

    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading.asStateFlow()

    private val _downloadProgress = MutableStateFlow(0f)
    val downloadProgress: StateFlow<Float> = _downloadProgress.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        refreshPackAvailability()
    }

    fun getModelDirectory(language: KeyboardLanguage): File? {
        val dir = File(voiceRootDir, language.code)
        return if (hasOfflineModel(language) && dir.isDirectory) dir else null
    }

    fun hasOfflineModel(language: KeyboardLanguage): Boolean {
        val packReady = File(voiceRootDir, ExtraPackManager.READY_MARKER).isFile
        val langDirReady = File(File(voiceRootDir, language.code), ExtraPackManager.READY_MARKER).isFile
        return packReady || langDirReady || isSystemOnDeviceSpeechSupported()
    }

    fun isSystemOnDeviceSpeechSupported(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            try {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            } catch (_: Throwable) {
                false
            }
    }

    fun isSystemSpeechSupported(): Boolean {
        return try {
            SpeechRecognizer.isRecognitionAvailable(appContext) || isSystemOnDeviceSpeechSupported()
        } catch (_: Throwable) {
            false
        }
    }

    fun refreshPackAvailability() {
        val packMarker = File(voiceRootDir, ExtraPackManager.READY_MARKER).isFile
        val arReady = packMarker ||
            File(File(voiceRootDir, KeyboardLanguage.ARABIC.code), ExtraPackManager.READY_MARKER).isFile
        val enReady = packMarker ||
            File(File(voiceRootDir, KeyboardLanguage.ENGLISH.code), ExtraPackManager.READY_MARKER).isFile
        _isArabicReady.value = arReady
        _isEnglishReady.value = enReady
        _isPackReady.value = arReady && enReady
        if (!_isDownloading.value) {
            _statusMessage.value = when {
                arReady && enReady -> "حزمة الصوت بدون نت جاهزة بالكامل (محرك النظام الخفيف)"
                isSystemOnDeviceSpeechSupported() -> "محرك الصوت على الجهاز جاهز • اضغط لتفعيل الحزمة الإضافية"
                else -> null
            }
        }
    }

    fun downloadOfflineVoicePack(priorityLanguage: KeyboardLanguage = KeyboardLanguage.ARABIC) {
        if (_isDownloading.value) return
        _isDownloading.value = true
        _downloadProgress.value = 0.25f
        _statusMessage.value = "جارٍ تجهيز حزمة الصوت (عربي + إنجليزي)..."

        downloadJob = scope.launch {
            try {
                val res = ExtraPackManager.getInstance(appContext).installVoicePackNow()
                if (res.isSuccess) {
                    _downloadProgress.value = 1f
                    refreshPackAvailability()
                    _statusMessage.value = "حزمة الصوت بدون نت جاهزة بالكامل ✓"
                } else {
                    refreshPackAvailability()
                    _statusMessage.value = "تعذر تفعيل حزمة الصوت على هذا الجهاز"
                }
            } finally {
                _isDownloading.value = false
            }
        }
    }

    fun installedSizeBytes(): Long {
        if (!voiceRootDir.exists()) return 0L
        return voiceRootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun deleteOfflineModels() {
        downloadJob?.cancel()
        downloadJob = null
        _isDownloading.value = false
        _downloadProgress.value = 0f
        if (voiceRootDir.exists()) {
            voiceRootDir.deleteRecursively()
        }
        refreshPackAvailability()
        _statusMessage.value = "تم حذف حزمة الصوت لتوفير المساحة"
    }

    internal fun extractZipStrippingRoot(zipFile: File, targetDir: File) {
        targetDir.mkdirs()
        val canonicalTarget = targetDir.canonicalFile
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            val buffer = ByteArray(16 * 1024)
            var entry = zis.nextEntry
            while (entry != null) {
                val cleanName = entry.name.trimStart('/')
                val relativePath = if ('/' in cleanName) {
                    cleanName.substringAfter('/')
                } else {
                    cleanName
                }
                if (relativePath.isNotEmpty()) {
                    val outFile = File(canonicalTarget, relativePath).canonicalFile
                    if (!outFile.path.startsWith(canonicalTarget.path + File.separator)) {
                        throw SecurityException("Invalid zip entry path: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val count = zis.read(buffer)
                                if (count < 0) break
                                fos.write(buffer, 0, count)
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    companion object {
        @Volatile
        private var instance: OfflineVoicePackManager? = null

        fun getInstance(context: Context): OfflineVoicePackManager {
            return instance ?: synchronized(this) {
                instance ?: OfflineVoicePackManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
