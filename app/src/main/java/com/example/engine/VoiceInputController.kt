package com.example.engine

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.data.preferences.KeyboardLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class VoiceListeningMode {
    IDLE,
    HOLD_TO_TALK,
    CONTINUOUS
}

/**
 * Lightweight voice input controller powered by Android's native On-Device SpeechRecognizer
 * (Android 13+) with automatic fallback to offline-preferred system SpeechRecognizer.
 * Zero native `.so` bloat in the APK.
 */
class VoiceInputController(
    private val context: Context,
    private val onPartialSpeech: (String) -> Unit,
    private val onFinalSpeech: (String) -> Unit,
    private val onFinishSpeechSession: () -> Unit,
    private val onPermissionRequired: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val packManager = OfflineVoicePackManager.getInstance(context)

    private var androidRecognizer: SpeechRecognizer? = null
    private var currentLanguage: KeyboardLanguage = KeyboardLanguage.ARABIC

    @Volatile
    private var listeningLevelPercent: Int = 75

    private val _mode = MutableStateFlow(VoiceListeningMode.IDLE)
    val mode: StateFlow<VoiceListeningMode> = _mode.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun setListeningLevelPercent(percent: Int) {
        listeningLevelPercent = percent.coerceIn(10, 100)
    }

    private val restartRunnable = Runnable {
        if (_mode.value == VoiceListeningMode.CONTINUOUS) {
            beginRecognitionSession()
        }
    }

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startHoldToTalk(language: KeyboardLanguage) {
        currentLanguage = language
        if (!ensureReadyOrNotify()) return
        mainHandler.removeCallbacks(restartRunnable)
        _mode.value = VoiceListeningMode.HOLD_TO_TALK
        _statusMessage.value = "تحدث الآن..."
        beginRecognitionSession()
    }

    fun startContinuous(language: KeyboardLanguage) {
        currentLanguage = language
        if (!ensureReadyOrNotify()) return
        mainHandler.removeCallbacks(restartRunnable)
        _mode.value = VoiceListeningMode.CONTINUOUS
        _statusMessage.value = "استماع مستمر • اضغط مرة للإيقاف"
        beginRecognitionSession()
    }

    fun stop() {
        mainHandler.removeCallbacks(restartRunnable)
        val wasActive = _mode.value != VoiceListeningMode.IDLE
        _mode.value = VoiceListeningMode.IDLE
        _statusMessage.value = null

        mainHandler.post {
            try {
                androidRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            if (wasActive) {
                onFinishSpeechSession()
            }
        }
    }

    fun release() {
        mainHandler.removeCallbacks(restartRunnable)
        _mode.value = VoiceListeningMode.IDLE
        _statusMessage.value = null

        mainHandler.post {
            try {
                androidRecognizer?.destroy()
            } catch (_: Exception) {
            }
            androidRecognizer = null
        }
    }

    private fun ensureReadyOrNotify(): Boolean {
        if (!hasRecordAudioPermission()) {
            _mode.value = VoiceListeningMode.IDLE
            _statusMessage.value = "يرجى منح صلاحية الميكروفون للبحث الصوتي"
            onPermissionRequired()
            return false
        }
        if (!packManager.isSystemSpeechSupported()) {
            _mode.value = VoiceListeningMode.IDLE
            _statusMessage.value = "خدمة التعرف الصوتي غير متوفرة على هذا الجهاز"
            return false
        }
        return true
    }

    private fun beginRecognitionSession() {
        mainHandler.post {
            if (_mode.value == VoiceListeningMode.IDLE) return@post
            try {
                if (androidRecognizer == null) {
                    val recognizer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
                    ) {
                        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                    } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
                        SpeechRecognizer.createSpeechRecognizer(context)
                    } else {
                        null
                    }
                    if (recognizer == null) {
                        _mode.value = VoiceListeningMode.IDLE
                        _statusMessage.value = "فعّل حزمة الصوت من الإعدادات"
                        onFinishSpeechSession()
                        return@post
                    }
                    recognizer.setRecognitionListener(androidListener)
                    androidRecognizer = recognizer
                }

                val langTag = if (currentLanguage == KeyboardLanguage.ARABIC) "ar-SA" else "en-US"
                val clampedLevel = listeningLevelPercent.coerceIn(10, 100)
                val completeSilenceMs = 900L + (clampedLevel * 18L)
                val possibleSilenceMs = 700L + (clampedLevel * 14L)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, completeSilenceMs)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, possibleSilenceMs)
                }
                androidRecognizer?.startListening(intent)
            } catch (_: Exception) {
                _mode.value = VoiceListeningMode.IDLE
                _statusMessage.value = "تعذر تشغيل الميكروفون"
                onFinishSpeechSession()
            }
        }
    }

    private val androidListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (_mode.value == VoiceListeningMode.HOLD_TO_TALK) {
                _statusMessage.value = "تحدث الآن..."
            } else if (_mode.value == VoiceListeningMode.CONTINUOUS) {
                _statusMessage.value = "استماع مستمر • اضغط مرة للإيقاف"
            }
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    _mode.value = VoiceListeningMode.IDLE
                    _statusMessage.value = "يرجى السماح بصلاحية الميكروفون"
                    onFinishSpeechSession()
                    onPermissionRequired()
                }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                    _mode.value = VoiceListeningMode.IDLE
                    _statusMessage.value = "فعّل حزمة الصوت الإضافية أو تحقق من الاتصال"
                    onFinishSpeechSession()
                }
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    if (_mode.value == VoiceListeningMode.CONTINUOUS) {
                        mainHandler.removeCallbacks(restartRunnable)
                        mainHandler.postDelayed(restartRunnable, 220L)
                    } else {
                        _mode.value = VoiceListeningMode.IDLE
                        _statusMessage.value = null
                        onFinishSpeechSession()
                    }
                }
                else -> {
                    if (_mode.value == VoiceListeningMode.CONTINUOUS) {
                        mainHandler.removeCallbacks(restartRunnable)
                        mainHandler.postDelayed(restartRunnable, 400L)
                    } else {
                        _mode.value = VoiceListeningMode.IDLE
                        _statusMessage.value = null
                        onFinishSpeechSession()
                    }
                }
            }
        }

        override fun onResults(results: Bundle?) {
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                onFinalSpeech(text)
            } else {
                onFinishSpeechSession()
            }
            if (_mode.value == VoiceListeningMode.CONTINUOUS) {
                mainHandler.removeCallbacks(restartRunnable)
                mainHandler.postDelayed(restartRunnable, 160L)
            } else {
                _mode.value = VoiceListeningMode.IDLE
                _statusMessage.value = null
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (_mode.value == VoiceListeningMode.IDLE) return
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                onPartialSpeech(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    companion object {
        internal fun extractVoskField(jsonText: String?, fieldName: String): String {
            if (jsonText.isNullOrBlank()) return ""
            return try {
                JSONObject(jsonText).optString(fieldName, "").trim()
            } catch (_: Throwable) {
                ""
            }
        }
    }
}
