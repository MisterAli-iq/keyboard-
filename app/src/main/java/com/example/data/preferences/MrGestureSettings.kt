package com.example.data.preferences

import androidx.compose.runtime.Immutable
import kotlin.math.abs

enum class MrSwipeSensitivity(
    val code: String,
    val labelAr: String,
    val distanceMultiplier: Float,
    val velocityMultiplier: Float
) {
    LOW("low", "منخفضة", 1.25f, 1.22f),
    MEDIUM("medium", "متوسطة", 1.0f, 1.0f),
    HIGH("high", "عالية", 0.78f, 0.78f);

    companion object {
        fun fromCode(code: String?): MrSwipeSensitivity =
            entries.firstOrNull { it.code == code } ?: MEDIUM
    }
}

enum class MrPostCaptureAction(
    val code: String,
    val labelAr: String,
    val shortLabelAr: String
) {
    SHOW_OPTIONS("show_options", "إظهار الخيارات (ترجمة / نسخ / إدخال)", "إظهار الخيارات"),
    TRANSLATE_DIRECTLY("translate_directly", "الترجمة مباشرة", "ترجمة مباشرة"),
    COPY_DIRECTLY("copy_directly", "النسخ مباشرة", "نسخ مباشر");

    companion object {
        fun fromCode(code: String?): MrPostCaptureAction =
            entries.firstOrNull { it.code == code } ?: SHOW_OPTIONS
    }
}

enum class MrCaptureSourceLanguage(
    val code: String,
    val labelAr: String,
    val shortLabelAr: String,
    val englishPromptName: String
) {
    AUTO("auto", "تلقائي (اكتشاف اللغة)", "تلقائي", "auto-detected source language"),
    ARABIC("ar", "العربية", "العربية", "Arabic"),
    CHINESE("zh", "الصينية", "الصينية", "Chinese"),
    CHINESE_SIMPLIFIED("zh-cn", "الصينية المبسطة", "صينية مبسطة", "Simplified Chinese"),
    ENGLISH("en", "الإنجليزية", "الإنجليزية", "English"),
    TURKISH("tr", "التركية", "التركية", "Turkish"),
    FRENCH("fr", "الفرنسية", "الفرنسية", "French"),
    SPANISH("es", "الإسبانية", "الإسبانية", "Spanish"),
    GERMAN("de", "الألمانية", "الألمانية", "German"),
    RUSSIAN("ru", "الروسية", "الروسية", "Russian"),
    PERSIAN("fa", "الفارسية", "الفارسية", "Persian"),
    JAPANESE("ja", "اليابانية", "اليابانية", "Japanese"),
    KOREAN("ko", "الكورية", "الكورية", "Korean"),
    ITALIAN("it", "الإيطالية", "الإيطالية", "Italian"),
    PORTUGUESE("pt", "البرتغالية", "البرتغالية", "Portuguese"),
    URDU("ur", "الأردية", "الأردية", "Urdu"),
    HINDI("hi", "الهندية", "الهندية", "Hindi"),
    KURDISH("ku", "الكردية", "الكردية", "Kurdish (Sorani)");

    companion object {
        fun fromCode(code: String?): MrCaptureSourceLanguage {
            val norm = code?.trim()?.lowercase()
            if (norm == "zh-hans" || norm == "zh_cn" || norm == "zh-sg") return CHINESE_SIMPLIFIED
            return entries.firstOrNull { it.code == norm } ?: AUTO
        }
    }
}

enum class MrCaptureTargetLanguage(
    val code: String,
    val labelAr: String,
    val shortLabelAr: String,
    val englishPromptName: String
) {
    ARABIC("ar", "العربية", "العربية", "Arabic"),
    CHINESE("zh", "الصينية", "الصينية", "Chinese"),
    CHINESE_SIMPLIFIED("zh-cn", "الصينية المبسطة", "صينية مبسطة", "Simplified Chinese"),
    ENGLISH("en", "الإنجليزية", "الإنجليزية", "English"),
    AUTO_AR_EN("auto_ar_en", "تلقائي (عربي ⇄ إنجليزي)", "تلقائي", "Arabic if source is non-Arabic, or English if source is Arabic"),
    TURKISH("tr", "التركية", "التركية", "Turkish"),
    FRENCH("fr", "الفرنسية", "الفرنسية", "French"),
    SPANISH("es", "الإسبانية", "الإسبانية", "Spanish"),
    GERMAN("de", "الألمانية", "الألمانية", "German"),
    RUSSIAN("ru", "الروسية", "الروسية", "Russian"),
    PERSIAN("fa", "الفارسية", "الفارسية", "Persian"),
    JAPANESE("ja", "اليابانية", "اليابانية", "Japanese"),
    KOREAN("ko", "الكورية", "الكورية", "Korean"),
    ITALIAN("it", "الإيطالية", "الإيطالية", "Italian"),
    PORTUGUESE("pt", "البرتغالية", "البرتغالية", "Portuguese"),
    URDU("ur", "الأردية", "الأردية", "Urdu"),
    HINDI("hi", "الهندية", "الهندية", "Hindi"),
    KURDISH("ku", "الكردية", "الكردية", "Kurdish (Sorani)");

    companion object {
        fun fromCode(code: String?): MrCaptureTargetLanguage {
            val norm = code?.trim()?.lowercase()
            if (norm == "zh-hans" || norm == "zh_cn" || norm == "zh-sg") return CHINESE_SIMPLIFIED
            return entries.firstOrNull { it.code == norm } ?: ARABIC
        }
    }
}

/**
 * Pure helper for swapping floating translation source <-> target languages cleanly.
 * Default pair is Auto -> Arabic (`تلقائي → العربية`).
 */
object MrCaptureLanguageSwap {
    fun swap(
        source: MrCaptureSourceLanguage,
        target: MrCaptureTargetLanguage
    ): Pair<MrCaptureSourceLanguage, MrCaptureTargetLanguage> {
        if (source == MrCaptureSourceLanguage.AUTO) {
            return when (target) {
                MrCaptureTargetLanguage.ARABIC,
                MrCaptureTargetLanguage.AUTO_AR_EN ->
                    MrCaptureSourceLanguage.ARABIC to MrCaptureTargetLanguage.ENGLISH

                else -> {
                    val nextSource = MrCaptureSourceLanguage.fromCode(target.code)
                    nextSource to MrCaptureTargetLanguage.ARABIC
                }
            }
        }

        if (target == MrCaptureTargetLanguage.AUTO_AR_EN) {
            val nextTarget = MrCaptureTargetLanguage.fromCode(source.code)
            return MrCaptureSourceLanguage.AUTO to nextTarget
        }

        val swappedSource = MrCaptureSourceLanguage.fromCode(target.code)
        val swappedTarget = MrCaptureTargetLanguage.fromCode(source.code)
        if (swappedSource.code == swappedTarget.code) {
            val fallbackTarget = if (swappedSource == MrCaptureSourceLanguage.ARABIC) {
                MrCaptureTargetLanguage.ENGLISH
            } else {
                MrCaptureTargetLanguage.ARABIC
            }
            return swappedSource to fallbackTarget
        }
        return swappedSource to swappedTarget
    }
}

@Immutable
data class MrGestureSettings(
    val swipeDownToolsEnabled: Boolean = true,
    val swipeDownSensitivity: MrSwipeSensitivity = MrSwipeSensitivity.MEDIUM,
    val swipeDownMinVelocityDpPerSec: Float = 135f,
    val swipeDownMinDistanceDp: Float = 16f,
    val longPressDragCaptureEnabled: Boolean = true,
    val longPressDurationMs: Long = 360L,
    val captureBoxSizeDp: Float = 200f,
    val captureBoxHeightDp: Float = 0f,
    val defaultPostCaptureAction: MrPostCaptureAction = MrPostCaptureAction.SHOW_OPTIONS,
    val captureSourceLanguage: MrCaptureSourceLanguage = MrCaptureSourceLanguage.AUTO,
    val captureTargetLanguage: MrCaptureTargetLanguage = MrCaptureTargetLanguage.ARABIC,
    val captureHapticsEnabled: Boolean = true,
    val floatingButtonSizeDp: Float = 52f,
    val floatingButtonAlpha: Float = 0.90f,
    val keepFloatingAfterKeyboardClose: Boolean = true,
    val showFirstUseHint: Boolean = true,
    val firstUseHintDismissed: Boolean = false,
    val notificationShortcutEnabled: Boolean = false
)

/**
 * Pure-Kotlin gesture math helper for the Mr button:
 * - Distinguishes normal tap vs fast short downward swipe (to open Tools Grid) vs slow drag (ignored).
 * - Computes elastic resistance offset during downward flick.
 * - Evaluates release zone (over screen above keyboard / pin button / cancelled inside keyboard).
 */
object MrGestureMath {

    enum class ReleaseZone {
        PIN_BUTTON,
        CAPTURE_OVER_SCREEN,
        CANCEL_INSIDE_KEYBOARD
    }

    fun effectiveSwipeDownMinDistanceDp(settings: MrGestureSettings): Float =
        (settings.swipeDownMinDistanceDp * settings.swipeDownSensitivity.distanceMultiplier)
            .coerceIn(10f, 70f)

    fun effectiveSwipeDownMinVelocityDpPerSec(settings: MrGestureSettings): Float =
        (settings.swipeDownMinVelocityDpPerSec * settings.swipeDownSensitivity.velocityMultiplier)
            .coerceIn(80f, 1600f)

    /**
     * Returns true ONLY for a deliberate fast, short downward flick on the Mr button.
     * Slow drags, taps, and primarily horizontal or upward movements return false.
     */
    fun isFastSwipeDownToOpenTools(
        deltaXDp: Float,
        deltaYDp: Float,
        durationMs: Long,
        settings: MrGestureSettings,
        motionDurationMs: Long = durationMs,
        peakDownwardVelocityDpPerSec: Float = 0f
    ): Boolean {
        if (!settings.swipeDownToolsEnabled) return false
        if (deltaYDp <= 0f) return false
        val minDist = effectiveSwipeDownMinDistanceDp(settings)
        if (deltaYDp < minDist) return false
        // Must be primarily downward, allowing natural slight rightward arc from the top-left MR key
        if (deltaYDp < abs(deltaXDp) * 0.72f) return false
        // Fast flick: must finish quickly (not a slow deliberate drag)
        if (durationMs > 480L) return false
        val safeMotionMs = motionDurationMs.coerceIn(16L, durationMs.coerceAtLeast(16L))
        val avgMotionVelocityDpPerSec = (deltaYDp * 1000f) / safeMotionMs.toFloat()
        val effectiveVelocityDpPerSec = maxOf(avgMotionVelocityDpPerSec, peakDownwardVelocityDpPerSec)
        val minVelocity = effectiveSwipeDownMinVelocityDpPerSec(settings)
        if (effectiveVelocityDpPerSec >= minVelocity) return true
        val clearPullDist = maxOf(minDist * 1.6f, 34f)
        return deltaYDp >= clearPullDist && durationMs <= 360L && effectiveVelocityDpPerSec >= 115f
    }

    /**
     * Soft rubber-band displacement in dp while user pulls the Mr key slightly downward.
     */
    fun elasticDownwardOffsetDp(deltaYDp: Float, maxTravelDp: Float = 18f): Float {
        if (deltaYDp <= 0f) return 0f
        return (deltaYDp * 0.45f).coerceIn(0f, maxTravelDp)
    }

    /**
     * Classifies where the detached Mr floating orb was released after long-press drag.
     *
     * @param fingerScreenX Finger X in screen pixels
     * @param fingerScreenY Finger Y in screen pixels
     * @param keyboardTopScreenY Top Y of the IME keyboard container in screen pixels
     * @param pinCenterX Center X of the Pin slot (before digit 1) in screen pixels
     * @param pinCenterY Center Y of the Pin slot in screen pixels
     * @param pinHitRadiusPx Radius in pixels around the Pin button center
     */
    fun classifyDragRelease(
        fingerScreenX: Float,
        fingerScreenY: Float,
        keyboardTopScreenY: Float,
        pinCenterX: Float,
        pinCenterY: Float,
        pinHitRadiusPx: Float
    ): ReleaseZone {
        val dx = fingerScreenX - pinCenterX
        val dy = fingerScreenY - pinCenterY
        if (dx * dx + dy * dy <= pinHitRadiusPx * pinHitRadiusPx) {
            return ReleaseZone.PIN_BUTTON
        }
        // Released above the keyboard boundary -> capture text from app screen
        if (fingerScreenY < keyboardTopScreenY - 6f) {
            return ReleaseZone.CAPTURE_OVER_SCREEN
        }
        return ReleaseZone.CANCEL_INSIDE_KEYBOARD
    }
}
