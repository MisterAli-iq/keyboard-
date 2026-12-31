package com.example.ui.screens

import com.example.ui.theme.AppIcons

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ClipboardEntity
import com.example.data.preferences.BackgroundPreset
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardSettings
import com.example.engine.InkModelState
import com.example.engine.SuggestionItem
import com.example.ime.ImeActionCallbacks
import com.example.ime.ImeKeyboardPanel
import com.example.ui.BackgroundDraft
import com.example.ui.SizeDraft
import kotlin.math.roundToInt

@Composable
fun CustomizationScreen(
    settings: KeyboardSettings,
    bgDraft: BackgroundDraft,
    sizeDraft: SizeDraft,
    previewSuggestions: List<SuggestionItem>,
    clipboardItems: List<ClipboardEntity>,
    onSelectPreset: (BackgroundPreset) -> Unit,
    onPickCustomPhoto: (android.net.Uri) -> Unit,
    onBlurChange: (Float) -> Unit,
    onDarknessChange: (Float) -> Unit,
    onKeyOpacityChange: (Float) -> Unit,
    onSaveBackground: () -> Unit,
    onResetBackground: () -> Unit,
    onHeightChange: (Float) -> Unit,
    onKeySizeScaleChange: (Float) -> Unit,
    onKeyTextScaleChange: (Float) -> Unit,
    onBottomBarHeightChange: (Float) -> Unit,
    onSaveSize: () -> Unit,
    onResetSize: () -> Unit,
    onTogglePreviewLanguage: (KeyboardLanguage) -> Unit,
    onSelectKeyboardTheme: (com.example.data.preferences.KeyboardThemeId) -> Unit = {}
) {
    var previewText by remember { mutableStateOf("") }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickCustomPhoto(uri)
        }
    }

    val previewSettings = remember(settings, bgDraft, sizeDraft) {
        settings.copy(
            backgroundPreset = bgDraft.preset,
            customBackgroundPath = bgDraft.customPath,
            backgroundBlur = bgDraft.blur,
            backgroundDarkness = bgDraft.darkness,
            keyOpacity = bgDraft.keyOpacity,
            keyboardHeightDp = sizeDraft.keyboardHeightDp,
            keySizeScale = sizeDraft.keySizeScale,
            keyTextScale = sizeDraft.keyTextScale,
            bottomBarHeightDp = sizeDraft.bottomBarHeightDp
        )
    }

    val currentSettings by rememberUpdatedState(settings)
    val currentSizeDraft by rememberUpdatedState(sizeDraft)
    val currentOnTogglePreviewLanguage by rememberUpdatedState(onTogglePreviewLanguage)
    val currentOnHeightChange by rememberUpdatedState(onHeightChange)
    val currentOnSelectKeyboardTheme by rememberUpdatedState(onSelectKeyboardTheme)
    val previewCallbacks = remember {
        ImeActionCallbacks(
            onKeyText = { previewText = (previewText + it).takeLast(24) },
            onBackspace = { _ ->
                if (previewText.isNotEmpty()) {
                    previewText = com.example.ime.TextDeletionHelper.dropLastGrapheme(previewText)
                }
            },
            onSpace = { previewText = (previewText + " ").takeLast(24) },
            onEnter = { previewText = "" },
            onToggleLanguage = {
                val next = if (currentSettings.activeLanguage == KeyboardLanguage.ARABIC) {
                    KeyboardLanguage.ENGLISH
                } else {
                    KeyboardLanguage.ARABIC
                }
                currentOnTogglePreviewLanguage(next)
            },
            onSelectLanguage = { currentOnTogglePreviewLanguage(it) },
            onPickSuggestion = { previewText = it.text },
            onInsertEmoji = { previewText = (previewText + it).takeLast(24) },
            onInsertClipboardItem = { previewText = it.take(24) },
            onCopyClipboardAgain = {},
            onTogglePinClipboard = {},
            onDeleteClipboard = {},
            onClearUnpinnedClipboard = {},
            onRecognizeHandwriting = { _, _ -> listOf("معاينة") to false },
            onDownloadInkModel = {},
            onSwitchHandwritingMode = {},
            onTranslateText = { input, dir ->
                val out = com.example.engine.OfflineBilingualDictionary.translate(input, dir)
                com.example.engine.TranslationResult(out, usedMlKit = false)
            },
            onTranslateWrittenWord = { dir ->
                val target = com.example.engine.TranslationTextHelper.extractWrittenWord("", previewText)
                if (target == null) {
                    "اكتب كلمة أولاً لترجمتها"
                } else {
                    val res = com.example.engine.OfflineBilingualDictionary.translate(target.word, dir)
                    if (res.isNotBlank() && res != target.word) {
                        previewText = previewText.dropLast(target.deleteLengthBeforeCursor) + res + target.trailingSpace
                        "✓ ${target.word} ← $res"
                    } else {
                        "${target.word} → $res"
                    }
                }
            },
            onTranslateAllText = { dir ->
                val clean = previewText.trim()
                if (clean.isEmpty()) {
                    "اكتب نصاً أولاً لترجمته"
                } else {
                    val res = com.example.engine.OfflineBilingualDictionary.translate(clean, dir)
                    if (res.isNotBlank() && res != clean) {
                        previewText = res
                        "✓ تمت ترجمة النص بالكامل"
                    } else {
                        res
                    }
                }
            },
            onGetBeforeCursorText = { previewText },
            onApplyLiveTranslation = { oldLen, newText ->
                val kept = if (oldLen >= previewText.length) "" else previewText.dropLast(oldLen)
                previewText = (kept + newText).takeLast(60)
            },
            onAdjustKeyboardHeight = { delta ->
                currentOnHeightChange(
                    (currentSizeDraft.keyboardHeightDp + delta).coerceIn(
                        com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
                        com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
                    )
                )
            },
            onSetKeyboardHeight = { heightDp ->
                currentOnHeightChange(
                    heightDp.coerceIn(
                        com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
                        com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
                    )
                )
            },
            onSelectKeyboardTheme = { themeId -> currentOnSelectKeyboardTheme(themeId) },
            onOpenSettings = {}
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "title", contentType = "header") {
                Text(
                    text = "تخصيص الحجم والخلفية",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            // Live Real-Time Preview reflecting BOTH size & background drafts
            item(key = "live_preview", contentType = "preview") {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                            MaterialTheme.shapes.large
                        )
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "معاينة مباشرة أثناء التعديل",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (previewText.isEmpty()) "اسحب المسافة لتبديل اللغة" else previewText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        ImeKeyboardPanel(
                            settings = previewSettings,
                            suggestions = previewSuggestions,
                            clipboardItems = clipboardItems,
                            imeActionLabel = "إرسال",
                            arabicInkModelState = InkModelState.READY,
                            englishInkModelState = InkModelState.READY,
                            isPreviewMode = true,
                            callbacks = previewCallbacks,
                            modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        )
                    }
                }
            }

            // Keyboard Size Controls
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(AppIcons.AspectRatio, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("تغيير حجم لوحة المفاتيح", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }

                        SliderSettingRow(
                            label = "ارتفاع لوحة المفاتيح الموحّد (للكيبورد والإيموجي وكل الأدوات)",
                            valueText = "${sizeDraft.keyboardHeightDp.roundToInt()} dp",
                            value = sizeDraft.keyboardHeightDp,
                            range = com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP..com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP,
                            testTag = "slider_height",
                            onValueChange = onHeightChange
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onHeightChange(
                                        (sizeDraft.keyboardHeightDp - 5f).coerceIn(
                                            com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
                                            com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_height_minus")
                            ) {
                                Text("− تصغير", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    onHeightChange(
                                        (sizeDraft.keyboardHeightDp + 5f).coerceIn(
                                            com.example.data.preferences.DefaultKeyboardSizes.MIN_HEIGHT_DP,
                                            com.example.data.preferences.DefaultKeyboardSizes.MAX_HEIGHT_DP
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_height_plus")
                            ) {
                                Text("+ تكبير", fontWeight = FontWeight.Bold)
                            }
                        }

                        SliderSettingRow(
                            label = "حجم أزرار الحروف",
                            valueText = "${(sizeDraft.keySizeScale * 100).roundToInt()}%",
                            value = sizeDraft.keySizeScale,
                            range = 0.75f..1.15f,
                            testTag = "slider_key_size",
                            onValueChange = onKeySizeScaleChange
                        )

                        SliderSettingRow(
                            label = "حجم الخط داخل الأزرار",
                            valueText = "${(sizeDraft.keyTextScale * 100).roundToInt()}%",
                            value = sizeDraft.keyTextScale,
                            range = 0.80f..1.60f,
                            testTag = "slider_text_scale",
                            onValueChange = onKeyTextScaleChange
                        )

                        SliderSettingRow(
                            label = "ارتفاع صف المسافة والأدوات",
                            valueText = "${sizeDraft.bottomBarHeightDp.roundToInt()} dp",
                            value = sizeDraft.bottomBarHeightDp,
                            range = 36f..62f,
                            testTag = "slider_bottom_bar_height",
                            onValueChange = onBottomBarHeightChange
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onResetSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_reset_size")
                            ) {
                                Icon(AppIcons.RestartAlt, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("استعادة الحجم الافتراضي")
                            }
                            Button(
                                onClick = onSaveSize,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_save_size")
                            ) {
                                Icon(AppIcons.Save, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("حفظ الحجم")
                            }
                        }
                    }
                }
            }

            // Background Source Selection
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("خلفية لوحة المفاتيح", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                BackgroundPreset.DEFAULT,
                                BackgroundPreset.OBSIDIAN,
                                BackgroundPreset.OASIS
                            ).forEach { preset ->
                                FilterChip(
                                    selected = bgDraft.preset == preset,
                                    onClick = { onSelectPreset(preset) },
                                    label = { Text(preset.labelAr) }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_pick_gallery_bg")
                        ) {
                            Icon(AppIcons.PhotoLibrary, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (bgDraft.preset == BackgroundPreset.CUSTOM && bgDraft.customPath.isNotEmpty()) {
                                    "تغيير الصورة المختارة من المعرض"
                                } else {
                                    "اختيار صورة من معرض الهاتف"
                                }
                            )
                        }

                        SliderSettingRow(
                            label = "درجة الضبابية (Blur)",
                            valueText = "${bgDraft.blur.roundToInt()} dp",
                            value = bgDraft.blur,
                            range = 0f..25f,
                            testTag = "slider_blur",
                            onValueChange = onBlurChange
                        )

                        SliderSettingRow(
                            label = "درجة التعتيم (Darkness)",
                            valueText = "${(bgDraft.darkness * 100).roundToInt()}%",
                            value = bgDraft.darkness,
                            range = 0f..0.85f,
                            testTag = "slider_darkness",
                            onValueChange = onDarknessChange
                        )

                        SliderSettingRow(
                            label = "وضوح الأزرار فوق الخلفية",
                            valueText = "${(bgDraft.keyOpacity * 100).roundToInt()}%",
                            value = bgDraft.keyOpacity,
                            range = 0.25f..1.0f,
                            testTag = "slider_key_opacity",
                            onValueChange = onKeyOpacityChange
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onResetBackground,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_reset_bg")
                            ) {
                                Icon(AppIcons.RestartAlt, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("إعادة الافتراضية")
                            }
                            Button(
                                onClick = onSaveBackground,
                                modifier = Modifier
                                    .weight(1.2f)
                                    .testTag("btn_save_bg")
                            ) {
                                Icon(AppIcons.Save, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("حفظ الخلفية")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag)
        )
    }
}
