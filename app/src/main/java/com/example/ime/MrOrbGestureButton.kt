package com.example.ime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.MrGestureSettings
import com.example.ui.theme.CairoFontFamily
import kotlin.math.abs

@Immutable
data class MrCaptureCallbacks(
    val onLongPressArcStart: (anchorCoords: LayoutCoordinates?) -> Unit = {},
    val onLongPressArcDrag: (totalDxPx: Float, totalDyPx: Float) -> Unit = { _, _ -> },
    val onLongPressArcRelease: (commit: Boolean) -> Unit = {},
    val onTouchDownFeedback: () -> Unit = {},
    val onFastSwipeDownTools: () -> Unit = {},
    val onStartExternalDrag: (screenX: Float, screenY: Float) -> Unit = { _, _ -> },
    val onUpdateExternalDrag: (screenX: Float, screenY: Float) -> Unit = { _, _ -> },
    val onFinishExternalDragCapture: (screenX: Float, screenY: Float) -> Unit = { _, _ -> },
    val onCancelExternalDrag: () -> Unit = {},
    val onPinFloatingOrb: () -> Unit = {},
    val onRequestOverlayPermissionIfNeeded: () -> Unit = {},
    val onDragStateChanged: (isDragging: Boolean, hoveringPin: Boolean) -> Unit = { _, _ -> }
)

/**
 * Interactive (MR) circular orb used identically across Numbers, Suggestions, and Format rows:
 * 1. Normal tap: cycles Row 0 cleanly (Numbers -> Suggestions -> Format -> Numbers).
 * 2. Long press: opens the left-side vertical scrollable semicircular tools arc ([MrArcToolsPopup])
 *    spanning from MR through Arabic letter ا to ?123, with a centered interior X cancel button.
 *    (MR drag / floating-capture gesture has been removed per user request.)
 */
@Composable
internal fun MrGestureOrbButton(
    orbColors: AiStyleOrbColors,
    palette: KeyboardThemePalette,
    textScale: Float,
    mrSettings: MrGestureSettings,
    onTapToggleNumbersSuggestions: () -> Unit,
    captureCallbacks: MrCaptureCallbacks,
    modifier: Modifier = Modifier,
    onPullingDownChanged: (Boolean) -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    val latestOnTap by rememberUpdatedState(onTapToggleNumbersSuggestions)
    val latestCallbacks by rememberUpdatedState(captureCallbacks)

    var isPressed by remember { mutableStateOf(false) }
    var ownCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                ownCoords = coords
            }
            .pointerInput(Unit) {
                val longPressTimeoutMs = minOf(viewConfiguration.longPressTimeoutMillis, 320L)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isPressed = true
                    latestCallbacks.onTouchDownFeedback()
                    val downPos = down.position
                    val downTimeMs = down.uptimeMillis
                    val tapSlopPx = maxOf(
                        size.width * 1.15f,
                        size.height * 1.15f,
                        viewConfiguration.touchSlop * 2.5f
                    )
                    var releasedEarly = false
                    var movedOutsideTap = false
                    var arcStarted = false
                    var arcReleased = false

                    try {
                        val preResult = withTimeoutOrNull(longPressTimeoutMs) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                if (pointer == null || !pointer.pressed) {
                                    releasedEarly = true
                                    val elapsed = (pointer?.uptimeMillis ?: downTimeMs) - downTimeMs
                                    return@withTimeoutOrNull if (elapsed >= longPressTimeoutMs) null else false
                                }
                                val dx = pointer.position.x - downPos.x
                                val dy = pointer.position.y - downPos.y
                                if (abs(dx) > tapSlopPx || abs(dy) > tapSlopPx) {
                                    movedOutsideTap = true
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            false
                        }

                        if (releasedEarly && preResult != true) {
                            if (!movedOutsideTap) {
                                latestOnTap()
                            }
                        } else if (!movedOutsideTap) {
                            arcStarted = true
                            runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                            latestCallbacks.onLongPressArcStart(ownCoords)
                            if (!releasedEarly) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pointer = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                    if (pointer == null || !pointer.pressed) break
                                    val dragDx = pointer.position.x - downPos.x
                                    val dragDy = pointer.position.y - downPos.y
                                    pointer.consume()
                                    latestCallbacks.onLongPressArcDrag(dragDx, dragDy)
                                }
                            }
                            arcReleased = true
                            latestCallbacks.onLongPressArcRelease(true)
                        } else if (!releasedEarly) {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed }) break
                            }
                        }
                    } finally {
                        isPressed = false
                        if (arcStarted && !arcReleased) {
                            latestCallbacks.onLongPressArcRelease(false)
                        }
                    }
                }
            }
            .semantics {
                contentDescription = "زر Mr: نقر للتبديل بين الأرقام والاقتراحات والتنسيق، ضغط مطوّل لنصف دائرة الأدوات"
            }
            .testTag("key_tools"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (isPressed) {
                        scaleX = 0.93f
                        scaleY = 0.93f
                    }
                }
                .drawBehind {
                    drawAiStyleOrb(
                        orbColors = orbColors,
                        isPressed = isPressed
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            MrButtonMonogramContent(
                fgColor = orbColors.textColor,
                textScale = textScale
            )
        }
    }
}

/**
 * Compact, dismissible first-use hint explaining the Mr orb interactions concisely.
 */
@Composable
internal fun MrFirstUseHintBanner(
    palette: KeyboardThemePalette,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.accentColor.copy(alpha = 0.14f))
            .border(0.8.dp, palette.accentColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            .testTag("mr_onboarding_hint_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Mr: نقر للأرقام والاقتراحات والتنسيق • ضغط مطوّل لعرض نصف دائرة الأدوات",
            color = palette.keyTextColor,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = CairoFontFamily,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(28.dp)
                .clip(CircleShape)
                .background(palette.specialKeyColor.copy(alpha = 0.8f))
                .clickable(onClick = onDismiss)
                .testTag("btn_dismiss_mr_hint"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "إخفاء تلميح زر Mr",
                tint = palette.keyTextColor,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
