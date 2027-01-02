package com.example.overlay

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import com.example.engine.FrameCaptureResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor

/**
 * Minimal, privacy-first AccessibilityService used EXCLUSIVELY for one-time permanent screen
 * capture via [AccessibilityService.takeScreenshot] (Android 11 / API 30+).
 *
 * Why this exists:
 * - Android's MediaProjection API intentionally refuses to remember consent across app closes,
 *   screen locks (Android 15+), or reboots.
 * - Enabling this AccessibilityService ONCE lets Android permanently remember the permission
 *   forever so the floating Mr translator NEVER asks for screen recording permission again.
 * - Privacy guarantees: `onAccessibilityEvent` is a complete no-op; window text and screenshots
 *   are read strictly ON-DEMAND only when the user taps the floating lens or long-presses Ai,
 *   skipping password fields and editable input boxes.
 */
class MrScreenCaptureAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: we never inspect UI trees, keystrokes, or background events.
    }

    override fun onInterrupt() {
        // No continuous feedback or background operations to interrupt.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance === this) {
            activeInstance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun takeSingleHardwareScreenshot(): ScreenshotAttempt {
        val deferred = CompletableDeferred<ScreenshotAttempt>()
        val executor: Executor = runCatching { mainExecutor }.getOrElse { Executor { it.run() } }

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                executor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val buffer = screenshot.hardwareBuffer
                        val colorSpace = screenshot.colorSpace
                        try {
                            val wrapped = Bitmap.wrapHardwareBuffer(buffer, colorSpace)
                            if (wrapped == null) {
                                deferred.complete(ScreenshotAttempt.Failed)
                                return
                            }
                            val softwareCopy = try {
                                wrapped.copy(Bitmap.Config.ARGB_8888, false)
                            } finally {
                                wrapped.recycle()
                            }
                            if (softwareCopy != null) {
                                deferred.complete(ScreenshotAttempt.Captured(softwareCopy))
                            } else {
                                deferred.complete(ScreenshotAttempt.Failed)
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed converting hardware screenshot buffer", t)
                            deferred.complete(ScreenshotAttempt.Failed)
                        } finally {
                            runCatching { buffer.close() }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "Accessibility takeScreenshot failed with errorCode=$errorCode")
                        when (errorCode) {
                            ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ->
                                deferred.complete(ScreenshotAttempt.RateLimited)
                            ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS ->
                                deferred.complete(ScreenshotAttempt.Revoked)
                            else ->
                                deferred.complete(ScreenshotAttempt.Failed)
                        }
                    }
                }
            )
        } catch (se: SecurityException) {
            Log.w(TAG, "Accessibility takeScreenshot SecurityException", se)
            return ScreenshotAttempt.Revoked
        } catch (t: Throwable) {
            Log.w(TAG, "Accessibility takeScreenshot threw", t)
            return ScreenshotAttempt.Failed
        }

        return withTimeoutOrNull(SCREENSHOT_TIMEOUT_MS) {
            deferred.await()
        } ?: ScreenshotAttempt.Failed
    }

    /**
     * Reads visible non-password text from the active app window strictly ON-DEMAND when the user
     * long-presses Ai to scan a chat. Excludes the keyboard window, system UI, editable input
     * boxes, and password fields, and annotates each line with its horizontal screen side
     * (`[يمين]` / `[وسط]` / `[يسار]`) sorted chronologically from top to bottom.
     */
    private fun extractVisibleChatTextOnDemand(maxBottomPx: Int?): String {
        val ownPkg = packageName
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(1)
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val topCutoff = (screenH * 0.055f).toInt()
        val bottomCutoff = maxBottomPx?.takeIf { it in (screenH / 4)..screenH } ?: (screenH * 0.94f).toInt()

        val targetRoots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            val allWindows = windows
            if (!allWindows.isNullOrEmpty()) {
                for (win in allWindows) {
                    if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                    val root = win.root ?: continue
                    val pkg = root.packageName?.toString().orEmpty()
                    if (pkg.isBlank() || pkg == ownPkg || pkg == "com.android.systemui") continue
                    targetRoots.add(root)
                }
            }
        }
        if (targetRoots.isEmpty()) {
            runCatching {
                val root = rootInActiveWindow
                val pkg = root?.packageName?.toString().orEmpty()
                if (root != null && pkg != ownPkg && pkg != "com.android.systemui") {
                    targetRoots.add(root)
                }
            }
        }
        if (targetRoots.isEmpty()) return ""

        data class PositionedLine(
            val top: Int,
            val left: Int,
            val centerXRatio: Float,
            val text: String
        )

        val collected = ArrayList<PositionedLine>(48)
        val rect = Rect()

        fun traverse(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 28 || collected.size >= 140) return
            if (!node.isVisibleToUser || node.isPassword) return
            val cls = node.className?.toString().orEmpty()
            // Skip editable compose boxes so user's unsent draft or hint text isn't treated as incoming chat
            if (node.isEditable || cls.contains("EditText", ignoreCase = true)) return

            val rawText = node.text?.toString()?.trim().orEmpty()
            val candidate = if (rawText.isNotEmpty()) {
                rawText
            } else {
                // Only use contentDescription for chat text nodes when it looks like a real sentence/message
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if (desc.length in 3..320 && desc.contains(' ')) desc else ""
            }

            if (candidate.isNotEmpty() && candidate.length <= 500) {
                node.getBoundsInScreen(rect)
                val height = rect.height()
                val width = rect.width()
                if (height > 0 && width > 0 && rect.bottom > topCutoff && rect.top < bottomCutoff) {
                    val clean = candidate.replace(Regex("\\s+"), " ").trim()
                    if (clean.isNotEmpty() && !isPureNoiseUiLabel(clean)) {
                        val centerRatio = ((rect.left + rect.right) * 0.5f) / screenW.toFloat()
                        collected.add(PositionedLine(rect.top, rect.left, centerRatio, clean))
                    }
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = node.getChild(i) ?: continue
                traverse(child, depth + 1)
            }
        }

        for (root in targetRoots) {
            runCatching { traverse(root, 0) }
        }

        if (collected.isEmpty()) return ""

        val ordered = collected
            .sortedWith(compareBy<PositionedLine> { it.top }.thenBy { it.left })

        val deduped = ArrayList<String>(ordered.size)
        var lastText = ""
        for (item in ordered) {
            if (item.text == lastText) continue
            lastText = item.text
            val sideTag = when {
                item.centerXRatio < 0.42f -> "[يسار]"
                item.centerXRatio > 0.58f -> "[يمين]"
                else -> "[وسط]"
            }
            deduped.add("$sideTag ${item.text}")
        }
        return deduped.takeLast(35).joinToString("\n")
    }

    private fun isPureNoiseUiLabel(text: String): Boolean {
        val lower = text.lowercase()
        if (lower in setOf(
                "back", "navigate up", "more options", "voice call", "video call",
                "attach", "camera", "emoji", "send", "search", "menu", "close",
                "رجوع", "خيارات إضافية", "مكالمة صوتية", "مكالمة فيديو", "إرفاق",
                "كاميرا", "إرسال", "بحث", "إيموجي", "رموز تعبيرية", "رسالة صوتية"
            )
        ) return true
        return false
    }

    private sealed interface ScreenshotAttempt {
        data class Captured(val bitmap: Bitmap) : ScreenshotAttempt
        data object RateLimited : ScreenshotAttempt
        data object Revoked : ScreenshotAttempt
        data object Failed : ScreenshotAttempt
    }

    companion object {
        private const val TAG = "MrScreenCaptureA11y"
        private const val SCREENSHOT_TIMEOUT_MS = 2_600L
        private const val RATE_LIMIT_BACKOFF_MS = 450L
        private const val MAX_RATE_LIMIT_RETRIES = 2

        private val captureMutex = Mutex()

        @Volatile
        private var activeInstance: MrScreenCaptureAccessibilityService? = null

        fun isSupportedOnDevice(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        fun isReady(): Boolean = isSupportedOnDevice() && activeInstance != null

        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, MrScreenCaptureAccessibilityService::class.java)

        /**
         * Checks whether the user enabled our one-time permanent screen-capture AccessibilityService
         * in Android Settings (returns true if currently connected OR listed in enabled services).
         */
        fun isEnabledInSettings(context: Context): Boolean {
            if (!isSupportedOnDevice()) return false
            if (activeInstance != null) return true
            val enabledRaw = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            }.getOrNull().orEmpty()
            return isComponentListedInEnabledServices(
                enabledServicesSetting = enabledRaw,
                packageName = context.packageName,
                serviceClassName = MrScreenCaptureAccessibilityService::class.java.name
            )
        }

        internal fun isComponentListedInEnabledServices(
            enabledServicesSetting: String,
            packageName: String,
            serviceClassName: String = MrScreenCaptureAccessibilityService::class.java.name
        ): Boolean {
            if (enabledServicesSetting.isBlank()) return false
            val fullFlat = "$packageName/$serviceClassName"
            val shortFlat = if (serviceClassName.startsWith(packageName)) {
                "$packageName/${serviceClassName.removePrefix(packageName)}"
            } else {
                fullFlat
            }
            return enabledServicesSetting
                .split(':')
                .map { it.trim() }
                .any { entry ->
                    entry.equals(fullFlat, ignoreCase = true) ||
                        entry.equals(shortFlat, ignoreCase = true)
                }
        }

        /**
         * Opens Android Accessibility Settings with standard highlight extras pointing straight to
         * "Mr. Keyboard — قراءة الشاشة والترجمة (إذن دائم)" so the user can toggle it on in two taps once forever.
         */
        fun buildOpenAccessibilitySettingsIntent(context: Context): Intent {
            val componentStr = componentName(context).flattenToString()
            val args = Bundle().apply {
                putString(":settings:fragment_args_key", componentStr)
            }
            return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                putExtra(":settings:fragment_args_key", componentStr)
                putExtra(":settings:show_fragment_args", args)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        /**
         * Opens Android App Info so sideloaded APK users on Android 13-16 can tap the menu and
         * enable "Allow restricted settings" before toggling the AccessibilityService on.
         */
        fun buildOpenAppInfoIntent(context: Context): Intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        /**
         * Reads the currently visible chat text lines on-demand via Accessibility window nodes
         * (never monitors background events, skips password fields and edit boxes).
         * Returns empty string if AccessibilityService is not connected or no text is visible.
         */
        fun readVisibleChatTextSnapshot(maxBottomPx: Int? = null): String {
            val service = activeInstance ?: return ""
            return runCatching {
                service.extractVisibleChatTextOnDemand(maxBottomPx)
            }.getOrDefault("")
        }

        /**
         * Captures ONE clean screen region using the permanently granted AccessibilityService
         * without ever triggering Android's MediaProjection recording dialog.
         */
        suspend fun captureRegionBitmapResult(cropRectPx: Rect?): FrameCaptureResult = captureMutex.withLock {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                return@withLock FrameCaptureResult.ProjectionRevoked
            }
            val service = activeInstance ?: return@withLock FrameCaptureResult.ProjectionRevoked

            try {
                var attempt = 0
                while (attempt <= MAX_RATE_LIMIT_RETRIES) {
                    when (val res = service.takeSingleHardwareScreenshot()) {
                        is ScreenshotAttempt.Captured -> {
                            val cropped = withContext(Dispatchers.Default) {
                                cropBitmapToRect(res.bitmap, cropRectPx)
                            }
                            return@withLock FrameCaptureResult.Success(cropped)
                        }

                        is ScreenshotAttempt.RateLimited -> {
                            if (attempt >= MAX_RATE_LIMIT_RETRIES) {
                                return@withLock FrameCaptureResult.Failed
                            }
                            attempt++
                            delay(RATE_LIMIT_BACKOFF_MS)
                        }

                        is ScreenshotAttempt.Revoked -> {
                            return@withLock FrameCaptureResult.ProjectionRevoked
                        }

                        is ScreenshotAttempt.Failed -> {
                            return@withLock FrameCaptureResult.Failed
                        }
                    }
                }
                FrameCaptureResult.Failed
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Unexpected error capturing region via AccessibilityService", t)
                FrameCaptureResult.Failed
            }
        }

        internal fun cropBitmapToRect(rawBitmap: Bitmap, cropRectPx: Rect?): Bitmap {
            if (cropRectPx == null || rawBitmap.width <= 0 || rawBitmap.height <= 0) {
                return rawBitmap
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
            return cropped
        }
    }
}
