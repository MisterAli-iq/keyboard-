package com.example.ime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.preferences.MrRowDisplayOption
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CairoFontFamily

/**
 * Simplified edit-only overlay window opened from the MR tools semicircle ("شريط MR")
 * allowing the user to pick which tools/modes appear when tapping the `MR` button on
 * the number row (up to [MrRowDisplayOption.MAX_SELECTED] = 4 items maximum).
 */
@Composable
internal fun MrRowCustomizeOverlay(
    selectedOptions: List<MrRowDisplayOption>,
    palette: KeyboardThemePalette,
    onUpdateSelection: (List<MrRowDisplayOption>) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSelection = remember(selectedOptions) {
        selectedOptions.distinct().take(MrRowDisplayOption.MAX_SELECTED)
            .ifEmpty { MrRowDisplayOption.defaultSelection }
    }
    var limitWarningVisible by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = modifier
                .zIndex(52f)
                .background(Color.Black.copy(alpha = 0.36f))
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                }
                .testTag("mr_row_customize_dialog"),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { /* Consume taps inside card without merging semantics */ }
                    },
                shape = RoundedCornerShape(18.dp),
                color = palette.panelSurfaceColor,
                shadowElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(
                            width = 1.dp,
                            color = palette.accentColor.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Header: Title + live counter (X / 4) + Done/Close button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = AppIcons.Tune,
                                contentDescription = null,
                                tint = palette.accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "تخصيص شريط MR",
                                color = palette.keyTextColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = CairoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (activeSelection.size >= MrRowDisplayOption.MAX_SELECTED) {
                                            palette.accentColor.copy(alpha = 0.22f)
                                        } else {
                                            palette.specialKeyColor.copy(alpha = 0.7f)
                                        }
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${activeSelection.size} / ${MrRowDisplayOption.MAX_SELECTED}",
                                    color = palette.accentColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = CairoFontFamily,
                                    modifier = Modifier.testTag("mr_row_customize_counter")
                                )
                            }
                        }

                        // Done / Close button (48.dp touch target)
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.accentColor)
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 14.dp)
                                .testTag("mr_row_customize_done"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "حفظ وإغلاق",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "تم",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = CairoFontFamily
                                )
                            }
                        }
                    }

                    // Compact hint line (shows max-4 alert if user taps a 5th option)
                    Text(
                        text = if (limitWarningVisible) {
                            "الحد الأقصى ${MrRowDisplayOption.MAX_SELECTED} أدوات — ألغِ تحديد أداة أولاً"
                        } else {
                            "حدد الأدوات التي تظهر عند الضغط على زر MR (حد أقصى ${MrRowDisplayOption.MAX_SELECTED})"
                        },
                        color = if (limitWarningVisible) Color(0xFFEF4444) else palette.hintTextColor,
                        fontSize = 10.5.sp,
                        fontWeight = if (limitWarningVisible) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = CairoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(
                                if (limitWarningVisible) "mr_row_customize_limit_hint"
                                else "mr_row_customize_subtitle"
                            )
                    )

                    // Simple selectable grid of ALL tools & modes
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("mr_row_customize_list"),
                        contentPadding = PaddingValues(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = MrRowDisplayOption.entries,
                            key = { it.code }
                        ) { option ->
                            val isSelected = option in activeSelection
                            val isLimitReached = activeSelection.size >= MrRowDisplayOption.MAX_SELECTED
                            val bgColor = when {
                                isSelected -> palette.accentColor.copy(alpha = 0.18f)
                                isLimitReached -> palette.specialKeyColor.copy(alpha = 0.35f)
                                else -> palette.specialKeyColor.copy(alpha = 0.65f)
                            }
                            val borderColor = when {
                                isSelected -> palette.accentColor
                                else -> palette.hintTextColor.copy(alpha = 0.22f)
                            }
                            val contentAlpha = if (!isSelected && isLimitReached) 0.55f else 1f

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bgColor)
                                    .border(
                                        width = if (isSelected) 1.4.dp else 1.dp,
                                        color = borderColor,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        if (isSelected) {
                                            if (activeSelection.size > 1) {
                                                limitWarningVisible = false
                                                onUpdateSelection(activeSelection - option)
                                            }
                                        } else {
                                            if (activeSelection.size < MrRowDisplayOption.MAX_SELECTED) {
                                                limitWarningVisible = false
                                                onUpdateSelection(activeSelection + option)
                                            } else {
                                                limitWarningVisible = true
                                            }
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("mr_row_option_${option.code}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = mrRowDisplayOptionIcon(option),
                                    contentDescription = option.labelAr,
                                    tint = (if (isSelected) palette.accentColor else palette.keyTextColor)
                                        .copy(alpha = contentAlpha),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = option.labelAr,
                                    color = palette.keyTextColor.copy(alpha = contentAlpha),
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontFamily = CairoFontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) palette.accentColor else Color.Transparent
                                        )
                                        .border(
                                            width = 1.4.dp,
                                            color = if (isSelected) {
                                                palette.accentColor
                                            } else {
                                                palette.hintTextColor.copy(alpha = 0.5f * contentAlpha)
                                            },
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "محدد",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun mrRowDisplayOptionIcon(option: MrRowDisplayOption): ImageVector {
    val tool = option.toToolbarToolOrNull()
    if (tool != null) {
        return imeToolIcon(tool, isVoiceListening = false)
    }
    return when (option) {
        MrRowDisplayOption.NUMBERS -> AppIcons.Keyboard
        MrRowDisplayOption.SUGGESTIONS -> AppIcons.AutoFixHigh
        MrRowDisplayOption.FORMAT -> AppIcons.SelectAll
        else -> AppIcons.Tune
    }
}
