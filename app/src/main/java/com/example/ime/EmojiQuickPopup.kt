package com.example.ime

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.engine.EmojiSkinToneHelper
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure layout & hit-testing metrics for the floating Recent-7 Emoji long-press popup.
 *
 * Items are ordered left-to-right in the LTR keyboard container with the most recent emoji
 * placed at the rightmost slot (directly above `key_emoji` in Arabic RTL reading order),
 * so sliding left smoothly walks through recent #1 -> #7 and releasing inserts the active emoji.
 */
object EmojiQuickPopupMetrics {
    const val MAX_RECENT_EMOJIS = 7

    val DEFAULT_FALLBACK_EMOJIS: List<String> = listOf("😊", "❤️", "😂", "🥹", "🫶", "🇮🇶", "🔥")

    val chipWidthDp = 40.dp
    val chipHeightDp = 44.dp
    val chipGapDp = 4.dp
    val horizPadDp = 6.dp
    val vertPadDp = 6.dp
    val anchorGapDp = 6.dp

    /**
     * Builds up to [MAX_RECENT_EMOJIS] distinct recent emojis (applying saved skin-tone preferences),
     * padded from [DEFAULT_FALLBACK_EMOJIS] if needed, reversed into LTR display order so that
     * index `lastIndex` (rightmost, nearest the Emoji key) holds the newest recent emoji.
     */
    fun buildDisplayEmojis(
        recentEmojis: List<String>,
        skinTonePreferences: Map<String, String> = emptyMap()
    ): List<String> {
        val unique = LinkedHashSet<String>(MAX_RECENT_EMOJIS)
        for (raw in recentEmojis) {
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) {
                val resolved = EmojiSkinToneHelper.resolvePreferredEmoji(trimmed, skinTonePreferences)
                unique.add(resolved)
                if (unique.size >= MAX_RECENT_EMOJIS) break
            }
        }
        if (unique.size < MAX_RECENT_EMOJIS) {
            for (fallback in DEFAULT_FALLBACK_EMOJIS) {
                val resolved = EmojiSkinToneHelper.resolvePreferredEmoji(fallback, skinTonePreferences)
                unique.add(resolved)
                if (unique.size >= MAX_RECENT_EMOJIS) break
            }
        }
        return unique.toList().reversed()
    }

    fun estimatedWidthPx(density: Float, count: Int): Int {
        if (count <= 0) return 0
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
        count: Int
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
     * Resolves which display chip index (0 = oldest of the 7 on the left, count-1 = newest on the right)
     * is currently selected under the user's finger given [anchorBounds] and drag offset [totalDxPx].
     */
    fun resolveSelectedIndex(
        anchorBounds: Rect?,
        containerWidthPx: Int,
        totalDxPx: Float,
        density: Float,
        count: Int
    ): Int {
        if (count <= 1) return 0
        val safeDensity = density.coerceAtLeast(0.5f)
        val pitchPx = (chipWidthDp.value + chipGapDp.value) * safeDensity
        if (anchorBounds == null || containerWidthPx <= 0) {
            val stepShift = (totalDxPx / pitchPx).roundToInt()
            return (count - 1 + stepShift).coerceIn(0, count - 1)
        }
        val popupX = computePopupX(anchorBounds, containerWidthPx, safeDensity, count).toFloat()
        val padPx = horizPadDp.value * safeDensity
        val chipWPx = chipWidthDp.value * safeDensity
        val fingerX = anchorBounds.center.x + totalDxPx

        var bestIdx = count - 1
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
 * Floating press-hold-slide-release popup showing the last 7 recent emojis right above `key_emoji`.
 * Sliding across the strip highlights each emoji with a spring lift, and lifting the finger inserts it.
 */
@Composable
fun RecentEmojiQuickPopup(
    emojis: List<String>,
    anchorBounds: Rect?,
    containerWidthPx: Int,
    containerHeightPx: Int,
    selectedIndex: Int,
    palette: KeyboardThemePalette,
    onSelectEmoji: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (emojis.isEmpty()) return
    val density = LocalDensity.current
    val densityVal = density.density

    val popupX = EmojiQuickPopupMetrics.computePopupX(
        anchorBounds = anchorBounds,
        containerWidthPx = containerWidthPx,
        density = densityVal,
        count = emojis.size
    )
    val popupH = EmojiQuickPopupMetrics.estimatedHeightPx(densityVal)
    val gapPx = with(density) { EmojiQuickPopupMetrics.anchorGapDp.roundToPx() }
    val minY = with(density) { 4.dp.roundToPx() }
    val maxY = (containerHeightPx - popupH - minY).coerceAtLeast(minY)

    val rawY = ((anchorBounds?.top ?: (containerHeightPx - popupH).toFloat()) - popupH - gapPx).roundToInt()
    val popupY = if (containerHeightPx > popupH + minY * 2) {
        rawY.coerceIn(minY, maxY)
    } else {
        rawY.coerceAtLeast(minY)
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    var atlasVersion by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableIntStateOf(com.example.engine.IosEmojiAtlas.version)
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        atlasVersion = com.example.engine.IosEmojiAtlas.ensureLoaded(context)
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
                horizontal = EmojiQuickPopupMetrics.horizPadDp,
                vertical = EmojiQuickPopupMetrics.vertPadDp
            )
            .testTag("emoji_quick_popup"),
        horizontalArrangement = Arrangement.spacedBy(EmojiQuickPopupMetrics.chipGapDp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        emojis.forEachIndexed { idx, emoji ->
            val isSelected = idx == selectedIndex
            val chipScale by animateFloatAsState(
                targetValue = if (isSelected) 1.18f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "emoji_quick_chip_scale_$idx"
            )

            Box(
                modifier = Modifier
                    .size(
                        width = EmojiQuickPopupMetrics.chipWidthDp,
                        height = EmojiQuickPopupMetrics.chipHeightDp
                    )
                    .graphicsLayer {
                        scaleX = chipScale
                        scaleY = chipScale
                    }
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (isSelected) palette.accentColor.copy(alpha = 0.24f) else palette.normalKeyColor
                    )
                    .border(
                        width = if (isSelected) 1.5.dp else 0.6.dp,
                        color = if (isSelected) palette.accentColor else palette.keyBorderColor,
                        shape = RoundedCornerShape(11.dp)
                    )
                    .clickable { onSelectEmoji(emoji) }
                    .testTag("emoji_quick_chip_$idx"),
                contentAlignment = Alignment.Center
            ) {
                com.example.engine.IosEmojiIcon(
                    emoji = emoji,
                    sizeDp = 32.dp,
                    fallbackFontSizeSp = 26.sp,
                    atlasVersion = atlasVersion
                )
            }
        }
    }
}
