package com.example.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MrKeyboardApp
import com.example.R
import com.example.data.ai.configureAppCheck
import com.example.data.preferences.KeyboardPreferences
import com.example.data.preferences.MrCaptureLanguageSwap
import com.example.data.preferences.MrCaptureSourceLanguage
import com.example.data.preferences.MrCaptureTargetLanguage
import com.example.data.preferences.MrGestureSettings
import com.example.engine.FrameCaptureResult
import com.example.engine.InPlaceTranslationResult
import com.example.engine.MrCapturedTextBridge
import com.example.engine.MrOverlayActions
import com.example.engine.ScreenTextCaptureEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Foreground overlay service powering the movable in-place Mr translation lens:
 * 1. Detaching Mr above the keyboard (or opening from the notification shortcut) opens a movable
 *    rectangular translation lens frame that stays pinned automatically.
 * 2. Placing/moving the rectangular frame over any text on screen translates ONLY that text
 *    directly inside the frame right in the same spot (matching the underlying surface colors),
 *    without popping out a separate extraction card.
 * 3. To hide the pinned lens, drag it back onto the Pin button in Mr's original keyboard slot
 *    (or onto the bottom-start Pin target when the keyboard is closed).
 */
class MrFloatingCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val captureEngine = ScreenTextCaptureEngine()

    private lateinit var windowManager: WindowManager
    private lateinit var preferences: KeyboardPreferences

    private var currentSettings = MrGestureSettings()
    private var notificationShortcutActive = false

    // Transient drag-aiming overlay while finger is still dragging out from keyboard Mr key
    private var dragOverlayRefs: MrFloatingPopupViews.DragTargetOverlayRefs? = null
    private var dragOverlayParams: WindowManager.LayoutParams? = null

    // Auto-pinned movable in-place translation lens
    private var translationLensRefs: MrFloatingPopupViews.TranslationLensRefs? = null
    private var translationLensParams: WindowManager.LayoutParams? = null

    // Fallback Pin/Dock target shown while dragging the pinned lens if the keyboard is currently hidden
    private var floatingDockTargetRefs: MrFloatingPopupViews.FloatingDockTargetRefs? = null
    private var floatingDockTargetParams: WindowManager.LayoutParams? = null

    // Transient status pill (used only for rare error/guidance notices)
    private var statusPillView: View? = null
    private var statusDismissJob: Job? = null
    private var captureJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        isInForeground = false
        // Critical: launching the floating translator from Control Center Quick Settings Tile can
        // happen before MainActivity or MrKeyboardService runs, so always initialize App Check here.
        configureAppCheck(this, null)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        preferences = (application as MrKeyboardApp).repository.preferences
        ensureNotificationChannel()

        serviceScope.launch {
            preferences.settingsFlow.collect { s ->
                val prev = currentSettings
                currentSettings = s.mrGestureSettings
                val activeRefs = translationLensRefs
                if (activeRefs != null) {
                    val (targetW, targetH) = lensFrameSizePx()
                    val sizeMismatch = abs(activeRefs.frameWidthPx - targetW) > dpToPx(3f) ||
                        abs(activeRefs.frameHeightPx - targetH) > dpToPx(3f)
                    if (prev.floatingButtonAlpha != currentSettings.floatingButtonAlpha) {
                        rebuildTranslationLensPreservingPosition()
                    } else if ((prev.captureBoxSizeDp != currentSettings.captureBoxSizeDp ||
                            prev.captureBoxHeightDp != currentSettings.captureBoxHeightDp) &&
                        sizeMismatch
                    ) {
                        rebuildTranslationLensPreservingPosition()
                    } else if (prev.captureTargetLanguage != currentSettings.captureTargetLanguage ||
                        prev.captureSourceLanguage != currentSettings.captureSourceLanguage
                    ) {
                        activeRefs.updateLanguagePair(
                            currentSettings.captureSourceLanguage,
                            currentSettings.captureTargetLanguage
                        )
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val startedAsForeground = intent?.getBooleanExtra(EXTRA_STARTED_AS_FOREGROUND, false) ?: false
        val action = intent?.action

        // Android strictly requires startForeground() after startForegroundService(), even if
        // we immediately redirect to a permission dialog or stopSelf().
        if (startedAsForeground) {
            val wantProjection = !MrScreenCaptureAccessibilityService.isReady() &&
                (MrCapturedTextBridge.hasMediaProjectionGrant() || isForegroundMediaProjection)
            promoteToForeground(useMediaProjectionType = wantProjection)
        }

        if (action == null) {
            maybeStopIfIdle()
            return START_NOT_STICKY
        }

        when (action) {
            MrOverlayActions.ACTION_SHOW_NOTIFICATION -> {
                // Control Center Quick Settings Tile replaced the persistent notification shortcut;
                // sync the tile and stop foreground if no floating lens is currently visible.
                MrQuickSettingsTileService.requestTileSync(this)
                maybeStopIfIdle()
            }

            MrOverlayActions.ACTION_HIDE_NOTIFICATION -> {
                notificationShortcutActive = false
                MrQuickSettingsTileService.requestTileSync(this)
                maybeStopIfIdle()
            }

            MrOverlayActions.ACTION_TOGGLE_FROM_NOTIFICATION -> {
                if (translationLensRefs != null) {
                    removeTranslationLens()
                    maybeStopIfIdle()
                } else {
                    openAndPinLensAt(rect = defaultCenterLensRect(), autoTranslate = true)
                }
            }

            MrOverlayActions.ACTION_START_EXTERNAL_DRAG -> {
                val x = intent.getFloatExtra(MrOverlayActions.EXTRA_SCREEN_X, screenWidthPx() / 2f)
                val y = intent.getFloatExtra(MrOverlayActions.EXTRA_SCREEN_Y, screenHeightPx() / 2f)
                if (Settings.canDrawOverlays(this)) {
                    if (!isInForeground) {
                        promoteToForeground(useMediaProjectionType = false)
                    }
                    showOrMoveExternalDragOverlay(x, y)
                } else {
                    maybeStopIfIdle()
                }
            }

            MrOverlayActions.ACTION_UPDATE_EXTERNAL_DRAG -> {
                val x = intent.getFloatExtra(MrOverlayActions.EXTRA_SCREEN_X, screenWidthPx() / 2f)
                val y = intent.getFloatExtra(MrOverlayActions.EXTRA_SCREEN_Y, screenHeightPx() / 2f)
                if (Settings.canDrawOverlays(this)) {
                    showOrMoveExternalDragOverlay(x, y)
                }
            }

            MrOverlayActions.ACTION_CANCEL_EXTERNAL_DRAG -> {
                removeExternalDragOverlay()
                maybeStopIfIdle()
            }

            MrOverlayActions.ACTION_FINISH_EXTERNAL_DRAG -> {
                val x = intent.getFloatExtra(MrOverlayActions.EXTRA_SCREEN_X, screenWidthPx() / 2f)
                val y = intent.getFloatExtra(MrOverlayActions.EXTRA_SCREEN_Y, screenHeightPx() / 2f)
                val rect = buildCaptureRectAround(x, y)
                removeExternalDragOverlay()
                // After pulling Mr out over text, auto-pin the movable lens right there & translate in place!
                openAndPinLensAt(rect = rect, autoTranslate = true)
            }

            MrOverlayActions.ACTION_CAPTURE_REGION -> {
                val left = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_LEFT, 0)
                val top = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_TOP, 0)
                val right = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_RIGHT, 0)
                val bottom = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_BOTTOM, 0)
                val rect = if (right > left && bottom > top) Rect(left, top, right, bottom) else defaultCenterLensRect()
                openAndPinLensAt(rect = rect, autoTranslate = true)
            }

            MrOverlayActions.ACTION_CAPTURE_SMART_REPLY_SCREEN -> {
                val left = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_LEFT, 0)
                val top = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_TOP, 0)
                val right = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_RIGHT, 0)
                val bottom = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_BOTTOM, 0)
                val cropRect = if (right > left && bottom > top) Rect(left, top, right, bottom) else null
                captureFullScreenForSmartReply(cropRectPx = cropRect)
            }

            MrOverlayActions.ACTION_PIN_FLOATING -> {
                removeExternalDragOverlay()
                openAndPinLensAt(rect = defaultCenterLensRect(), autoTranslate = true)
            }

            MrOverlayActions.ACTION_UNPIN_FLOATING -> {
                removeTranslationLens()
                maybeStopIfIdle()
            }

            MrOverlayActions.ACTION_KEYBOARD_HIDDEN -> {
                removeExternalDragOverlay()
                MrCapturedTextBridge.updateMrDockSlotScreenRect(null)
                if (!currentSettings.keepFloatingAfterKeyboardClose) {
                    removeTranslationLens()
                    maybeStopIfIdle()
                }
            }

            MrOverlayActions.ACTION_SYNC_SETTINGS -> {
                MrQuickSettingsTileService.requestTileSync(this)
                maybeStopIfIdle()
            }

            MrOverlayActions.ACTION_RELEASE_PROJECTION -> {
                removeTranslationLens(releaseProjection = true)
                stopForegroundCompat()
                stopSelf()
            }
        }

        val staySticky = translationLensRefs != null ||
            dragOverlayRefs != null ||
            shouldKeepProjectionWarmInStandby()
        return if (staySticky) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        isServiceRunning = false
        isInForeground = false
        isForegroundMediaProjection = false
        captureJob?.cancel()
        captureEngine.releaseCaptureSession()
        MrCapturedTextBridge.clearMediaProjectionGrant()
        removeExternalDragOverlay()
        removeFloatingDockTarget()
        removeTranslationLens()
        removeStatusPill()
        MrCapturedTextBridge.setFloatingPinned(false)
        MrCapturedTextBridge.setHoveringDockSlot(false)
        MrQuickSettingsTileService.requestTileSync(this)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun realScreenWidthHeightDpi(): Triple<Int, Int, Int> {
        val dm = resources.displayMetrics
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = runCatching { windowManager.currentWindowMetrics.bounds }.getOrNull()
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                return Triple(bounds.width(), bounds.height(), dm.densityDpi.coerceAtLeast(160))
            }
        }
        val realDm = DisplayMetrics()
        @Suppress("DEPRECATION")
        val ok = runCatching { windowManager.defaultDisplay?.getRealMetrics(realDm) }.isSuccess
        return if (ok && realDm.widthPixels > 0 && realDm.heightPixels > 0) {
            Triple(
                realDm.widthPixels,
                realDm.heightPixels,
                realDm.densityDpi.takeIf { it > 0 } ?: dm.densityDpi.coerceAtLeast(160)
            )
        } else {
            Triple(
                dm.widthPixels.coerceAtLeast(320),
                dm.heightPixels.coerceAtLeast(480),
                dm.densityDpi.coerceAtLeast(160)
            )
        }
    }

    private fun screenMetrics(): DisplayMetrics = resources.displayMetrics
    private fun screenWidthPx(): Int = realScreenWidthHeightDpi().first.coerceAtLeast(320)
    private fun screenHeightPx(): Int = realScreenWidthHeightDpi().second.coerceAtLeast(480)
    private fun dpToPx(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, screenMetrics()).toInt()

    private fun pxToDpF(px: Int): Float =
        px / screenMetrics().density.coerceAtLeast(1f)

    private fun lensFrameSizePx(): Pair<Int, Int> {
        // Keep a comfortable minimum width so [Source] [⇄] [Target] [⤢] [✕] fit crisply on one bar
        val maxW = (screenWidthPx() - dpToPx(12f)).coerceAtLeast(dpToPx(MIN_LENS_WIDTH_DP))
        val minW = dpToPx(MIN_LENS_WIDTH_DP).coerceAtMost(maxW)
        val boxW = dpToPx(currentSettings.captureBoxSizeDp.coerceAtLeast(MIN_LENS_WIDTH_DP))
            .coerceIn(minW, maxW)

        val maxH = (screenHeightPx() - dpToPx(130f)).coerceAtLeast(dpToPx(MIN_LENS_HEIGHT_DP))
        val minH = dpToPx(MIN_LENS_HEIGHT_DP).coerceAtMost(maxH)
        val rawH = if (currentSettings.captureBoxHeightDp > 0f) {
            dpToPx(currentSettings.captureBoxHeightDp)
        } else {
            (boxW * 0.50f).toInt()
        }
        val boxH = rawH.coerceIn(minH, maxH)
        return boxW to boxH
    }

    private fun defaultCenterLensRect(): Rect {
        val (boxW, boxH) = lensFrameSizePx()
        val sw = screenWidthPx()
        val sh = screenHeightPx()
        val left = ((sw - boxW) / 2).coerceAtLeast(0)
        val top = (sh * 0.28f).toInt().coerceIn(dpToPx(64f), (sh - boxH).coerceAtLeast(dpToPx(64f)))
        return Rect(left, top, (left + boxW).coerceAtMost(sw), (top + boxH).coerceAtMost(sh))
    }

    private fun buildCaptureRectAround(centerX: Float, centerY: Float): Rect {
        val (boxW, boxH) = lensFrameSizePx()
        val sw = screenWidthPx()
        val sh = screenHeightPx()
        // Center the capture box slightly above the finger so the finger doesn't hide target text
        val boxCenterY = (centerY - boxH * 0.52f).toInt()
        val left = (centerX.toInt() - boxW / 2).coerceIn(0, (sw - boxW).coerceAtLeast(0))
        val top = (boxCenterY - boxH / 2).coerceIn(dpToPx(36f), (sh - boxH).coerceAtLeast(dpToPx(36f)))
        return Rect(left, top, (left + boxW).coerceAtMost(sw), (top + boxH).coerceAtMost(sh))
    }

    private fun showOrMoveExternalDragOverlay(screenX: Float, screenY: Float) {
        val (boxW, boxH) = lensFrameSizePx()

        if (dragOverlayRefs == null) {
            val refs = MrFloatingPopupViews.buildDragTargetOverlay(this, boxW, boxH)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            dragOverlayRefs = refs
            dragOverlayParams = params
            runCatching { windowManager.addView(refs.rootView, params) }
        }

        val params = dragOverlayParams ?: return
        val refs = dragOverlayRefs ?: return
        val targetRect = buildCaptureRectAround(screenX, screenY)
        params.x = targetRect.left.coerceIn(0, (screenWidthPx() - boxW).coerceAtLeast(0))
        params.y = (targetRect.top - dpToPx(32f)).coerceAtLeast(0)
        runCatching { windowManager.updateViewLayout(refs.rootView, params) }
    }

    private fun removeExternalDragOverlay() {
        dragOverlayRefs?.let { refs ->
            runCatching { windowManager.removeViewImmediate(refs.rootView) }
        }
        dragOverlayRefs = null
        dragOverlayParams = null
    }

    private fun openAndPinLensAt(rect: Rect, autoTranslate: Boolean) {
        if (!Settings.canDrawOverlays(this)) {
            requestPermissionsForAction(
                needOverlay = true,
                needMediaProjection = !MrCapturedTextBridge.hasAnyScreenCapturePermission(),
                needNotifications = false,
                followupAction = MrOverlayActions.ACTION_CAPTURE_REGION,
                cropRect = rect,
                keepFloatingAfterCapture = true
            )
            maybeStopIfIdle()
            return
        }

        if (!isInForeground) {
            val needMediaProjectionFgs = !MrScreenCaptureAccessibilityService.isReady() &&
                MrCapturedTextBridge.hasMediaProjectionGrant()
            promoteToForeground(useMediaProjectionType = needMediaProjectionFgs)
        }

        val existingRefs = translationLensRefs
        val existingParams = translationLensParams
        if (existingRefs != null && existingParams != null) {
            val maxX = (screenWidthPx() - existingRefs.frameWidthPx).coerceAtLeast(0)
            val maxY = (screenHeightPx() - (existingRefs.handleHeightPx + existingRefs.frameHeightPx)).coerceAtLeast(0)
            val topFlipEnterPx = dpToPx(TOP_FLIP_ENTER_DP)
            val topFlipExitPx = dpToPx(TOP_FLIP_EXIT_DP)
            val shouldFlipBottom = resolveLensToolbarAtBottom(
                lensFrameTopPx = rect.top,
                currentlyAtBottom = existingRefs.isToolbarAtBottom(),
                enterThresholdPx = topFlipEnterPx,
                exitThresholdPx = topFlipExitPx
            )
            existingRefs.setToolbarAtBottom(shouldFlipBottom)
            existingParams.x = rect.left.coerceIn(0, maxX)
            val desiredY = if (shouldFlipBottom) rect.top else rect.top - existingRefs.handleHeightPx
            existingParams.y = desiredY.coerceIn(dpToPx(TOP_EDGE_MIN_Y_DP), maxY)
            runCatching { windowManager.updateViewLayout(existingRefs.rootView, existingParams) }
            MrCapturedTextBridge.setFloatingPinned(true)
        } else {
            showTranslationLens(initialFrameRect = rect)
        }

        if (autoTranslate) {
            translateLensInPlace()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showTranslationLens(initialFrameRect: Rect) {
        val (boxW, boxH) = lensFrameSizePx()
        val refs = MrFloatingPopupViews.buildTranslationLensView(
            context = this,
            frameWidthPx = boxW,
            frameHeightPx = boxH,
            initialLanguage = currentSettings.captureTargetLanguage,
            alpha = currentSettings.floatingButtonAlpha,
            onCycleLanguageClick = { cycleLensTargetLanguage() },
            onCloseClick = {
                triggerCaptureHaptic()
                removeTranslationLens()
                maybeStopIfIdle()
            },
            initialSourceLanguage = currentSettings.captureSourceLanguage,
            onCycleSourceLanguageClick = { cycleLensSourceLanguage() },
            onSwapLanguagesClick = { swapLensLanguages() },
            onResizeTapClick = { cycleLensPresetSize() },
            onSelectSourceLanguage = { selectLensSourceLanguage(it) },
            onSelectTargetLanguage = { selectLensTargetLanguage(it) }
        )

        val totalHeight = refs.handleHeightPx + refs.frameHeightPx
        val maxX = (screenWidthPx() - refs.frameWidthPx).coerceAtLeast(0)
        val maxY = (screenHeightPx() - totalHeight).coerceAtLeast(0)
        val minTopY = dpToPx(TOP_EDGE_MIN_Y_DP)
        val topFlipEnterPx = dpToPx(TOP_FLIP_ENTER_DP)
        val topFlipExitPx = dpToPx(TOP_FLIP_EXIT_DP)

        val initialAtBottom = resolveLensToolbarAtBottom(
            lensFrameTopPx = initialFrameRect.top,
            currentlyAtBottom = false,
            enterThresholdPx = topFlipEnterPx,
            exitThresholdPx = topFlipExitPx
        )
        refs.setToolbarAtBottom(initialAtBottom)

        val params = WindowManager.LayoutParams(
            refs.frameWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            x = initialFrameRect.left.coerceIn(0, maxX)
            val initialY = if (initialAtBottom) initialFrameRect.top else initialFrameRect.top - refs.handleHeightPx
            y = initialY.coerceIn(minTopY, maxY)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val dockHitMarginPx = dpToPx(34f)

        var startRawX = 0f
        var startRawY = 0f
        var startParamX = 0
        var startParamY = 0
        var isDragging = false
        var hoveringDock = false

        val dragTouchListener = View.OnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startParamX = params.x
                    startParamY = params.y
                    isDragging = false
                    hoveringDock = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startRawX
                    val dy = event.rawY - startRawY
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                        captureJob?.cancel()
                        refs.hideLanguagePicker()
                        refs.applyAimingState(false)
                        if (MrCapturedTextBridge.mrDockSlotScreenRect.value == null) {
                            showFloatingDockTarget()
                        }
                    }
                    if (isDragging) {
                        val curMaxX = (screenWidthPx() - refs.frameWidthPx).coerceAtLeast(0)
                        val curMaxY = (screenHeightPx() - (refs.handleHeightPx + refs.frameHeightPx)).coerceAtLeast(0)
                        params.x = (startParamX + dx.toInt()).coerceIn(0, curMaxX)
                        val rawCandidateY = (startParamY + dy.toInt()).coerceIn(minTopY, curMaxY)

                        // Compute where the rectangular translation frame top is on screen, then flip
                        // the toolbar to the bottom when near the top edge (and back to top when lowered)
                        // while shifting params.y & startParamY so the lens frame never jumps a pixel.
                        val wasBottom = refs.isToolbarAtBottom()
                        val frameTopPx = if (wasBottom) rawCandidateY else rawCandidateY + refs.handleHeightPx
                        val wantBottom = resolveLensToolbarAtBottom(
                            lensFrameTopPx = frameTopPx,
                            currentlyAtBottom = wasBottom,
                            enterThresholdPx = topFlipEnterPx,
                            exitThresholdPx = topFlipExitPx
                        )
                        if (wantBottom != wasBottom) {
                            refs.setToolbarAtBottom(wantBottom)
                            val yShift = if (wantBottom) refs.handleHeightPx else -refs.handleHeightPx
                            startParamY += yShift
                            params.y = (rawCandidateY + yShift).coerceIn(minTopY, curMaxY)
                        } else {
                            params.y = rawCandidateY
                        }
                        runCatching { windowManager.updateViewLayout(refs.rootView, params) }

                        val overDock = isOverDockTarget(event.rawX, event.rawY, params, refs, dockHitMarginPx)
                        if (overDock != hoveringDock) {
                            hoveringDock = overDock
                            MrCapturedTextBridge.setHoveringDockSlot(overDock)
                            floatingDockTargetRefs?.setHovered?.invoke(overDock)
                            refs.applyAimingState(overDock)
                            if (overDock) {
                                triggerCaptureHaptic()
                            }
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasDragging = isDragging
                    val dropOnDock = hoveringDock && event.actionMasked == MotionEvent.ACTION_UP
                    isDragging = false
                    hoveringDock = false
                    MrCapturedTextBridge.setHoveringDockSlot(false)
                    removeFloatingDockTarget()

                    if (dropOnDock) {
                        // Dragged back onto the Pin button in Mr's slot -> hide & dismiss the lens!
                        triggerCaptureHaptic()
                        removeTranslationLens()
                        maybeStopIfIdle()
                    } else if (wasDragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        // Released over text on screen -> stay pinned right here & translate directly inside the frame!
                        translateLensInPlace()
                    } else if (!wasDragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        // Single tap on the lens frame -> refresh in-place translation under the current box
                        translateLensInPlace()
                    }
                    true
                }

                else -> false
            }
        }

        refs.lensFrameBox.setOnTouchListener(dragTouchListener)
        refs.handleBar.setOnTouchListener(dragTouchListener)

        // Direct drag-to-resize AND single-tap-to-cycle-size on the resize button (⤢)
        // sitting cleanly between the language switcher and the close (✕) button.
        var resizeStartRawX = 0f
        var resizeStartRawY = 0f
        var resizeStartX = 0
        var resizeStartY = 0
        var resizeStartW = 0
        var resizeStartH = 0
        var resizeStartedAtBottom = false
        var isResizingDrag = false

        refs.resizeButton.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    resizeStartRawX = event.rawX
                    resizeStartRawY = event.rawY
                    resizeStartX = params.x
                    resizeStartY = params.y
                    resizeStartW = refs.frameWidthPx
                    resizeStartH = refs.frameHeightPx
                    resizeStartedAtBottom = refs.isToolbarAtBottom()
                    isResizingDrag = false
                    refs.setResizeHighlight(true)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - resizeStartRawX
                    val dy = event.rawY - resizeStartRawY
                    if (!isResizingDrag && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isResizingDrag = true
                        captureJob?.cancel()
                        refs.hideLanguagePicker()
                    }
                    if (isResizingDrag) {
                        val sw = screenWidthPx()
                        val sh = screenHeightPx()
                        val maxW = (sw - dpToPx(12f)).coerceAtLeast(dpToPx(MIN_LENS_WIDTH_DP))
                        val minW = dpToPx(MIN_LENS_WIDTH_DP).coerceAtMost(maxW)
                        val maxH = (sh - refs.handleHeightPx - dpToPx(84f)).coerceAtLeast(dpToPx(MIN_LENS_HEIGHT_DP))
                        val minH = dpToPx(MIN_LENS_HEIGHT_DP).coerceAtMost(maxH)

                        val resized = computeDraggedLensResize(
                            startX = resizeStartX,
                            startY = resizeStartY,
                            startWidthPx = resizeStartW,
                            startHeightPx = resizeStartH,
                            dxPx = dx.toInt(),
                            dyPx = dy.toInt(),
                            toolbarAtBottom = resizeStartedAtBottom,
                            handleHeightPx = refs.handleHeightPx,
                            minWidthPx = minW,
                            maxWidthPx = maxW,
                            minHeightPx = minH,
                            maxHeightPx = maxH,
                            minTopY = minTopY,
                            screenWidthPx = sw,
                            screenHeightPx = sh
                        )
                        refs.updateFrameSize(resized.widthPx, resized.heightPx)
                        params.width = resized.widthPx
                        params.x = resized.x
                        params.y = resized.y
                        refs.applyResizingState(
                            pxToDpF(resized.widthPx).toInt(),
                            pxToDpF(resized.heightPx).toInt()
                        )
                        runCatching { windowManager.updateViewLayout(refs.rootView, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    refs.setResizeHighlight(false)
                    val didDrag = isResizingDrag
                    isResizingDrag = false
                    if (didDrag) {
                        // Flip toolbar to bottom if user resized the top edge close to the top of screen
                        val curMaxY = (screenHeightPx() - (refs.handleHeightPx + refs.frameHeightPx)).coerceAtLeast(0)
                        val wasBottom = refs.isToolbarAtBottom()
                        val frameTopPx = if (wasBottom) params.y else params.y + refs.handleHeightPx
                        val wantBottom = resolveLensToolbarAtBottom(
                            lensFrameTopPx = frameTopPx,
                            currentlyAtBottom = wasBottom,
                            enterThresholdPx = topFlipEnterPx,
                            exitThresholdPx = topFlipExitPx
                        )
                        if (wantBottom != wasBottom) {
                            refs.setToolbarAtBottom(wantBottom)
                            val yShift = if (wantBottom) refs.handleHeightPx else -refs.handleHeightPx
                            params.y = (params.y + yShift).coerceIn(minTopY, curMaxY)
                            runCatching { windowManager.updateViewLayout(refs.rootView, params) }
                        }

                        val newWDp = pxToDpF(refs.frameWidthPx)
                        val newHDp = pxToDpF(refs.frameHeightPx)
                        currentSettings = currentSettings.copy(
                            captureBoxSizeDp = newWDp,
                            captureBoxHeightDp = newHDp
                        )
                        serviceScope.launch {
                            preferences.setMrCaptureBoxDimensions(newWDp, newHDp)
                        }
                        triggerCaptureHaptic()
                        if (event.actionMasked == MotionEvent.ACTION_UP) {
                            translateLensInPlace()
                        }
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        cycleLensPresetSize()
                    }
                    true
                }

                else -> false
            }
        }

        translationLensRefs = refs
        translationLensParams = params
        MrCapturedTextBridge.setFloatingPinned(true)
        MrQuickSettingsTileService.requestTileSync(this)
        runCatching { windowManager.addView(refs.rootView, params) }
        triggerCaptureHaptic()
    }

    private fun cycleLensPresetSize() {
        val refs = translationLensRefs ?: return
        val params = translationLensParams ?: return
        val sw = screenWidthPx()
        val sh = screenHeightPx()
        val maxWDp = pxToDpF((sw - dpToPx(12f)).coerceAtLeast(dpToPx(MIN_LENS_WIDTH_DP)))
        val maxHDp = pxToDpF((sh - refs.handleHeightPx - dpToPx(84f)).coerceAtLeast(dpToPx(MIN_LENS_HEIGHT_DP)))

        val (nextWDp, nextHDp) = nextPresetLensSizeDp(
            currentWidthDp = pxToDpF(refs.frameWidthPx),
            currentHeightDp = pxToDpF(refs.frameHeightPx),
            maxWidthDp = maxWDp,
            maxHeightDp = maxHDp
        )
        val newWPx = dpToPx(nextWDp).coerceIn(dpToPx(MIN_LENS_WIDTH_DP), (sw - dpToPx(12f)).coerceAtLeast(dpToPx(MIN_LENS_WIDTH_DP)))
        val newHPx = dpToPx(nextHDp).coerceIn(dpToPx(MIN_LENS_HEIGHT_DP), (sh - refs.handleHeightPx - dpToPx(84f)).coerceAtLeast(dpToPx(MIN_LENS_HEIGHT_DP)))

        // Keep center horizontally anchored while clamping inside the screen
        val oldCenterX = params.x + refs.frameWidthPx / 2
        val minTopY = dpToPx(TOP_EDGE_MIN_Y_DP)
        val maxX = (sw - newWPx).coerceAtLeast(0)
        val maxY = (sh - (refs.handleHeightPx + newHPx)).coerceAtLeast(0)

        refs.updateFrameSize(newWPx, newHPx)
        params.width = newWPx
        params.x = (oldCenterX - newWPx / 2).coerceIn(0, maxX)
        params.y = params.y.coerceIn(minTopY, maxY)
        runCatching { windowManager.updateViewLayout(refs.rootView, params) }

        currentSettings = currentSettings.copy(
            captureBoxSizeDp = nextWDp,
            captureBoxHeightDp = nextHDp
        )
        serviceScope.launch {
            preferences.setMrCaptureBoxDimensions(nextWDp, nextHDp)
        }
        triggerCaptureHaptic()
        translateLensInPlace()
    }

    private fun isOverDockTarget(
        fingerX: Float,
        fingerY: Float,
        lensParams: WindowManager.LayoutParams,
        refs: MrFloatingPopupViews.TranslationLensRefs,
        marginPx: Int
    ): Boolean {
        val lensCenterX = lensParams.x + refs.frameWidthPx / 2f
        val lensBottomY = lensParams.y + refs.handleHeightPx + refs.frameHeightPx.toFloat()

        // 1. Primary dock target: the real Pin button located in Mr's original keyboard slot!
        if (MrCapturedTextBridge.mrDockSlotScreenRect.value != null) {
            return MrCapturedTextBridge.isPointOverDockSlot(fingerX, fingerY, marginPx) ||
                MrCapturedTextBridge.isPointOverDockSlot(lensCenterX, lensBottomY, marginPx)
        }

        // 2. Fallback dock target when the keyboard is currently hidden
        val dockParams = floatingDockTargetParams ?: return false
        val dockW = dpToPx(180f)
        val dockH = dpToPx(64f)
        val dockRect = Rect(
            dockParams.x - marginPx,
            dockParams.y - marginPx,
            dockParams.x + dockW + marginPx,
            dockParams.y + dockH + marginPx
        )
        return dockRect.contains(fingerX.toInt(), fingerY.toInt()) ||
            dockRect.contains(lensCenterX.toInt(), lensBottomY.toInt())
    }

    private fun showFloatingDockTarget() {
        if (floatingDockTargetRefs != null) return
        val refs = MrFloatingPopupViews.buildFloatingDockTargetView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dpToPx(14f)
            y = (screenHeightPx() - dpToPx(116f)).coerceAtLeast(dpToPx(120f))
        }
        floatingDockTargetRefs = refs
        floatingDockTargetParams = params
        runCatching { windowManager.addView(refs.rootView, params) }
    }

    private fun removeFloatingDockTarget() {
        floatingDockTargetRefs?.let { refs ->
            runCatching { windowManager.removeViewImmediate(refs.rootView) }
        }
        floatingDockTargetRefs = null
        floatingDockTargetParams = null
    }

    private fun rebuildTranslationLensPreservingPosition() {
        val currentRect = currentLensFrameScreenRect() ?: defaultCenterLensRect()
        removeTranslationLens(releaseProjection = false)
        showTranslationLens(currentRect)
    }

    private fun removeTranslationLens(releaseProjection: Boolean = false) {
        captureJob?.cancel()
        translationLensRefs?.let { refs ->
            runCatching { windowManager.removeViewImmediate(refs.rootView) }
        }
        translationLensRefs = null
        translationLensParams = null
        if (releaseProjection) {
            captureEngine.releaseCaptureSession()
            MrCapturedTextBridge.clearMediaProjectionGrant()
        } else if (shouldKeepProjectionWarmInStandby()) {
            // Keep the MediaProjection session warm in standby so reopening the floating lens
            // never asks for screen recording permission again; refresh notification with Stop action.
            refreshForegroundNotificationIfActive()
        }
        MrCapturedTextBridge.setFloatingPinned(false)
        MrCapturedTextBridge.setHoveringDockSlot(false)
        MrQuickSettingsTileService.requestTileSync(this)
    }

    private fun currentLensFrameScreenRect(): Rect? {
        val refs = translationLensRefs ?: return null
        val params = translationLensParams ?: return null
        val (realW, realH, _) = realScreenWidthHeightDpi()
        val sw = realW.coerceAtLeast(1)
        val sh = realH.coerceAtLeast(1)

        // Prefer exact physical screen coordinates of lensFrameBox so the cropped MediaProjection
        // bitmap aligns pixel-for-pixel with InPlaceTranslationOverlayView.
        if (refs.lensFrameBox.isAttachedToWindow &&
            refs.lensFrameBox.width > 0 &&
            refs.lensFrameBox.height > 0
        ) {
            val loc = IntArray(2)
            refs.lensFrameBox.getLocationOnScreen(loc)
            val left = loc[0].coerceIn(0, (sw - 1).coerceAtLeast(0))
            val top = loc[1].coerceIn(0, (sh - 1).coerceAtLeast(0))
            val right = (left + refs.lensFrameBox.width).coerceIn(left + 1, sw)
            val bottom = (top + refs.lensFrameBox.height).coerceIn(top + 1, sh)
            return Rect(left, top, right, bottom)
        }

        val left = params.x.coerceIn(0, (sw - 1).coerceAtLeast(0))
        val rawTop = if (refs.isToolbarAtBottom()) params.y else params.y + refs.handleHeightPx
        val top = rawTop.coerceIn(0, (sh - 1).coerceAtLeast(0))
        val right = (left + refs.frameWidthPx).coerceIn(left + 1, sw)
        val bottom = (top + refs.frameHeightPx).coerceIn(top + 1, sh)
        return Rect(left, top, right, bottom)
    }

    private fun selectLensSourceLanguage(selected: MrCaptureSourceLanguage) {
        val adjustedTarget = if (selected != MrCaptureSourceLanguage.AUTO &&
            selected.code == currentSettings.captureTargetLanguage.code
        ) {
            if (selected == MrCaptureSourceLanguage.ARABIC) {
                MrCaptureTargetLanguage.ENGLISH
            } else {
                MrCaptureTargetLanguage.ARABIC
            }
        } else {
            currentSettings.captureTargetLanguage
        }
        triggerCaptureHaptic()
        applyLensLanguagePair(selected, adjustedTarget)
    }

    private fun selectLensTargetLanguage(selected: MrCaptureTargetLanguage) {
        val adjustedSource = if (currentSettings.captureSourceLanguage != MrCaptureSourceLanguage.AUTO &&
            currentSettings.captureSourceLanguage.code == selected.code
        ) {
            MrCaptureSourceLanguage.AUTO
        } else {
            currentSettings.captureSourceLanguage
        }
        triggerCaptureHaptic()
        applyLensLanguagePair(adjustedSource, selected)
    }

    private fun cycleLensSourceLanguage() {
        val all = MrCaptureSourceLanguage.entries
        val idx = all.indexOf(currentSettings.captureSourceLanguage)
        val next = all[(idx + 1) % all.size]
        selectLensSourceLanguage(next)
    }

    private fun swapLensLanguages() {
        val (newSource, newTarget) = MrCaptureLanguageSwap.swap(
            currentSettings.captureSourceLanguage,
            currentSettings.captureTargetLanguage
        )
        triggerCaptureHaptic()
        applyLensLanguagePair(newSource, newTarget)
    }

    private fun cycleLensTargetLanguage() {
        val all = MrCaptureTargetLanguage.entries
        val idx = all.indexOf(currentSettings.captureTargetLanguage)
        val next = all[(idx + 1) % all.size]
        selectLensTargetLanguage(next)
    }

    private fun applyLensLanguagePair(
        source: MrCaptureSourceLanguage,
        target: MrCaptureTargetLanguage
    ) {
        currentSettings = currentSettings.copy(
            captureSourceLanguage = source,
            captureTargetLanguage = target
        )
        translationLensRefs?.updateLanguagePair?.invoke(source, target)
        serviceScope.launch {
            preferences.setMrCaptureLanguagePair(source, target)
        }
        translateLensInPlace()
    }

    private fun translateLensInPlace() {
        val frameRect = currentLensFrameScreenRect() ?: return

        if (!Settings.canDrawOverlays(this)) {
            requestPermissionsForAction(
                needOverlay = true,
                needMediaProjection = !MrCapturedTextBridge.hasAnyScreenCapturePermission(),
                needNotifications = false,
                followupAction = MrOverlayActions.ACTION_CAPTURE_REGION,
                cropRect = frameRect,
                keepFloatingAfterCapture = true
            )
            return
        }

        val usePermanentAccessibility = MrScreenCaptureAccessibilityService.isReady()
        if (!usePermanentAccessibility && !MrCapturedTextBridge.hasMediaProjectionGrant()) {
            translationLensRefs?.applyMessageState?.invoke("يلزم منح إذن التقاط الشاشة مرة واحدة")
            requestPermissionsForAction(
                needOverlay = false,
                needMediaProjection = true,
                needNotifications = false,
                followupAction = MrOverlayActions.ACTION_CAPTURE_REGION,
                cropRect = frameRect,
                keepFloatingAfterCapture = true
            )
            return
        }

        captureJob?.cancel()
        captureJob = serviceScope.launch {
            val refs = translationLensRefs ?: return@launch
            refs.hideLanguagePicker()
            refs.hideLanguagePicker()

            val captureOutcome = if (MrScreenCaptureAccessibilityService.isReady()) {
                // Tier 1 (Android 11+): Permanent one-time Accessibility screenshot — NEVER prompts
                // for screen recording again across closes, locks, or reboots!
                refs.rootView.visibility = View.INVISIBLE
                delay(100L)
                MrScreenCaptureAccessibilityService.captureRegionBitmapResult(frameRect)
            } else {
                // Tier 2 (Fallback / Android 7-10): Persistent warm MediaProjection session
                promoteToForeground(useMediaProjectionType = true)
                val projection = obtainMediaProjection()
                if (projection == null) {
                    translationLensRefs?.rootView?.visibility = View.VISIBLE
                    translationLensRefs?.applyMessageState?.invoke("يلزم منح إذن التقاط الشاشة")
                    requestPermissionsForAction(
                        needOverlay = false,
                        needMediaProjection = true,
                        needNotifications = false,
                        followupAction = MrOverlayActions.ACTION_CAPTURE_REGION,
                        cropRect = frameRect,
                        keepFloatingAfterCapture = true
                    )
                    return@launch
                }

                // Discard any stale buffered frames right before hiding the lens, then hide briefly
                // so SurfaceFlinger pushes a fresh clean frame without the overlay.
                captureEngine.discardStaleFrames()
                refs.rootView.visibility = View.INVISIBLE
                delay(110L)

                val (realW, realH, realDpi) = realScreenWidthHeightDpi()
                captureEngine.captureSingleFrameBitmapResult(
                    mediaProjection = projection,
                    screenWidthPx = realW,
                    screenHeightPx = realH,
                    densityDpi = realDpi,
                    cropRectPx = frameRect
                )
            }

            val activeRefs = translationLensRefs ?: run {
                if (captureOutcome is FrameCaptureResult.Success) {
                    runCatching { captureOutcome.bitmap.recycle() }
                }
                return@launch
            }
            activeRefs.rootView.visibility = View.VISIBLE

            val bitmap = when (captureOutcome) {
                is FrameCaptureResult.Success -> captureOutcome.bitmap
                is FrameCaptureResult.ProjectionRevoked -> {
                    if (!MrScreenCaptureAccessibilityService.isReady()) {
                        MrCapturedTextBridge.clearMediaProjectionGrant()
                    }
                    activeRefs.applyMessageState("يرجى تفعيل إذن التقاط الشاشة الدائم")
                    requestPermissionsForAction(
                        needOverlay = false,
                        needMediaProjection = true,
                        needNotifications = false,
                        followupAction = MrOverlayActions.ACTION_CAPTURE_REGION,
                        cropRect = frameRect,
                        keepFloatingAfterCapture = true
                    )
                    return@launch
                }

                is FrameCaptureResult.Failed -> {
                    activeRefs.applyMessageState("تعذر قراءة الشاشة، حرّك الإطار وحاول مجدداً")
                    return@launch
                }
            }

            activeRefs.applyLoadingState()
            val translatorEngine = (application as MrKeyboardApp).translatorEngine
            val result = try {
                captureEngine.extractAndTranslateInPlace(
                    bitmap = bitmap,
                    sourceLanguage = currentSettings.captureSourceLanguage,
                    targetLanguage = currentSettings.captureTargetLanguage,
                    translatorEngine = translatorEngine
                )
            } finally {
                runCatching { bitmap.recycle() }
            }

            val latestRefs = translationLensRefs ?: return@launch
            when (result) {
                is InPlaceTranslationResult.Success -> {
                    triggerCaptureHaptic()
                    if (result.blocks.isNotEmpty()) {
                        latestRefs.applyTranslatedBlocks(result.blocks)
                    } else {
                        latestRefs.applyTranslatedState(
                            result.translatedText,
                            result.surfacePalette.fillColorArgb,
                            result.surfacePalette.textColorArgb
                        )
                    }
                }

                is InPlaceTranslationResult.NoTextFound -> {
                    latestRefs.applyMessageState("لا يوجد نص داخل الإطار")
                }

                is InPlaceTranslationResult.Error -> {
                    latestRefs.applyMessageState(result.message)
                }
            }
        }
    }

    private fun captureFullScreenForSmartReply(cropRectPx: Rect? = null) {
        captureJob?.cancel()
        captureJob = serviceScope.launch {
            val outcome = if (MrScreenCaptureAccessibilityService.isReady()) {
                delay(40L)
                MrScreenCaptureAccessibilityService.captureRegionBitmapResult(cropRectPx = cropRectPx)
            } else {
                promoteToForeground(useMediaProjectionType = true)
                val hadActiveProjection = MrCapturedTextBridge.getActiveMediaProjection() != null
                val projection = obtainMediaProjection()
                if (projection == null) {
                    MrCapturedTextBridge.emitSmartReplyCapturedFrame(FrameCaptureResult.ProjectionRevoked)
                    maybeStopIfIdle()
                    return@launch
                }
                captureEngine.discardStaleFrames()
                delay(if (hadActiveProjection) 80L else 340L)
                val (realW, realH, realDpi) = realScreenWidthHeightDpi()
                captureEngine.captureSingleFrameBitmapResult(
                    mediaProjection = projection,
                    screenWidthPx = realW,
                    screenHeightPx = realH,
                    densityDpi = realDpi,
                    cropRectPx = cropRectPx
                )
            }
            if (outcome is FrameCaptureResult.Success) {
                SmartReplyScanFlashOverlay.startContinuous(this@MrFloatingCaptureService)
            } else if (outcome is FrameCaptureResult.ProjectionRevoked && !MrScreenCaptureAccessibilityService.isReady()) {
                MrCapturedTextBridge.clearMediaProjectionGrant()
            }
            MrCapturedTextBridge.emitSmartReplyCapturedFrame(outcome)
            maybeStopIfIdle()
        }
    }

    private fun removeStatusPill() {
        statusDismissJob?.cancel()
        statusPillView?.let { v ->
            runCatching { windowManager.removeViewImmediate(v) }
        }
        statusPillView = null
    }

    private fun obtainMediaProjection(): MediaProjection? {
        MrCapturedTextBridge.getActiveMediaProjection()?.let { return it }
        val (code, data) = MrCapturedTextBridge.getMediaProjectionGrant() ?: return null
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager ?: return null
        return runCatching {
            val proj = mgr.getMediaProjection(code, data)
            proj?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    captureEngine.releaseCaptureSession()
                    MrCapturedTextBridge.clearMediaProjectionGrant()
                    maybeStopIfIdle()
                }
            }, mainHandler)
            MrCapturedTextBridge.setActiveMediaProjection(proj)
            proj
        }.getOrNull()
    }

    private fun triggerCaptureHaptic() {
        if (!currentSettings.captureHapticsEnabled) return
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(24L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(24L)
            }
        }
    }

    private fun requestPermissionsForAction(
        needOverlay: Boolean,
        needMediaProjection: Boolean,
        needNotifications: Boolean,
        followupAction: String,
        cropRect: Rect? = null,
        keepFloatingAfterCapture: Boolean = true
    ) {
        if (MrCapturedTextBridge.isPermissionPromptInFlight()) {
            return
        }
        MrCapturedTextBridge.markPermissionPromptInFlight(true)
        val intent = MrCapturePermissionActivity.createIntent(
            context = this,
            requestOverlay = needOverlay,
            requestMediaProjection = needMediaProjection,
            requestNotifications = needNotifications,
            followupAction = followupAction,
            rectLeft = cropRect?.left ?: 0,
            rectTop = cropRect?.top ?: 0,
            rectRight = cropRect?.right ?: 0,
            rectBottom = cropRect?.bottom ?: 0,
            keepFloatingAfterCapture = keepFloatingAfterCapture
        )
        runCatching { startActivity(intent) }.onFailure {
            MrCapturedTextBridge.markPermissionPromptInFlight(false)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "اختصار زر Mr العائم",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إظهار أو إخفاء إطار الترجمة المباشر لزر Mr فوق الشاشة"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun shouldKeepProjectionWarmInStandby(): Boolean =
        !MrScreenCaptureAccessibilityService.isReady() &&
            MrCapturedTextBridge.hasMediaProjectionGrant()

    private fun refreshForegroundNotificationIfActive() {
        if (!isInForeground) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification()) }
    }

    private fun buildNotification(): Notification {
        val toggleIntent = Intent(this, MrFloatingCaptureService::class.java).apply {
            action = MrOverlayActions.ACTION_TOGGLE_FROM_NOTIFICATION
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val togglePi = PendingIntent.getService(this, 1001, toggleIntent, piFlags)

        val isWarmStandby = translationLensRefs == null && shouldKeepProjectionWarmInStandby()
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("إطار الترجمة المباشر • Mr")
            .setContentText(
                if (isWarmStandby) {
                    "إذن التقاط الشاشة محفوظ لهذه الجلسة • اضغط لإظهار مربع الترجمة فوراً"
                } else {
                    "اضغط لإظهار أو إخفاء إطار الترجمة المتحرك فوق الشاشة"
                }
            )
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(togglePi)

        if (shouldKeepProjectionWarmInStandby()) {
            val stopIntent = Intent(this, MrFloatingCaptureService::class.java).apply {
                action = MrOverlayActions.ACTION_RELEASE_PROJECTION
            }
            val stopPi = PendingIntent.getService(this, 1002, stopIntent, piFlags)
            builder.addAction(0, "إيقاف التقاط الشاشة", stopPi)
        }

        return builder.build()
    }

    private fun promoteToForeground(useMediaProjectionType: Boolean) {
        val wantProjection = !MrScreenCaptureAccessibilityService.isReady() &&
            (useMediaProjectionType || isForegroundMediaProjection) &&
            MrCapturedTextBridge.hasMediaProjectionGrant()
        if (isInForeground && wantProjection == isForegroundMediaProjection) {
            return
        }
        val notification = buildNotification()
        var startedWithProjection = false
        val succeeded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (wantProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            runCatching {
                startForeground(NOTIFICATION_ID, notification, type)
                startedWithProjection = wantProjection
            }.recoverCatching {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                startedWithProjection = false
            }.isSuccess
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (wantProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                0
            }
            runCatching {
                startForeground(NOTIFICATION_ID, notification, type)
                startedWithProjection = wantProjection
            }.recoverCatching {
                startForeground(NOTIFICATION_ID, notification)
                startedWithProjection = false
            }.isSuccess
        } else {
            runCatching {
                startForeground(NOTIFICATION_ID, notification)
                startedWithProjection = wantProjection
            }.isSuccess
        }
        if (succeeded) {
            isInForeground = true
            isForegroundMediaProjection = startedWithProjection
        }
    }

    private fun stopForegroundCompat() {
        isInForeground = false
        isForegroundMediaProjection = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    private fun maybeStopIfIdle() {
        if (translationLensRefs == null &&
            dragOverlayRefs == null &&
            statusPillView == null
        ) {
            if (shouldKeepProjectionWarmInStandby()) {
                // Keep foreground service warm so reopening the floating lens reuses the active
                // MediaProjection without re-prompting the user during this session.
                refreshForegroundNotificationIfActive()
                return
            }
            stopForegroundCompat()
            stopSelf()
        }
    }

    companion object {
        private const val CHANNEL_ID = "mr_floating_shortcut"
        private const val NOTIFICATION_ID = 4107
        private const val EXTRA_STARTED_AS_FOREGROUND = "com.example.mrkeyboard.EXTRA_STARTED_AS_FOREGROUND"
        private const val TOP_EDGE_MIN_Y_DP = 6f
        private const val TOP_FLIP_ENTER_DP = 76f
        private const val TOP_FLIP_EXIT_DP = 114f
        internal const val MIN_LENS_WIDTH_DP = 232f
        internal const val MIN_LENS_HEIGHT_DP = 72f

        internal data class ResizedLensBounds(
            val x: Int,
            val y: Int,
            val widthPx: Int,
            val heightPx: Int
        )

        @Volatile
        private var isServiceRunning: Boolean = false

        @Volatile
        private var isInForeground: Boolean = false

        @Volatile
        private var isForegroundMediaProjection: Boolean = false

        /**
         * Hysteresis helper deciding whether the floating translation lens toolbar should move
         * below the lens frame when the user drags the window up to the top edge of the screen.
         */
        internal fun resolveLensToolbarAtBottom(
            lensFrameTopPx: Int,
            currentlyAtBottom: Boolean,
            enterThresholdPx: Int,
            exitThresholdPx: Int
        ): Boolean = if (currentlyAtBottom) {
            lensFrameTopPx < exitThresholdPx
        } else {
            lensFrameTopPx <= enterThresholdPx
        }

        /**
         * Pure geometry helper for live dragging the resize button (⤢) on the floating lens toolbar:
         * - Horizontally (RTL: ⤢ sits near the left edge next to ✕): dragging left widens leftward
         *   while anchoring the right edge; dragging right narrows smoothly.
         * - Vertically: when toolbar is at top, dragging up expands upward (anchoring bottom edge);
         *   when toolbar is at bottom, dragging down expands downward (anchoring top edge).
         */
        internal fun computeDraggedLensResize(
            startX: Int,
            startY: Int,
            startWidthPx: Int,
            startHeightPx: Int,
            dxPx: Int,
            dyPx: Int,
            toolbarAtBottom: Boolean,
            handleHeightPx: Int,
            minWidthPx: Int,
            maxWidthPx: Int,
            minHeightPx: Int,
            maxHeightPx: Int,
            minTopY: Int,
            screenWidthPx: Int,
            screenHeightPx: Int
        ): ResizedLensBounds {
            val anchorRight = (startX + startWidthPx).coerceIn(minWidthPx, screenWidthPx)
            val desiredW = (startWidthPx - dxPx).coerceIn(minWidthPx, maxWidthPx)
            val clampedX = (anchorRight - desiredW).coerceIn(0, (screenWidthPx - minWidthPx).coerceAtLeast(0))
            val finalW = (anchorRight - clampedX).coerceIn(minWidthPx, maxWidthPx)
            val finalX = (anchorRight - finalW).coerceIn(0, (screenWidthPx - finalW).coerceAtLeast(0))

            return if (toolbarAtBottom) {
                val availH = (screenHeightPx - startY - handleHeightPx).coerceAtLeast(minHeightPx)
                val finalH = (startHeightPx + dyPx).coerceIn(minHeightPx, minOf(maxHeightPx, availH))
                val finalY = startY.coerceIn(minTopY, (screenHeightPx - handleHeightPx - finalH).coerceAtLeast(minTopY))
                ResizedLensBounds(x = finalX, y = finalY, widthPx = finalW, heightPx = finalH)
            } else {
                val anchorBottom = (startY + handleHeightPx + startHeightPx)
                    .coerceIn(minTopY + handleHeightPx + minHeightPx, screenHeightPx)
                val desiredH = (startHeightPx - dyPx).coerceIn(minHeightPx, maxHeightPx)
                val clampedY = (anchorBottom - handleHeightPx - desiredH)
                    .coerceIn(minTopY, (anchorBottom - handleHeightPx - minHeightPx).coerceAtLeast(minTopY))
                val finalH = (anchorBottom - handleHeightPx - clampedY).coerceIn(minHeightPx, maxHeightPx)
                val finalY = (anchorBottom - handleHeightPx - finalH)
                    .coerceIn(minTopY, (screenHeightPx - handleHeightPx - finalH).coerceAtLeast(minTopY))
                ResizedLensBounds(x = finalX, y = finalY, widthPx = finalW, heightPx = finalH)
            }
        }

        /**
         * Cycles smoothly through 4 practical floating lens presets on single tap of the resize button (⤢):
         * Compact (1-line) -> Medium -> Large (paragraph) -> Wide (page), then wraps back to Compact.
         */
        internal fun nextPresetLensSizeDp(
            currentWidthDp: Float,
            currentHeightDp: Float,
            maxWidthDp: Float,
            maxHeightDp: Float
        ): Pair<Float, Float> {
            val safeMaxW = maxWidthDp.coerceAtLeast(MIN_LENS_WIDTH_DP)
            val safeMaxH = maxHeightDp.coerceAtLeast(MIN_LENS_HEIGHT_DP)
            val presets = listOf(
                236f.coerceAtMost(safeMaxW) to 92f.coerceAtMost(safeMaxH),
                292f.coerceAtMost(safeMaxW) to 168f.coerceAtMost(safeMaxH),
                344f.coerceAtMost(safeMaxW) to 256f.coerceAtMost(safeMaxH),
                minOf(safeMaxW, 410f) to minOf(safeMaxH, 370f)
            )
            val currentArea = currentWidthDp * currentHeightDp
            val next = presets.firstOrNull { (w, h) -> (w * h) > currentArea * 1.12f }
            return next ?: presets.first()
        }

        private val PASSIVE_OR_TEARDOWN_ACTIONS = setOf(
            MrOverlayActions.ACTION_HIDE_NOTIFICATION,
            MrOverlayActions.ACTION_CANCEL_EXTERNAL_DRAG,
            MrOverlayActions.ACTION_UNPIN_FLOATING,
            MrOverlayActions.ACTION_KEYBOARD_HIDDEN,
            MrOverlayActions.ACTION_UPDATE_EXTERNAL_DRAG,
            MrOverlayActions.ACTION_RELEASE_PROJECTION
        )

        fun sendAction(
            context: Context,
            action: String,
            extras: Intent.() -> Unit = {}
        ) {
            val isPassiveOrTeardown = action in PASSIVE_OR_TEARDOWN_ACTIONS
            if (isPassiveOrTeardown && !isServiceRunning) {
                return
            }

            val intent = Intent(context, MrFloatingCaptureService::class.java).apply {
                this.action = action
                extras()
            }

            if (isPassiveOrTeardown || (isServiceRunning && isInForeground)) {
                runCatching { context.startService(intent) }
                return
            }

            intent.putExtra(EXTRA_STARTED_AS_FOREGROUND, true)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                intent.removeExtra(EXTRA_STARTED_AS_FOREGROUND)
                runCatching { context.startService(intent) }
            }
        }
    }
}
