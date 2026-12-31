package com.example.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.data.preferences.MrCaptureSourceLanguage
import com.example.data.preferences.MrCaptureTargetLanguage
import com.example.engine.InPlaceTextAlign
import com.example.engine.InPlaceTextBlock
import com.example.engine.ScreenTextCaptureEngine

/**
 * Pure Android-View builders for the floating Mr screen-text capture overlays.
 * Every overlay window uses FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL so interacting
 * with them NEVER dismisses the open IME keyboard.
 */
object MrFloatingPopupViews {

    data class ResultPopupRefs(
        val rootView: View,
        val capturedTextView: TextView,
        val translationContainer: LinearLayout,
        val translatedTextView: TextView,
        val copyTranslationBtn: TextView,
        val languageChipsContainer: LinearLayout,
        val updateLanguageSelection: (MrCaptureTargetLanguage) -> Unit
    )

    data class PinnedOrbRefs(
        val rootView: LinearLayout,
        val orbBadge: TextView,
        val closeBadge: TextView
    )

    data class DragTargetOverlayRefs(
        val rootView: FrameLayout,
        val targetFrame: View,
        val previewPill: TextView,
        val orbBadge: TextView
    )

    data class TranslationLensRefs(
        val rootView: LinearLayout,
        val handleBar: LinearLayout,
        val statusLabel: TextView,
        val sourceLangChip: TextView,
        val swapButton: TextView,
        val langChip: TextView,
        val resizeButton: TextView,
        val closeButton: TextView,
        val lensFrameBox: FrameLayout,
        val translatedTextView: TextView,
        val inPlaceOverlayView: InPlaceTranslationOverlayView,
        val handleHeightPx: Int,
        var frameWidthPx: Int,
        var frameHeightPx: Int,
        val applyAimingState: (hoveringDock: Boolean) -> Unit,
        val applyLoadingState: () -> Unit,
        val applyResizingState: (widthDp: Int, heightDp: Int) -> Unit,
        val applyTranslatedState: (translatedText: String, fillColorArgb: Int, textColorArgb: Int) -> Unit,
        val applyTranslatedBlocks: (blocks: List<InPlaceTextBlock>) -> Unit,
        val applyMessageState: (message: String) -> Unit,
        val updateFrameSize: (newWidthPx: Int, newHeightPx: Int) -> Unit,
        val setResizeHighlight: (active: Boolean) -> Unit,
        val updateLanguageLabel: (MrCaptureTargetLanguage) -> Unit,
        val updateLanguagePair: (MrCaptureSourceLanguage, MrCaptureTargetLanguage) -> Unit,
        val isToolbarAtBottom: () -> Boolean,
        val setToolbarAtBottom: (Boolean) -> Unit,
        val languagePickerBar: LinearLayout,
        val languagePickerChipsContainer: LinearLayout,
        val isLanguagePickerVisible: () -> Boolean,
        val hideLanguagePicker: () -> Unit
    )

    data class FloatingDockTargetRefs(
        val rootView: LinearLayout,
        val pinCircle: TextView,
        val hintLabel: TextView,
        val setHovered: (Boolean) -> Unit
    )

    private fun Context.dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    private fun Context.dpF(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    fun buildDragTargetOverlay(
        context: Context,
        captureBoxWidthPx: Int,
        captureBoxHeightPx: Int
    ): DragTargetOverlayRefs {
        val root = FrameLayout(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val frame = View(context).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A38BDF8"))
                setStroke(context.dp(2.5f), Color.parseColor("#0284C7"))
                cornerRadius = context.dpF(12f)
            }
        }
        val frameLp = FrameLayout.LayoutParams(captureBoxWidthPx, captureBoxHeightPx).apply {
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            topMargin = context.dp(32f)
        }
        root.addView(frame, frameLp)

        val previewPill = TextView(context).apply {
            text = "اسحب الإطار فوق أي نص للترجمة في مكانه"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(context.dp(10f), context.dp(4f), context.dp(10f), context.dp(4f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60F172A"))
                cornerRadius = context.dpF(14f)
                setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
            }
        }
        val pillLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
        }
        root.addView(previewPill, pillLp)

        val orbSize = context.dp(38f)
        val orb = TextView(context).apply {
            text = "Mr"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0284C7"))
                setStroke(context.dp(1.8f), Color.WHITE)
            }
            elevation = context.dpF(6f)
        }
        val orbLp = FrameLayout.LayoutParams(orbSize, orbSize).apply {
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            topMargin = context.dp(32f) + captureBoxHeightPx + context.dp(6f)
        }
        root.addView(orb, orbLp)

        return DragTargetOverlayRefs(
            rootView = root,
            targetFrame = frame,
            previewPill = previewPill,
            orbBadge = orb
        )
    }

    /**
     * Movable in-place translation lens frame:
     * - Top bar carries Source Language chip (default "تلقائي"), Swap button ("⇄"),
     *   Target Language chip (default "العربية"), drag grip spacer, and Hide/Close button ("✕").
     * - While moving/aiming: transparent rectangular frame with crisp cyan border so underlying text is visible.
     * - Upon stopping/releasing over text: translates strictly inside the rectangular frame right over the
     *   original text using a matching background fill, without opening any separate popup or extracting text.
     * - Stays pinned until dismissed via "✕" or dragged back onto the Pin/Dock target.
     */
    fun buildTranslationLensView(
        context: Context,
        frameWidthPx: Int,
        frameHeightPx: Int,
        initialLanguage: MrCaptureTargetLanguage = MrCaptureTargetLanguage.ARABIC,
        alpha: Float = 0.92f,
        onCycleLanguageClick: () -> Unit = {},
        onCloseClick: () -> Unit = {},
        initialSourceLanguage: MrCaptureSourceLanguage = MrCaptureSourceLanguage.AUTO,
        onCycleSourceLanguageClick: () -> Unit = {},
        onSwapLanguagesClick: () -> Unit = {},
        onResizeTapClick: () -> Unit = {},
        onSelectSourceLanguage: (MrCaptureSourceLanguage) -> Unit = {},
        onSelectTargetLanguage: (MrCaptureTargetLanguage) -> Unit = {}
    ): TranslationLensRefs {
        val handleHeightPx = context.dp(38f)
        val handleGapPx = context.dp(3f)
        val pickerHeightPx = context.dp(42f)
        var currentSourceLang = initialSourceLanguage
        var currentTargetLang = initialLanguage
        var activePickerMode: String? = null // "source", "target", or null

        val handleAlpha = alpha.coerceIn(0.68f, 1.0f)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            // Keep root fully opaque (1f) so per-block in-place patches erase underlying text
            // cleanly with zero ghosting, while empty space around text stays 100% transparent.
            this.alpha = 1.0f
        }

        // Top micro-handle bar: [Source] [⇄] [Target]  <drag spacer>  [✕]
        val handleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            this.alpha = handleAlpha
            setPadding(context.dp(6f), context.dp(3f), context.dp(6f), context.dp(3f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EB0F172A"))
                cornerRadius = context.dpF(18f)
                setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
            }
            elevation = context.dpF(6f)
        }

        var openLanguagePicker: (String) -> Unit = {}
        var hideLanguagePickerFn: () -> Unit = {}

        val sourceLangChip = TextView(context).apply {
            text = initialSourceLanguage.shortLabelAr
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#E0F2FE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(context.dp(8f), context.dp(3f), context.dp(8f), context.dp(3f))
            contentDescription = "تغيير لغة المصدر للترجمة العائمة (اضغط مطولاً لعرض جميع اللغات)"
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = context.dpF(11f)
                setStroke(context.dp(0.9f), Color.parseColor("#64748B"))
            }
            setOnClickListener {
                if (activePickerMode == "source") {
                    hideLanguagePickerFn()
                } else {
                    hideLanguagePickerFn()
                    onCycleSourceLanguageClick()
                }
            }
            setOnLongClickListener {
                if (activePickerMode == "source") {
                    hideLanguagePickerFn()
                } else {
                    openLanguagePicker("source")
                }
                true
            }
        }

        val swapBtnW = context.dp(28f)
        val swapBtnH = context.dp(26f)
        val swapButton = TextView(context).apply {
            text = "⇄"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "عكس اللغات بين لغة المصدر ولغة الترجمة"
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0284C7"))
                cornerRadius = context.dpF(13f)
                setStroke(context.dp(0.9f), Color.parseColor("#7DD3FC"))
            }
            setOnClickListener {
                hideLanguagePickerFn()
                onSwapLanguagesClick()
            }
        }

        val langChip = TextView(context).apply {
            text = initialLanguage.shortLabelAr
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#E0F2FE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(context.dp(8f), context.dp(3f), context.dp(8f), context.dp(3f))
            contentDescription = "تغيير لغة الترجمة داخل الإطار (اضغط مطولاً لعرض جميع اللغات)"
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E3A5F"))
                cornerRadius = context.dpF(11f)
                setStroke(context.dp(0.9f), Color.parseColor("#38BDF8"))
            }
            setOnClickListener {
                if (activePickerMode == "target") {
                    hideLanguagePickerFn()
                } else {
                    hideLanguagePickerFn()
                    onCycleLanguageClick()
                }
            }
            setOnLongClickListener {
                if (activePickerMode == "target") {
                    hideLanguagePickerFn()
                } else {
                    openLanguagePicker("target")
                }
                true
            }
        }

        val dragSpacer = View(context).apply {
            isClickable = false
            isFocusable = false
        }

        val resizeBtnW = context.dp(30f)
        val resizeBtnH = context.dp(28f)
        val resizeButton = TextView(context).apply {
            text = "⤢"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#E0F2FE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "تغيير حجم نافذة الترجمة العائمة (اسحب للتكبير والتصغير أو انقر لتبديل الحجم)"
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E3A5F"))
                cornerRadius = context.dpF(14f)
                setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
            }
            setOnClickListener { onResizeTapClick() }
        }

        val closeBtnSize = context.dp(28f)
        val closeButton = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "إغلاق وإخفاء مربع الترجمة العائم"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#DC2626"))
                setStroke(context.dp(1f), Color.parseColor("#FCA5A5"))
            }
            setOnClickListener { onCloseClick() }
        }

        handleBar.addView(
            sourceLangChip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        handleBar.addView(
            swapButton,
            LinearLayout.LayoutParams(swapBtnW, swapBtnH).apply {
                marginStart = context.dp(4f)
                marginEnd = context.dp(4f)
            }
        )
        handleBar.addView(
            langChip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        handleBar.addView(
            dragSpacer,
            LinearLayout.LayoutParams(0, context.dp(24f), 1f)
        )
        // Resize control placed cleanly between the language switcher and the close (✕) button
        handleBar.addView(
            resizeButton,
            LinearLayout.LayoutParams(resizeBtnW, resizeBtnH).apply {
                marginStart = context.dp(4f)
                marginEnd = context.dp(5f)
            }
        )
        handleBar.addView(
            closeButton,
            LinearLayout.LayoutParams(closeBtnSize, closeBtnSize)
        )

        var currentFrameWidthPx = frameWidthPx
        var currentFrameHeightPx = frameHeightPx

        // Expandable full-language picker bar revealed on long-press of source or target language chip
        val pickerTitleBadge = TextView(context).apply {
            text = "اللغات"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#7DD3FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(context.dp(6f), context.dp(2f), context.dp(6f), context.dp(2f))
        }

        val languagePickerChipsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(context.dp(4f), 0, context.dp(4f), 0)
        }

        val pickerScrollView = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(
                languagePickerChipsContainer,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        val pickerCloseBtn = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "إغلاق شريط اختيار اللغات"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#334155"))
            }
            setOnClickListener { hideLanguagePickerFn() }
        }

        val languagePickerBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            visibility = View.GONE
            setPadding(context.dp(6f), context.dp(4f), context.dp(6f), context.dp(4f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F50F172A"))
                cornerRadius = context.dpF(14f)
                setStroke(context.dp(1.1f), Color.parseColor("#38BDF8"))
            }
            elevation = context.dpF(8f)
            contentDescription = "شريط اختيار جميع اللغات للترجمة العائمة"
            addView(
                pickerTitleBadge,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                pickerScrollView,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    marginStart = context.dp(3f)
                    marginEnd = context.dp(4f)
                }
            )
            addView(
                pickerCloseBtn,
                LinearLayout.LayoutParams(context.dp(24f), context.dp(24f))
            )
        }

        fun makePickerChip(label: String, selected: Boolean, onTap: () -> Unit): TextView {
            return TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.WHITE else Color.parseColor("#E2E8F0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                maxLines = 1
                setPadding(context.dp(10f), context.dp(4f), context.dp(10f), context.dp(4f))
                background = GradientDrawable().apply {
                    setColor(if (selected) Color.parseColor("#0284C7") else Color.parseColor("#1E293B"))
                    cornerRadius = context.dpF(12f)
                    setStroke(
                        context.dp(if (selected) 1.2f else 0.8f),
                        Color.parseColor(if (selected) "#7DD3FC" else "#475569")
                    )
                }
                setOnClickListener { onTap() }
            }
        }

        hideLanguagePickerFn = {
            activePickerMode = null
            languagePickerBar.visibility = View.GONE
            languagePickerChipsContainer.removeAllViews()
        }

        openLanguagePicker = { mode ->
            activePickerMode = mode
            languagePickerChipsContainer.removeAllViews()
            if (mode == "source") {
                pickerTitleBadge.text = "من:"
                MrCaptureSourceLanguage.entries.forEach { lang ->
                    val chip = makePickerChip(
                        label = lang.shortLabelAr,
                        selected = lang == currentSourceLang
                    ) {
                        currentSourceLang = lang
                        sourceLangChip.text = lang.shortLabelAr
                        hideLanguagePickerFn()
                        onSelectSourceLanguage(lang)
                    }
                    languagePickerChipsContainer.addView(
                        chip,
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            marginEnd = context.dp(5f)
                        }
                    )
                }
            } else {
                pickerTitleBadge.text = "إلى:"
                MrCaptureTargetLanguage.entries.forEach { lang ->
                    val chip = makePickerChip(
                        label = lang.shortLabelAr,
                        selected = lang == currentTargetLang
                    ) {
                        currentTargetLang = lang
                        langChip.text = lang.shortLabelAr
                        hideLanguagePickerFn()
                        onSelectTargetLanguage(lang)
                    }
                    languagePickerChipsContainer.addView(
                        chip,
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            marginEnd = context.dp(5f)
                        }
                    )
                }
            }
            languagePickerBar.visibility = View.VISIBLE
            pickerScrollView.post { pickerScrollView.scrollTo(0, 0) }
        }

        root.addView(
            handleBar,
            LinearLayout.LayoutParams(currentFrameWidthPx, handleHeightPx).apply {
                bottomMargin = handleGapPx
            }
        )
        root.addView(
            languagePickerBar,
            LinearLayout.LayoutParams(currentFrameWidthPx, pickerHeightPx).apply {
                bottomMargin = handleGapPx
            }
        )

        // The movable rectangular translation lens frame itself — ZERO padding so pixel
        // coordinates of InPlaceTranslationOverlayView match the captured screen rect 1:1.
        val lensFrameBox = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1438BDF8"))
                setStroke(context.dp(2.2f), Color.parseColor("#0284C7"))
                cornerRadius = context.dpF(12f)
            }
            clipToPadding = false
            setPadding(0, 0, 0, 0)
            contentDescription = "إطار الترجمة المباشر لزر Mr"
        }

        val inPlaceOverlayView = InPlaceTranslationOverlayView(context).apply {
            visibility = View.GONE
            contentDescription = "ترجمة النص في مكانه الأصلي"
        }

        val statusLabel = TextView(context).apply {
            text = "حرّك الإطار فوق النص"
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(context.dp(10f), context.dp(4f), context.dp(10f), context.dp(4f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC0F172A"))
                cornerRadius = context.dpF(12f)
                setStroke(context.dp(0.8f), Color.parseColor("#38BDF8"))
            }
        }

        val translatedTv = TextView(context).apply {
            text = ""
            visibility = View.GONE
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(context.dp(8f), context.dp(6f), context.dp(8f), context.dp(6f))
            setTextColor(Color.parseColor("#0F172A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setLineSpacing(context.dpF(2f), 1.0f)
            setTypeface(typeface, Typeface.NORMAL)
        }

        lensFrameBox.addView(
            inPlaceOverlayView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        lensFrameBox.addView(
            translatedTv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER_VERTICAL
            )
        )
        lensFrameBox.addView(
            statusLabel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        root.addView(lensFrameBox, LinearLayout.LayoutParams(frameWidthPx, frameHeightPx))

        fun applyAimingState(hoveringDock: Boolean) {
            inPlaceOverlayView.setBlocks(emptyList())
            inPlaceOverlayView.visibility = View.GONE
            translatedTv.text = ""
            translatedTv.visibility = View.GONE
            statusLabel.visibility = View.VISIBLE
            if (hoveringDock) {
                statusLabel.text = "أفلت على زر التثبيت للإخفاء"
                statusLabel.setTextColor(Color.parseColor("#FECACA"))
                (statusLabel.background as? GradientDrawable)?.apply {
                    setColor(Color.parseColor("#E67F1D1D"))
                    setStroke(context.dp(1f), Color.parseColor("#F87171"))
                }
                (handleBar.background as? GradientDrawable)?.apply {
                    setColor(Color.parseColor("#E67F1D1D"))
                    setStroke(context.dp(1.2f), Color.parseColor("#F87171"))
                }
                lensFrameBox.background = GradientDrawable().apply {
                    setColor(Color.parseColor("#2AEF4444"))
                    setStroke(context.dp(2.6f), Color.parseColor("#EF4444"))
                    cornerRadius = context.dpF(12f)
                }
            } else {
                statusLabel.text = "حرّك الإطار فوق النص"
                statusLabel.setTextColor(Color.parseColor("#E2E8F0"))
                (statusLabel.background as? GradientDrawable)?.apply {
                    setColor(Color.parseColor("#CC0F172A"))
                    setStroke(context.dp(0.8f), Color.parseColor("#38BDF8"))
                }
                (handleBar.background as? GradientDrawable)?.apply {
                    setColor(Color.parseColor("#EB0F172A"))
                    setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
                }
                lensFrameBox.background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1438BDF8"))
                    setStroke(context.dp(2.2f), Color.parseColor("#0284C7"))
                    cornerRadius = context.dpF(12f)
                }
            }
        }

        fun applyLoadingState() {
            inPlaceOverlayView.setBlocks(emptyList())
            inPlaceOverlayView.visibility = View.GONE
            translatedTv.visibility = View.GONE
            statusLabel.visibility = View.VISIBLE
            statusLabel.text = "جارٍ الترجمة..."
            statusLabel.setTextColor(Color.parseColor("#7DD3FC"))
            (statusLabel.background as? GradientDrawable)?.apply {
                setColor(Color.parseColor("#DE0F172A"))
                setStroke(context.dp(0.9f), Color.parseColor("#38BDF8"))
            }
            (handleBar.background as? GradientDrawable)?.apply {
                setColor(Color.parseColor("#EB0F172A"))
                setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
            }
            lensFrameBox.background = GradientDrawable().apply {
                setColor(Color.parseColor("#140F172A"))
                setStroke(context.dp(2.0f), Color.parseColor("#38BDF8"))
                cornerRadius = context.dpF(12f)
            }
        }

        /**
         * Renders each translated text block directly at its EXACT original position, color,
         * background, and font style while keeping the rest of the lens frame 100% transparent
         * so images, icons, bubbles, and surrounding UI stay completely untouched.
         */
        fun applyTranslatedBlocks(blocks: List<InPlaceTextBlock>) {
            translatedTv.text = ""
            translatedTv.visibility = View.GONE
            statusLabel.visibility = View.GONE
            inPlaceOverlayView.setBlocks(blocks)
            inPlaceOverlayView.visibility = View.VISIBLE
            (handleBar.background as? GradientDrawable)?.apply {
                setColor(Color.parseColor("#E60F172A"))
                setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
            }
            // Transparent interior — ONLY the exact text patches are drawn in place!
            lensFrameBox.background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(context.dp(1.2f), Color.parseColor("#6638BDF8"))
                cornerRadius = context.dpF(10f)
            }
        }

        fun applyTranslatedState(translatedText: String, fillColorArgb: Int, textColorArgb: Int) {
            inPlaceOverlayView.setBlocks(emptyList())
            inPlaceOverlayView.visibility = View.GONE
            val isArabic = translatedText.any { ch ->
                ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF'
            }
            val adaptiveSp = when {
                translatedText.length <= 24 -> 15.5f
                translatedText.length <= 65 -> 13.8f
                translatedText.length <= 130 -> 12.2f
                else -> 11.0f
            }
            translatedTv.apply {
                text = translatedText
                setTextColor(textColorArgb)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, adaptiveSp)
                textDirection = if (isArabic) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                gravity = Gravity.CENTER_VERTICAL or if (isArabic) Gravity.RIGHT else Gravity.LEFT
                visibility = View.VISIBLE
            }
            statusLabel.text = "مترجم • اسحب للنقل أو ✕ للإخفاء"
            statusLabel.visibility = View.GONE
            (handleBar.background as? GradientDrawable)?.apply {
                setColor(Color.parseColor("#E60F172A"))
                setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
            }
            lensFrameBox.background = GradientDrawable().apply {
                setColor(fillColorArgb)
                setStroke(context.dp(1.5f), Color.parseColor("#880284C7"))
                cornerRadius = context.dpF(10f)
            }
        }

        fun applyMessageState(message: String) {
            inPlaceOverlayView.setBlocks(emptyList())
            inPlaceOverlayView.visibility = View.GONE
            translatedTv.text = ""
            translatedTv.visibility = View.GONE
            statusLabel.visibility = View.VISIBLE
            statusLabel.text = message
            statusLabel.setTextColor(Color.parseColor("#FDE68A"))
            (statusLabel.background as? GradientDrawable)?.apply {
                setColor(Color.parseColor("#E60F172A"))
                setStroke(context.dp(0.9f), Color.parseColor("#F59E0B"))
            }
            lensFrameBox.background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A0F172A"))
                setStroke(context.dp(2.2f), Color.parseColor("#0284C7"))
                cornerRadius = context.dpF(12f)
            }
        }

        fun setResizeHighlight(active: Boolean) {
            (resizeButton.background as? GradientDrawable)?.apply {
                if (active) {
                    setColor(Color.parseColor("#0284C7"))
                    setStroke(context.dp(1.4f), Color.WHITE)
                } else {
                    setColor(Color.parseColor("#1E3A5F"))
                    setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
                }
            }
            resizeButton.setTextColor(if (active) Color.WHITE else Color.parseColor("#E0F2FE"))
        }

        fun applyResizingState(widthDp: Int, heightDp: Int) {
            inPlaceOverlayView.setBlocks(emptyList())
            inPlaceOverlayView.visibility = View.GONE
            translatedTv.text = ""
            translatedTv.visibility = View.GONE
            statusLabel.visibility = View.VISIBLE
            statusLabel.text = "الحجم: $widthDp × $heightDp"
            statusLabel.setTextColor(Color.parseColor("#E0F2FE"))
            (statusLabel.background as? GradientDrawable)?.apply {
                setColor(Color.parseColor("#E60F172A"))
                setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
            }
            (handleBar.background as? GradientDrawable)?.apply {
                setColor(Color.parseColor("#EB0F172A"))
                setStroke(context.dp(1.3f), Color.parseColor("#38BDF8"))
            }
            lensFrameBox.background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E38BDF8"))
                setStroke(context.dp(2.4f), Color.parseColor("#38BDF8"))
                cornerRadius = context.dpF(12f)
            }
        }

        var toolbarAtBottom = false

        fun setToolbarAtBottom(bottom: Boolean) {
            if (toolbarAtBottom == bottom) return
            toolbarAtBottom = bottom
            root.removeAllViews()
            val handleLp = LinearLayout.LayoutParams(currentFrameWidthPx, handleHeightPx).apply {
                if (bottom) {
                    topMargin = handleGapPx
                    bottomMargin = 0
                } else {
                    topMargin = 0
                    bottomMargin = handleGapPx
                }
            }
            val pickerLp = LinearLayout.LayoutParams(currentFrameWidthPx, pickerHeightPx).apply {
                if (bottom) {
                    topMargin = handleGapPx
                    bottomMargin = 0
                } else {
                    topMargin = 0
                    bottomMargin = handleGapPx
                }
            }
            val frameLp = LinearLayout.LayoutParams(currentFrameWidthPx, currentFrameHeightPx)
            if (bottom) {
                root.addView(lensFrameBox, frameLp)
                root.addView(handleBar, handleLp)
                root.addView(languagePickerBar, pickerLp)
            } else {
                root.addView(handleBar, handleLp)
                root.addView(languagePickerBar, pickerLp)
                root.addView(lensFrameBox, frameLp)
            }
        }

        lateinit var refsRef: TranslationLensRefs

        fun updateFrameSize(newWidthPx: Int, newHeightPx: Int) {
            val safeW = newWidthPx.coerceAtLeast(context.dp(180f))
            val safeH = newHeightPx.coerceAtLeast(context.dp(64f))
            currentFrameWidthPx = safeW
            currentFrameHeightPx = safeH
            refsRef.frameWidthPx = safeW
            refsRef.frameHeightPx = safeH
            (handleBar.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = safeW
                lp.height = handleHeightPx
                handleBar.layoutParams = lp
            }
            (languagePickerBar.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = safeW
                lp.height = pickerHeightPx
                languagePickerBar.layoutParams = lp
            }
            (lensFrameBox.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                lp.width = safeW
                lp.height = safeH
                lensFrameBox.layoutParams = lp
            }
            root.requestLayout()
        }

        refsRef = TranslationLensRefs(
            rootView = root,
            handleBar = handleBar,
            statusLabel = statusLabel,
            sourceLangChip = sourceLangChip,
            swapButton = swapButton,
            langChip = langChip,
            resizeButton = resizeButton,
            closeButton = closeButton,
            lensFrameBox = lensFrameBox,
            translatedTextView = translatedTv,
            inPlaceOverlayView = inPlaceOverlayView,
            handleHeightPx = handleHeightPx + handleGapPx,
            frameWidthPx = currentFrameWidthPx,
            frameHeightPx = currentFrameHeightPx,
            applyAimingState = ::applyAimingState,
            applyLoadingState = ::applyLoadingState,
            applyResizingState = ::applyResizingState,
            applyTranslatedState = ::applyTranslatedState,
            applyTranslatedBlocks = ::applyTranslatedBlocks,
            applyMessageState = ::applyMessageState,
            updateFrameSize = ::updateFrameSize,
            setResizeHighlight = ::setResizeHighlight,
            updateLanguageLabel = { lang ->
                currentTargetLang = lang
                langChip.text = lang.shortLabelAr
            },
            updateLanguagePair = { src, tgt ->
                currentSourceLang = src
                currentTargetLang = tgt
                sourceLangChip.text = src.shortLabelAr
                langChip.text = tgt.shortLabelAr
            },
            isToolbarAtBottom = { toolbarAtBottom },
            setToolbarAtBottom = ::setToolbarAtBottom,
            languagePickerBar = languagePickerBar,
            languagePickerChipsContainer = languagePickerChipsContainer,
            isLanguagePickerVisible = { languagePickerBar.visibility == View.VISIBLE },
            hideLanguagePicker = { hideLanguagePickerFn() }
        )
        return refsRef
    }

    /**
     * Transparent AR-style canvas view that renders each [InPlaceTextBlock] strictly over its own
     * bounding box using its exact sampled background color, exact sampled original text color,
     * font weight/italic style, alignment, and auto-fitted size — leaving every non-text pixel
     * inside the lens frame 100% transparent.
     */
    class InPlaceTranslationOverlayView(context: Context) : View(context) {
        data class ComputedBlockLayout(
            val block: InPlaceTextBlock,
            val patchRect: RectF,
            val textOriginX: Float,
            val textOriginY: Float,
            val staticLayout: StaticLayout,
            val cornerRadiusPx: Float
        )

        private var blocks: List<InPlaceTextBlock> = emptyList()
        private var cachedLayouts: List<ComputedBlockLayout> = emptyList()
        private var cachedWidth: Int = -1
        private var cachedHeight: Int = -1

        private val patchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private fun dpF(value: Float): Float =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

        private fun spF(value: Float): Float =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

        fun setBlocks(newBlocks: List<InPlaceTextBlock>) {
            blocks = newBlocks
            cachedWidth = -1
            cachedHeight = -1
            cachedLayouts = emptyList()
            invalidate()
        }

        fun currentBlocks(): List<InPlaceTextBlock> = blocks

        fun computedLayoutsForBounds(viewWidth: Int, viewHeight: Int): List<ComputedBlockLayout> {
            if (viewWidth <= 0 || viewHeight <= 0 || blocks.isEmpty()) return emptyList()
            if (cachedWidth == viewWidth && cachedHeight == viewHeight && cachedLayouts.isNotEmpty()) {
                return cachedLayouts
            }

            val padX = dpF(2.5f)
            val padY = dpF(1.5f)
            val innerPadX = dpF(2f)
            val cornerRadius = dpF(3f)
            val minTextPx = spF(8f)
            val maxTextPx = spF(34f)
            val maxExtraExpandX = minOf(dpF(34f), viewWidth * 0.14f)

            // First pass: map every block to its raw pixel rect so we can prevent cross-block overlaps
            val rawRects = blocks.map { b ->
                RectF(
                    (b.leftNorm / 1000f) * viewWidth,
                    (b.topNorm / 1000f) * viewHeight,
                    (b.rightNorm / 1000f) * viewWidth,
                    (b.bottomNorm / 1000f) * viewHeight
                )
            }

            val computed = ArrayList<ComputedBlockLayout>(blocks.size)
            for (idx in blocks.indices) {
                val block = blocks[idx]
                val raw = rawRects[idx]
                val rawW = raw.width().coerceAtLeast(dpF(14f))
                val rawH = raw.height().coerceAtLeast(dpF(12f))

                // Determine safe horizontal expansion room without colliding with neighbor blocks on the same row
                var leftLimit = 0f
                var rightLimit = viewWidth.toFloat()
                for (otherIdx in rawRects.indices) {
                    if (otherIdx == idx) continue
                    val other = rawRects[otherIdx]
                    val verticallyOverlaps = other.bottom > raw.top - dpF(2f) && other.top < raw.bottom + dpF(2f)
                    if (verticallyOverlaps) {
                        if (other.right <= raw.left + dpF(4f)) {
                            leftLimit = maxOf(leftLimit, other.right + dpF(2f))
                        } else if (other.left >= raw.right - dpF(4f)) {
                            rightLimit = minOf(rightLimit, other.left - dpF(2f))
                        }
                    }
                }

                val patchRect = RectF(
                    (raw.left - padX).coerceAtLeast(leftLimit),
                    (raw.top - padY).coerceAtLeast(0f),
                    (raw.right + padX).coerceAtMost(rightLimit),
                    (raw.bottom + padY).coerceAtMost(viewHeight.toFloat())
                )
                if (patchRect.right <= patchRect.left + dpF(8f)) {
                    patchRect.right = (patchRect.left + rawW).coerceAtMost(viewWidth.toFloat())
                }
                if (patchRect.bottom <= patchRect.top + dpF(8f)) {
                    patchRect.bottom = (patchRect.top + rawH).coerceAtMost(viewHeight.toFloat())
                }

                val styleFlags = when {
                    block.isBold && block.isItalic -> Typeface.BOLD_ITALIC
                    block.isBold -> Typeface.BOLD
                    block.isItalic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = block.textColorArgb
                    typeface = Typeface.create(Typeface.SANS_SERIF, styleFlags)
                }

                val isRtl = ScreenTextCaptureEngine.containsArabicScript(block.translatedText)
                val layoutAlign = when (block.alignment) {
                    InPlaceTextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                    InPlaceTextAlign.LEFT -> if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
                    InPlaceTextAlign.RIGHT -> if (isRtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
                    InPlaceTextAlign.AUTO -> Layout.Alignment.ALIGN_NORMAL
                }
                val textDir = if (isRtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR

                val estLineH = rawH / block.originalLineCount.coerceAtLeast(1)
                var textSize = (estLineH * 0.78f).coerceIn(minTextPx, maxTextPx)
                val targetHeight = patchRect.height() + dpF(2.5f)

                fun buildLayout(sizePx: Float, availableW: Int): StaticLayout {
                    textPaint.textSize = sizePx
                    return StaticLayout.Builder
                        .obtain(block.translatedText, 0, block.translatedText.length, textPaint, availableW.coerceAtLeast(1))
                        .setAlignment(layoutAlign)
                        .setTextDirection(textDir)
                        .setIncludePad(false)
                        .setLineSpacing(0f, 1.04f)
                        .build()
                }

                var availW = (patchRect.width() - innerPadX * 2f).toInt().coerceAtLeast(dpF(12f).toInt())
                var layout = buildLayout(textSize, availW)

                // Step 1: Shrink gently inside exact original box height so font matches original scale
                var attempts = 0
                while (layout.height > targetHeight && textSize > minTextPx && attempts < 10) {
                    textSize = (textSize * 0.89f).coerceAtLeast(minTextPx)
                    layout = buildLayout(textSize, availW)
                    attempts++
                }

                // Step 2: If translated phrase is still slightly tighter than box (e.g. short EN -> longer AR),
                // gently widen patch within neighbor-safe bounds before expanding height.
                if (layout.height > targetHeight && (rightLimit - leftLimit) > patchRect.width() + dpF(4f)) {
                    val neededExpand = minOf(maxExtraExpandX, (rightLimit - leftLimit) - patchRect.width())
                    if (neededExpand > 0f) {
                        when (block.alignment) {
                            InPlaceTextAlign.LEFT -> {
                                patchRect.right = (patchRect.right + neededExpand).coerceAtMost(rightLimit)
                            }
                            InPlaceTextAlign.RIGHT -> {
                                patchRect.left = (patchRect.left - neededExpand).coerceAtLeast(leftLimit)
                            }
                            else -> {
                                val half = neededExpand / 2f
                                patchRect.left = (patchRect.left - half).coerceAtLeast(leftLimit)
                                patchRect.right = (patchRect.right + half).coerceAtMost(rightLimit)
                            }
                        }
                        availW = (patchRect.width() - innerPadX * 2f).toInt().coerceAtLeast(dpF(12f).toInt())
                        layout = buildLayout(textSize, availW)
                    }
                }

                // Step 3: Ensure vertical patch covers full rendered text height without clipping
                val minRequiredH = layout.height.toFloat() + dpF(2f)
                if (minRequiredH > patchRect.height()) {
                    val extraY = (minRequiredH - patchRect.height()) / 2f
                    patchRect.top = (patchRect.top - extraY).coerceAtLeast(0f)
                    patchRect.bottom = (patchRect.top + minRequiredH).coerceAtMost(viewHeight.toFloat())
                }

                val textOriginX = patchRect.left + innerPadX
                val textOriginY = patchRect.top + ((patchRect.height() - layout.height) / 2f).coerceAtLeast(0f)

                computed.add(
                    ComputedBlockLayout(
                        block = block,
                        patchRect = patchRect,
                        textOriginX = textOriginX,
                        textOriginY = textOriginY,
                        staticLayout = layout,
                        cornerRadiusPx = cornerRadius
                    )
                )
            }

            cachedWidth = viewWidth
            cachedHeight = viewHeight
            cachedLayouts = computed
            return computed
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (blocks.isEmpty() || width <= 0 || height <= 0) return
            val items = computedLayoutsForBounds(width, height)
            for (item in items) {
                // 1. Opaque per-block background patch erases ONLY the original text glyphs in place
                patchPaint.color = item.block.backgroundColorArgb
                canvas.drawRoundRect(
                    item.patchRect,
                    item.cornerRadiusPx,
                    item.cornerRadiusPx,
                    patchPaint
                )
                // 2. Render translated text right in place with original color, style, and alignment
                canvas.save()
                canvas.translate(item.textOriginX, item.textOriginY)
                item.staticLayout.draw(canvas)
                canvas.restore()
            }
        }
    }

    /**
     * Fallback Pin/Dock target shown ONLY when the keyboard is closed while the user drags
     * the pinned lens, so the user can always drag the lens onto the Pin target to hide it.
     */
    fun buildFloatingDockTargetView(context: Context): FloatingDockTargetRefs {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(context.dp(6f), context.dp(6f), context.dp(6f), context.dp(6f))
        }

        val circleSize = context.dp(50f)
        val pinCircle = TextView(context).apply {
            text = "📌"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            contentDescription = "زر التثبيت لإخفاء أداة الترجمة"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E60F172A"))
                setStroke(context.dp(2f), Color.parseColor("#38BDF8"))
            }
            elevation = context.dpF(8f)
        }

        val hintLabel = TextView(context).apply {
            text = "اسحب هنا لإخفاء الأداة"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(context.dp(10f), context.dp(5f), context.dp(10f), context.dp(5f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DE0F172A"))
                cornerRadius = context.dpF(14f)
                setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
            }
        }

        root.addView(pinCircle, LinearLayout.LayoutParams(circleSize, circleSize))
        root.addView(
            hintLabel,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = context.dp(8f) }
        )

        fun setHovered(hovered: Boolean) {
            if (hovered) {
                pinCircle.scaleX = 1.18f
                pinCircle.scaleY = 1.18f
                (pinCircle.background as? GradientDrawable)?.apply {
                    setColor(Color.parseColor("#DC2626"))
                    setStroke(context.dp(2.5f), Color.WHITE)
                }
                hintLabel.text = "أفلت الآن للإخفاء"
                (hintLabel.background as? GradientDrawable)?.apply {
                    setColor(Color.parseColor("#E6B91C1C"))
                    setStroke(context.dp(1.2f), Color.WHITE)
                }
            } else {
                pinCircle.scaleX = 1f
                pinCircle.scaleY = 1f
                (pinCircle.background as? GradientDrawable)?.apply {
                    setColor(Color.parseColor("#E60F172A"))
                    setStroke(context.dp(2f), Color.parseColor("#38BDF8"))
                }
                hintLabel.text = "اسحب هنا لإخفاء الأداة"
                (hintLabel.background as? GradientDrawable)?.apply {
                    setColor(Color.parseColor("#DE0F172A"))
                    setStroke(context.dp(1f), Color.parseColor("#38BDF8"))
                }
            }
        }

        return FloatingDockTargetRefs(
            rootView = root,
            pinCircle = pinCircle,
            hintLabel = hintLabel,
            setHovered = ::setHovered
        )
    }

    fun buildPinnedOrbView(
        context: Context,
        sizeDp: Float,
        alpha: Float,
        onCloseClick: () -> Unit
    ): PinnedOrbRefs {
        val clampedSizePx = context.dp(sizeDp.coerceIn(44f, 72f))
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            this.alpha = alpha.coerceIn(0.45f, 1.0f)
        }

        val orb = TextView(context).apply {
            text = "Mr"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, (sizeDp * 0.29f).coerceIn(13f, 20f))
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "زر Mr العائم لالتقاط النص وترجمته"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0284C7"))
                setStroke(context.dp(2f), Color.parseColor("#E0F2FE"))
            }
            elevation = context.dpF(7f)
        }

        val closeBtn = TextView(context).apply {
            text = "×"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "إغلاق وإلغاء تثبيت زر Mr العائم"
            visibility = View.GONE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#DC2626"))
                setStroke(context.dp(1.5f), Color.WHITE)
            }
            elevation = context.dpF(6f)
            setOnClickListener { onCloseClick() }
        }

        container.addView(orb, LinearLayout.LayoutParams(clampedSizePx, clampedSizePx))
        val closeLp = LinearLayout.LayoutParams(context.dp(34f), context.dp(34f)).apply {
            marginStart = context.dp(6f)
        }
        container.addView(closeBtn, closeLp)

        return PinnedOrbRefs(
            rootView = container,
            orbBadge = orb,
            closeBadge = closeBtn
        )
    }

    fun buildStatusPillView(context: Context, message: String): View {
        return TextView(context).apply {
            text = message
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(context.dp(16f), context.dp(10f), context.dp(16f), context.dp(10f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EB0F172A"))
                cornerRadius = context.dpF(22f)
                setStroke(context.dp(1.2f), Color.parseColor("#38BDF8"))
            }
            elevation = context.dpF(8f)
        }
    }

    fun buildResultPopupView(
        context: Context,
        capturedText: String,
        initialLanguage: MrCaptureTargetLanguage,
        onTranslateClick: () -> Unit,
        onCopyOriginalClick: () -> Unit,
        onCopyTranslationClick: () -> Unit,
        onInsertClick: () -> Unit,
        onLanguageSelected: (MrCaptureTargetLanguage) -> Unit,
        onCloseClick: () -> Unit
    ): ResultPopupRefs {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(context.dp(14f), context.dp(12f), context.dp(14f), context.dp(12f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F8FAFC"))
                cornerRadius = context.dpF(18f)
                setStroke(context.dp(1.5f), Color.parseColor("#BAE6FD"))
            }
            elevation = context.dpF(12f)
        }

        // Header row
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = "النص الملتقط • Mr"
            setTextColor(Color.parseColor("#0F172A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
        }
        val closeBtn = TextView(context).apply {
            text = "إغلاق ×"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#475569"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(context.dp(10f), context.dp(6f), context.dp(10f), context.dp(6f))
            minHeight = context.dp(36f)
            contentDescription = "إغلاق نافذة النص الملتقط"
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E2E8F0"))
                cornerRadius = context.dpF(12f)
            }
            setOnClickListener { onCloseClick() }
        }
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(closeBtn)
        card.addView(header)

        // Captured text scrollable box
        val capturedScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = context.dpF(12f)
                setStroke(context.dp(1f), Color.parseColor("#CBD5E1"))
            }
            setPadding(context.dp(10f), context.dp(8f), context.dp(10f), context.dp(8f))
        }
        val capturedTv = TextView(context).apply {
            text = capturedText
            setTextColor(Color.parseColor("#0F172A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setLineSpacing(context.dpF(2f), 1.0f)
        }
        capturedScroll.addView(capturedTv)
        val scrollLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            context.dp(84f)
        ).apply { topMargin = context.dp(8f) }
        card.addView(capturedScroll, scrollLp)

        // Target language selector strip
        val langScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val langRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val chipMap = LinkedHashMap<MrCaptureTargetLanguage, TextView>()
        fun styleChips(selected: MrCaptureTargetLanguage) {
            chipMap.forEach { (lang, chip) ->
                val active = lang == selected
                chip.setTextColor(if (active) Color.WHITE else Color.parseColor("#0369A1"))
                chip.background = GradientDrawable().apply {
                    setColor(if (active) Color.parseColor("#0284C7") else Color.parseColor("#E0F2FE"))
                    cornerRadius = context.dpF(14f)
                }
            }
        }
        MrCaptureTargetLanguage.entries.forEach { lang ->
            val chip = TextView(context).apply {
                text = lang.shortLabelAr
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                minHeight = context.dp(34f)
                setPadding(context.dp(10f), context.dp(4f), context.dp(10f), context.dp(4f))
                setOnClickListener {
                    styleChips(lang)
                    onLanguageSelected(lang)
                }
            }
            chipMap[lang] = chip
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = context.dp(6f) }
            langRow.addView(chip, lp)
        }
        styleChips(initialLanguage)
        langScroll.addView(langRow)
        card.addView(
            langScroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(8f) }
        )

        // Translation box (shown once translation starts/finishes)
        val translationContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EFF6FF"))
                cornerRadius = context.dpF(12f)
                setStroke(context.dp(1f), Color.parseColor("#93C5FD"))
            }
            setPadding(context.dp(10f), context.dp(8f), context.dp(10f), context.dp(8f))
        }
        val translationLabel = TextView(context).apply {
            text = "الترجمة:"
            setTextColor(Color.parseColor("#0369A1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
        }
        val translatedTv = TextView(context).apply {
            text = ""
            setTextColor(Color.parseColor("#0F172A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setLineSpacing(context.dpF(2f), 1.0f)
        }
        translationContainer.addView(translationLabel)
        translationContainer.addView(translatedTv)
        card.addView(
            translationContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(8f) }
        )

        // Action buttons (2 clean rows so every button is readable & easy to tap)
        fun makeActionButton(
            label: String,
            bgHex: String,
            fgHex: String,
            onClick: () -> Unit
        ): TextView = TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(fgHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = context.dp(42f)
            setPadding(context.dp(8f), context.dp(8f), context.dp(8f), context.dp(8f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = context.dpF(12f)
            }
            setOnClickListener { onClick() }
        }

        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val translateBtn = makeActionButton("ترجمة", "#0284C7", "#FFFFFF", onTranslateClick)
        val insertBtn = makeActionButton("إدخال بالكتابة", "#0F766E", "#FFFFFF", onInsertClick)
        row1.addView(
            translateBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = context.dp(6f)
            }
        )
        row1.addView(insertBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(
            row1,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10f) }
        )

        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val copyOrigBtn = makeActionButton("نسخ الأصلي", "#E2E8F0", "#0F172A", onCopyOriginalClick)
        val copyTransBtn = makeActionButton("نسخ الترجمة", "#DBEAFE", "#1E3A8A", onCopyTranslationClick).apply {
            visibility = View.GONE
        }
        row2.addView(
            copyOrigBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = context.dp(6f)
            }
        )
        row2.addView(copyTransBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(
            row2,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(6f) }
        )

        return ResultPopupRefs(
            rootView = card,
            capturedTextView = capturedTv,
            translationContainer = translationContainer,
            translatedTextView = translatedTv,
            copyTranslationBtn = copyTransBtn,
            languageChipsContainer = langRow,
            updateLanguageSelection = { styleChips(it) }
        )
    }
}
