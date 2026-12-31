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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.preferences.SwipeDeleteMode
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CairoFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Layout & hit-testing metrics for the floating Swipe-Delete Mode popup shown on long-press of `ظ`.
 *
 * Ordered left-to-right in the LTR keyboard container so Arabic readers scan right-to-left:
 * 1st (Right, index 1): `حذف كلمات` (WORDS) | 2nd (Left, index 0): `حذف أحرف` (CHARACTERS)
 */
object SwipeDeleteModePopupMetrics {
    val orderedModes: List<SwipeDeleteMode> = listOf(
        SwipeDeleteMode.CHARACTERS,
        SwipeDeleteMode.WORDS
    )

    val chipWidthDp = 88.dp
    val chipHeightDp = 50.dp
    val chipGapDp = 6.dp
    val horizPadDp = 6.dp
    val vertPadDp = 6.dp
    val anchorGapDp = 6.dp

    fun estimatedWidthPx(density: Float): Int {
        val count = orderedModes.size
        val totalDp = horizPadDp.value * 2f +
            chipWidthDp.value * count +
            chipGapDp.value * (count - 1)
        return (totalDp * density).roundToInt()
    }

    fun estimatedHeightPx(density: Float): Int {
        val totalDp = chipHeightDp.value + vertPadDp.value * 2f
        return (totalDp * density).roundToInt()
    }

    fun computePopupX(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        density: Float
    ): Int {
        val popupW = estimatedWidthPx(density)
        val marginPx = (6f * density).roundToInt()
        val anchorCenterX = anchorBounds?.center?.x ?: (containerWidthPx / 2f)
        val rawX = (anchorCenterX - popupW / 2f).roundToInt()
        return if (containerWidthPx > popupW + marginPx * 2) {
            rawX.coerceIn(marginPx, containerWidthPx - popupW - marginPx)
        } else {
            ((containerWidthPx - popupW) / 2).coerceAtLeast(2)
        }
    }

    fun resolveSelectedIndex(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        totalDxPx: Float,
        density: Float,
        currentMode: SwipeDeleteMode = SwipeDeleteMode.WORDS
    ): Int {
        val safeDensity = density.coerceAtLeast(0.5f)
        val count = orderedModes.size
        if (abs(totalDxPx) <= 10f * safeDensity) {
            return orderedModes.indexOf(currentMode).coerceIn(0, count - 1)
        }
        if (anchorBounds == null || containerWidthPx <= 0) {
            return if (totalDxPx < 0f) 0 else 1
        }
        val popupX = computePopupX(anchorBounds, containerWidthPx, safeDensity).toFloat()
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
}

/**
 * Floating press-hold-slide-release popup triggered by long-pressing the Arabic `ظ` key,
 * allowing instant switching between Word-by-Word (`حذف كلمات`) and Character-by-Character (`حذف أحرف`)
 * swipe deletion & restoration.
 */
@Composable
fun SwipeDeleteModeQuickPopup(
    anchorBounds: Rect?,
    containerWidthPx: Int,
    containerHeightPx: Int,
    selectedIndex: Int,
    savedMode: SwipeDeleteMode,
    palette: KeyboardThemePalette,
    onSelectMode: (SwipeDeleteMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val densityVal = density.density
    val modes = SwipeDeleteModePopupMetrics.orderedModes

    val popupX = SwipeDeleteModePopupMetrics.computePopupX(
        anchorBounds = anchorBounds,
        containerWidthPx = containerWidthPx,
        density = densityVal
    )
    val popupH = SwipeDeleteModePopupMetrics.estimatedHeightPx(densityVal)
    val gapPx = with(density) { SwipeDeleteModePopupMetrics.anchorGapDp.roundToPx() }
    val minY = with(density) { 4.dp.roundToPx() }
    val maxY = (containerHeightPx - popupH - minY).coerceAtLeast(minY)
    val rawY = ((anchorBounds?.top ?: (containerHeightPx - popupH).toFloat()) - popupH - gapPx).roundToInt()
    val popupY = if (containerHeightPx > popupH + minY * 2) {
        rawY.coerceIn(minY, maxY)
    } else {
        rawY.coerceAtLeast(minY)
    }

    Row(
        modifier = modifier
            .zIndex(40f)
            .offset { IntOffset(popupX, popupY) }
            .shadow(elevation = 8.dp, shape = RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(palette.panelSurfaceColor)
            .border(1.4.dp, palette.accentColor.copy(alpha = 0.88f), RoundedCornerShape(16.dp))
            .padding(
                horizontal = SwipeDeleteModePopupMetrics.horizPadDp,
                vertical = SwipeDeleteModePopupMetrics.vertPadDp
            )
            .testTag("swipe_delete_mode_popup"),
        horizontalArrangement = Arrangement.spacedBy(SwipeDeleteModePopupMetrics.chipGapDp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        modes.forEachIndexed { idx, mode ->
            val isHighlighted = idx == selectedIndex
            val isCurrentSaved = mode == savedMode
            val chipScale by animateFloatAsState(
                targetValue = if (isHighlighted) 1.07f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "swipe_delete_mode_scale_$idx"
            )
            val contentColor = if (isHighlighted) Color.White else palette.keyTextColor

            Box(
                modifier = Modifier
                    .size(
                        width = SwipeDeleteModePopupMetrics.chipWidthDp,
                        height = SwipeDeleteModePopupMetrics.chipHeightDp
                    )
                    .graphicsLayer {
                        scaleX = chipScale
                        scaleY = chipScale
                    }
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isHighlighted) palette.accentColor else palette.normalKeyColor)
                    .border(
                        width = if (isHighlighted || isCurrentSaved) 1.4.dp else 0.6.dp,
                        color = if (isHighlighted || isCurrentSaved) palette.accentColor else palette.keyBorderColor,
                        shape = RoundedCornerShape(11.dp)
                    )
                    .clickable { onSelectMode(mode) }
                    .testTag("swipe_delete_mode_option_${mode.code}"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = if (mode == SwipeDeleteMode.WORDS) AppIcons.SwapHoriz else AppIcons.AutoFixHigh,
                        contentDescription = mode.labelAr,
                        tint = contentColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = if (isCurrentSaved) "✓ ${mode.labelAr}" else mode.labelAr,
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
