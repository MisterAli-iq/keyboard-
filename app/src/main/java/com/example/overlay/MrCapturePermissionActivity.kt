package com.example.overlay

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.engine.MrCapturedTextBridge
import com.example.engine.MrOverlayActions

/**
 * Lightweight translucent permission helper shown ONCE when overlay or screen capture permission
 * is needed for the floating Mr translation lens.
 *
 * - On Android 11+ (API 30+): prioritizes enabling [MrScreenCaptureAccessibilityService] ONCE so
 *   Android permanently remembers screen capture across lens closes, screen locks, and reboots
 *   without ever showing the repetitive MediaProjection recording dialog again.
 * - Also offers a session-persistent MediaProjection fallback (and uses it automatically on
 *   Android 7–10) which stays warm even when closing and reopening the floating lens.
 */
class MrCapturePermissionActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var needOverlay = false
    private var needScreenCapture = false
    private var needNotifications = false
    private var preferSessionMediaProjection = false
    private var waitingForAccessibilityReturn = false
    private var accessibilityWaitRetries = 0
    private var followupAction: String? = null
    private var rectLeft = 0
    private var rectTop = 0
    private var rectRight = 0
    private var rectBottom = 0
    private var keepFloatingAfterCapture = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        needOverlay = intent.getBooleanExtra(MrOverlayActions.EXTRA_REQUEST_OVERLAY, false) &&
            !Settings.canDrawOverlays(this)
        needScreenCapture = intent.getBooleanExtra(MrOverlayActions.EXTRA_REQUEST_MEDIA_PROJECTION, false) &&
            !MrCapturedTextBridge.hasAnyScreenCapturePermission()
        needNotifications = intent.getBooleanExtra(MrOverlayActions.EXTRA_REQUEST_NOTIFICATIONS, false) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

        followupAction = intent.getStringExtra(MrOverlayActions.EXTRA_FOLLOWUP_ACTION)
        rectLeft = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_LEFT, 0)
        rectTop = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_TOP, 0)
        rectRight = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_RIGHT, 0)
        rectBottom = intent.getIntExtra(MrOverlayActions.EXTRA_RECT_BOTTOM, 0)
        keepFloatingAfterCapture = intent.getBooleanExtra(MrOverlayActions.EXTRA_KEEP_FLOATING_AFTER_CAPTURE, false)

        if (!needOverlay && !needScreenCapture && !needNotifications) {
            dispatchFollowupAndFinish()
            return
        }

        MrCapturedTextBridge.markPermissionPromptInFlight(true)

        // On Android 7–10 (no AccessibilityService.takeScreenshot), if overlay is already granted
        // and only MediaProjection is needed, launch the system dialog immediately.
        if (!MrScreenCaptureAccessibilityService.isSupportedOnDevice() &&
            !needOverlay &&
            !needNotifications &&
            needScreenCapture
        ) {
            preferSessionMediaProjection = true
            startNextPermissionStep()
            return
        }

        setContentView(buildExplanationCard())
    }

    override fun onResume() {
        super.onResume()
        if (waitingForAccessibilityReturn) {
            waitingForAccessibilityReturn = false
            accessibilityWaitRetries = 0
            checkAccessibilityReturnAndContinue()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        MrCapturedTextBridge.markPermissionPromptInFlight(false)
        super.onDestroy()
    }

    private fun checkAccessibilityReturnAndContinue() {
        if (MrScreenCaptureAccessibilityService.isReady()) {
            needScreenCapture = false
            startNextPermissionStep()
            return
        }
        if (MrScreenCaptureAccessibilityService.isEnabledInSettings(this) && accessibilityWaitRetries < 4) {
            accessibilityWaitRetries++
            mainHandler.postDelayed({ checkAccessibilityReturnAndContinue() }, 180L)
            return
        }
        // User returned without enabling permanent accessibility: keep the card visible so they
        // can either retry or tap the temporary session option without losing context.
    }

    private fun buildExplanationCard(): View {
        val dm = resources.displayMetrics
        fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), dm).toInt()
        val supportsPermanentCapture = MrScreenCaptureAccessibilityService.isSupportedOnDevice()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#88000000"))
            setPadding(dp(22), dp(22), dp(22), dp(22))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setOnClickListener { finish() }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFFFFF"))
                cornerRadius = dp(20).toFloat()
            }
            elevation = dp(10).toFloat()
            setOnClickListener { /* keep open */ }
        }

        val title = TextView(this).apply {
            text = if (supportsPermanentCapture && needScreenCapture && !needOverlay) {
                "إذن التقاط الشاشة مرة واحدة فقط"
            } else {
                "تفعيل الترجمة العائمة لزر Mr"
            }
            setTextColor(Color.parseColor("#0F172A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.START
        }

        val descText = buildString {
            append("للعمل فوق التطبيقات وقراءة المحادثات للردود الذكية المحلية وترجمة الشاشة مباشرة:")
            if (needOverlay) {
                append("\n• صلاحية العرض فوق التطبيقات لإظهار مربع الترجمة العائم.")
            }
            if (needScreenCapture) {
                if (supportsPermanentCapture) {
                    append("\n• إذن قراءة الشاشة الدائم: فعّل «Mr. Keyboard — قراءة الشاشة والترجمة (إذن دائم)» مرة واحدة فقط من إمكانية الوصول ليتذكره النظام دائماً دون إعادة طلب تسجيل الشاشة.")
                    append("\n• لهواتف أندرويد 13–16: إذا كان الخيار مقفلاً، افتح معلومات التطبيق ← القائمة ⋮ ← السماح بالإعدادات المقيّدة.")
                } else {
                    append("\n• صلاحية التقاط الشاشة لقراءة النص داخل مربع الترجمة أو المحادثة (تبقى محفوظة طوال الجلسة).")
                }
            }
            if (needNotifications) {
                append("\n• صلاحية الإشعارات لإظهار اختصار زر Mr.")
            }
            append("\n\nالخصوصية: يعمل فقط عند طلبك المباشر (الضغط المطوّل على Ai أو مربع الترجمة)، ولا يقرأ كلمات المرور أو حقول الإدخال ولا يجمع أي بيانات.")
        }

        val body = TextView(this).apply {
            text = descText
            setTextColor(Color.parseColor("#334155"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setLineSpacing(dp(3).toFloat(), 1.0f)
            setPadding(0, dp(10), 0, dp(16))
        }

        card.addView(title)
        card.addView(body)

        val grantPrimaryBtn = Button(this).apply {
            text = if (supportsPermanentCapture && needScreenCapture) {
                "تفعيل دائم (مرة واحدة فقط)"
            } else {
                "منح الصلاحية"
            }
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0284C7"))
                cornerRadius = dp(12).toFloat()
            }
            minHeight = dp(48)
            setPadding(dp(18), 0, dp(18), 0)
            setOnClickListener {
                preferSessionMediaProjection = false
                startNextPermissionStep()
            }
        }
        card.addView(
            grantPrimaryBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        )

        if (supportsPermanentCapture && needScreenCapture) {
            val sessionBtn = Button(this).apply {
                text = "استخدام إذن الجلسة المؤقت بدلاً من ذلك"
                isAllCaps = false
                setTextColor(Color.parseColor("#0369A1"))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E0F2FE"))
                    cornerRadius = dp(12).toFloat()
                }
                minHeight = dp(48)
                setPadding(dp(16), 0, dp(16), 0)
                setOnClickListener {
                    preferSessionMediaProjection = true
                    startNextPermissionStep()
                }
            }
            card.addView(
                sessionBtn,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                    topMargin = dp(8)
                }
            )
        }

        val cancelBtn = Button(this).apply {
            text = "لاحقاً"
            isAllCaps = false
            setTextColor(Color.parseColor("#475569"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F1F5F9"))
                cornerRadius = dp(12).toFloat()
            }
            minHeight = dp(48)
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { finish() }
        }
        card.addView(
            cancelBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(8)
            }
        )

        val cardLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        root.addView(card, cardLp)
        return root
    }

    private fun startNextPermissionStep() {
        if (needOverlay && !Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_OVERLAY)
            return
        }
        needOverlay = false

        if (needNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_NOTIFICATIONS
            )
            return
        }
        needNotifications = false

        if (needScreenCapture && !MrCapturedTextBridge.hasAnyScreenCapturePermission()) {
            if (MrScreenCaptureAccessibilityService.isSupportedOnDevice() && !preferSessionMediaProjection) {
                waitingForAccessibilityReturn = true
                val settingsIntent = MrScreenCaptureAccessibilityService.buildOpenAccessibilitySettingsIntent(this)
                val launched = runCatching {
                    startActivity(settingsIntent)
                    true
                }.getOrDefault(false)
                if (launched) {
                    return
                }
                // If Accessibility Settings could not be opened on a custom ROM, fall through to MediaProjection.
                waitingForAccessibilityReturn = false
            }

            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            if (mgr != null) {
                val captureIntent = buildFullDisplayCaptureIntent(mgr)
                @Suppress("DEPRECATION")
                startActivityForResult(captureIntent, REQ_MEDIA_PROJECTION)
                return
            }
        }
        needScreenCapture = false

        dispatchFollowupAndFinish()
    }

    private fun buildFullDisplayCaptureIntent(mgr: MediaProjectionManager): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                mgr.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            }.getOrElse {
                mgr.createScreenCaptureIntent()
            }
        } else {
            mgr.createScreenCaptureIntent()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_OVERLAY -> {
                if (Settings.canDrawOverlays(this)) {
                    needOverlay = false
                    startNextPermissionStep()
                } else {
                    finish()
                }
            }

            REQ_MEDIA_PROJECTION -> {
                if (resultCode == RESULT_OK && data != null) {
                    MrCapturedTextBridge.storeMediaProjectionGrant(resultCode, data)
                    needScreenCapture = false
                    startNextPermissionStep()
                } else {
                    finish()
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATIONS) {
            needNotifications = false
            startNextPermissionStep()
        }
    }

    private fun dispatchFollowupAndFinish() {
        MrCapturedTextBridge.markPermissionPromptInFlight(false)
        val action = followupAction
        if (!action.isNullOrBlank()) {
            MrFloatingCaptureService.sendAction(this, action) {
                putExtra(MrOverlayActions.EXTRA_RECT_LEFT, rectLeft)
                putExtra(MrOverlayActions.EXTRA_RECT_TOP, rectTop)
                putExtra(MrOverlayActions.EXTRA_RECT_RIGHT, rectRight)
                putExtra(MrOverlayActions.EXTRA_RECT_BOTTOM, rectBottom)
                putExtra(MrOverlayActions.EXTRA_KEEP_FLOATING_AFTER_CAPTURE, keepFloatingAfterCapture)
            }
        }
        finish()
    }

    companion object {
        private const val REQ_OVERLAY = 9101
        private const val REQ_MEDIA_PROJECTION = 9102
        private const val REQ_NOTIFICATIONS = 9103

        fun createIntent(
            context: Context,
            requestOverlay: Boolean = false,
            requestMediaProjection: Boolean = false,
            requestNotifications: Boolean = false,
            followupAction: String? = null,
            rectLeft: Int = 0,
            rectTop: Int = 0,
            rectRight: Int = 0,
            rectBottom: Int = 0,
            keepFloatingAfterCapture: Boolean = false
        ): Intent = Intent(context, MrCapturePermissionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            putExtra(MrOverlayActions.EXTRA_REQUEST_OVERLAY, requestOverlay)
            putExtra(MrOverlayActions.EXTRA_REQUEST_MEDIA_PROJECTION, requestMediaProjection)
            putExtra(MrOverlayActions.EXTRA_REQUEST_NOTIFICATIONS, requestNotifications)
            putExtra(MrOverlayActions.EXTRA_FOLLOWUP_ACTION, followupAction)
            putExtra(MrOverlayActions.EXTRA_RECT_LEFT, rectLeft)
            putExtra(MrOverlayActions.EXTRA_RECT_TOP, rectTop)
            putExtra(MrOverlayActions.EXTRA_RECT_RIGHT, rectRight)
            putExtra(MrOverlayActions.EXTRA_RECT_BOTTOM, rectBottom)
            putExtra(MrOverlayActions.EXTRA_KEEP_FLOATING_AFTER_CAPTURE, keepFloatingAfterCapture)
        }
    }
}
