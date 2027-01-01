package com.example.ime

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.preferences.ToolbarToolId
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CairoFontFamily
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Scrollable left-side vertical semicircular tools menu (`)` shape) shown on long-press
 * of the `MR` orb button:
 * - Anchored on the LEFT side of the keyboard.
 * - Starts at the top-left `MR` button (`-84°`), curves rightward to its middle apex
 *   at Arabic letter `ا` (`0°`), and finishes at the bottom-left `?123` button (`+84°`).
 * - Supports smooth vertical/curved scrolling to browse all keyboard tools directly on the arc
 *   with no separate "Show All" grid button.
 * - Includes a circular `X` Cancel button centered inside the hollow of the semicircle.
 */
@Immutable
sealed interface MrArcNode {
    val testTag: String
    val shortLabelAr: String
    val contentDescriptionAr: String

    data class Tool(val tool: ToolbarToolId) : MrArcNode {
        override val testTag: String = "mr_arc_tool_${tool.code}"
        override val shortLabelAr: String = when (tool) {
            ToolbarToolId.HANDWRITING -> "الكتابة"
            ToolbarToolId.TRANSLATE -> "الترجمة"
            ToolbarToolId.THEMES -> "الثيمات"
            ToolbarToolId.CALCULATOR -> "الحاسبة"
            ToolbarToolId.VOICE -> "الصوت"
            ToolbarToolId.INCOGNITO -> "الخصوصية"
            ToolbarToolId.FANCY_FONT -> "الزخرفة"
            ToolbarToolId.DATE_TIME -> "التاريخ"
            ToolbarToolId.CLIPBOARD -> "الحافظة"
            ToolbarToolId.ONE_HANDED -> "يد واحدة"
            ToolbarToolId.MR_NOTIFICATION -> "التحكم"
            else -> tool.labelAr
        }
        override val contentDescriptionAr: String = tool.labelAr
    }

    data object CustomizeMrRow : MrArcNode {
        override val testTag: String = "mr_arc_tool_customize_mr_row"
        override val shortLabelAr: String = "شريط MR"
        override val contentDescriptionAr: String = "تخصيص عرض شريط الأرقام لزر MR"
    }

    data object Cancel : MrArcNode {
        override val testTag: String = "mr_arc_close_btn"
        override val shortLabelAr: String = "إلغاء"
        override val contentDescriptionAr: String = "إلغاء وإغلاق الأدوات"
    }
}

@Immutable
data class MrArcGeometry(
    val pivot: Offset,
    val radiusX: Float,
    val radiusY: Float,
    val closeCenter: Offset,
    val startAngleDeg: Float = -84f,
    val endAngleDeg: Float = 84f
)

object MrArcToolsMetrics {
    val nodeWidthDp = 48.dp
    val nodeHeightDp = 48.dp
    val closeButtonSizeDp = 48.dp
    val slideActivateDistDp = 18.dp
    val scrollPixelsPerSlotDp = 44.dp

    /** Number of tools cleanly distributed across the visible `-84° .. +84°` semicircle. */
    const val VISIBLE_SLOTS = 7
    const val START_ANGLE_DEG = -84f
    const val END_ANGLE_DEG = 84f
    const val STEP_ANGLE_DEG = (END_ANGLE_DEG - START_ANGLE_DEG) / (VISIBLE_SLOTS - 1).toFloat()
    const val FADE_MARGIN_DEG = 22f

    /**
     * Builds the ordered list of all keyboard tools for the scrollable semicircular arc
     * (excluding Format & Resize which live in the Row 0 Format strip), plus the
     * simplified MR number-row customization tool (`شريط MR`), with no "Show All" item.
     */
    fun buildArcNodes(toolbarOrder: List<ToolbarToolId>): List<MrArcNode> {
        val base = toolbarOrder.distinct()
        val missing = ToolbarToolId.entries.filter { it !in base }
        val eligible = (base + missing).filter {
            it != ToolbarToolId.RESIZE && it != ToolbarToolId.FORMAT && it != ToolbarToolId.ONE_HANDED
        }
        return eligible.map { MrArcNode.Tool(it) } + MrArcNode.CustomizeMrRow
    }

    fun maxScrollIndex(totalCount: Int): Float =
        (totalCount - VISIBLE_SLOTS).coerceAtLeast(0).toFloat()

    fun angleForNodeDeg(
        index: Int,
        scrollIndex: Float,
        geometry: MrArcGeometry
    ): Float = geometry.startAngleDeg + (index - scrollIndex) * STEP_ANGLE_DEG

    /**
     * Computes visibility alpha in `[0f, 1f]` for a node at [angleDeg].
     * Nodes inside `[startAngleDeg, endAngleDeg]` are fully opaque (`1f`),
     * fading smoothly to `0f` across [FADE_MARGIN_DEG] past either end of the semicircle.
     */
    fun visibilityAlphaForAngle(
        angleDeg: Float,
        geometry: MrArcGeometry
    ): Float {
        if (angleDeg in geometry.startAngleDeg..geometry.endAngleDeg) return 1f
        val overshoot = if (angleDeg < geometry.startAngleDeg) {
            geometry.startAngleDeg - angleDeg
        } else {
            angleDeg - geometry.endAngleDeg
        }
        return (1f - overshoot / FADE_MARGIN_DEG).coerceIn(0f, 1f)
    }

    /**
     * Computes the left-side vertical semicircle geometry inside the keyboard overlay:
     * - Top start (`-84°`): aligned with the top-left `MR` button.
     * - Middle apex (`0°`): bulges rightward to ~50% width & 50% height (Arabic letter `ا`).
     * - Bottom end (`+84°`): curves back to bottom-left `?123` (`key_symbols`).
     * - Interior Cancel `X`: centered inside the hollow on the left side between `MR` and `?123`.
     */
    fun computeGeometry(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        containerHeightPx: Int,
        density: Float
    ): MrArcGeometry {
        val safeDensity = density.coerceAtLeast(0.5f)
        val w = if (containerWidthPx > 0) containerWidthPx.toFloat() else 360f * safeDensity
        val h = if (containerHeightPx > 0) containerHeightPx.toFloat() else 260f * safeDensity
        val halfW = (nodeWidthDp.value * safeDensity) / 2f
        val halfH = (nodeHeightDp.value * safeDensity) / 2f
        val margin = 4f * safeDensity

        val startY = (anchorBounds?.center?.y ?: (26f * safeDensity))
            .coerceIn(halfH + margin, (h * 0.24f).coerceAtLeast(halfH + margin))
        val pivotX = (anchorBounds?.center?.x ?: (26f * safeDensity))
            .coerceIn(halfW + margin, (w * 0.16f).coerceAtLeast(halfW + margin))
        val endY = (h - halfH - margin).coerceAtLeast(startY + 110f * safeDensity)

        val pivotY = (startY + endY) / 2f
        val radiusY = ((endY - startY) / 2f).coerceAtLeast(55f * safeDensity)

        // Curve middle apex (0°) directly to horizontal center of keyboard (Arabic letter ا)
        val targetApexX = w * 0.50f
        val maxSafeRadiusX = (w - pivotX - halfW - margin).coerceAtLeast(radiusY * 0.85f)
        val maxProportionalRadiusX = (radiusY * 1.95f).coerceAtMost(maxSafeRadiusX)
        val minRadiusX = (radiusY * 0.85f).coerceAtMost(maxProportionalRadiusX)
        val radiusX = (targetApexX - pivotX).coerceIn(minRadiusX, maxProportionalRadiusX)

        val closeHalf = (closeButtonSizeDp.value * safeDensity) / 2f
        val nodeW = nodeWidthDp.value * safeDensity
        val minCloseX = closeHalf + 6f * safeDensity
        val maxCloseX = (pivotX + radiusX - nodeW - 6f * safeDensity).coerceAtLeast(minCloseX)
        val closeX = (pivotX + radiusX * 0.26f).coerceIn(minCloseX, maxCloseX)

        return MrArcGeometry(
            pivot = Offset(x = pivotX, y = pivotY),
            radiusX = radiusX,
            radiusY = radiusY,
            closeCenter = Offset(x = closeX, y = pivotY),
            startAngleDeg = START_ANGLE_DEG,
            endAngleDeg = END_ANGLE_DEG
        )
    }

    fun nodeCenterInRootPx(
        angleDeg: Float,
        geometry: MrArcGeometry,
        containerWidthPx: Int,
        containerHeightPx: Int,
        density: Float
    ): Offset {
        val safeDensity = density.coerceAtLeast(0.5f)
        val w = if (containerWidthPx > 0) containerWidthPx.toFloat() else 360f * safeDensity
        val h = if (containerHeightPx > 0) containerHeightPx.toFloat() else 260f * safeDensity
        val halfW = (nodeWidthDp.value * safeDensity) / 2f
        val halfH = (nodeHeightDp.value * safeDensity) / 2f
        val margin = 2f * safeDensity

        val rad = Math.toRadians(angleDeg.toDouble())
        val cx = geometry.pivot.x + (cos(rad) * geometry.radiusX).toFloat()
        val cy = geometry.pivot.y + (sin(rad) * geometry.radiusY).toFloat()
        return Offset(
            x = cx.coerceIn(halfW + margin, (w - halfW - margin).coerceAtLeast(halfW + margin)),
            y = cy.coerceIn(halfH + margin, (h - halfH - margin).coerceAtLeast(halfH + margin))
        )
    }

    fun resolveHoveredNode(
        nodes: List<MrArcNode>,
        anchorBounds: Rect?,
        containerWidthPx: Int,
        containerHeightPx: Int,
        totalDxPx: Float,
        totalDyPx: Float,
        density: Float,
        scrollIndex: Float = 0f
    ): MrArcNode? {
        if (nodes.isEmpty()) return null
        val safeDensity = density.coerceAtLeast(0.5f)
        if (hypot(totalDxPx, totalDyPx) < slideActivateDistDp.value * safeDensity) {
            return null
        }
        val geometry = computeGeometry(anchorBounds, containerWidthPx, containerHeightPx, safeDensity)
        val fingerX = (anchorBounds?.center?.x ?: geometry.pivot.x) + totalDxPx
        val fingerY = (anchorBounds?.center?.y ?: (geometry.pivot.y - geometry.radiusY)) + totalDyPx

        var bestNode: MrArcNode? = null
        var bestDist = Float.MAX_VALUE

        val closeDist = hypot(fingerX - geometry.closeCenter.x, fingerY - geometry.closeCenter.y)
        if (closeDist < bestDist) {
            bestDist = closeDist
            bestNode = MrArcNode.Cancel
        }

        nodes.forEachIndexed { idx, node ->
            val angleDeg = angleForNodeDeg(idx, scrollIndex, geometry)
            if (visibilityAlphaForAngle(angleDeg, geometry) < 0.5f) return@forEachIndexed
            val center = nodeCenterInRootPx(angleDeg, geometry, containerWidthPx, containerHeightPx, safeDensity)
            val d = hypot(fingerX - center.x, fingerY - center.y)
            if (d < bestDist) {
                bestDist = d
                bestNode = node
            }
        }
        return bestNode
    }
}

@Composable
internal fun MrArcToolsPopup(
    toolsState: NumberRowToolsState,
    anchorBounds: Rect?,
    containerWidthPx: Int,
    containerHeightPx: Int,
    hoveredNode: MrArcNode?,
    palette: KeyboardThemePalette,
    onSelectTool: (ToolbarToolId) -> Unit,
    onOpenMrRowCustomize: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val densityVal = density.density
    val nodes = remember(toolsState.toolbarOrder) {
        MrArcToolsMetrics.buildArcNodes(toolsState.toolbarOrder)
    }
    val geometry = remember(anchorBounds, containerWidthPx, containerHeightPx, densityVal) {
        MrArcToolsMetrics.computeGeometry(
            anchorBounds = anchorBounds,
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            density = densityVal
        )
    }
    val maxScroll = remember(nodes.size) { MrArcToolsMetrics.maxScrollIndex(nodes.size) }
    var scrollIndex by remember(nodes.size) { mutableFloatStateOf(0f) }
    val pixelsPerSlotPx = with(density) { MrArcToolsMetrics.scrollPixelsPerSlotDp.toPx() }
    val scrollableState = rememberScrollableState { deltaPx ->
        if (maxScroll <= 0f) return@rememberScrollableState 0f
        val prev = scrollIndex
        val next = (prev - deltaPx / pixelsPerSlotPx).coerceIn(0f, maxScroll)
        scrollIndex = next
        -(next - prev) * pixelsPerSlotPx
    }

    val nodeWPx = with(density) { MrArcToolsMetrics.nodeWidthDp.toPx() }
    val nodeHPx = with(density) { MrArcToolsMetrics.nodeHeightDp.toPx() }
    val closeSizePx = with(density) { MrArcToolsMetrics.closeButtonSizeDp.toPx() }

    Box(
        modifier = modifier
            .zIndex(45f)
            .scrollable(
                state = scrollableState,
                orientation = Orientation.Vertical,
                enabled = maxScroll > 0f
            )
            .testTag("mr_arc_tools_popup")
    ) {
        // Transparent outside-tap dismiss scrim (dragging vertically scrolls the arc instead)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = 0.24f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .testTag("mr_arc_tools_backdrop")
        )

        // Luminous left-side vertical semicircular guide band (MR -> ا -> ?123) + scroll indicator
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pivot = geometry.pivot
            val rx = geometry.radiusX
            val ry = geometry.radiusY
            val arcTopLeft = Offset(pivot.x - rx, pivot.y - ry)
            val arcSize = Size(rx * 2f, ry * 2f)
            val startAngle = geometry.startAngleDeg
            val sweepAngle = geometry.endAngleDeg - geometry.startAngleDeg

            // Soft glowing semicircular band behind the tool nodes
            drawArc(
                brush = Brush.verticalGradient(
                    0.0f to palette.accentColor.copy(alpha = 0.18f),
                    0.5f to palette.accentColor.copy(alpha = 0.38f),
                    1.0f to palette.accentColor.copy(alpha = 0.18f),
                    startY = pivot.y - ry,
                    endY = pivot.y + ry
                ),
                startAngle = startAngle,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 40.dp.toPx(), cap = StrokeCap.Round)
            )
            // Crisp accent arc line passing through every tool node center
            drawArc(
                color = palette.accentColor.copy(alpha = 0.72f),
                startAngle = startAngle,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )

            // Curved inner scroll track + glowing position thumb when additional tools can be scrolled
            if (maxScroll > 0f) {
                val trackRx = (rx - 30.dp.toPx()).coerceAtLeast(24.dp.toPx())
                val trackRy = (ry - 18.dp.toPx()).coerceAtLeast(24.dp.toPx())
                val trackTopLeft = Offset(pivot.x - trackRx, pivot.y - trackRy)
                val trackSize = Size(trackRx * 2f, trackRy * 2f)
                val trackStart = -56f
                val trackSweep = 112f

                drawArc(
                    color = palette.keyTextColor.copy(alpha = 0.18f),
                    startAngle = trackStart,
                    sweepAngle = trackSweep,
                    useCenter = false,
                    topLeft = trackTopLeft,
                    size = trackSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )

                val visibleFraction = (MrArcToolsMetrics.VISIBLE_SLOTS.toFloat() / nodes.size.toFloat())
                    .coerceIn(0.28f, 0.85f)
                val thumbSweep = trackSweep * visibleFraction
                val scrollProgress = (scrollIndex / maxScroll).coerceIn(0f, 1f)
                val thumbStart = trackStart + (trackSweep - thumbSweep) * scrollProgress
                drawArc(
                    color = palette.accentColor.copy(alpha = 0.92f),
                    startAngle = thumbStart,
                    sweepAngle = thumbSweep,
                    useCenter = false,
                    topLeft = trackTopLeft,
                    size = trackSize,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Interior X Cancel button centered inside the left-side semicircular hollow
        val closeCenter = geometry.closeCenter
        val isCloseHovered = hoveredNode == MrArcNode.Cancel
        val closeScale by animateFloatAsState(
            targetValue = if (isCloseHovered) 1.14f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessHigh
            ),
            label = "mr_arc_close_scale"
        )
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (closeCenter.x - closeSizePx / 2f).roundToInt(),
                        y = (closeCenter.y - closeSizePx / 2f).roundToInt()
                    )
                }
                .size(MrArcToolsMetrics.closeButtonSizeDp)
                .graphicsLayer {
                    scaleX = closeScale
                    scaleY = closeScale
                }
                .shadow(elevation = 8.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(if (isCloseHovered) Color(0xFFDC2626) else palette.panelSurfaceColor)
                .border(
                    width = 1.6.dp,
                    color = if (isCloseHovered) Color(0xFFFCA5A5) else Color(0xFFEF4444).copy(alpha = 0.85f),
                    shape = CircleShape
                )
                .clickable(onClick = onDismiss)
                .testTag(MrArcNode.Cancel.testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = MrArcNode.Cancel.contentDescriptionAr,
                tint = if (isCloseHovered) Color.White else Color(0xFFEF4444),
                modifier = Modifier.size(22.dp)
            )
        }

        // Scrollable semicircular tool nodes along MR -> ا -> ?123
        nodes.forEachIndexed { idx, node ->
            val angleDeg = MrArcToolsMetrics.angleForNodeDeg(idx, scrollIndex, geometry)
            val visAlpha = MrArcToolsMetrics.visibilityAlphaForAngle(angleDeg, geometry)
            if (visAlpha <= 0.02f) return@forEachIndexed

            val center = MrArcToolsMetrics.nodeCenterInRootPx(
                angleDeg = angleDeg,
                geometry = geometry,
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx,
                density = densityVal
            )
            val isHovered = hoveredNode == node
            val isActiveTool = node is MrArcNode.Tool && isImeToolActive(node.tool, toolsState)
            val icon: ImageVector = when (node) {
                is MrArcNode.Tool -> imeToolIcon(node.tool, toolsState.isVoiceListening)
                MrArcNode.CustomizeMrRow -> AppIcons.Tune
                MrArcNode.Cancel -> Icons.Default.Close
            }
            val hoverScale by animateFloatAsState(
                targetValue = if (isHovered) 1.14f else 1.0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessHigh
                ),
                label = "mr_arc_node_scale_${node.testTag}"
            )
            val finalScale = hoverScale * (0.72f + 0.28f * visAlpha)
            val bgColor = when {
                isHovered -> palette.accentColor
                isActiveTool -> palette.accentColor.copy(alpha = 0.22f)
                else -> palette.panelSurfaceColor
            }
            val borderColor = when {
                isHovered -> Color.White.copy(alpha = 0.92f)
                isActiveTool -> palette.accentColor
                else -> palette.accentColor.copy(alpha = 0.65f)
            }
            val contentTint = when {
                isHovered -> Color.White
                isActiveTool -> palette.accentColor
                else -> palette.keyTextColor
            }
            val isInteractive = visAlpha >= 0.45f

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (center.x - nodeWPx / 2f).roundToInt(),
                            y = (center.y - nodeHPx / 2f).roundToInt()
                        )
                    }
                    .size(
                        width = MrArcToolsMetrics.nodeWidthDp,
                        height = MrArcToolsMetrics.nodeHeightDp
                    )
                    .graphicsLayer {
                        alpha = visAlpha
                        scaleX = finalScale
                        scaleY = finalScale
                    }
                    .shadow(elevation = if (isHovered) 10.dp else 6.dp, shape = RoundedCornerShape(15.dp))
                    .clip(RoundedCornerShape(15.dp))
                    .background(bgColor)
                    .border(
                        width = if (isHovered) 1.6.dp else 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(15.dp)
                    )
                    .clickable(enabled = isInteractive) {
                        when (node) {
                            is MrArcNode.Tool -> onSelectTool(node.tool)
                            MrArcNode.CustomizeMrRow -> onOpenMrRowCustomize()
                            MrArcNode.Cancel -> onDismiss()
                        }
                    }
                    .testTag(node.testTag),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = node.contentDescriptionAr,
                        tint = contentTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = node.shortLabelAr,
                        color = contentTint,
                        fontSize = 8.5.sp,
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
