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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CairoFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating press-hold-slide-release quick actions shown when long-pressing the `؟123` (`key_symbols`) key,
 * with a dedicated Cancel (`إلغاء`) button directly ABOVE the action row.
 */
enum class SymbolsQuickAction(
    val testTag: String
) {
    KEYBOARD_PICKER("symbols_quick_keyboard_picker"),
    SETTINGS("symbols_quick_settings"),
    TOGGLE_TOOLBAR("symbols_quick_toggle_toolbar"),
    TOGGLE_NUMBERS("symbols_quick_toggle_numbers"),
    TOGGLE_ALL("symbols_quick_toggle_all");

    fun labelAr(showTopBar: Boolean, showNumberRow: Boolean): String = when (this) {
        KEYBOARD_PICKER -> "الكيبورد"
        SETTINGS -> "الإعدادات"
        TOGGLE_TOOLBAR -> if (showTopBar) "إخفاء الشريط" else "إظهار الشريط"
        TOGGLE_NUMBERS -> if (showNumberRow) "إخفاء الأرقام" else "إظهار الأرقام"
        TOGGLE_ALL -> if (showTopBar || showNumberRow) "إخفاء الكل" else "إظهار الكل"
    }

    fun icon(): ImageVector = when (this) {
        KEYBOARD_PICKER -> AppIcons.Keyboard
        SETTINGS -> Icons.Default.Settings
        TOGGLE_TOOLBAR -> AppIcons.GridView
        TOGGLE_NUMBERS -> AppIcons.Calculate
        TOGGLE_ALL -> Icons.Default.Close
    }
}

object SymbolsQuickPopupMetrics {
    val chipWidthDp = 62.dp
    val chipHeightDp = 54.dp
    val chipGapDp = 4.dp
    val horizPadDp = 5.dp
    val vertPadDp = 6.dp
    val anchorGapDp = 6.dp
    val cancelPillHeightDp = 32.dp
    val cancelGapDp = 6.dp
    val cancelUpwardThresholdDp = 44.dp

    val orderedActions: List<SymbolsQuickAction> = SymbolsQuickAction.entries

    fun estimatedWidthPx(density: Float, count: Int = orderedActions.size): Int {
        val totalDp = horizPadDp.value * 2f +
            chipWidthDp.value * count +
            chipGapDp.value * (count - 1).coerceAtLeast(0)
        return (totalDp * density).roundToInt()
    }

    fun estimatedHeightPx(density: Float): Int {
        val totalDp = cancelPillHeightDp.value + cancelGapDp.value + chipHeightDp.value + vertPadDp.value * 2f
        return (totalDp * density).roundToInt()
    }

    fun computePopupX(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        density: Float,
        count: Int = orderedActions.size
    ): Int {
        val popupW = estimatedWidthPx(density, count)
        val marginPx = (4f * density).roundToInt()
        val anchorLeft = anchorBounds?.left ?: marginPx.toFloat()
        val rawX = anchorLeft.roundToInt()
        return if (containerWidthPx > popupW + marginPx * 2) {
            rawX.coerceIn(marginPx, containerWidthPx - popupW - marginPx)
        } else {
            ((containerWidthPx - popupW) / 2).coerceAtLeast(2)
        }
    }

    /**
     * Returns `-1` when the finger slides upward onto the Cancel button above the actions row,
     * otherwise returns the index in [orderedActions].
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
        if (totalDyPx <= -(cancelUpwardThresholdDp.value * safeDensity)) {
            return -1
        }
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
    showTopBar: Boolean,
    showNumberRow: Boolean,
    palette: KeyboardThemePalette,
    onSelectAction: (SymbolsQuickAction) -> Unit,
    onCancel: () -> Unit = {},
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

    val isCancelSelected = selectedIndex == -1
    val cancelScale by animateFloatAsState(
        targetValue = if (isCancelSelected) 1.08f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "symbols_quick_cancel_scale"
    )

    Column(
        modifier = modifier
            .zIndex(40f)
            .offset { IntOffset(popupX, popupY) }
            .testTag("symbols_quick_actions_popup"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SymbolsQuickPopupMetrics.cancelGapDp)
    ) {
        // Dedicated Cancel button directly ABOVE the quick action buttons
        Row(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = cancelScale
                    scaleY = cancelScale
                }
                .shadow(elevation = 6.dp, shape = RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(if (isCancelSelected) Color(0xFFDC2626) else palette.panelSurfaceColor)
                .border(
                    width = if (isCancelSelected) 1.5.dp else 1.1.dp,
                    color = if (isCancelSelected) Color(0xFFFCA5A5) else Color(0xFFEF4444).copy(alpha = 0.85f),
                    shape = RoundedCornerShape(14.dp)
                )
                .clickable(onClick = onCancel)
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .testTag("symbols_quick_cancel"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "إلغاء",
                tint = if (isCancelSelected) Color.White else Color(0xFFEF4444),
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "إلغاء",
                color = if (isCancelSelected) Color.White else Color(0xFFEF4444),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = CairoFontFamily,
                maxLines = 1
            )
        }

        Row(
            modifier = Modifier
                .shadow(elevation = 8.dp, shape = RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(palette.panelSurfaceColor)
                .border(1.4.dp, palette.accentColor.copy(alpha = 0.88f), RoundedCornerShape(16.dp))
                .padding(
                    horizontal = SymbolsQuickPopupMetrics.horizPadDp,
                    vertical = SymbolsQuickPopupMetrics.vertPadDp
                ),
            horizontalArrangement = Arrangement.spacedBy(SymbolsQuickPopupMetrics.chipGapDp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            actions.forEachIndexed { idx, action ->
                val isSelected = idx == selectedIndex
                val chipScale by animateFloatAsState(
                    targetValue = if (isSelected) 1.08f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessHigh
                    ),
                    label = "symbols_quick_chip_scale_$idx"
                )
                val isHiddenState = when (action) {
                    SymbolsQuickAction.TOGGLE_TOOLBAR -> !showTopBar
                    SymbolsQuickAction.TOGGLE_NUMBERS -> !showNumberRow
                    SymbolsQuickAction.TOGGLE_ALL -> !showTopBar && !showNumberRow
                    else -> false
                }
                val contentColor = when {
                    isSelected -> Color.White
                    isHiddenState -> palette.accentColor
                    else -> palette.keyTextColor
                }
                val label = action.labelAr(showTopBar = showTopBar, showNumberRow = showNumberRow)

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
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            when {
                                isSelected -> palette.accentColor
                                isHiddenState -> palette.accentColor.copy(alpha = 0.16f)
                                else -> palette.normalKeyColor
                            }
                        )
                        .border(
                            width = if (isSelected) 1.4.dp else 0.6.dp,
                            color = if (isSelected || isHiddenState) palette.accentColor else palette.keyBorderColor,
                            shape = RoundedCornerShape(11.dp)
                        )
                        .clickable { onSelectAction(action) }
                        .testTag(action.testTag),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 2.dp)
                    ) {
                        Icon(
                            imageVector = action.icon(),
                            contentDescription = label,
                            tint = contentColor,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = label,
                            color = contentColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
