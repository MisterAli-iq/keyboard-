package com.example.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight, non-interactive full-screen Gemini scan shimmer overlay.
 *
 * - Completely touch-passthrough (`FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`) so it never blocks typing.
 * - Drawn strictly AFTER the screenshot is captured so it never pollutes the image sent to Gemini.
 * - Supports continuous scanning mode ([startContinuous]) that keeps a gentle Gemini-blue/cyan/indigo/violet
 *   luminous border glow and smooth gliding scan wave active until the AI task completes, then gracefully
 *   fades out via [stopWithFadeOut].
 * - Always guarded by a safety cleanup timer so it can never remain stuck on screen.
 */
object SmartReplyScanFlashOverlay {
    internal const val FLASH_DURATION_MS = 820L
    internal const val CONTINUOUS_CYCLE_DURATION_MS = 1450L
    internal const val FADE_OUT_DURATION_MS = 260L
    private const val ONE_SHOT_SAFETY_CLEANUP_MS = 1200L
    internal const val CONTINUOUS_SAFETY_CLEANUP_MS = 65_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeView: SmartReplyScanFlashView? = null
    private var activeWindowManager: WindowManager? = null
    private var pendingCleanup: Runnable? = null
    private var isStopping: Boolean = false

    fun isShowing(): Boolean = activeView != null && !isStopping

    /**
     * Starts a continuous, lightweight Gemini scan shimmer that remains active until
     * [stopWithFadeOut] or [dismiss] is called (or the 65s safety timeout expires).
     * Safe to call from any thread; no-ops gracefully if overlay permission is not granted.
     */
    fun startContinuous(context: Context): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        val appContext = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return showOnMainThread(appContext, continuous = true)
        }
        mainHandler.post { showOnMainThread(appContext, continuous = true) }
        return true
    }

    /**
     * Gracefully fades out and detaches the active scan shimmer once the AI task finishes.
     */
    fun stopWithFadeOut() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopWithFadeOutOnMainThread()
        } else {
            mainHandler.post { stopWithFadeOutOnMainThread() }
        }
    }

    /**
     * Triggers a single lightweight full-screen scan shimmer if overlay permission is granted.
     * Safe to call from any thread; no-ops gracefully if overlay permission is not granted.
     */
    fun showIfPermitted(context: Context): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        val appContext = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return showOnMainThread(appContext, continuous = false)
        }
        mainHandler.post { showOnMainThread(appContext, continuous = false) }
        return true
    }

    fun dismiss() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dismissOnMainThread()
        } else {
            mainHandler.post { dismissOnMainThread() }
        }
    }

    private fun showOnMainThread(appContext: Context, continuous: Boolean): Boolean {
        dismissOnMainThread()
        val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val view = SmartReplyScanFlashView(appContext)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val added = runCatching {
            wm.addView(view, params)
            true
        }.getOrDefault(false)

        if (!added) return false

        activeView = view
        activeWindowManager = wm
        isStopping = false
        val cleanup = Runnable { dismissOnMainThread() }
        pendingCleanup = cleanup
        mainHandler.postDelayed(
            cleanup,
            if (continuous) CONTINUOUS_SAFETY_CLEANUP_MS else ONE_SHOT_SAFETY_CLEANUP_MS
        )

        if (continuous) {
            view.startContinuousScanAnimation()
        } else {
            view.startScanFlashAnimation {
                dismissOnMainThread()
            }
        }
        return true
    }

    private fun stopWithFadeOutOnMainThread() {
        val view = activeView ?: return
        if (isStopping) return
        isStopping = true
        pendingCleanup?.let { mainHandler.removeCallbacks(it) }
        val cleanup = Runnable { dismissOnMainThread() }
        pendingCleanup = cleanup
        mainHandler.postDelayed(cleanup, FADE_OUT_DURATION_MS + 180L)
        view.fadeOutAndStop {
            dismissOnMainThread()
        }
    }

    private fun dismissOnMainThread() {
        pendingCleanup?.let { mainHandler.removeCallbacks(it) }
        pendingCleanup = null
        isStopping = false
        val view = activeView
        val wm = activeWindowManager
        activeView = null
        activeWindowManager = null
        if (view != null) {
            view.cancelAnimation()
            if (wm != null) {
                runCatching { wm.removeViewImmediate(view) }
            }
        }
    }
}

/**
 * Custom lightweight hardware-accelerated View that paints:
 * 1. A delicate translucent light flash on start (and gentle ultra-light ambient shimmer in continuous mode).
 * 2. A luminous Gemini multi-color perimeter glow (blue -> cyan -> indigo -> violet) hugging the screen border.
 * 3. A smooth translucent scan light wave gliding continuously across the screen until task completion.
 */
internal class SmartReplyScanFlashView(context: Context) : View(context) {

    private var animator: ValueAnimator? = null
    private var fadeAnimator: ValueAnimator? = null
    internal var progress: Float = 0f
        private set
    internal var isContinuousMode: Boolean = false
        private set
    private var continuousCycleIndex: Int = 0
    private var globalAlphaMultiplier: Float = 1f

    private val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderRect = RectF()
    private val density = resources.displayMetrics.density.coerceAtLeast(1f)

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun startContinuousScanAnimation() {
        cancelAnimation()
        isContinuousMode = true
        continuousCycleIndex = 0
        globalAlphaMultiplier = 1f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SmartReplyScanFlashOverlay.CONTINUOUS_CYCLE_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                progress = (anim.animatedValue as? Float) ?: 0f
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationRepeat(animation: Animator) {
                    continuousCycleIndex += 1
                }
            })
            start()
        }
    }

    fun startScanFlashAnimation(onComplete: () -> Unit) {
        cancelAnimation()
        isContinuousMode = false
        continuousCycleIndex = 0
        globalAlphaMultiplier = 1f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SmartReplyScanFlashOverlay.FLASH_DURATION_MS
            interpolator = DecelerateInterpolator(1.15f)
            addUpdateListener { anim ->
                progress = (anim.animatedValue as? Float) ?: 0f
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onComplete()
                }

                override fun onAnimationCancel(animation: Animator) {
                    onComplete()
                }
            })
            start()
        }
    }

    fun fadeOutAndStop(onComplete: () -> Unit) {
        fadeAnimator?.removeAllListeners()
        fadeAnimator?.cancel()
        val startAlpha = globalAlphaMultiplier.coerceIn(0f, 1f)
        if (startAlpha <= 0.01f) {
            cancelAnimation()
            onComplete()
            return
        }
        fadeAnimator = ValueAnimator.ofFloat(startAlpha, 0f).apply {
            duration = SmartReplyScanFlashOverlay.FADE_OUT_DURATION_MS
            interpolator = DecelerateInterpolator(1.2f)
            addUpdateListener { anim ->
                globalAlphaMultiplier = (anim.animatedValue as? Float) ?: 0f
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    cancelAnimation()
                    onComplete()
                }

                override fun onAnimationCancel(animation: Animator) {
                    cancelAnimation()
                    onComplete()
                }
            })
            start()
        }
    }

    fun cancelAnimation() {
        fadeAnimator?.removeAllListeners()
        fadeAnimator?.cancel()
        fadeAnimator = null
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        cancelAnimation()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val fade = globalAlphaMultiplier.coerceIn(0f, 1f)
        if (fade <= 0.002f) return

        val p = progress.coerceIn(0f, 1f)

        // 1. Subtle light veil (initial soft flash in first cycle, whisper-light ambient pulse afterwards)
        val veilAlpha = (if (isContinuousMode) {
            computeContinuousVeilAlpha(p, continuousCycleIndex)
        } else {
            computeVeilAlpha(p)
        }) * fade
        if (veilAlpha > 0.002f) {
            veilPaint.color = Color.argb((veilAlpha * 255f).toInt().coerceIn(0, 255), 219, 234, 254)
            canvas.drawRect(0f, 0f, w, h, veilPaint)
        }

        // 2. Luminous Gemini-spectrum perimeter glow hugging screen edges
        val borderAlpha = (if (isContinuousMode) {
            computeContinuousBorderAlpha(p)
        } else {
            computeBorderAlpha(p)
        }) * fade
        if (borderAlpha > 0.005f) {
            val phaseShift = if (isContinuousMode) p * 2f * Math.PI.toFloat() else 0f
            val x0 = w * (0.5f + 0.5f * cos(phaseShift))
            val y0 = h * (0.5f + 0.5f * sin(phaseShift))
            val x1 = w - x0
            val y1 = h - y0
            val cornerPx = 22f * density

            // Soft wide inner aura stroke
            val glowStrokePx = 11f * density
            val glowInset = glowStrokePx * 0.5f
            borderRect.set(glowInset, glowInset, w - glowInset, h - glowInset)
            outerGlowPaint.strokeWidth = glowStrokePx
            outerGlowPaint.shader = LinearGradient(
                x0, y0, x1, y1,
                intArrayOf(
                    Color.argb((borderAlpha * 0.36f * 255f).toInt().coerceIn(0, 255), 66, 133, 244),
                    Color.argb((borderAlpha * 0.38f * 255f).toInt().coerceIn(0, 255), 56, 189, 248),
                    Color.argb((borderAlpha * 0.36f * 255f).toInt().coerceIn(0, 255), 139, 92, 246)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(borderRect, cornerPx, cornerPx, outerGlowPaint)

            // Crisp luminous Gemini edge line
            val strokePx = 4.2f * density
            val inset = strokePx * 0.5f
            borderRect.set(inset, inset, w - inset, h - inset)
            borderPaint.strokeWidth = strokePx
            borderPaint.shader = LinearGradient(
                x0, y0, x1, y1,
                intArrayOf(
                    Color.argb((borderAlpha * 255f).toInt().coerceIn(0, 255), 66, 133, 244),
                    Color.argb((borderAlpha * 245f).toInt().coerceIn(0, 255), 56, 189, 248),
                    Color.argb((borderAlpha * 240f).toInt().coerceIn(0, 255), 129, 140, 248),
                    Color.argb((borderAlpha * 255f).toInt().coerceIn(0, 255), 168, 85, 247)
                ),
                floatArrayOf(0f, 0.35f, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(borderRect, cornerPx, cornerPx, borderPaint)
        }

        // 3. Smooth translucent Gemini scan wave gliding top -> bottom continuously
        val beamAlpha = (if (isContinuousMode) {
            computeContinuousBeamAlpha(p)
        } else {
            computeBeamAlpha(p)
        }) * fade
        if (beamAlpha > 0.005f) {
            val bandHeight = (h * 0.14f).coerceIn(72f * density, 220f * density)
            val travel = h + bandHeight
            val sweepPos = if (isContinuousMode && continuousCycleIndex % 2 == 1) 1f - p else p
            val centerY = -bandHeight * 0.5f + travel * sweepPos
            val topY = centerY - bandHeight * 0.5f
            val bottomY = centerY + bandHeight * 0.5f
            val peakAlphaInt = (beamAlpha * 255f).toInt().coerceIn(0, 255)
            val coreAlphaInt = (beamAlpha * 1.18f * 255f).toInt().coerceIn(0, 255)

            beamPaint.shader = LinearGradient(
                0f, topY, 0f, bottomY,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(peakAlphaInt, 66, 133, 244),
                    Color.argb(coreAlphaInt, 224, 242, 254),
                    Color.argb(peakAlphaInt, 139, 92, 246),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.34f, 0.5f, 0.66f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, topY, w, bottomY, beamPaint)
        }
    }

    companion object {
        internal fun computeVeilAlpha(progress: Float): Float {
            val p = progress.coerceIn(0f, 1f)
            if (p >= 0.58f) return 0f
            val normalized = p / 0.58f
            return (sin(normalized * Math.PI).toFloat().coerceAtLeast(0f)) * 0.085f
        }

        internal fun computeBorderAlpha(progress: Float): Float {
            val p = progress.coerceIn(0f, 1f)
            return (sin(p * Math.PI).toFloat().coerceAtLeast(0f)) * 0.42f
        }

        internal fun computeBeamAlpha(progress: Float): Float {
            val p = progress.coerceIn(0f, 1f)
            val envelope = sin(p * Math.PI).toFloat().coerceAtLeast(0f)
            return envelope * 0.24f
        }

        internal fun computeContinuousVeilAlpha(progress: Float, cycleIndex: Int): Float {
            val p = progress.coerceIn(0f, 1f)
            if (cycleIndex == 0 && p < 0.45f) {
                val flash = sin((p / 0.45f) * Math.PI).toFloat().coerceAtLeast(0f) * 0.07f
                return flash.coerceAtLeast(0.018f)
            }
            val breathe = (0.5f + 0.5f * sin(p * 2f * Math.PI).toFloat()).coerceIn(0f, 1f)
            return 0.012f + breathe * 0.016f
        }

        internal fun computeContinuousBorderAlpha(progress: Float): Float {
            val p = progress.coerceIn(0f, 1f)
            val breathe = (0.5f + 0.5f * sin(p * 2f * Math.PI).toFloat()).coerceIn(0f, 1f)
            return 0.28f + breathe * 0.22f
        }

        internal fun computeContinuousBeamAlpha(progress: Float): Float {
            val p = progress.coerceIn(0f, 1f)
            val envelope = sin(p * Math.PI).toFloat().coerceAtLeast(0f)
            return 0.05f + envelope * 0.18f
        }
    }
}
