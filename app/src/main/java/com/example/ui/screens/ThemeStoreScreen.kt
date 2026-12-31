package com.example.ui.screens

import com.example.ui.theme.AppIcons

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.preferences.KeyboardThemeId
import com.example.ime.KeyboardThemePalette
import com.example.ime.KeyboardThemeStore

@Composable
fun ThemeStoreScreen(
    activeThemeId: KeyboardThemeId,
    onSelectTheme: (KeyboardThemeId) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val categories = listOf("الكل", "داكنة", "فاتحة", "ملونة")
    var selectedCategory by remember { mutableStateOf("الكل") }

    val filteredThemes = remember(selectedCategory) {
        if (selectedCategory == "الكل") {
            KeyboardThemeId.entries
        } else {
            KeyboardThemeId.entries.filter { it.categoryAr == selectedCategory }
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("theme_store_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("btn_back_from_theme_store")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = "متجر ثيمات الكيبورد",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "اختر ثيم لوحة المفاتيح المفضل لديك وطبّقه فوراً",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }

            items(
                items = filteredThemes,
                key = { it.code },
                contentType = { "theme_card" }
            ) { themeId ->
                val palette = remember(themeId) { KeyboardThemeStore.paletteFor(themeId) }
                val isSelected = activeThemeId == themeId
                ThemeStoreCard(
                    themeId = themeId,
                    palette = palette,
                    isSelected = isSelected,
                    onApply = { onSelectTheme(themeId) }
                )
            }
        }
    }
}

@Composable
fun ThemeStoreCard(
    themeId: KeyboardThemeId,
    palette: KeyboardThemePalette,
    isSelected: Boolean,
    onApply: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = MaterialTheme.shapes.large
            )
            .clickable { onApply() }
            .testTag("theme_card_${themeId.code}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = AppIcons.Palette,
                            contentDescription = null,
                            tint = palette.accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = themeId.labelAr,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = themeId.subtitleAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = themeId.categoryAr,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Miniature visual preview of the theme's keyboard palette
            MiniKeyboardThemePreview(palette = palette)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (isSelected) {
                    OutlinedButton(
                        onClick = onApply,
                        modifier = Modifier.testTag("btn_theme_applied_${themeId.code}")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مُطبّق حالياً")
                    }
                } else {
                    Button(
                        onClick = onApply,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag("btn_apply_theme_${themeId.code}")
                    ) {
                        Text("تطبيق الثيم")
                    }
                }
            }
        }
    }
}

@Composable
fun MiniKeyboardThemePreview(palette: KeyboardThemePalette) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.backgroundColor)
            .padding(6.dp)
    ) {
        val w = size.width
        val h = size.height
        val gapY = 4.dp.toPx()
        val gapX = 3.dp.toPx()
        val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        val topBarRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        val topBarH = 14.dp.toPx()
        val rowH = ((h - topBarH - gapY * 3f) / 3f).coerceAtLeast(10f)

        // Mini top bar
        drawRoundRect(
            color = palette.topBarColor,
            topLeft = Offset.Zero,
            size = Size(w, topBarH),
            cornerRadius = topBarRadius
        )
        val dotSize = 7.dp.toPx()
        val dotColor = palette.hintTextColor.copy(alpha = 0.65f)
        val dotStartX = 8.dp.toPx()
        val dotSpan = (w - dotStartX * 2f - dotSize).coerceAtLeast(1f)
        val dotY = (topBarH - dotSize) / 2f
        for (i in 0 until 5) {
            val dotX = dotStartX + dotSpan * (i / 4f)
            drawRoundRect(
                color = dotColor,
                topLeft = Offset(dotX, dotY),
                size = Size(dotSize, dotSize),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }

        // Row 1 & Row 2: 10 key tiles each
        val keyW10 = (w - gapX * 9f) / 10f
        val barColor = palette.keyTextColor.copy(alpha = 0.38f)
        val barH = 2.5.dp.toPx()
        for (rowIdx in 0 until 2) {
            val y = topBarH + gapY + rowIdx * (rowH + gapY)
            for (col in 0 until 10) {
                val x = col * (keyW10 + gapX)
                drawRoundRect(
                    color = palette.normalKeyColor,
                    topLeft = Offset(x, y),
                    size = Size(keyW10, rowH),
                    cornerRadius = radius
                )
                val glyphW = keyW10 * 0.42f
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x + (keyW10 - glyphW) / 2f, y + (rowH - barH) / 2f),
                    size = Size(glyphW, barH),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            }
        }

        // Bottom row: 5 keys with weights [1.3, 0.9, 3.2, 0.9, 1.3]
        val bottomY = topBarH + gapY + 2 * (rowH + gapY)
        val weights = floatArrayOf(1.3f, 0.9f, 3.2f, 0.9f, 1.3f)
        val totalWeight = 7.6f
        val availBottomW = w - gapX * 4f
        var curX = 0f
        for (i in weights.indices) {
            val kw = availBottomW * (weights[i] / totalWeight)
            val keyColor = when (i) {
                2 -> palette.normalKeyColor
                4 -> palette.enterKeyColor
                else -> palette.specialKeyColor
            }
            val accentPill = when (i) {
                2 -> palette.keyTextColor.copy(alpha = 0.48f)
                4 -> palette.enterContentColor.copy(alpha = 0.85f)
                else -> palette.keyTextColor.copy(alpha = 0.4f)
            }
            drawRoundRect(
                color = keyColor,
                topLeft = Offset(curX, bottomY),
                size = Size(kw, rowH),
                cornerRadius = radius
            )
            val pillW = kw * 0.45f
            drawRoundRect(
                color = accentPill,
                topLeft = Offset(curX + (kw - pillW) / 2f, bottomY + (rowH - barH) / 2f),
                size = Size(pillW, barH),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            )
            curX += kw + gapX
        }
    }
}
