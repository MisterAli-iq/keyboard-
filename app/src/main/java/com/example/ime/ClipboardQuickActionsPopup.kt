package com.example.ime

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CairoFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Quick-action items displayed in the floating slide-to-select popup when long-pressing
 * either the bottom-row Clipboard key (`key_clipboard`) or the top-toolbar Clipboard button (`toolbar_clipboard`).
 *
 * Main horizontal row (LTR container -> Arabic RTL reading order):
 * 1st (Right): `نسخ` (Copy) | Middle: `تحديد الكل` (Select All) | Last (Left): `لصق` (Paste)
 * Top row (aligned above bottom row):
 * Middle (above `تحديد الكل`): `إلغاء` (Cancel) | Right (above `نسخ`, beside `إلغاء`): `قص` (Cut)
 */
enum class ClipboardQuickAction(
    val labelAr: String,
    val testTag: String,
    val feedbackAr: String
) {
    PASTE("لصق", "clipboard_quick_action_paste", "✓ تم اللصق"),
    SELECT_ALL("تحديد الكل", "clipboard_quick_action_select_all", "✓ تم تحديد كل النص"),
    COPY("نسخ", "clipboard_quick_action_copy", "✓ تم النسخ"),
    CANCEL("إلغاء", "clipboard_quick_action_cancel", "تم الإلغاء"),
    CUT("قص", "clipboard_quick_action_cut", "✓ تم القص");

    fun icon(): ImageVector = when (this) {
        PASTE -> AppIcons.ContentPaste
        SELECT_ALL -> AppIcons.SelectAll
        COPY -> AppIcons.ContentCopy
        CANCEL -> Icons.Default.Close
        CUT -> AppIcons.ContentCut
    }

    companion object {
        val mainRowActions: List<ClipboardQuickAction> = listOf(PASTE, SELECT_ALL, COPY)
    }
}

object ClipboardQuickPopupMetrics {
    val chipWidthDp = 74.dp
    val chipHeightDp = 52.dp
    val cancelChipWidthDp = 74.dp
    val cancelChipHeightDp = 36.dp
    val tierGapDp = 5.dp
    val chipGapDp = 5.dp
    val horizPadDp = 6.dp
    val vertPadDp = 6.dp
    val anchorGapDp = 6.dp
    const val CANCEL_UPWARD_THRESHOLD_DP = 32f

    fun estimatedWidthPx(density: Float, count: Int = ClipboardQuickAction.mainRowActions.size): Int {
        val totalDp = horizPadDp.value * 2f +
            chipWidthDp.value * count +
            chipGapDp.value * (count - 1).coerceAtLeast(0)
        return (totalDp * density).roundToInt()
    }

    fun estimatedHeightPx(density: Float): Int {
        val totalDp = cancelChipHeightDp.value + tierGapDp.value + chipHeightDp.value + vertPadDp.value * 2f
        return (totalDp * density).roundToInt()
    }

    fun computePopupX(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        density: Float,
        count: Int = ClipboardQuickAction.mainRowActions.size
    ): Int {
        val popupW = estimatedWidthPx(density, count)
        val marginPx = (6f * density).roundToInt()
        val anchorCenterX = anchorBounds?.center?.x ?: (containerWidthPx / 2f)
        val rawX = (anchorCenterX - popupW / 2f).roundToInt()
        return if (containerWidthPx > popupW + marginPx * 2) {
            rawX.coerceIn(marginPx, containerWidthPx - popupW - marginPx)
        } else {
            ((containerWidthPx - popupW) / 2).coerceAtLeast(2)
        }
    }

    /**
     * Resolves which main-row index (0 = PASTE, 1 = SELECT_ALL, 2 = COPY) is under the finger horizontally.
     */
    fun resolveSelectedIndex(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        totalDxPx: Float,
        density: Float,
        count: Int = ClipboardQuickAction.mainRowActions.size
    ): Int {
        if (count <= 1) return 0
        val safeDensity = density.coerceAtLeast(0.5f)
        if (anchorBounds == null || containerWidthPx <= 0) {
            val stepPx = 44f * safeDensity
            return when {
                totalDxPx <= -stepPx -> 0
                totalDxPx >= stepPx -> count - 1
                else -> (count / 2).coerceIn(0, count - 1)
            }
        }
        val popupX = computePopupX(anchorBounds, containerWidthPx, safeDensity, count).toFloat()
        val padPx = horizPadDp.value * safeDensity
        val chipWPx = chipWidthDp.value * safeDensity
        val gapPx = chipGapDp.value * safeDensity
        val pitchPx = chipWPx + gapPx
        val fingerX = anchorBounds.center.x + totalDxPx

        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in 0 until count) {
            val chipCenterX = popupX + padPx + i * pitchPx + chipWPx / 2f
            val dist = abs(fingerX - chipCenterX)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return bestIdx
    }

    /**
     * Full 2D resolver:
     * - Dragging upward resolves the top row: right column (above Copy) -> [ClipboardQuickAction.CUT],
     *   otherwise (middle/left above Select All) -> [ClipboardQuickAction.CANCEL].
     * - Otherwise resolves horizontally among [PASTE, SELECT_ALL, COPY].
     */
    fun resolveSelectedAction(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        totalDxPx: Float,
        totalDyPx: Float,
        density: Float
    ): ClipboardQuickAction {
        val safeDensity = density.coerceAtLeast(0.5f)
        val idx = resolveSelectedIndex(
            anchorBounds = anchorBounds,
            containerWidthPx = containerWidthPx,
            totalDxPx = totalDxPx,
            density = safeDensity,
            count = ClipboardQuickAction.mainRowActions.size
        )
        if (totalDyPx <= -(CANCEL_UPWARD_THRESHOLD_DP * safeDensity)) {
            return if (idx == ClipboardQuickAction.COPY.ordinal) {
                ClipboardQuickAction.CUT
            } else {
                ClipboardQuickAction.CANCEL
            }
        }
        return ClipboardQuickAction.mainRowActions.getOrElse(idx) { ClipboardQuickAction.SELECT_ALL }
    }
}

/**
 * Floating press-and-drag quick actions popup mirroring `alt_chars_popup`:
 * - Top center (directly above `تحديد الكل`): Cancel (`إلغاء`)
 * - Bottom row (Arabic RTL): Copy (`نسخ`) | Select All (`تحديد الكل`) | Paste (`لصق`)
 * Immediate execution (or clean cancellation) upon releasing the finger.
 */
@Composable
fun ClipboardQuickActionsPopup(
    anchorBounds: Rect?,
    containerWidthPx: Int,
    containerHeightPx: Int,
    placeBelowAnchor: Boolean,
    selectedAction: ClipboardQuickAction,
    palette: KeyboardThemePalette,
    onSelectAction: (ClipboardQuickAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val densityVal = density.density
    val mainActions = ClipboardQuickAction.mainRowActions

    val popupX = ClipboardQuickPopupMetrics.computePopupX(
        anchorBounds = anchorBounds,
        containerWidthPx = containerWidthPx,
        density = densityVal,
        count = mainActions.size
    )
    val popupH = ClipboardQuickPopupMetrics.estimatedHeightPx(densityVal)
    val gapPx = with(density) { ClipboardQuickPopupMetrics.anchorGapDp.roundToPx() }
    val minY = with(density) { 4.dp.roundToPx() }
    val maxY = (containerHeightPx - popupH - minY).coerceAtLeast(minY)

    val rawY = if (placeBelowAnchor) {
        ((anchorBounds?.bottom ?: with(density) { 42.dp.toPx() }) + gapPx).roundToInt()
    } else {
        ((anchorBounds?.top ?: (containerHeightPx - popupH).toFloat()) - popupH - gapPx).roundToInt()
    }
    val popupY = if (containerHeightPx > popupH + minY * 2) {
        rawY.coerceIn(minY, maxY)
    } else {
        rawY.coerceAtLeast(minY)
    }

    val isCancelSelected = selectedAction == ClipboardQuickAction.CANCEL
    val cancelScale by animateFloatAsState(
        targetValue = if (isCancelSelected) 1.09f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "clipboard_quick_cancel_scale"
    )
    val isCutSelected = selectedAction == ClipboardQuickAction.CUT
    val cutScale by animateFloatAsState(
        targetValue = if (isCutSelected) 1.09f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "clipboard_quick_cut_scale"
    )
    val cancelActiveColor = Color(0xFFEF4444)

    Column(
        modifier = modifier
            .zIndex(40f)
            .offset { IntOffset(popupX, popupY) }
            .shadow(elevation = 8.dp, shape = RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(palette.panelSurfaceColor)
            .border(1.4.dp, palette.accentColor.copy(alpha = 0.88f), RoundedCornerShape(16.dp))
            .padding(
                horizontal = ClipboardQuickPopupMetrics.horizPadDp,
                vertical = ClipboardQuickPopupMetrics.vertPadDp
            )
            .testTag("clipboard_quick_actions_popup"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ClipboardQuickPopupMetrics.tierGapDp)
    ) {
        // Top row aligned directly above bottom row:
        // Left (above Paste): empty | Middle (above Select All): Cancel | Right (above Copy, next to Cancel): Cut
        Row(
            horizontalArrangement = Arrangement.spacedBy(ClipboardQuickPopupMetrics.chipGapDp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(
                modifier = Modifier.size(
                    width = ClipboardQuickPopupMetrics.chipWidthDp,
                    height = ClipboardQuickPopupMetrics.cancelChipHeightDp
                )
            )

            // Cancel button centered directly above "تحديد الكل" (Select All)
            Box(
                modifier = Modifier
                    .size(
                        width = ClipboardQuickPopupMetrics.cancelChipWidthDp,
                        height = ClipboardQuickPopupMetrics.cancelChipHeightDp
                    )
                    .graphicsLayer {
                        scaleX = cancelScale
                        scaleY = cancelScale
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isCancelSelected) cancelActiveColor else palette.specialKeyColor)
                    .border(
                        width = if (isCancelSelected) 1.4.dp else 0.7.dp,
                        color = if (isCancelSelected) cancelActiveColor else palette.keyBorderColor,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelectAction(ClipboardQuickAction.CANCEL) }
                    .testTag(ClipboardQuickAction.CANCEL.testTag),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = ClipboardQuickAction.CANCEL.icon(),
                        contentDescription = ClipboardQuickAction.CANCEL.labelAr,
                        tint = if (isCancelSelected) Color.White else palette.hintTextColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = ClipboardQuickAction.CANCEL.labelAr,
                        color = if (isCancelSelected) Color.White else palette.keyTextColor,
                        fontSize = 11.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Cut button positioned directly above "نسخ" (Copy) and beside "إلغاء" (Cancel)
            Box(
                modifier = Modifier
                    .size(
                        width = ClipboardQuickPopupMetrics.chipWidthDp,
                        height = ClipboardQuickPopupMetrics.cancelChipHeightDp
                    )
                    .graphicsLayer {
                        scaleX = cutScale
                        scaleY = cutScale
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isCutSelected) palette.accentColor else palette.normalKeyColor)
                    .border(
                        width = if (isCutSelected) 1.4.dp else 0.7.dp,
                        color = if (isCutSelected) palette.accentColor else palette.keyBorderColor,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelectAction(ClipboardQuickAction.CUT) }
                    .testTag(ClipboardQuickAction.CUT.testTag),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = ClipboardQuickAction.CUT.icon(),
                        contentDescription = ClipboardQuickAction.CUT.labelAr,
                        tint = if (isCutSelected) Color.White else palette.keyTextColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = ClipboardQuickAction.CUT.labelAr,
                        color = if (isCutSelected) Color.White else palette.keyTextColor,
                        fontSize = 11.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Main horizontal row: Paste (Left) | Select All (Middle) | Copy (Right)
        Row(
            horizontalArrangement = Arrangement.spacedBy(ClipboardQuickPopupMetrics.chipGapDp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            mainActions.forEachIndexed { idx, action ->
                val isSelected = action == selectedAction
                val chipScale by animateFloatAsState(
                    targetValue = if (isSelected) 1.07f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "clipboard_quick_chip_scale_$idx"
                )
                val contentColor = if (isSelected) Color.White else palette.keyTextColor

                Box(
                    modifier = Modifier
                        .size(
                            width = ClipboardQuickPopupMetrics.chipWidthDp,
                            height = ClipboardQuickPopupMetrics.chipHeightDp
                        )
                        .graphicsLayer {
                            scaleX = chipScale
                            scaleY = chipScale
                        }
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isSelected) palette.accentColor else palette.normalKeyColor)
                        .border(
                            width = if (isSelected) 1.4.dp else 0.6.dp,
                            color = if (isSelected) palette.accentColor else palette.keyBorderColor,
                            shape = RoundedCornerShape(11.dp)
                        )
                        .clickable { onSelectAction(action) }
                        .testTag(action.testTag),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = action.icon(),
                            contentDescription = action.labelAr,
                            tint = contentColor,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = action.labelAr,
                            color = contentColor,
                            fontSize = 11.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
