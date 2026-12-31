package com.example.ime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CairoFontFamily

/**
 * Subtle directional arrow hints rendered directly on the primary Backspace (`key_delete`) key
 * when Fast Swipe Delete & Restore is enabled:
 * - Left mini-arrow (`←`): hints gradual swipe-left word deletion.
 * - Upward mini-arrow (`↑`): hints gradual swipe-up restore (lights up emerald with count when deleted words are ready).
 * - Downward mini-arrow (`↓`): hints swipe-down Select All.
 */
@Composable
fun DeleteKeyGestureHintsOverlay(
    hintColor: Color,
    undoCount: Int,
    activeDirection: Int, // -1 deleting, +1 restoring, +2 selectAll, 0 idle
    accentColor: Color = Color(0xFF38BDF8),
    modifier: Modifier = Modifier
) {
    val emerald = Color(0xFF10B981)
    val danger = Color(0xFFEF4444)
    val hasUndo = undoCount > 0

    val leftArrowColor by animateColorAsState(
        targetValue = when {
            activeDirection < 0 -> danger
            else -> hintColor.copy(alpha = 0.72f)
        },
        animationSpec = tween(durationMillis = 120),
        label = "delete_left_hint_color"
    )
    val upArrowColor by animateColorAsState(
        targetValue = when {
            activeDirection == 1 -> emerald
            hasUndo -> emerald
            else -> hintColor.copy(alpha = 0.72f)
        },
        animationSpec = tween(durationMillis = 120),
        label = "delete_up_hint_color"
    )
    val downArrowColor by animateColorAsState(
        targetValue = when {
            activeDirection == 2 -> accentColor
            else -> hintColor.copy(alpha = 0.62f)
        },
        animationSpec = tween(durationMillis = 120),
        label = "delete_down_hint_color"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("delete_key_gesture_hints")
    ) {
        // Subtle minimalist directional arrow hints: left (delete), up (restore), down (select all)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 1.35.dp.toPx()

            // 1. Subtle Left Arrow (←) near middle-left edge of Backspace key
            val lxStart = 9.5.dp.toPx()
            val lxTip = 4.0.dp.toPx()
            val ly = size.height * 0.50f
            val lWing = 2.6.dp.toPx()
            drawLine(
                color = leftArrowColor,
                start = Offset(lxStart, ly),
                end = Offset(lxTip, ly),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = leftArrowColor,
                start = Offset(lxTip + lWing, ly - lWing),
                end = Offset(lxTip, ly),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = leftArrowColor,
                start = Offset(lxTip + lWing, ly + lWing),
                end = Offset(lxTip, ly),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )

            // 2. Subtle Upward Arrow (↑) centered near top edge of Backspace key (when no undo badge covers top)
            if (!hasUndo) {
                val ux = size.width * 0.50f
                val uyBottom = 8.6.dp.toPx()
                val uyTip = 3.2.dp.toPx()
                val uWing = 2.5.dp.toPx()
                drawLine(
                    color = upArrowColor,
                    start = Offset(ux, uyBottom),
                    end = Offset(ux, uyTip),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = upArrowColor,
                    start = Offset(ux - uWing, uyTip + uWing),
                    end = Offset(ux, uyTip),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = upArrowColor,
                    start = Offset(ux + uWing, uyTip + uWing),
                    end = Offset(ux, uyTip),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }

            // 3. Subtle Downward Arrow (↓) centered near bottom edge of Backspace key (Select All)
            val dx = size.width * 0.50f
            val dyTip = size.height - 3.0.dp.toPx()
            val dyTop = size.height - 8.2.dp.toPx()
            val dWing = 2.4.dp.toPx()
            drawLine(
                color = downArrowColor,
                start = Offset(dx, dyTop),
                end = Offset(dx, dyTip),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = downArrowColor,
                start = Offset(dx - dWing, dyTip - dWing),
                end = Offset(dx, dyTip),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = downArrowColor,
                start = Offset(dx + dWing, dyTip - dWing),
                end = Offset(dx, dyTip),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }

        // When deleted words are available to restore, show crisp emerald ↑N badge at top of Backspace key
        if (hasUndo) {
            Text(
                text = "↑$undoCount",
                color = emerald,
                fontSize = 9.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = CairoFontFamily,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 1.dp)
                    .testTag("delete_key_undo_badge")
            )
        }
    }
}

/**
 * Floating precision HUD pill showing live gradual swipe-delete / upward-restore progress,
 * downward Select All confirmation, and quick clipboard action confirmations.
 */
@Composable
fun SmartDeleteFloatingHudPill(
    hudState: SmartDeleteHudState,
    palette: KeyboardThemePalette,
    modifier: Modifier = Modifier
) {
    val isRestoring = hudState.direction == 1
    val isSelectAllOrCustom = hudState.direction == 2 || !hudState.customMessage.isNullOrBlank()
    val emerald = Color(0xFF10B981)
    val accent = when {
        isSelectAllOrCustom -> palette.accentColor
        isRestoring -> emerald
        else -> palette.accentColor
    }

    val mainText = when {
        !hudState.customMessage.isNullOrBlank() -> hudState.customMessage
        hudState.direction == 2 -> "✓ تم تحديد كل النص"
        hudState.didFullSweep && isRestoring -> {
            val count = hudState.wordsAffectedInGesture
            if (count > 1) "✓ استرجاع الكل ($count كلمات)" else "✓ تم الاسترجاع بالكامل"
        }
        hudState.didFullSweep && !isRestoring -> {
            val count = hudState.wordsAffectedInGesture
            if (count > 1) "⚡ حذف الكل ($count كلمات) • اسحب ↑ للاسترجاع" else "⚡ حذف الكل • اسحب ↑ للاسترجاع"
        }
        isRestoring -> {
            val preview = hudState.lastWordPreview.trim().take(16)
            val suffix = if (preview.isNotEmpty()) " «$preview»" else ""
            if (hudState.wordsAffectedInGesture > 1) {
                "↑ استرجاع ${hudState.wordsAffectedInGesture} كلمات$suffix"
            } else {
                "↑ استرجاع كلمة$suffix"
            }
        }
        else -> {
            val preview = hudState.lastWordPreview.trim().take(16)
            val suffix = if (preview.isNotEmpty()) " «$preview»" else ""
            val speedLabel = when (hudState.speedTier) {
                SwipeSpeedTier.SLOW -> "بطيء"
                SwipeSpeedTier.MEDIUM -> "متوسط"
                SwipeSpeedTier.FAST -> "سريع"
            }
            if (hudState.wordsAffectedInGesture > 1) {
                "⌫ حذف ${hudState.wordsAffectedInGesture} كلمات$suffix • $speedLabel"
            } else {
                "⌫ حذف كلمة$suffix • $speedLabel"
            }
        }
    }

    AnimatedVisibility(
        visible = hudState.isActive,
        enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.92f, animationSpec = tween(110)),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.94f, animationSpec = tween(150)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(palette.panelSurfaceColor.copy(alpha = 0.97f))
                .border(
                    width = 1.25.dp,
                    color = accent.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("backspace_word_delete_pill"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = mainText,
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = CairoFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!isSelectAllOrCustom && !hudState.didFullSweep && !isRestoring && hudState.undoAvailableCount > 0) {
                Text(
                    text = "| ↑ ${hudState.undoAvailableCount}",
                    color = emerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Returns true if [ch] is a single Arabic combining diacritic mark (الحركات والتشكيل: U+064B..U+0652).
 */
fun isArabicDiacriticMark(ch: String): Boolean {
    return ch.length == 1 && ch[0] in '\u064B'..'\u0652'
}

/**
 * Crisp Arabic display name for each combining diacritic mark shown in the enlarged long-press popup.
 */
fun arabicDiacriticLabel(ch: String): String = when (ch) {
    "\u064E" -> "فتحة"
    "\u064B" -> "فتحتان"
    "\u064F" -> "ضمة"
    "\u064C" -> "ضمتان"
    "\u0650" -> "كسرة"
    "\u064D" -> "كسرتان"
    "\u0652" -> "سكون"
    "\u0651" -> "شدة"
    else -> ch
}

/**
 * Large, high-contrast visual chip content for Arabic diacritics (الحركات) on long-press of `ة`.
 * Draws razor-sharp custom vector diacritics above or below a soft baseline guide plus the clear Arabic label
 * so every diacritic is unmistakable at a glance on any screen or font.
 */
@Composable
fun ArabicDiacriticMarkChipContent(
    mark: String,
    markColor: Color,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    val label = arabicDiacriticLabel(mark)
    val isBelowBaseline = mark == "\u0650" || mark == "\u064D" // Kasra / Kasratan

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
        ) {
            val cx = size.width / 2f
            val w = size.width
            val h = size.height
            val boldStroke = 2.7.dp.toPx()
            val guideColor = markColor.copy(alpha = if (isSelected) 0.42f else 0.26f)

            // Soft horizontal baseline guide showing whether the diacritic sits above or below the letter
            val baseY = if (isBelowBaseline) h * 0.28f else h * 0.78f
            val baseHalfW = (w * 0.24f).coerceAtMost(9.dp.toPx())
            drawLine(
                color = guideColor,
                start = Offset(cx - baseHalfW, baseY),
                end = Offset(cx + baseHalfW, baseY),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )

            when (mark) {
                "\u064E" -> { // فتحة (Fatha — single diagonal slash above)
                    val dx = 6.2.dp.toPx()
                    val dy = 3.2.dp.toPx()
                    val cy = h * 0.40f
                    drawLine(
                        color = markColor,
                        start = Offset(cx + dx, cy - dy),
                        end = Offset(cx - dx, cy + dy),
                        strokeWidth = boldStroke,
                        cap = StrokeCap.Round
                    )
                }
                "\u064B" -> { // فتحتان (Tanween Fath — double diagonal slash above)
                    val dx = 6.0.dp.toPx()
                    val dy = 2.9.dp.toPx()
                    val topY = h * 0.25f
                    val botY = h * 0.49f
                    drawLine(
                        color = markColor,
                        start = Offset(cx + dx, topY - dy),
                        end = Offset(cx - dx, topY + dy),
                        strokeWidth = 2.35.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = markColor,
                        start = Offset(cx + dx, botY - dy),
                        end = Offset(cx - dx, botY + dy),
                        strokeWidth = 2.35.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                "\u0650" -> { // كسرة (Kasra — single diagonal slash below)
                    val dx = 6.2.dp.toPx()
                    val dy = 3.2.dp.toPx()
                    val cy = h * 0.66f
                    drawLine(
                        color = markColor,
                        start = Offset(cx + dx, cy - dy),
                        end = Offset(cx - dx, cy + dy),
                        strokeWidth = boldStroke,
                        cap = StrokeCap.Round
                    )
                }
                "\u064D" -> { // كسرتان (Tanween Kasr — double diagonal slash below)
                    val dx = 6.0.dp.toPx()
                    val dy = 2.8.dp.toPx()
                    val topY = h * 0.56f
                    val botY = h * 0.80f
                    drawLine(
                        color = markColor,
                        start = Offset(cx + dx, topY - dy),
                        end = Offset(cx - dx, topY + dy),
                        strokeWidth = 2.35.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = markColor,
                        start = Offset(cx + dx, botY - dy),
                        end = Offset(cx - dx, botY + dy),
                        strokeWidth = 2.35.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                "\u064F" -> { // ضمة (Damma — classic miniature و above)
                    val r = 3.6.dp.toPx()
                    val headCenter = Offset(cx + 0.8.dp.toPx(), h * 0.30f)
                    drawCircle(
                        color = markColor,
                        radius = r,
                        center = headCenter,
                        style = Stroke(width = 2.25.dp.toPx())
                    )
                    val tail = Path().apply {
                        moveTo(headCenter.x + r * 0.85f, headCenter.y + r * 0.25f)
                        quadraticTo(
                            headCenter.x + r * 0.9f,
                            headCenter.y + r * 2.35f,
                            headCenter.x - r * 1.65f,
                            headCenter.y + r * 2.35f
                        )
                    }
                    drawPath(
                        path = tail,
                        color = markColor,
                        style = Stroke(width = 2.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                "\u064C" -> { // ضمتان (Tanween Damm — twin damma loops above)
                    val r = 2.9.dp.toPx()
                    val leftHead = Offset(cx - 3.6.dp.toPx(), h * 0.30f)
                    val rightHead = Offset(cx + 4.2.dp.toPx(), h * 0.30f)
                    listOf(leftHead, rightHead).forEach { head ->
                        drawCircle(
                            color = markColor,
                            radius = r,
                            center = head,
                            style = Stroke(width = 1.95.dp.toPx())
                        )
                        val tail = Path().apply {
                            moveTo(head.x + r * 0.85f, head.y + r * 0.25f)
                            quadraticTo(
                                head.x + r * 0.85f,
                                head.y + r * 2.2f,
                                head.x - r * 1.45f,
                                head.y + r * 2.2f
                            )
                        }
                        drawPath(
                            path = tail,
                            color = markColor,
                            style = Stroke(width = 1.95.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
                "\u0652" -> { // سكون (Sukun — crisp bold open circle above)
                    drawCircle(
                        color = markColor,
                        radius = 4.8.dp.toPx(),
                        center = Offset(cx, h * 0.38f),
                        style = Stroke(width = 2.4.dp.toPx())
                    )
                }
                "\u0651" -> { // شدة (Shadda — crisp classic ω twin-cup curve above)
                    val span = 6.6.dp.toPx()
                    val topY = h * 0.22f
                    val midY = h * 0.54f
                    val path = Path().apply {
                        moveTo(cx - span, topY)
                        quadraticTo(cx - span * 0.5f, midY + 1.5.dp.toPx(), cx, topY + 0.8.dp.toPx())
                        quadraticTo(cx + span * 0.5f, midY + 1.5.dp.toPx(), cx + span, topY)
                    }
                    drawPath(
                        path = path,
                        color = markColor,
                        style = Stroke(width = 2.45.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }

        Text(
            text = label,
            color = if (isSelected) Color.White else markColor.copy(alpha = 0.88f),
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = CairoFontFamily,
            maxLines = 1,
            softWrap = false
        )
    }
}
