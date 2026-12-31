package com.example.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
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
import androidx.compose.material.icons.automirrored.filled.Send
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
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CairoFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

enum class EnterQuickAction(val code: String, val defaultLabelAr: String) {
    NEWLINE("newline", "سطر جديد"),
    SEND("send", "إرسال")
}

data class ResolvedEnterAction(
    val effectiveAction: Int,
    val rawAction: Int,
    val customActionId: Int,
    val isMultiLine: Boolean,
    val noEnterAction: Boolean,
    val label: String,
    val isActionButton: Boolean
)

/**
 * Pure, deterministic resolver for Android [EditorInfo] Enter / Send vs Newline semantics.
 *
 * Properly honors [EditorInfo.IME_FLAG_NO_ENTER_ACTION] (commonly set by WhatsApp, Telegram,
 * Notes, and multi-line chat boxes even when [EditorInfo.IME_ACTION_SEND] is present in the
 * action mask) so the keyboard never swaps Send with Newline or vice versa.
 */
object ImeEnterActionResolver {
    fun resolve(info: EditorInfo?): ResolvedEnterAction {
        if (info == null) {
            return ResolvedEnterAction(
                effectiveAction = EditorInfo.IME_ACTION_NONE,
                rawAction = EditorInfo.IME_ACTION_NONE,
                customActionId = 0,
                isMultiLine = false,
                noEnterAction = false,
                label = "",
                isActionButton = false
            )
        }

        val rawImeOptions = info.imeOptions
        val noEnterAction = (rawImeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val rawAction = rawImeOptions and EditorInfo.IME_MASK_ACTION
        val customActionId = info.actionId
        val inputType = info.inputType
        val isTextClass = (inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
        val isMultiLine = isTextClass && (
            (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 ||
                (inputType and InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0
            )

        // Android contract: IME_FLAG_NO_ENTER_ACTION forces Enter to insert a newline, not perform the action.
        if (noEnterAction) {
            return ResolvedEnterAction(
                effectiveAction = EditorInfo.IME_ACTION_NONE,
                rawAction = rawAction,
                customActionId = customActionId,
                isMultiLine = isMultiLine,
                noEnterAction = true,
                label = "",
                isActionButton = false
            )
        }

        if (customActionId != 0) {
            val customLabel = info.actionLabel?.toString()?.trim().orEmpty()
                .takeIf { it.isNotEmpty() && it.length <= 10 }
                ?: labelForAction(rawAction).ifEmpty { "إرسال" }
            return ResolvedEnterAction(
                effectiveAction = customActionId,
                rawAction = rawAction,
                customActionId = customActionId,
                isMultiLine = isMultiLine,
                noEnterAction = false,
                label = customLabel,
                isActionButton = true
            )
        }

        val actionLabel = labelForAction(rawAction)
        return if (actionLabel.isNotEmpty()) {
            ResolvedEnterAction(
                effectiveAction = rawAction,
                rawAction = rawAction,
                customActionId = 0,
                isMultiLine = isMultiLine,
                noEnterAction = false,
                label = actionLabel,
                isActionButton = true
            )
        } else {
            ResolvedEnterAction(
                effectiveAction = EditorInfo.IME_ACTION_NONE,
                rawAction = rawAction,
                customActionId = 0,
                isMultiLine = isMultiLine,
                noEnterAction = false,
                label = "",
                isActionButton = false
            )
        }
    }

    fun labelForAction(action: Int): String = when (action) {
        EditorInfo.IME_ACTION_SEARCH -> "بحث"
        EditorInfo.IME_ACTION_SEND -> "إرسال"
        EditorInfo.IME_ACTION_NEXT -> "التالي"
        EditorInfo.IME_ACTION_PREVIOUS -> "السابق"
        EditorInfo.IME_ACTION_GO -> "انتقال"
        EditorInfo.IME_ACTION_DONE -> "تم"
        else -> ""
    }

    fun fallbackSendAction(resolved: ResolvedEnterAction): Int {
        if (resolved.customActionId != 0) return resolved.customActionId
        return when (resolved.rawAction) {
            EditorInfo.IME_ACTION_SEND,
            EditorInfo.IME_ACTION_SEARCH,
            EditorInfo.IME_ACTION_GO,
            EditorInfo.IME_ACTION_DONE,
            EditorInfo.IME_ACTION_NEXT,
            EditorInfo.IME_ACTION_PREVIOUS -> resolved.rawAction
            else -> EditorInfo.IME_ACTION_SEND
        }
    }
}

/**
 * Layout & hit-testing metrics for the floating Enter/Send vs Newline picker shown when
 * long-pressing the Enter key.
 *
 * The Enter key sits on the bottom-right corner of the keyboard, so the **alternate** action
 * is placed in the right chip (index 1, directly above the user's thumb) and the **current**
 * action is placed in the left chip (index 0). Releasing without sliding immediately executes
 * the alternate action, while sliding left picks the left chip smoothly and monotonically.
 */
object EnterQuickPopupMetrics {
    val chipWidthDp = 92.dp
    val chipHeightDp = 50.dp
    val chipGapDp = 6.dp
    val horizPadDp = 6.dp
    val vertPadDp = 6.dp
    val anchorGapDp = 6.dp

    fun orderedActions(isPrimaryActionButton: Boolean): List<EnterQuickAction> {
        return if (isPrimaryActionButton) {
            // Key is currently Send/Action -> put Newline on the right (directly above thumb)
            listOf(EnterQuickAction.SEND, EnterQuickAction.NEWLINE)
        } else {
            // Key is currently Newline -> put Send on the right (directly above thumb)
            listOf(EnterQuickAction.NEWLINE, EnterQuickAction.SEND)
        }
    }

    fun estimatedWidthPx(density: Float): Int {
        val count = 2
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
        val anchorCenterX = anchorBounds?.center?.x ?: (containerWidthPx - popupW / 2f)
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
        density: Float
    ): Int {
        val safeDensity = density.coerceAtLeast(0.5f)
        if (abs(totalDxPx) <= 10f * safeDensity) {
            // Right chip sits directly above the Enter key
            return 1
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

        var bestIdx = 1
        var bestDist = Float.MAX_VALUE
        for (i in 0 until 2) {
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
fun EnterActionQuickPopup(
    anchorBounds: Rect?,
    containerWidthPx: Int,
    containerHeightPx: Int,
    selectedIndex: Int,
    imeActionLabel: String,
    palette: KeyboardThemePalette,
    onSelectAction: (EnterQuickAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val densityVal = density.density
    val isPrimaryAction = imeActionLabel.isNotBlank()
    val actions = EnterQuickPopupMetrics.orderedActions(isPrimaryAction)
    val sendDisplayLabel = imeActionLabel.ifBlank { EnterQuickAction.SEND.defaultLabelAr }

    val popupX = EnterQuickPopupMetrics.computePopupX(
        anchorBounds = anchorBounds,
        containerWidthPx = containerWidthPx,
        density = densityVal
    )
    val popupH = EnterQuickPopupMetrics.estimatedHeightPx(densityVal)
    val gapPx = with(density) { EnterQuickPopupMetrics.anchorGapDp.roundToPx() }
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
                horizontal = EnterQuickPopupMetrics.horizPadDp,
                vertical = EnterQuickPopupMetrics.vertPadDp
            )
            .testTag("enter_quick_popup"),
        horizontalArrangement = Arrangement.spacedBy(EnterQuickPopupMetrics.chipGapDp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEachIndexed { idx, action ->
            val isHighlighted = idx == selectedIndex
            val chipScale by animateFloatAsState(
                targetValue = if (isHighlighted) 1.07f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "enter_quick_action_scale_$idx"
            )
            val contentColor = if (isHighlighted) Color.White else palette.keyTextColor
            val labelText = when (action) {
                EnterQuickAction.NEWLINE -> action.defaultLabelAr
                EnterQuickAction.SEND -> sendDisplayLabel
            }
            val iconVector = when (action) {
                EnterQuickAction.NEWLINE -> AppIcons.AutoMirrored.KeyboardReturn
                EnterQuickAction.SEND -> Icons.AutoMirrored.Filled.Send
            }

            Box(
                modifier = Modifier
                    .size(
                        width = EnterQuickPopupMetrics.chipWidthDp,
                        height = EnterQuickPopupMetrics.chipHeightDp
                    )
                    .graphicsLayer {
                        scaleX = chipScale
                        scaleY = chipScale
                    }
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isHighlighted) palette.accentColor else palette.normalKeyColor)
                    .border(
                        width = if (isHighlighted) 1.4.dp else 0.6.dp,
                        color = if (isHighlighted) palette.accentColor else palette.keyBorderColor,
                        shape = RoundedCornerShape(11.dp)
                    )
                    .clickable { onSelectAction(action) }
                    .testTag("enter_quick_action_${action.code}"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = labelText,
                        tint = contentColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = labelText,
                        color = contentColor,
                        fontSize = 11.5.sp,
                        lineHeight = 13.sp,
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
