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
import kotlin.math.sin

/**
 * Lightweight, non-interactive full-screen scan flash & soft shimmer sweep overlay shown briefly
 * (~820ms) right after capturing the full screen for AI smart chat replies.
 *
 * - Completely touch-passthrough (`FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`) so it never blocks typing.
 * - Drawn strictly AFTER the screenshot is captured so it never pollutes the image sent to Gemini.
 * - Soft, airy, low-alpha cyan/indigo light veil + delicate glowing edge frame + smooth top-to-bottom scan ribbon.
 * - Automatically detaches itself from [WindowManager] on completion (with a safety timeout cleanup).
 */
object SmartReplyScanFlashOverlay {
    internal const val FLASH_DURATION_MS = 820L
    private const val SAFETY_CLEANUP_MS = 1200L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeView: SmartReplyScanFlashView? = null
    private var activeWindowManager: WindowManager? = null
    private var pendingCleanup: Runnable? = null

    /**
     * Triggers a single lightweight full-screen scan shimmer if overlay permission is granted.
     * Safe to call from any thread; no-ops gracefully if overlay permission is not granted.
     */
    fun showIfPermitted(context: Context): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        val appContext = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return showOnMainThread(appContext)
        }
        mainHandler.post { showOnMainThread(appContext) }
        return true
    }

    fun dismiss() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dismissOnMainThread()
        } else {
            mainHandler.post { dismissOnMainThread() }
        }
    }

    private fun showOnMainThread(appContext: Context): Boolean {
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
        val cleanup = Runnable { dismissOnMainThread() }
        pendingCleanup = cleanup
        mainHandler.postDelayed(cleanup, SAFETY_CLEANUP_MS)

        view.startScanFlashAnimation {
            dismissOnMainThread()
        }
        return true
    }

    private fun dismissOnMainThread() {
        pendingCleanup?.let { mainHandler.removeCallbacks(it) }
        pendingCleanup = null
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
 * 1. A very delicate translucent light flash across the display (peaks gently at ~8.5% alpha).
 * 2. A soft cyan-to-indigo perimeter glow hugging the screen border.
 * 3. A smooth translucent scan light wave gliding from top to bottom.
 */
internal class SmartReplyScanFlashView(context: Context) : View(context) {

    private var animator: ValueAnimator? = null
    internal var progress: Float = 0f
        private set

    private val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    fun startScanFlashAnimation(onComplete: () -> Unit) {
        cancelAnimation()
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

    fun cancelAnimation() {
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

        val p = progress.coerceIn(0f, 1f)

        // 1. Subtle, airy light flash veil peaking softly early then fading out smoothly
        val veilAlpha = computeVeilAlpha(p)
        if (veilAlpha > 0.002f) {
            veilPaint.color = Color.argb((veilAlpha * 255f).toInt().coerceIn(0, 255), 224, 242, 254)
            canvas.drawRect(0f, 0f, w, h, veilPaint)
        }

        // 2. Delicate glowing cyan-indigo border hugging screen edges
        val borderAlpha = computeBorderAlpha(p)
        if (borderAlpha > 0.005f) {
            val strokePx = 4.5f * density
            val inset = strokePx * 0.5f
            borderRect.set(inset, inset, w - inset, h - inset)
            borderPaint.strokeWidth = strokePx
            borderPaint.shader = LinearGradient(
                0f,
                0f,
                w,
                h,
                intArrayOf(
                    Color.argb((borderAlpha * 255f).toInt().coerceIn(0, 255), 56, 189, 248),
                    Color.argb((borderAlpha * 235f).toInt().coerceIn(0, 255), 129, 140, 248),
                    Color.argb((borderAlpha * 255f).toInt().coerceIn(0, 255), 34, 211, 238)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            val cornerPx = 22f * density
            canvas.drawRoundRect(borderRect, cornerPx, cornerPx, borderPaint)
        }

        // 3. Soft translucent scan light ribbon gliding smoothly top -> bottom
        val beamAlpha = computeBeamAlpha(p)
        if (beamAlpha > 0.005f) {
            val bandHeight = (h * 0.14f).coerceIn(72f * density, 220f * density)
            val travel = h + bandHeight
            val centerY = -bandHeight * 0.5f + travel * p
            val topY = centerY - bandHeight * 0.5f
            val bottomY = centerY + bandHeight * 0.5f
            val peakAlphaInt = (beamAlpha * 255f).toInt().coerceIn(0, 255)
            val coreAlphaInt = (beamAlpha * 1.18f * 255f).toInt().coerceIn(0, 255)

            beamPaint.shader = LinearGradient(
                0f,
                topY,
                0f,
                bottomY,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(peakAlphaInt, 56, 189, 248),
                    Color.argb(coreAlphaInt, 224, 242, 254),
                    Color.argb(peakAlphaInt, 129, 140, 248),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f),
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
    }
}
