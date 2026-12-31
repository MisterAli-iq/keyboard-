package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import com.example.data.preferences.MrCaptureSourceLanguage
import com.example.data.preferences.MrCaptureTargetLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicReference

/**
 * Shared intent action and extra names for Mr floating capture overlay & notification shortcut.
 */
object MrOverlayActions {
    const val ACTION_START_EXTERNAL_DRAG = "com.example.mr.action.START_EXTERNAL_DRAG"
    const val ACTION_UPDATE_EXTERNAL_DRAG = "com.example.mr.action.UPDATE_EXTERNAL_DRAG"
    const val ACTION_FINISH_EXTERNAL_DRAG = "com.example.mr.action.FINISH_EXTERNAL_DRAG"
    const val ACTION_CANCEL_EXTERNAL_DRAG = "com.example.mr.action.CANCEL_EXTERNAL_DRAG"
    const val ACTION_PIN_FLOATING = "com.example.mr.action.PIN_FLOATING"
    const val ACTION_UNPIN_FLOATING = "com.example.mr.action.UNPIN_FLOATING"
    const val ACTION_TOGGLE_FROM_NOTIFICATION = "com.example.mr.action.TOGGLE_FROM_NOTIFICATION"
    const val ACTION_SHOW_NOTIFICATION = "com.example.mr.action.SHOW_NOTIFICATION"
    const val ACTION_HIDE_NOTIFICATION = "com.example.mr.action.HIDE_NOTIFICATION"
    const val ACTION_CAPTURE_REGION = "com.example.mr.action.CAPTURE_REGION"
    const val ACTION_KEYBOARD_HIDDEN = "com.example.mr.action.KEYBOARD_HIDDEN"
    const val ACTION_SYNC_SETTINGS = "com.example.mr.action.SYNC_SETTINGS"
    const val ACTION_RELEASE_PROJECTION = "com.example.mr.action.RELEASE_PROJECTION"
    const val ACTION_CAPTURE_SMART_REPLY_SCREEN = "com.example.mr.action.CAPTURE_SMART_REPLY_SCREEN"

    const val EXTRA_SCREEN_X = "extra_screen_x"
    const val EXTRA_SCREEN_Y = "extra_screen_y"
    const val EXTRA_RECT_LEFT = "extra_rect_left"
    const val EXTRA_RECT_TOP = "extra_rect_top"
    const val EXTRA_RECT_RIGHT = "extra_rect_right"
    const val EXTRA_RECT_BOTTOM = "extra_rect_bottom"
    const val EXTRA_KEEP_FLOATING_AFTER_CAPTURE = "extra_keep_floating_after_capture"
    const val EXTRA_FOLLOWUP_ACTION = "extra_followup_action"
    const val EXTRA_REQUEST_OVERLAY = "extra_request_overlay"
    const val EXTRA_REQUEST_MEDIA_PROJECTION = "extra_request_media_projection"
    const val EXTRA_REQUEST_NOTIFICATIONS = "extra_request_notifications"
}

/**
 * In-process bridge connecting the floating Mr capture service with the active IME service:
 * - Allows inserting captured or translated text directly into the active editor without closing the keyboard.
 * - Holds the ephemeral MediaProjection permission token strictly in memory (never written to disk).
 */
object MrCapturedTextBridge {
    private val _insertTextEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val insertTextEvents: SharedFlow<String> = _insertTextEvents.asSharedFlow()

    private val _floatingPinned = MutableStateFlow(false)
    val floatingPinned: StateFlow<Boolean> = _floatingPinned.asStateFlow()

    private val _mrDockSlotScreenRect = MutableStateFlow<Rect?>(null)
    val mrDockSlotScreenRect: StateFlow<Rect?> = _mrDockSlotScreenRect.asStateFlow()

    private val _hoveringDockSlot = MutableStateFlow(false)
    val hoveringDockSlot: StateFlow<Boolean> = _hoveringDockSlot.asStateFlow()

    private val _pendingImeTool = MutableStateFlow<com.example.data.preferences.ToolbarToolId?>(null)
    val pendingImeTool: StateFlow<com.example.data.preferences.ToolbarToolId?> = _pendingImeTool.asStateFlow()

    private val _smartReplyScreenCaptureEvents = MutableSharedFlow<FrameCaptureResult>(extraBufferCapacity = 2)
    val smartReplyScreenCaptureEvents: SharedFlow<FrameCaptureResult> = _smartReplyScreenCaptureEvents.asSharedFlow()

    @Volatile
    private var projectionResultCode: Int? = null

    @Volatile
    private var projectionResultData: Intent? = null

    @Volatile
    private var activeMediaProjection: MediaProjection? = null

    @Volatile
    private var permissionPromptLaunchedAtMs: Long = 0L

    fun requestPendingImeTool(tool: com.example.data.preferences.ToolbarToolId) {
        _pendingImeTool.value = tool
    }

    fun consumePendingImeTool(): com.example.data.preferences.ToolbarToolId? {
        val current = _pendingImeTool.value
        _pendingImeTool.value = null
        return current
    }

    fun emitInsertText(text: String) {
        if (text.isNotEmpty()) {
            _insertTextEvents.tryEmit(text)
        }
    }

    fun emitSmartReplyCapturedFrame(result: FrameCaptureResult) {
        _smartReplyScreenCaptureEvents.tryEmit(result)
    }

    fun setFloatingPinned(pinned: Boolean) {
        _floatingPinned.value = pinned
        if (!pinned) {
            _hoveringDockSlot.value = false
        }
    }

    fun updateMrDockSlotScreenRect(rect: Rect?) {
        _mrDockSlotScreenRect.value = rect?.let { Rect(it) }
    }

    fun setHoveringDockSlot(hovering: Boolean) {
        _hoveringDockSlot.value = hovering
    }

    fun isPointOverDockSlot(screenX: Float, screenY: Float, marginPx: Int): Boolean {
        val rect = _mrDockSlotScreenRect.value ?: return false
        return screenX >= rect.left - marginPx &&
            screenX <= rect.right + marginPx &&
            screenY >= rect.top - marginPx &&
            screenY <= rect.bottom + marginPx
    }

    fun markPermissionPromptInFlight(inFlight: Boolean, nowMs: Long = System.currentTimeMillis()) {
        permissionPromptLaunchedAtMs = if (inFlight) nowMs else 0L
    }

    fun isPermissionPromptInFlight(nowMs: Long = System.currentTimeMillis()): Boolean {
        val launched = permissionPromptLaunchedAtMs
        return launched > 0L && (nowMs - launched) in 0L..12_000L
    }

    fun storeMediaProjectionGrant(resultCode: Int, data: Intent) {
        projectionResultCode = resultCode
        projectionResultData = Intent(data)
        permissionPromptLaunchedAtMs = 0L
    }

    fun getMediaProjectionGrant(): Pair<Int, Intent>? {
        val code = projectionResultCode ?: return null
        val data = projectionResultData ?: return null
        return code to Intent(data)
    }

    fun hasMediaProjectionGrant(): Boolean =
        activeMediaProjection != null || (projectionResultCode != null && projectionResultData != null)

    fun isPermanentScreenCaptureReady(): Boolean =
        com.example.overlay.MrScreenCaptureAccessibilityService.isReady()

    fun hasAnyScreenCapturePermission(): Boolean =
        isPermanentScreenCaptureReady() || hasMediaProjectionGrant()

    fun setActiveMediaProjection(projection: MediaProjection?) {
        activeMediaProjection = projection
        if (projection != null) {
            // Once converted into a live MediaProjection, consume the one-time Intent token
            // so Android 14+ never attempts a duplicate getMediaProjection(code, data) call.
            projectionResultCode = null
            projectionResultData = null
            permissionPromptLaunchedAtMs = 0L
        }
    }

    fun getActiveMediaProjection(): MediaProjection? = activeMediaProjection

    fun clearMediaProjectionGrant() {
        runCatching { activeMediaProjection?.stop() }
        activeMediaProjection = null
        projectionResultCode = null
        projectionResultData = null
        permissionPromptLaunchedAtMs = 0L
    }
}

sealed interface FrameCaptureResult {
    data class Success(val bitmap: Bitmap) : FrameCaptureResult
    data object ProjectionRevoked : FrameCaptureResult
    data object Failed : FrameCaptureResult
}

sealed interface ScreenOcrResult {
    data class Success(val text: String) : ScreenOcrResult
    data object NoTextFound : ScreenOcrResult
    data class Error(val message: String) : ScreenOcrResult
}

data class LensSurfacePalette(
    val fillColorArgb: Int,
    val textColorArgb: Int
)

enum class InPlaceTextAlign {
    LEFT, CENTER, RIGHT, AUTO;

    companion object {
        fun fromWire(value: String?): InPlaceTextAlign = when (value?.trim()?.lowercase()) {
            "left", "start" -> LEFT
            "center", "middle" -> CENTER
            "right", "end" -> RIGHT
            else -> AUTO
        }
    }
}

/**
 * Single spatially grounded text element inside the floating translation lens.
 * Coordinates are normalized 0..1000 matching the cropped lens bitmap so the overlay
 * paints ONLY this text right in its original spot with its exact sampled colors and style,
 * without covering the surrounding screen or pulling text into a separate box.
 */
data class InPlaceTextBlock(
    val originalText: String,
    val translatedText: String,
    val topNorm: Int,
    val leftNorm: Int,
    val bottomNorm: Int,
    val rightNorm: Int,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val alignment: InPlaceTextAlign = InPlaceTextAlign.AUTO,
    val backgroundColorArgb: Int = Color.WHITE,
    val textColorArgb: Int = Color.parseColor("#0F172A"),
    val originalLineCount: Int = 1
)

sealed interface InPlaceTranslationResult {
    data class Success(
        val originalText: String,
        val translatedText: String,
        val surfacePalette: LensSurfacePalette,
        val blocks: List<InPlaceTextBlock> = emptyList()
    ) : InPlaceTranslationResult

    data object NoTextFound : InPlaceTranslationResult
    data class Error(val message: String) : InPlaceTranslationResult
}

/**
 * One-shot privacy-first screen-region capture and multimodal OCR + translation engine.
 * - Captures ONLY a single frame on explicit release or floating button tap (never continuous recording).
 * - Uses Firebase AI Logic (`Firebase.ai`) streaming multimodal vision with automatic failover.
 * - Supports explicit source -> target language pairs (default: Auto -> Arabic) and offline fallback.
 */
class ScreenTextCaptureEngine {

    private val ocrSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "extractedText" to Schema.string(
                    description = "Exact text visible in the image, preserving Arabic/English wording and line breaks. Empty string if no readable text exists."
                )
            )
        )
    }

    private val translationSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "translatedText" to Schema.string(
                    description = "Accurate, natural translation of the text into the requested target language with no commentary."
                )
            )
        )
    }

    private fun buildOcrConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = ocrSchema
        maxOutputTokens = 4096
        temperature = 0.05f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildTranslationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = translationSchema
        maxOutputTokens = 4096
        temperature = 0.1f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val fastOcrModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_PRIMARY_MODEL,
            generationConfig = buildOcrConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "You are a high-precision OCR extractor for mobile screenshots (Arabic, English, and multilingual text, " +
                        "including text inside images, chats, articles, and UI controls). " +
                        "Extract ALL readable text accurately in natural reading order, keeping line breaks. " +
                        "Do not invent text or add explanations. If no readable text is present, return an empty string in extractedText."
                )
            }
        )
    }

    private val fallbackOcrModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FLAGSHIP_FALLBACK_MODEL,
            generationConfig = buildOcrConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "Extract all visible readable text from the screenshot region accurately (Arabic, English, or other scripts), " +
                        "including text inside photos/banners. Return JSON field extractedText only, or empty string if no text is visible."
                )
            }
        )
    }

    private val fastTranslateModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_PRIMARY_MODEL,
            generationConfig = buildTranslationConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "You are an accurate, natural translator. Translate the user's text faithfully into the requested target language. " +
                        "Preserve line breaks, numbers, and proper names. Return JSON field translatedText only."
                )
            }
        )
    }

    private val inPlaceLensSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "blocks" to Schema.array(
                    description = "All distinct visible text elements inside the image, each with its exact tight bounding box and style. Empty array if no readable text exists.",
                    items = Schema.obj(
                        properties = mapOf(
                            "originalText" to Schema.string(
                                description = "Exact visible text inside this bounding box."
                            ),
                            "translatedText" to Schema.string(
                                description = "Direct, natural translation of originalText into the requested target language, keeping similar conciseness and line breaks so it replaces the original text cleanly in its exact spot."
                            ),
                            "box2d" to Schema.array(
                                description = "Tight bounding box [ymin, xmin, ymax, xmax] normalized 0..1000 enclosing ONLY this text element.",
                                items = Schema.integer()
                            ),
                            "bold" to Schema.boolean(
                                description = "True if the text looks bold or semi-bold."
                            ),
                            "italic" to Schema.boolean(
                                description = "True if the text looks italicized."
                            ),
                            "align" to Schema.enumeration(
                                values = listOf("left", "center", "right"),
                                description = "Horizontal alignment of the text inside its bounding box."
                            )
                        ),
                        optionalProperties = listOf("bold", "italic", "align")
                    )
                )
            )
        )
    }

    private fun buildInPlaceLensConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = inPlaceLensSchema
        maxOutputTokens = 4096
        temperature = 0.05f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val fastInPlaceLensModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_PRIMARY_MODEL,
            generationConfig = buildInPlaceLensConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "You are an AR in-place visual screen translator for mobile apps. " +
                        "Detect EVERY visible text line, label, button, heading, caption, or paragraph inside the image, " +
                        "and return each one as a separate item in 'blocks' with its tight bounding box box2d = [ymin, xmin, ymax, xmax] normalized 0..1000. " +
                        "CRITICAL LAYOUT RULES:\n" +
                        "- Keep separate UI elements (buttons, tabs, icons with captions, title vs subtitle, separate chat bubbles, separate columns) as SEPARATE blocks with TIGHT boxes around ONLY the letters.\n" +
                        "- Never merge distant text into one giant box that covers empty background, photos, or icons.\n" +
                        "- Only group multiple lines into one block if they form a single contiguous paragraph of the same font size and color.\n" +
                        "- Translate each block naturally and concisely into the requested target language so it fits right over the original text in place.\n" +
                        "- Set bold=true for bold/semibold text, italic=true for italic text, and align to left/center/right.\n" +
                        "- Never add commentary or quotes. If no readable text exists, return {\"blocks\": []}."
                )
            }
        )
    }

    private val fallbackInPlaceLensModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FLAGSHIP_FALLBACK_MODEL,
            generationConfig = buildInPlaceLensConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "Detect every distinct visible text element in the image with its tight bounding box box2d = [ymin, xmin, ymax, xmax] (0..1000), " +
                        "preserve style metadata (bold, italic, align), and translate each block concisely into the requested target language " +
                        "so it replaces ONLY that text directly in place. Return JSON with 'blocks' array only, or empty array if no text exists."
                )
            }
        )
    }

    // Schema-free plain-text vision fallback in case structured JSON hits a schema or token limit error
    private val plainVisionTranslateModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FAST_PRIMARY_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                temperature = 0.08f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text(
                    "Read all visible text in the image and output ONLY its direct, natural translation into the requested target language. " +
                        "Preserve line breaks. Do not add explanations, quotes, or prefixes. " +
                        "If there is no readable text in the image, output exactly: NONE"
                )
            }
        )
    }

    private val fallbackTranslateModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FLAGSHIP_FALLBACK_MODEL,
            generationConfig = buildTranslationConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "Translate the provided text accurately and naturally into the requested target language. Return JSON field translatedText only."
                )
            }
        )
    }

    private class PersistentCaptureSession(
        val mediaProjection: MediaProjection,
        val handlerThread: HandlerThread,
        val handler: Handler,
        var imageReader: ImageReader,
        val virtualDisplay: VirtualDisplay,
        var widthPx: Int,
        var heightPx: Int,
        var densityDpi: Int
    ) {
        val frameWaiter = AtomicReference<CompletableDeferred<Bitmap?>?>(null)

        fun attachListener(reader: ImageReader, expectedWidth: Int, expectedHeight: Int) {
            reader.setOnImageAvailableListener({ r ->
                val waiter = frameWaiter.getAndSet(null)
                if (waiter == null || !waiter.isActive) {
                    // Keep the newest frame queued when idle so an immediate capture can read it,
                    // or drop older overflow images gracefully without blocking SurfaceFlinger.
                    return@setOnImageAvailableListener
                }
                val bmp = decodeLatestImage(r, expectedWidth, expectedHeight)
                waiter.complete(bmp)
            }, handler)
        }

        fun drainQueuedImages() {
            var guard = 0
            while (guard < 4) {
                val img = runCatching { imageReader.acquireLatestImage() }.getOrNull() ?: break
                runCatching { img.close() }
                guard++
            }
        }

        @SuppressLint("WrongConstant")
        fun resizeIfNeeded(newWidth: Int, newHeight: Int, newDpi: Int) {
            if (widthPx == newWidth && heightPx == newHeight && densityDpi == newDpi) return
            val oldReader = imageReader
            runCatching { oldReader.setOnImageAvailableListener(null, null) }
            val nextReader = ImageReader.newInstance(newWidth, newHeight, PixelFormat.RGBA_8888, 2)
            attachListener(nextReader, newWidth, newHeight)
            virtualDisplay.resize(newWidth, newHeight, newDpi)
            virtualDisplay.setSurface(nextReader.surface)
            runCatching { oldReader.close() }
            imageReader = nextReader
            widthPx = newWidth
            heightPx = newHeight
            densityDpi = newDpi
        }

        fun close() {
            frameWaiter.getAndSet(null)?.cancel()
            runCatching { imageReader.setOnImageAvailableListener(null, null) }
            runCatching { virtualDisplay.release() }
            runCatching { imageReader.close() }
            runCatching { handlerThread.quitSafely() }
        }

        companion object {
            fun decodeLatestImage(reader: ImageReader, expectedWidth: Int, expectedHeight: Int): Bitmap? {
                val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return null
                return try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * expectedWidth
                    val paddedWidth = expectedWidth + rowPadding / pixelStride
                    val full = Bitmap.createBitmap(paddedWidth, expectedHeight, Bitmap.Config.ARGB_8888)
                    full.copyPixelsFromBuffer(buffer)
                    if (paddedWidth != expectedWidth) {
                        val exact = Bitmap.createBitmap(full, 0, 0, expectedWidth, expectedHeight)
                        full.recycle()
                        exact
                    } else {
                        full
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to decode frame", t)
                    null
                } finally {
                    runCatching { image.close() }
                }
            }
        }
    }

    private val captureMutex = Mutex()
    private val sessionLock = Any()

    @Volatile
    private var persistentSession: PersistentCaptureSession? = null

    /**
     * Drains any stale buffered frames right before hiding the floating lens so the next frame
     * acquired from the persistent VirtualDisplay reflects the clean screen underneath.
     */
    fun discardStaleFrames() {
        synchronized(sessionLock) {
            persistentSession?.drainQueuedImages()
        }
    }

    /**
     * Releases the persistent VirtualDisplay + ImageReader session when the user closes
     * the floating lens or Android stops the MediaProjection.
     */
    fun releaseCaptureSession() {
        val old = synchronized(sessionLock) {
            val s = persistentSession
            persistentSession = null
            s
        }
        old?.close()
    }

    /**
     * Captures ONE clean frame from the screen using a persistent reusable VirtualDisplay +
     * ImageReader session bound to [mediaProjection].
     *
     * CRITICAL for Android 14+ (API 34+): calling `mediaProjection.createVirtualDisplay()` more
     * than once on the same MediaProjection token throws `SecurityException` and triggers
     * repeated screen-capture permission prompts. Keeping ONE VirtualDisplay alive for the
     * duration of the floating lens session (and resizing in place on rotation) eliminates
     * repeated permission prompts completely.
     */
    @SuppressLint("WrongConstant")
    suspend fun captureSingleFrameBitmapResult(
        mediaProjection: MediaProjection,
        screenWidthPx: Int,
        screenHeightPx: Int,
        densityDpi: Int,
        cropRectPx: Rect?
    ): FrameCaptureResult = captureMutex.withLock {
        withContext(Dispatchers.Default) {
            if (screenWidthPx <= 0 || screenHeightPx <= 0) return@withContext FrameCaptureResult.Failed
            val safeDpi = densityDpi.coerceAtLeast(160)

            val session = try {
                getOrCreatePersistentSession(mediaProjection, screenWidthPx, screenHeightPx, safeDpi)
            } catch (ce: CancellationException) {
                throw ce
            } catch (se: SecurityException) {
                Log.w(TAG, "MediaProjection revoked or single-use token expired", se)
                releaseCaptureSession()
                return@withContext FrameCaptureResult.ProjectionRevoked
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to initialize persistent VirtualDisplay session", t)
                releaseCaptureSession()
                return@withContext FrameCaptureResult.Failed
            }

            try {
                // 1. Check if SurfaceFlinger already delivered a clean frame while the lens was hidden
                val immediate = PersistentCaptureSession.decodeLatestImage(
                    session.imageReader,
                    session.widthPx,
                    session.heightPx
                )
                val rawBitmap = immediate ?: run {
                    val deferred = CompletableDeferred<Bitmap?>()
                    session.frameWaiter.getAndSet(deferred)?.cancel()
                    // Re-check once after arming the waiter to close any race window
                    val raced = PersistentCaptureSession.decodeLatestImage(
                        session.imageReader,
                        session.widthPx,
                        session.heightPx
                    )
                    if (raced != null) {
                        session.frameWaiter.compareAndSet(deferred, null)
                        raced
                    } else {
                        try {
                            withTimeoutOrNull(ONE_SHOT_CAPTURE_TIMEOUT_MS) {
                                deferred.await()
                            }
                        } finally {
                            session.frameWaiter.compareAndSet(deferred, null)
                        }
                    }
                } ?: return@withContext FrameCaptureResult.Failed

                if (cropRectPx == null) {
                    return@withContext FrameCaptureResult.Success(rawBitmap)
                }

                val left = cropRectPx.left.coerceIn(0, (rawBitmap.width - 1).coerceAtLeast(0))
                val top = cropRectPx.top.coerceIn(0, (rawBitmap.height - 1).coerceAtLeast(0))
                val right = cropRectPx.right.coerceIn(left + 1, rawBitmap.width)
                val bottom = cropRectPx.bottom.coerceIn(top + 1, rawBitmap.height)
                val cropW = (right - left).coerceAtLeast(1)
                val cropH = (bottom - top).coerceAtLeast(1)

                val cropped = Bitmap.createBitmap(rawBitmap, left, top, cropW, cropH)
                if (cropped !== rawBitmap) {
                    rawBitmap.recycle()
                }
                FrameCaptureResult.Success(cropped)
            } catch (ce: CancellationException) {
                throw ce
            } catch (se: SecurityException) {
                Log.w(TAG, "MediaProjection revoked during frame capture", se)
                releaseCaptureSession()
                FrameCaptureResult.ProjectionRevoked
            } catch (t: Throwable) {
                Log.w(TAG, "Frame capture failed on persistent session", t)
                FrameCaptureResult.Failed
            }
        }
    }

    @SuppressLint("WrongConstant")
    private fun getOrCreatePersistentSession(
        mediaProjection: MediaProjection,
        screenWidthPx: Int,
        screenHeightPx: Int,
        densityDpi: Int
    ): PersistentCaptureSession = synchronized(sessionLock) {
        val existing = persistentSession
        if (existing != null && existing.mediaProjection === mediaProjection) {
            existing.resizeIfNeeded(screenWidthPx, screenHeightPx, densityDpi)
            return@synchronized existing
        }
        existing?.close()
        persistentSession = null

        val handlerThread = HandlerThread("MrPersistentCapture").apply { start() }
        val handler = Handler(handlerThread.looper)
        val imageReader = ImageReader.newInstance(screenWidthPx, screenHeightPx, PixelFormat.RGBA_8888, 2)
        val virtualDisplay = try {
            mediaProjection.createVirtualDisplay(
                "MrTextCaptureLens",
                screenWidthPx,
                screenHeightPx,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.surface,
                null,
                handler
            ) ?: throw IllegalStateException("VirtualDisplay returned null")
        } catch (t: Throwable) {
            runCatching { imageReader.close() }
            runCatching { handlerThread.quitSafely() }
            throw t
        }

        val created = PersistentCaptureSession(
            mediaProjection = mediaProjection,
            handlerThread = handlerThread,
            handler = handler,
            imageReader = imageReader,
            virtualDisplay = virtualDisplay,
            widthPx = screenWidthPx,
            heightPx = screenHeightPx,
            densityDpi = densityDpi
        )
        created.attachListener(imageReader, screenWidthPx, screenHeightPx)
        persistentSession = created
        created
    }

    suspend fun captureSingleFrameBitmap(
        mediaProjection: MediaProjection,
        screenWidthPx: Int,
        screenHeightPx: Int,
        densityDpi: Int,
        cropRectPx: Rect?
    ): Bitmap? = when (val res = captureSingleFrameBitmapResult(mediaProjection, screenWidthPx, screenHeightPx, densityDpi, cropRectPx)) {
        is FrameCaptureResult.Success -> res.bitmap
        else -> null
    }

    /**
     * Extracts text from a captured screen region bitmap (both UI text and text inside images)
     * using Firebase AI Logic multimodal vision.
     */
    suspend fun extractTextFromBitmap(bitmap: Bitmap): ScreenOcrResult = withContext(Dispatchers.IO) {
        val scaled = downscaleIfNeeded(bitmap, maxSidePx = 1280)
        try {
            val prompt = content {
                image(scaled)
                text("Extract every readable word visible inside this selected region accurately. Return JSON only.")
            }
            val rawText = callVisionModelStream(fastOcrModel, prompt, FAST_VISION_TIMEOUT_MS)
                ?: callVisionModelStream(fallbackOcrModel, prompt, FALLBACK_VISION_TIMEOUT_MS)
                ?: return@withContext ScreenOcrResult.Error("تعذر قراءة النص حالياً، تأكد من اتصال الإنترنت")

            val extracted = parseJsonStringField(rawText, "extractedText")
            if (extracted.isNullOrBlank()) {
                ScreenOcrResult.NoTextFound
            } else {
                ScreenOcrResult.Success(extracted.trim())
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Screen OCR failed", t)
            ScreenOcrResult.Error("تعذر استخراج النص، حاول مرة أخرى")
        } finally {
            if (scaled !== bitmap) {
                runCatching { scaled.recycle() }
            }
        }
    }

    /**
     * Translates captured text from [sourceLanguage] into [targetLanguage], with offline fallback to [TranslatorEngine]
     * for Arabic <-> English when offline or weak network.
     */
    suspend fun translateCapturedText(
        text: String,
        targetLanguage: MrCaptureTargetLanguage,
        translatorEngine: TranslatorEngine? = null,
        sourceLanguage: MrCaptureSourceLanguage = MrCaptureSourceLanguage.AUTO
    ): String = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext ""

        val effectiveTarget = resolveTargetLanguagePrompt(clean, targetLanguage)
        val sourceLine = if (sourceLanguage == MrCaptureSourceLanguage.AUTO) {
            "Source language: Auto-detect"
        } else {
            "Source language: ${sourceLanguage.englishPromptName}"
        }
        val prompt = "$sourceLine\nTarget language: $effectiveTarget\n\nText to translate:\n$clean"

        val aiTranslated = runCatching {
            val raw = callTextModelStream(fastTranslateModel, prompt, FAST_TEXT_TIMEOUT_MS)
                ?: callTextModelStream(fallbackTranslateModel, prompt, FALLBACK_TEXT_TIMEOUT_MS)
            raw?.let { parseJsonStringField(it, "translatedText") }
        }.getOrNull()

        if (!aiTranslated.isNullOrBlank()) {
            val cleaned = TranslatorEngine.sanitizeNeuralOutput(aiTranslated)?.takeIf { it.isNotBlank() }
                ?: aiTranslated.trim()
            return@withContext cleaned
        }

        // Unified offline fallback: try the shared Google ML Kit downloaded language packs
        // (same files downloaded in Settings -> Translation Files for all 15 languages: ar, zh, en, tr, fr, etc.)
        if (translatorEngine != null) {
            val googleOffline = runCatching {
                translatorEngine.translateOfflineWithSharedGoogleModels(
                    text = clean,
                    sourceCode = sourceLanguage.code,
                    targetCode = targetLanguage.code
                )
            }.getOrNull()
            if (!googleOffline.isNullOrBlank()) {
                return@withContext googleOffline.trim()
            }
        }

        // Secondary offline fallback via built-in bilingual dictionary when Arabic <-> English
        val fallbackDirection = when (targetLanguage) {
            MrCaptureTargetLanguage.ARABIC -> TranslationDirection.EN_TO_AR
            MrCaptureTargetLanguage.ENGLISH -> TranslationDirection.AR_TO_EN
            MrCaptureTargetLanguage.AUTO_AR_EN -> {
                if (containsArabicScript(clean)) TranslationDirection.AR_TO_EN else TranslationDirection.EN_TO_AR
            }
            else -> null
        }
        if (fallbackDirection != null && translatorEngine != null) {
            val local = runCatching { translatorEngine.translate(clean, fallbackDirection).translatedText }.getOrNull()
            if (!local.isNullOrBlank()) {
                return@withContext local.trim()
            }
        }
        ""
    }

    /**
     * Single-shot multimodal spatial OCR + in-place translation for the live floating lens:
     * detects each visible text block's exact [ymin, xmin, ymax, xmax] bounding box and font style,
     * samples the EXACT background color and original ink color right around & inside each block
     * from the captured bitmap, and returns spatially grounded blocks so ONLY the text is replaced
     * in place while the underlying screen layout stays transparent and untouched.
     */
    suspend fun extractAndTranslateInPlace(
        bitmap: Bitmap,
        targetLanguage: MrCaptureTargetLanguage,
        translatorEngine: TranslatorEngine? = null,
        sourceLanguage: MrCaptureSourceLanguage = MrCaptureSourceLanguage.AUTO
    ): InPlaceTranslationResult = withContext(Dispatchers.IO) {
        val surfacePalette = sampleRegionSurfacePalette(bitmap)
        val scaled = downscaleIfNeeded(bitmap, maxSidePx = 1024)
        try {
            val directionInstruction = buildInPlaceDirectionInstruction(sourceLanguage, targetLanguage)
            val jsonPrompt = content {
                image(scaled)
                text(
                    "$directionInstruction Return JSON with 'blocks' array where each block has " +
                        "originalText, translatedText, tight box2d [ymin, xmin, ymax, xmax] (0..1000), bold, italic, and align."
                )
            }

            // Tier 1 & Tier 2: Fast streaming spatial JSON vision -> Flagship streaming spatial JSON vision
            val rawJson = callVisionModelStream(fastInPlaceLensModel, jsonPrompt, FAST_VISION_TIMEOUT_MS)
                ?: callVisionModelStream(fallbackInPlaceLensModel, jsonPrompt, FALLBACK_VISION_TIMEOUT_MS)

            if (rawJson != null) {
                val parsedBlocks = parseInPlaceBlocksJson(rawJson)
                if (parsedBlocks != null) {
                    if (parsedBlocks.isEmpty()) {
                        return@withContext InPlaceTranslationResult.NoTextFound
                    }
                    val resolvedBlocks = mutableListOf<InPlaceTextBlock>()
                    for (rawBlock in parsedBlocks) {
                        val trans = rawBlock.translatedText.ifBlank {
                            if (rawBlock.originalText.isNotBlank()) {
                                translateCapturedText(
                                    rawBlock.originalText,
                                    targetLanguage,
                                    translatorEngine,
                                    sourceLanguage
                                ).ifBlank { rawBlock.originalText }
                            } else {
                                ""
                            }
                        }
                        if (trans.isBlank()) continue
                        val blockPalette = sampleBlockVisualColors(
                            bitmap = bitmap,
                            leftNorm = rawBlock.leftNorm,
                            topNorm = rawBlock.topNorm,
                            rightNorm = rawBlock.rightNorm,
                            bottomNorm = rawBlock.bottomNorm
                        )
                        resolvedBlocks.add(
                            rawBlock.copy(
                                translatedText = trans,
                                backgroundColorArgb = blockPalette.fillColorArgb,
                                textColorArgb = blockPalette.textColorArgb
                            )
                        )
                    }
                    if (resolvedBlocks.isEmpty()) {
                        return@withContext InPlaceTranslationResult.NoTextFound
                    }
                    return@withContext InPlaceTranslationResult.Success(
                        originalText = resolvedBlocks.joinToString("\n") { it.originalText },
                        translatedText = resolvedBlocks.joinToString("\n") { it.translatedText },
                        surfacePalette = surfacePalette,
                        blocks = resolvedBlocks
                    )
                }

                // Legacy flat-JSON safety fallback if a model ever returns flat originalText/translatedText
                val orig = parseJsonStringField(rawJson, "originalText").orEmpty().trim()
                val trans = parseJsonStringField(rawJson, "translatedText").orEmpty().trim()
                if (trans.isNotEmpty() || orig.isNotEmpty()) {
                    val effectiveTrans = if (trans.isNotEmpty()) {
                        TranslatorEngine.sanitizeNeuralOutput(trans)?.takeIf { it.isNotBlank() } ?: trans
                    } else {
                        translateCapturedText(orig, targetLanguage, translatorEngine, sourceLanguage).ifBlank { orig }
                    }
                    val fallbackBlock = buildCenteredFallbackBlock(
                        bitmap = bitmap,
                        originalText = orig.ifEmpty { effectiveTrans },
                        translatedText = effectiveTrans
                    )
                    return@withContext InPlaceTranslationResult.Success(
                        originalText = fallbackBlock.originalText,
                        translatedText = fallbackBlock.translatedText,
                        surfacePalette = surfacePalette,
                        blocks = listOf(fallbackBlock)
                    )
                }
            }

            // Tier 3: Schema-free plain-text vision fallback (resilient if structured JSON failed)
            currentCoroutineContext().ensureActive()
            val plainPrompt = content {
                image(scaled)
                text("$directionInstruction Output ONLY the translated text without quotes or commentary. Output NONE if there is no readable text.")
            }
            val plainRaw = callVisionModelStream(plainVisionTranslateModel, plainPrompt, FAST_VISION_TIMEOUT_MS)
            if (!plainRaw.isNullOrBlank()) {
                val cleaned = TranslatorEngine.sanitizeNeuralOutput(plainRaw).orEmpty().trim()
                if (cleaned.equals("NONE", ignoreCase = true) || cleaned.isEmpty()) {
                    return@withContext InPlaceTranslationResult.NoTextFound
                }
                val fallbackBlock = buildCenteredFallbackBlock(
                    bitmap = bitmap,
                    originalText = cleaned,
                    translatedText = cleaned
                )
                return@withContext InPlaceTranslationResult.Success(
                    originalText = cleaned,
                    translatedText = cleaned,
                    surfacePalette = surfacePalette,
                    blocks = listOf(fallbackBlock)
                )
            }

            InPlaceTranslationResult.Error("تعذرت الترجمة حالياً، تحقق من اتصال الإنترنت وأعد المحاولة")
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "In-place lens translation failed", t)
            InPlaceTranslationResult.Error("تعذرت الترجمة حالياً، حاول مرة أخرى")
        } finally {
            if (scaled !== bitmap) {
                runCatching { scaled.recycle() }
            }
        }
    }

    private fun buildCenteredFallbackBlock(
        bitmap: Bitmap,
        originalText: String,
        translatedText: String
    ): InPlaceTextBlock {
        val palette = sampleBlockVisualColors(bitmap, leftNorm = 40, topNorm = 80, rightNorm = 960, bottomNorm = 920)
        return InPlaceTextBlock(
            originalText = originalText,
            translatedText = translatedText,
            topNorm = 80,
            leftNorm = 40,
            bottomNorm = 920,
            rightNorm = 960,
            isBold = false,
            isItalic = false,
            alignment = InPlaceTextAlign.AUTO,
            backgroundColorArgb = palette.fillColorArgb,
            textColorArgb = palette.textColorArgb,
            originalLineCount = originalText.split('\n').count { it.isNotBlank() }.coerceAtLeast(1)
        )
    }

    private suspend fun callVisionModelStream(
        model: GenerativeModel,
        input: com.google.firebase.ai.type.Content,
        timeoutMs: Long
    ): String? {
        return try {
            withTimeout(timeoutMs) {
                val buffer = StringBuilder()
                model.generateContentStream(input).collect { chunk ->
                    val piece = chunk.text
                    if (!piece.isNullOrEmpty()) {
                        buffer.append(piece)
                    }
                }
                buffer.toString().trim().ifEmpty { null }
            }
        } catch (te: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Vision stream timed out after ${timeoutMs}ms", te)
            null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Vision stream attempt failed: ${t.message}", t)
            null
        }
    }

    private suspend fun callTextModelStream(
        model: GenerativeModel,
        prompt: String,
        timeoutMs: Long
    ): String? {
        return try {
            withTimeout(timeoutMs) {
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val piece = chunk.text
                    if (!piece.isNullOrEmpty()) {
                        buffer.append(piece)
                    }
                }
                buffer.toString().trim().ifEmpty { null }
            }
        } catch (te: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Translate stream timed out after ${timeoutMs}ms", te)
            null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Translate stream attempt failed: ${t.message}", t)
            null
        }
    }

    private fun downscaleIfNeeded(source: Bitmap, maxSidePx: Int): Bitmap {
        val maxDim = maxOf(source.width, source.height)
        if (maxDim <= maxSidePx) return source
        val ratio = maxSidePx.toFloat() / maxDim.toFloat()
        val w = (source.width * ratio).toInt().coerceAtLeast(1)
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    companion object {
        private const val TAG = "ScreenTextCaptureEngine"
        private const val FAST_PRIMARY_MODEL = "gemini-3.5-flash-lite"
        private const val FLAGSHIP_FALLBACK_MODEL = "gemini-4-hydrogen"
        private const val ONE_SHOT_CAPTURE_TIMEOUT_MS = 3_500L
        private const val FAST_VISION_TIMEOUT_MS = 15_000L
        private const val FALLBACK_VISION_TIMEOUT_MS = 22_000L
        private const val FAST_TEXT_TIMEOUT_MS = 10_000L
        private const val FALLBACK_TEXT_TIMEOUT_MS = 16_000L

        fun containsArabicScript(text: String): Boolean =
            text.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF' }

        fun buildInPlaceDirectionInstruction(
            sourceLanguage: MrCaptureSourceLanguage,
            targetLanguage: MrCaptureTargetLanguage
        ): String {
            val sourcePrefix = if (sourceLanguage == MrCaptureSourceLanguage.AUTO) {
                "Detect the language of the visible text automatically."
            } else {
                "The visible text is in ${sourceLanguage.englishPromptName}."
            }
            val targetDirective = if (targetLanguage == MrCaptureTargetLanguage.AUTO_AR_EN) {
                "If the visible text is Arabic, translate it into English. Otherwise, translate it into Arabic."
            } else {
                "Translate the visible text into ${targetLanguage.englishPromptName}."
            }
            return "$sourcePrefix $targetDirective"
        }

        fun resolveTargetLanguagePrompt(sourceText: String, target: MrCaptureTargetLanguage): String {
            return if (target == MrCaptureTargetLanguage.AUTO_AR_EN) {
                if (containsArabicScript(sourceText)) "English" else "Arabic"
            } else {
                target.englishPromptName
            }
        }

        fun parseJsonStringField(raw: String, fieldName: String): String? {
            var trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("```")) {
                trimmed = trimmed
                    .removePrefix("```json")
                    .removePrefix("```JSON")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
            }
            val jsonCandidate = run {
                val start = trimmed.indexOf('{')
                val end = trimmed.lastIndexOf('}')
                if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
            }
            return try {
                JSONObject(jsonCandidate).optString(fieldName, "").trim().ifEmpty { null }
            } catch (_: Throwable) {
                // Fallback if model returned plain text
                if (!trimmed.startsWith("{")) trimmed else null
            }
        }

        /**
         * Samples perimeter pixels of the captured region to infer the underlying app's background
         * color and picks a high-contrast foreground ink color so the in-place translated text
         * blends naturally right where the original text sat.
         */
        fun sampleRegionSurfacePalette(bitmap: Bitmap): LensSurfacePalette {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 2 || h <= 2) {
                return LensSurfacePalette(
                    fillColorArgb = Color.parseColor("#F5FFFFFF"),
                    textColorArgb = Color.parseColor("#0F172A")
                )
            }
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var count = 0L
            val insetX = (w * 0.04f).toInt().coerceIn(0, (w / 4).coerceAtLeast(0))
            val insetY = (h * 0.06f).toInt().coerceIn(0, (h / 4).coerceAtLeast(0))
            val steps = 10

            for (i in 0 until steps) {
                val x = (insetX + ((w - 2 * insetX - 1).coerceAtLeast(1) * i) / (steps - 1)).coerceIn(0, w - 1)
                val topPx = bitmap.getPixel(x, insetY.coerceIn(0, h - 1))
                val botPx = bitmap.getPixel(x, (h - 1 - insetY).coerceIn(0, h - 1))
                sumR += Color.red(topPx) + Color.red(botPx)
                sumG += Color.green(topPx) + Color.green(botPx)
                sumB += Color.blue(topPx) + Color.blue(botPx)
                count += 2
            }
            for (i in 1 until steps - 1) {
                val y = (insetY + ((h - 2 * insetY - 1).coerceAtLeast(1) * i) / (steps - 1)).coerceIn(0, h - 1)
                val leftPx = bitmap.getPixel(insetX.coerceIn(0, w - 1), y)
                val rightPx = bitmap.getPixel((w - 1 - insetX).coerceIn(0, w - 1), y)
                sumR += Color.red(leftPx) + Color.red(rightPx)
                sumG += Color.green(leftPx) + Color.green(rightPx)
                sumB += Color.blue(leftPx) + Color.blue(rightPx)
                count += 2
            }

            val avgR = (sumR / count.coerceAtLeast(1L)).toInt().coerceIn(0, 255)
            val avgG = (sumG / count.coerceAtLeast(1L)).toInt().coerceIn(0, 255)
            val avgB = (sumB / count.coerceAtLeast(1L)).toInt().coerceIn(0, 255)
            // High alpha (244/255) so the translated text cleanly replaces the underlying text without ghosting
            val fillColor = Color.argb(244, avgR, avgG, avgB)
            val luminance = (0.299f * avgR + 0.587f * avgG + 0.114f * avgB) / 255f
            val inkColor = if (luminance > 0.54f) {
                Color.parseColor("#0F172A")
            } else {
                Color.parseColor("#F8FAFC")
            }
            return LensSurfacePalette(fillColorArgb = fillColor, textColorArgb = inkColor)
        }

        /**
         * Parses structured spatial JSON returned by Gemini vision (`{"blocks": [...]}`)
         * into ordered [InPlaceTextBlock] entries. Returns `null` if the response is not
         * a valid blocks JSON object (so legacy fallbacks can still handle it), or an empty
         * list if `"blocks": []` explicitly indicates no readable text.
         */
        fun parseInPlaceBlocksJson(raw: String): List<InPlaceTextBlock>? {
            var trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("```")) {
                trimmed = trimmed
                    .removePrefix("```json")
                    .removePrefix("```JSON")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
            }
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val jsonCandidate = trimmed.substring(start, end + 1)

            return try {
                val root = JSONObject(jsonCandidate)
                if (!root.has("blocks")) return null
                val arr = root.optJSONArray("blocks") ?: return emptyList()
                val out = mutableListOf<InPlaceTextBlock>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val orig = item.optString("originalText", item.optString("original", "")).trim()
                    val rawTrans = item.optString("translatedText", item.optString("translated", "")).trim()
                    val trans = if (rawTrans.isNotEmpty()) {
                        TranslatorEngine.sanitizeNeuralOutput(rawTrans)?.takeIf { it.isNotBlank() } ?: rawTrans
                    } else {
                        ""
                    }
                    if (orig.isEmpty() && trans.isEmpty()) continue

                    val boxArr = item.optJSONArray("box2d")
                        ?: item.optJSONArray("box_2d")
                        ?: item.optJSONArray("bbox")
                        ?: continue
                    if (boxArr.length() < 4) continue

                    val y1 = boxArr.optInt(0, -1)
                    val x1 = boxArr.optInt(1, -1)
                    val y2 = boxArr.optInt(2, -1)
                    val x2 = boxArr.optInt(3, -1)
                    if (y1 < 0 || x1 < 0 || y2 < 0 || x2 < 0) continue

                    val topN = minOf(y1, y2).coerceIn(0, 995)
                    val leftN = minOf(x1, x2).coerceIn(0, 995)
                    val bottomN = maxOf(y1, y2).coerceIn(topN + 4, 1000)
                    val rightN = maxOf(x1, x2).coerceIn(leftN + 4, 1000)

                    val isBold = item.optBoolean("bold", false)
                    val isItalic = item.optBoolean("italic", false)
                    val align = InPlaceTextAlign.fromWire(item.optString("align", ""))
                    val lineCount = orig.ifEmpty { trans }
                        .split('\n')
                        .count { it.isNotBlank() }
                        .coerceAtLeast(1)

                    out.add(
                        InPlaceTextBlock(
                            originalText = orig.ifEmpty { trans },
                            translatedText = trans,
                            topNorm = topN,
                            leftNorm = leftN,
                            bottomNorm = bottomN,
                            rightNorm = rightN,
                            isBold = isBold,
                            isItalic = isItalic,
                            alignment = align,
                            originalLineCount = lineCount
                        )
                    )
                }
                out.sortedWith(compareBy<InPlaceTextBlock> { it.topNorm }.thenBy { it.leftNorm })
            } catch (_: Throwable) {
                null
            }
        }

        /**
         * Samples BOTH the exact background color surrounding THIS specific text block AND the
         * exact original glyph ink color inside THIS block directly from [bitmap] pixels.
         * Uses channel-wise medians so stray border lines, icons, or anti-aliased halos never
         * distort the true background or text color.
         */
        fun sampleBlockVisualColors(
            bitmap: Bitmap,
            leftNorm: Int,
            topNorm: Int,
            rightNorm: Int,
            bottomNorm: Int
        ): LensSurfacePalette {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 2 || h <= 2) {
                return LensSurfacePalette(
                    fillColorArgb = Color.WHITE,
                    textColorArgb = Color.parseColor("#0F172A")
                )
            }

            val l = ((leftNorm / 1000f) * w).toInt().coerceIn(0, w - 1)
            val t = ((topNorm / 1000f) * h).toInt().coerceIn(0, h - 1)
            val r = ((rightNorm / 1000f) * w).toInt().coerceIn((l + 1).coerceAtMost(w - 1), w - 1)
            val b = ((bottomNorm / 1000f) * h).toInt().coerceIn((t + 1).coerceAtMost(h - 1), h - 1)

            // 1. Sample exact background ring immediately around this text block
            val padX = ((r - l) * 0.04f).toInt().coerceIn(2, 5)
            val padY = ((b - t) * 0.08f).toInt().coerceIn(2, 5)
            val outL = (l - padX).coerceIn(0, w - 1)
            val outR = (r + padX).coerceIn(0, w - 1)
            val outT = (t - padY).coerceIn(0, h - 1)
            val outB = (b + padY).coerceIn(0, h - 1)

            val bgRs = ArrayList<Int>(48)
            val bgGs = ArrayList<Int>(48)
            val bgBs = ArrayList<Int>(48)
            fun addBgPixel(px: Int) {
                bgRs.add(Color.red(px))
                bgGs.add(Color.green(px))
                bgBs.add(Color.blue(px))
            }

            val hSteps = 12
            for (i in 0 until hSteps) {
                val x = outL + ((outR - outL) * i) / (hSteps - 1).coerceAtLeast(1)
                addBgPixel(bitmap.getPixel(x.coerceIn(0, w - 1), outT))
                addBgPixel(bitmap.getPixel(x.coerceIn(0, w - 1), outB))
            }
            val vSteps = 8
            for (i in 1 until vSteps - 1) {
                val y = outT + ((outB - outT) * i) / (vSteps - 1).coerceAtLeast(1)
                addBgPixel(bitmap.getPixel(outL, y.coerceIn(0, h - 1)))
                addBgPixel(bitmap.getPixel(outR, y.coerceIn(0, h - 1)))
            }
            // Include the 4 tight corners of the block rect itself
            addBgPixel(bitmap.getPixel(l, t))
            addBgPixel(bitmap.getPixel(r, t))
            addBgPixel(bitmap.getPixel(l, b))
            addBgPixel(bitmap.getPixel(r, b))

            val bgR = medianOf(bgRs)
            val bgG = medianOf(bgGs)
            val bgB = medianOf(bgBs)
            val bgColor = Color.argb(255, bgR, bgG, bgB)

            // 2. Sample original glyph stroke pixels inside the block rect (highest color distance from bg)
            val innerL = (l + 1).coerceAtMost(r)
            val innerR = (r - 1).coerceAtLeast(innerL)
            val innerT = (t + 1).coerceAtMost(b)
            val innerB = (b - 1).coerceAtLeast(innerT)
            val cols = (innerR - innerL + 1).coerceIn(1, 22)
            val rows = (innerB - innerT + 1).coerceIn(1, 14)

            // Pack (distSq, pixel) to select the crispest ink pixels
            val strokeCandidates = ArrayList<Pair<Int, Int>>(cols * rows)
            for (row in 0 until rows) {
                val y = if (rows == 1) innerT else innerT + ((innerB - innerT) * row) / (rows - 1)
                for (col in 0 until cols) {
                    val x = if (cols == 1) innerL else innerL + ((innerR - innerL) * col) / (cols - 1)
                    val px = bitmap.getPixel(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))
                    val distSq = perceptualColorDistSq(
                        Color.red(px), Color.green(px), Color.blue(px),
                        bgR, bgG, bgB
                    )
                    if (distSq >= 2200) {
                        strokeCandidates.add(distSq to px)
                    }
                }
            }

            val inkColor = if (strokeCandidates.size >= 3) {
                strokeCandidates.sortByDescending { it.first }
                val takeCount = (strokeCandidates.size * 0.35f).toInt()
                    .coerceIn(3, strokeCandidates.size.coerceAtMost(36))
                val fgRs = ArrayList<Int>(takeCount)
                val fgGs = ArrayList<Int>(takeCount)
                val fgBs = ArrayList<Int>(takeCount)
                for (i in 0 until takeCount) {
                    val px = strokeCandidates[i].second
                    fgRs.add(Color.red(px))
                    fgGs.add(Color.green(px))
                    fgBs.add(Color.blue(px))
                }
                val fgR = medianOf(fgRs)
                val fgG = medianOf(fgGs)
                val fgB = medianOf(fgBs)
                val rawInk = Color.argb(255, fgR, fgG, fgB)
                val distSq = perceptualColorDistSq(fgR, fgG, fgB, bgR, bgG, bgB)
                val contrast = wcagContrastRatio(bgColor, rawInk)
                when {
                    contrast >= 2.6f || distSq >= 28_000 -> rawInk
                    distSq >= 6_000 -> enhanceInkContrastPreservingHue(rawInk, bgColor)
                    else -> defaultHighContrastInk(bgR, bgG, bgB)
                }
            } else {
                defaultHighContrastInk(bgR, bgG, bgB)
            }

            return LensSurfacePalette(fillColorArgb = bgColor, textColorArgb = inkColor)
        }

        private fun medianOf(values: MutableList<Int>): Int {
            if (values.isEmpty()) return 0
            values.sort()
            return values[values.size / 2]
        }

        private fun perceptualColorDistSq(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Int {
            val dr = r1 - r2
            val dg = g1 - g2
            val db = b1 - b2
            return 2 * dr * dr + 4 * dg * dg + 3 * db * db
        }

        private fun relativeLuminance(argb: Int): Float {
            fun linearize(channel: Int): Float {
                val c = channel / 255f
                return if (c <= 0.03928f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
            }
            return 0.2126f * linearize(Color.red(argb)) +
                0.7152f * linearize(Color.green(argb)) +
                0.0722f * linearize(Color.blue(argb))
        }

        private fun wcagContrastRatio(c1: Int, c2: Int): Float {
            val l1 = relativeLuminance(c1)
            val l2 = relativeLuminance(c2)
            val hi = maxOf(l1, l2)
            val lo = minOf(l1, l2)
            return (hi + 0.05f) / (lo + 0.05f)
        }

        private fun enhanceInkContrastPreservingHue(rawInk: Int, bgColor: Int): Int {
            val hsv = FloatArray(3)
            Color.colorToHSV(rawInk, hsv)
            val bgLum = relativeLuminance(bgColor)
            if (bgLum > 0.42f) {
                // Light background -> deepen ink value while keeping original hue
                hsv[2] = hsv[2].coerceAtMost(0.45f)
                if (hsv[1] > 0.15f) hsv[1] = hsv[1].coerceAtLeast(0.55f)
            } else {
                // Dark background -> brighten ink value while keeping original hue
                hsv[2] = hsv[2].coerceAtLeast(0.86f)
            }
            return Color.HSVToColor(255, hsv)
        }

        private fun defaultHighContrastInk(bgR: Int, bgG: Int, bgB: Int): Int {
            val luminance = (0.299f * bgR + 0.587f * bgG + 0.114f * bgB) / 255f
            return if (luminance > 0.54f) {
                Color.parseColor("#0F172A")
            } else {
                Color.parseColor("#F8FAFC")
            }
        }
    }
}
