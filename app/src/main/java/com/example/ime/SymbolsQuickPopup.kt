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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CairoFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating 3-button quick menu shown when long-pressing the `؟123` (`key_symbols`) key:
 * 1. Cancel (`X` / إلغاء)
 * 2. Keyboard Picker (اختيار الكيبورد)
 * 3. Keyboard Settings (إعدادات الكيبورد)
 *
 * Supports both hold-slide-release and tap-to-choose interaction.
 */
enum class SymbolsQuickAction(
    val testTag: String
) {
    CANCEL("symbols_quick_cancel"),
    KEYBOARD_PICKER("symbols_quick_keyboard_picker"),
    SETTINGS("symbols_quick_settings");

    fun labelAr(): String = when (this) {
        CANCEL -> "إلغاء"
        KEYBOARD_PICKER -> "اختيار الكيبورد"
        SETTINGS -> "إعدادات الكيبورد"
    }

    fun icon(): ImageVector = when (this) {
        CANCEL -> Icons.Default.Close
        KEYBOARD_PICKER -> AppIcons.Keyboard
        SETTINGS -> Icons.Default.Settings
    }
}

object SymbolsQuickPopupMetrics {
    val chipWidthDp = 82.dp
    val chipHeightDp = 56.dp
    val chipGapDp = 6.dp
    val horizPadDp = 6.dp
    val vertPadDp = 6.dp
    val anchorGapDp = 8.dp

    val orderedActions: List<SymbolsQuickAction> = listOf(
        SymbolsQuickAction.CANCEL,
        SymbolsQuickAction.KEYBOARD_PICKER,
        SymbolsQuickAction.SETTINGS
    )

    fun estimatedWidthPx(density: Float, count: Int = orderedActions.size): Int {
        val totalDp = horizPadDp.value * 2f +
            chipWidthDp.value * count +
            chipGapDp.value * (count - 1).coerceAtLeast(0)
        return (totalDp * density).roundToInt()
    }

    fun estimatedHeightPx(density: Float): Int {
        val totalDp = chipHeightDp.value + vertPadDp.value * 2f
        return (totalDp * density).roundToInt()
    }

    fun computePopupX(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        density: Float,
        count: Int = orderedActions.size
    ): Int {
        val popupW = estimatedWidthPx(density, count)
        val marginPx = (6f * density).roundToInt()
        val anchorLeft = anchorBounds?.left ?: marginPx.toFloat()
        val rawX = anchorLeft.roundToInt()
        return if (containerWidthPx > popupW + marginPx * 2) {
            rawX.coerceIn(marginPx, containerWidthPx - popupW - marginPx)
        } else {
            ((containerWidthPx - popupW) / 2).coerceAtLeast(2)
        }
    }

    /**
     * Resolves the hovered button index in [orderedActions] (0 = Cancel X, 1 = Keyboard Picker,
     * 2 = Keyboard Settings) based on finger slide displacement.
     */
    fun resolveSelectedIndex(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        totalDxPx: Float,
        density: Float,
        count: Int = orderedActions.size,
        totalDyPx: Float = 0f
    ): Int {
        val safeDensity = density.coerceAtLeast(0.5f)
        if (count <= 1) return 0
        val pitchPx = (chipWidthDp.value + chipGapDp.value) * safeDensity
        if (anchorBounds == null || containerWidthPx <= 0) {
            val step = (totalDxPx / pitchPx).roundToInt()
            return step.coerceIn(0, count - 1)
        }
        val popupX = computePopupX(anchorBounds, containerWidthPx, safeDensity, count).toFloat()
        val padPx = horizPadDp.value * safeDensity
        val chipWPx = chipWidthDp.value * safeDensity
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

@Composable
fun SymbolsQuickActionsPopup(
    anchorBounds: Rect?,
    containerWidthPx: Int,
    containerHeightPx: Int,
    selectedIndex: Int,
    palette: KeyboardThemePalette,
    onSelectAction: (SymbolsQuickAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val densityVal = density.density
    val actions = SymbolsQuickPopupMetrics.orderedActions

    val popupX = SymbolsQuickPopupMetrics.computePopupX(
        anchorBounds = anchorBounds,
        containerWidthPx = containerWidthPx,
        density = densityVal,
        count = actions.size
    )
    val popupH = SymbolsQuickPopupMetrics.estimatedHeightPx(densityVal)
    val gapPx = with(density) { SymbolsQuickPopupMetrics.anchorGapDp.roundToPx() }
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
            .shadow(elevation = 10.dp, shape = RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(palette.panelSurfaceColor)
            .border(1.4.dp, palette.accentColor.copy(alpha = 0.88f), RoundedCornerShape(16.dp))
            .padding(
                horizontal = SymbolsQuickPopupMetrics.horizPadDp,
                vertical = SymbolsQuickPopupMetrics.vertPadDp
            )
            .testTag("symbols_quick_actions_popup"),
        horizontalArrangement = Arrangement.spacedBy(SymbolsQuickPopupMetrics.chipGapDp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEachIndexed { idx, action ->
            val isSelected = idx == selectedIndex
            val isCancel = action == SymbolsQuickAction.CANCEL
            val chipScale by animateFloatAsState(
                targetValue = if (isSelected) 1.07f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessHigh
                ),
                label = "symbols_quick_chip_scale_$idx"
            )
            val cancelRed = Color(0xFFEF4444)
            val bgColor = when {
                isSelected && isCancel -> Color(0xFFDC2626)
                isSelected -> palette.accentColor
                isCancel -> cancelRed.copy(alpha = 0.14f)
                else -> palette.normalKeyColor
            }
            val borderColor = when {
                isSelected && isCancel -> Color(0xFFFCA5A5)
                isSelected -> palette.accentColor
                isCancel -> cancelRed.copy(alpha = 0.65f)
                else -> palette.keyBorderColor
            }
            val contentColor = when {
                isSelected -> Color.White
                isCancel -> cancelRed
                else -> palette.keyTextColor
            }
            val label = action.labelAr()

            Box(
                modifier = Modifier
                    .size(
                        width = SymbolsQuickPopupMetrics.chipWidthDp,
                        height = SymbolsQuickPopupMetrics.chipHeightDp
                    )
                    .graphicsLayer {
                        scaleX = chipScale
                        scaleY = chipScale
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor)
                    .border(
                        width = if (isSelected) 1.4.dp else 0.8.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelectAction(action) }
                    .testTag(action.testTag),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 3.dp)
                ) {
                    Icon(
                        imageVector = action.icon(),
                        contentDescription = label,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = label,
                        color = contentColor,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
