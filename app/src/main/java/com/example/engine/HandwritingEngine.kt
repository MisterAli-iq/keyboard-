package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.example.data.preferences.KeyboardLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ThinkingConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class InkPoint(val x: Float, val y: Float, val t: Long)

enum class InkModelState {
    CHECKING,
    NOT_DOWNLOADED,
    DOWNLOADING,
    READY,
    UNAVAILABLE
}

data class HandwritingRecognitionResult(
    val candidates: List<String>,
    val usedMlKit: Boolean
)

/**
 * Lightweight handwriting recognizer — removes 31 MB native ML Kit Digital Ink `.so` libraries
 * by combining Firebase AI Logic Vision recognition (for full cursive Arabic & English words)
 * with instant zero-latency offline geometric stroke classification.
 */
class HandwritingEngine(private val appContext: Context? = null) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _arabicModelState = MutableStateFlow(InkModelState.NOT_DOWNLOADED)
    val arabicModelState: StateFlow<InkModelState> = _arabicModelState.asStateFlow()

    private val _englishModelState = MutableStateFlow(InkModelState.NOT_DOWNLOADED)
    val englishModelState: StateFlow<InkModelState> = _englishModelState.asStateFlow()

    private val visionModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                temperature = 0.0f
                maxOutputTokens = 48
                thinkingConfig = ThinkingConfig.Builder()
                    .setThinkingLevel(ThinkingLevel.MINIMAL)
                    .build()
            }
        )
    }

    fun refreshModelStatuses() {
        val ctx = appContext
        val ready = if (ctx != null) {
            ExtraPackManager.getInstance(ctx).isHandwritingPackInstalled()
        } else {
            _arabicModelState.value == InkModelState.READY
        }
        val state = if (ready) InkModelState.READY else InkModelState.NOT_DOWNLOADED
        _arabicModelState.value = state
        _englishModelState.value = state
    }

    fun downloadModel(language: KeyboardLanguage) {
        val ctx = appContext
        if (ctx == null) {
            if (language == KeyboardLanguage.ARABIC) _arabicModelState.value = InkModelState.READY
            else _englishModelState.value = InkModelState.READY
            return
        }
        _arabicModelState.value = InkModelState.DOWNLOADING
        _englishModelState.value = InkModelState.DOWNLOADING
        scope.launch {
            val res = ExtraPackManager.getInstance(ctx).installHandwritingPackNow()
            val next = if (res.isSuccess) InkModelState.READY else InkModelState.NOT_DOWNLOADED
            _arabicModelState.value = next
            _englishModelState.value = next
        }
    }

    fun deleteDownloadedModels() {
        appContext?.let { ctx ->
            val dir = ExtraPackManager.getInstance(ctx).handwritingDir
            if (dir.exists()) dir.deleteRecursively()
            ExtraPackManager.getInstance(ctx).refreshStatus()
        }
        _arabicModelState.value = InkModelState.NOT_DOWNLOADED
        _englishModelState.value = InkModelState.NOT_DOWNLOADED
    }

    suspend fun recognize(
        strokes: List<List<InkPoint>>,
        language: KeyboardLanguage
    ): HandwritingRecognitionResult = withContext(Dispatchers.IO) {
        if (strokes.isEmpty()) return@withContext HandwritingRecognitionResult(emptyList(), usedMlKit = false)

        val state = if (language == KeyboardLanguage.ARABIC) _arabicModelState.value else _englishModelState.value
        if (state == InkModelState.READY) {
            val aiCandidates = recognizeWithAiVision(strokes, language)
            if (aiCandidates.isNotEmpty()) {
                return@withContext HandwritingRecognitionResult(aiCandidates.take(5), usedMlKit = true)
            }
        }

        // Instant pure-Kotlin geometric stroke recognizer when offline or before pack installs
        val localCandidates = LocalStrokeClassifier.classify(strokes, language)
        HandwritingRecognitionResult(localCandidates, usedMlKit = false)
    }

    private suspend fun recognizeWithAiVision(
        strokes: List<List<InkPoint>>,
        language: KeyboardLanguage
    ): List<String> {
        val bitmap = renderStrokesToBitmap(strokes) ?: return emptyList()
        return try {
            val langName = if (language == KeyboardLanguage.ARABIC) "Arabic" else "English"
            val promptText = "Read this handwritten $langName letter or word. " +
                "Return ONLY up to 4 most likely candidates separated by | with zero explanation."
            val response = withTimeoutOrNull(3_200L) {
                visionModel.generateContent(
                    content {
                        image(bitmap)
                        text(promptText)
                    }
                )
            }
            val raw = response?.text?.trim().orEmpty()
            if (raw.isBlank()) {
                emptyList()
            } else {
                raw.split('|', '\n', ',', '،')
                    .map { it.trim().trim('"', '\'', '.', ' ') }
                    .filter { it.isNotEmpty() && it.length <= 28 }
                    .distinct()
                    .take(5)
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            bitmap.recycle()
        }
    }

    private fun renderStrokesToBitmap(strokes: List<List<InkPoint>>): Bitmap? {
        val allPoints = strokes.flatten()
        if (allPoints.isEmpty()) return null
        val minX = allPoints.minOf { it.x }
        val maxX = allPoints.maxOf { it.x }
        val minY = allPoints.minOf { it.y }
        val maxY = allPoints.maxOf { it.y }
        val srcW = max(12f, maxX - minX)
        val srcH = max(12f, maxY - minY)

        val width = 320
        val height = 160
        val pad = 18f
        val scale = min((width - pad * 2f) / srcW, (height - pad * 2f) / srcH)
        val offsetX = (width - srcW * scale) / 2f - minX * scale
        val offsetY = (height - srcH * scale) / 2f - minY * scale

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }

        strokes.forEach { pts ->
            if (pts.size == 1) {
                canvas.drawCircle(pts[0].x * scale + offsetX, pts[0].y * scale + offsetY, 4.5f, dotPaint)
            } else if (pts.size >= 2) {
                val path = Path()
                path.moveTo(pts[0].x * scale + offsetX, pts[0].y * scale + offsetY)
                for (i in 1 until pts.size) {
                    path.lineTo(pts[i].x * scale + offsetX, pts[i].y * scale + offsetY)
                }
                canvas.drawPath(path, paint)
            }
        }
        return bitmap
    }
}

/**
 * Pure Kotlin geometric stroke classifier used as an instant offline fallback.
 */
object LocalStrokeClassifier {

    fun classify(strokes: List<List<InkPoint>>, language: KeyboardLanguage): List<String> {
        val validStrokes = strokes.filter { it.size >= 2 }
        if (validStrokes.isEmpty()) {
            return if (strokes.isNotEmpty()) listOf(".") else emptyList()
        }

        val allPoints = validStrokes.flatten()
        val minX = allPoints.minOf { it.x }
        val maxX = allPoints.maxOf { it.x }
        val minY = allPoints.minOf { it.y }
        val maxY = allPoints.maxOf { it.y }
        val width = max(1f, maxX - minX)
        val height = max(1f, maxY - minY)
        val aspect = width / height

        val primary = validStrokes.first()
        val start = primary.first()
        val end = primary.last()
        val dx = end.x - start.x
        val dy = end.y - start.y
        val pathLength = strokeLength(primary)
        val directDist = hypot(dx, dy).coerceAtLeast(1f)
        val straightness = directDist / pathLength.coerceAtLeast(1f)
        val closedLoop = directDist < max(width, height) * 0.35f && pathLength > max(width, height) * 1.8f

        val mid = primary[primary.size / 2]
        val angle1 = atan2(mid.y - start.y, mid.x - start.x)
        val angle2 = atan2(end.y - mid.y, end.x - mid.x)
        val turnAngle = abs(normalizeAngle(angle2 - angle1))

        return if (language == KeyboardLanguage.ARABIC) {
            classifyArabic(validStrokes.size, aspect, dx, dy, straightness, closedLoop, turnAngle, width, height)
        } else {
            classifyEnglish(validStrokes.size, aspect, dx, dy, straightness, closedLoop, turnAngle)
        }
    }

    private fun classifyArabic(
        strokeCount: Int,
        aspect: Float,
        dx: Float,
        dy: Float,
        straightness: Float,
        closedLoop: Boolean,
        turnAngle: Float,
        width: Float,
        height: Float
    ): List<String> {
        if (strokeCount == 1) {
            return when {
                closedLoop -> listOf("ه", "م", "و", "٥")
                straightness > 0.85f && aspect < 0.45f -> listOf("ا", "ل", "١")
                straightness > 0.82f && aspect > 2.0f -> listOf("ـ", "ب", "د")
                dy > 0 && dx < 0 && turnAngle > 0.8f -> listOf("ر", "و", "د", "ل")
                dx > 0 && dy > 0 && turnAngle > 1.0f -> listOf("ع", "ح", "ج")
                dx < 0 && abs(dy) < height * 0.5f -> listOf("س", "ل", "ن")
                else -> listOf("م", "ن", "و", "س")
            }
        }
        if (strokeCount == 2) {
            return when {
                aspect < 0.65f -> listOf("أ", "إ", "ل", "لا")
                closedLoop -> listOf("ة", "ق", "ف")
                dy > 0 -> listOf("ب", "ن", "ي", "ف")
                else -> listOf("ت", "ق", "ك", "خ")
            }
        }
        return when {
            strokeCount == 3 -> listOf("ت", "ي", "ث", "ش")
            else -> listOf("ش", "ث", "پ", "چ")
        }
    }

    private fun classifyEnglish(
        strokeCount: Int,
        aspect: Float,
        dx: Float,
        dy: Float,
        straightness: Float,
        closedLoop: Boolean,
        turnAngle: Float
    ): List<String> {
        if (strokeCount == 1) {
            return when {
                closedLoop && aspect in 0.65f..1.45f -> listOf("o", "0", "a", "d")
                closedLoop -> listOf("e", "a", "g", "8")
                straightness > 0.86f && aspect < 0.4f -> listOf("l", "I", "1")
                straightness > 0.85f && aspect > 2.2f -> listOf("-", "_")
                dy > 0 && dx > 0 && turnAngle > 1.1f -> listOf("L", "c", "u")
                dy < 0 && dx > 0 && turnAngle > 1.2f -> listOf("n", "h", "r")
                dx < 0 && dy > 0 && turnAngle > 1.1f -> listOf("c", "s", "z")
                dx > 0 && dy > 0 -> listOf("v", "s", "w", "m")
                else -> listOf("a", "e", "s", "r")
            }
        }
        if (strokeCount == 2) {
            return when {
                aspect < 0.55f -> listOf("i", "j", "t", "!")
                straightness > 0.7f -> listOf("x", "t", "k", "+")
                else -> listOf("k", "d", "p", "b")
            }
        }
        return when (strokeCount) {
            3 -> listOf("A", "H", "F", "E")
            else -> listOf("E", "M", "W", "B")
        }
    }

    private fun strokeLength(points: List<InkPoint>): Float {
        var sum = 0f
        for (i in 1 until points.size) {
            sum += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        return sum
    }

    private fun normalizeAngle(angle: Float): Float {
        var a = angle
        while (a > Math.PI) a -= (2 * Math.PI).toFloat()
        while (a < -Math.PI) a += (2 * Math.PI).toFloat()
        return a
    }
}
