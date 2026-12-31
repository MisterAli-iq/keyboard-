package com.example.ime

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Semicircular quick actions shown above the `Ai` button on a normal long-press
 * (when not in a post-proofread state):
 * - Settings (`الإعدادات`): opens keyboard settings.
 * - Symbols (`الرموز`): switches the letters area IN-PLACE to the comprehensive symbols grid.
 */
enum class AiArcQuickAction(
    val testTag: String,
    val labelAr: String,
    val contentDescriptionAr: String
) {
    SETTINGS(
        testTag = "ai_arc_settings",
        labelAr = "الإعدادات",
        contentDescriptionAr = "فتح الإعدادات"
    ),
    SYMBOLS(
        testTag = "ai_arc_symbols",
        labelAr = "الرموز",
        contentDescriptionAr = "إظهار جميع الرموز مكان الأحرف"
    );

    fun icon(): ImageVector = when (this) {
        SETTINGS -> Icons.Default.Settings
        SYMBOLS -> AppIcons.Calculate
    }
}

object AiArcQuickPopupMetrics {
    val containerWidthDp = 184.dp
    val containerHeightDp = 104.dp
    val nodeWidthDp = 68.dp
    val nodeHeightDp = 54.dp
    val arcRadiusDp = 66.dp
    val anchorGapDp = 4.dp
    val slideActivateDistDp = 16.dp

    // Ordered left -> right in physical LTR screen coordinates
    val orderedActions: List<AiArcQuickAction> = listOf(
        AiArcQuickAction.SETTINGS,
        AiArcQuickAction.SYMBOLS
    )

    // Upper semicircle angles (degrees, standard math where 90 = straight up, 180 = left, 0 = right)
    private val anglesDeg: Map<AiArcQuickAction, Double> = mapOf(
        AiArcQuickAction.SETTINGS to 128.0,
        AiArcQuickAction.SYMBOLS to 52.0
    )

    fun containerWidthPx(density: Float): Int = (containerWidthDp.value * density).roundToInt()
    fun containerHeightPx(density: Float): Int = (containerHeightDp.value * density).roundToInt()

    fun computePopupOrigin(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        containerHeightPx: Int,
        density: Float
    ): IntOffset {
        val safeDensity = density.coerceAtLeast(0.5f)
        val popupW = containerWidthPx(safeDensity)
        val popupH = containerHeightPx(safeDensity)
        val marginPx = (6f * safeDensity).roundToInt()
        val gapPx = (anchorGapDp.value * safeDensity).roundToInt()

        val anchorCenterX = anchorBounds?.center?.x ?: (containerWidthPx / 2f)
        val rawX = (anchorCenterX - popupW / 2f).roundToInt()
        val clampedX = if (containerWidthPx > popupW + marginPx * 2) {
            rawX.coerceIn(marginPx, containerWidthPx - popupW - marginPx)
        } else {
            ((containerWidthPx - popupW) / 2).coerceAtLeast(0)
        }

        val anchorTop = anchorBounds?.top ?: (containerHeightPx - popupH).toFloat()
        val rawY = (anchorTop - popupH + (12f * safeDensity) - gapPx).roundToInt()
        val maxY = (containerHeightPx - popupH - marginPx).coerceAtLeast(marginPx)
        val clampedY = if (containerHeightPx > popupH + marginPx * 2) {
            rawY.coerceIn(marginPx, maxY)
        } else {
            rawY.coerceAtLeast(marginPx)
        }
        return IntOffset(clampedX, clampedY)
    }

    fun nodeCenterInContainerPx(action: AiArcQuickAction, density: Float): Offset {
        val safeDensity = density.coerceAtLeast(0.5f)
        val popupW = containerWidthDp.value * safeDensity
        val popupH = containerHeightDp.value * safeDensity
        val radius = arcRadiusDp.value * safeDensity
        val pivotX = popupW / 2f
        val pivotY = popupH - (10f * safeDensity)
        val rad = Math.toRadians(anglesDeg[action] ?: 90.0)
        val cx = pivotX + (cos(rad) * radius).toFloat()
        val cy = pivotY - (sin(rad) * radius).toFloat()
        val halfW = (nodeWidthDp.value * safeDensity) / 2f
        val halfH = (nodeHeightDp.value * safeDensity) / 2f
        return Offset(
            x = cx.coerceIn(halfW + 2f * safeDensity, popupW - halfW - 2f * safeDensity),
            y = cy.coerceIn(halfH + 2f * safeDensity, popupH - halfH - 2f * safeDensity)
        )
    }

    fun resolveHoveredAction(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        containerHeightPx: Int,
        totalDxPx: Float,
        totalDyPx: Float,
        density: Float
    ): AiArcQuickAction? {
        val safeDensity = density.coerceAtLeast(0.5f)
        val dist = hypot(totalDxPx, totalDyPx)
        if (dist < slideActivateDistDp.value * safeDensity) {
            return null
        }

        if (anchorBounds == null || containerWidthPx <= 0 || containerHeightPx <= 0) {
            return if (totalDxPx < 0f) AiArcQuickAction.SETTINGS else AiArcQuickAction.SYMBOLS
        }

        val origin = computePopupOrigin(anchorBounds, containerWidthPx, containerHeightPx, safeDensity)
        val fingerX = anchorBounds.center.x + totalDxPx
        val fingerY = anchorBounds.center.y + totalDyPx

        var bestAction: AiArcQuickAction = AiArcQuickAction.SETTINGS
        var bestDist = Float.MAX_VALUE
        for (action in orderedActions) {
            val localCenter = nodeCenterInContainerPx(action, safeDensity)
            val nodeX = origin.x + localCenter.x
            val nodeY = origin.y + localCenter.y
            val d = hypot(fingerX - nodeX, fingerY - nodeY)
            if (d < bestDist) {
                bestDist = d
                bestAction = action
            }
        }
        return bestAction
    }
}

@Composable
fun AiArcQuickPopup(
    anchorBounds: Rect?,
    containerWidthPx: Int,
    containerHeightPx: Int,
    hoveredAction: AiArcQuickAction?,
    isSymbolsActive: Boolean = false,
    palette: KeyboardThemePalette,
    onSelectAction: (AiArcQuickAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val densityVal = density.density
    val origin = AiArcQuickPopupMetrics.computePopupOrigin(
        anchorBounds = anchorBounds,
        containerWidthPx = containerWidthPx,
        containerHeightPx = containerHeightPx,
        density = densityVal
    )
    val nodeWPx = with(density) { AiArcQuickPopupMetrics.nodeWidthDp.toPx() }
    val nodeHPx = with(density) { AiArcQuickPopupMetrics.nodeHeightDp.toPx() }

    Box(
        modifier = modifier
            .zIndex(44f)
            .testTag("ai_arc_quick_backdrop")
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        Box(
            modifier = Modifier
                .offset { origin }
                .size(
                    width = AiArcQuickPopupMetrics.containerWidthDp,
                    height = AiArcQuickPopupMetrics.containerHeightDp
                )
                .testTag("ai_arc_quick_popup")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pivotX = size.width / 2f
                val pivotY = size.height - 10.dp.toPx()
                val radius = AiArcQuickPopupMetrics.arcRadiusDp.toPx()
                val arcRectTopLeft = Offset(pivotX - radius, pivotY - radius)
                val arcRectSize = Size(radius * 2f, radius * 2f)

                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to palette.accentColor.copy(alpha = 0.20f),
                        0.5f to palette.accentColor.copy(alpha = 0.20f),
                        0.75f to palette.accentColor.copy(alpha = 0.44f),
                        1.0f to palette.accentColor.copy(alpha = 0.20f),
                        center = Offset(pivotX, pivotY)
                    ),
                    startAngle = 212f,
                    sweepAngle = 116f,
                    useCenter = false,
                    topLeft = arcRectTopLeft,
                    size = arcRectSize,
                    style = Stroke(width = 34.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = palette.accentColor.copy(alpha = 0.72f),
                    startAngle = 212f,
                    sweepAngle = 116f,
                    useCenter = false,
                    topLeft = arcRectTopLeft,
                    size = arcRectSize,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            AiArcQuickPopupMetrics.orderedActions.forEach { action ->
                val center = AiArcQuickPopupMetrics.nodeCenterInContainerPx(action, densityVal)
                val isHovered = hoveredAction == action
                val isActiveHighlight = action == AiArcQuickAction.SYMBOLS && isSymbolsActive
                val scale by animateFloatAsState(
                    targetValue = if (isHovered) 1.14f else 1.0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessHigh
                    ),
                    label = "ai_arc_scale_${action.name}"
                )

                val bgColor = when {
                    isHovered -> palette.accentColor
                    isActiveHighlight -> palette.accentColor.copy(alpha = 0.24f)
                    else -> palette.panelSurfaceColor
                }
                val borderColor = when {
                    isHovered -> Color.White.copy(alpha = 0.92f)
                    isActiveHighlight -> palette.accentColor
                    else -> palette.accentColor.copy(alpha = 0.68f)
                }
                val contentTint = when {
                    isHovered -> Color.White
                    isActiveHighlight -> palette.accentColor
                    else -> palette.keyTextColor
                }

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (center.x - nodeWPx / 2f).roundToInt(),
                                y = (center.y - nodeHPx / 2f).roundToInt()
                            )
                        }
                        .size(
                            width = AiArcQuickPopupMetrics.nodeWidthDp,
                            height = AiArcQuickPopupMetrics.nodeHeightDp
                        )
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .shadow(elevation = if (isHovered) 10.dp else 6.dp, shape = RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(bgColor)
                        .border(
                            width = if (isHovered) 1.6.dp else 1.1.dp,
                            color = borderColor,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelectAction(action) }
                        .testTag(action.testTag),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 3.dp)
                    ) {
                        if (action == AiArcQuickAction.SYMBOLS) {
                            Text(
                                text = "÷π$",
                                color = if (isHovered) Color.White else palette.accentColor,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        } else {
                            Icon(
                                imageVector = action.icon(),
                                contentDescription = action.contentDescriptionAr,
                                tint = contentTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = action.labelAr,
                            color = contentTint,
                            fontSize = 9.5.sp,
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
