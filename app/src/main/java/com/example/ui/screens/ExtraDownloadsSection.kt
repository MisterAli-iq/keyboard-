package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.ExtraPackStatus
import com.example.engine.InkModelState
import com.example.engine.TranslationLanguagePack
import com.example.engine.TranslationLanguagePackItem
import com.example.ui.theme.AppIcons
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.EmeraldSuccess
import kotlin.math.roundToInt

/**
 * Unified, single-pack optional add-on downloads card ("ملف الإضافات الشامل").
 *
 * Bundles EVERYTHING into one simple optional file with one download/delete button:
 * - 4 offline translation languages ONLY (العربية، الإنجليزية، الصينية، الصينية المبسطة)
 * - iOS Emoji HD pack
 * - Extended 50K Arabic/English Lexicon
 * - Smart Handwriting pack
 * - Offline Voice Dictation pack
 * - Offline AI Proofread + Gemini Nano support
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtraDownloadsCenterCard(
    extraPackStatus: ExtraPackStatus?,
    translationLanguagePacks: List<TranslationLanguagePackItem> = emptyList(),
    isTranslatorReady: Boolean = false,
    isTranslatorDownloading: Boolean = false,
    isVoicePackReady: Boolean = false,
    isVoicePackDownloading: Boolean = false,
    voicePackProgress: Float = 0f,
    arabicInkState: InkModelState = InkModelState.NOT_DOWNLOADED,
    englishInkState: InkModelState = InkModelState.NOT_DOWNLOADED,
    onDownloadTranslationLanguage: (TranslationLanguagePack) -> Unit = {},
    onDeleteTranslationLanguage: (TranslationLanguagePack) -> Unit = {},
    onDownloadIosEmoji: () -> Unit = {},
    onDeleteIosEmoji: () -> Unit = {},
    onDownloadLexicon: () -> Unit = {},
    onDeleteLexicon: () -> Unit = {},
    onDownloadHandwriting: () -> Unit = {},
    onDeleteHandwriting: () -> Unit = {},
    onDownloadVoice: () -> Unit = {},
    onDeleteVoice: () -> Unit = {},
    onDownloadAiProofread: () -> Unit = {},
    onDeleteAiProofread: () -> Unit = {},
    onDownloadAll: () -> Unit = {},
    onDeleteAll: () -> Unit = {}
) {
    var detailsExpanded by rememberSaveable { mutableStateOf(false) }

    val status = extraPackStatus ?: ExtraPackStatus()
    val effectiveLanguages = remember(translationLanguagePacks) {
        if (translationLanguagePacks.isNotEmpty()) {
            translationLanguagePacks
        } else {
            TranslationLanguagePack.entries.map { TranslationLanguagePackItem(it) }
        }
    }
    val downloadedLangCount = effectiveLanguages.count { it.isDownloaded }
        .coerceAtLeast(status.downloadedTranslationCount)
    val totalLangCount = TranslationLanguagePack.entries.size
    val translationsReady = downloadedLangCount >= totalLangCount && totalLangCount > 0
    val isDownloading = status.isDownloading || status.anyTranslationDownloading
    val allReady = status.allReady && translationsReady
    val anyReady = status.anyReady || downloadedLangCount > 0
    val progressPct = (status.overallProgress.coerceIn(0f, 1f) * 100f).roundToInt()

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (allReady) EmeraldSuccess.copy(alpha = 0.45f) else ElectricSky.copy(alpha = 0.42f),
                shape = MaterialTheme.shapes.large
            )
            .testTag("card_extra_downloads_center")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            ElectricSky.copy(alpha = 0.10f),
                            ChampagneGold.copy(alpha = 0.05f)
                        )
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Unified header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (allReady) EmeraldSuccess.copy(alpha = 0.16f)
                                else ElectricSky.copy(alpha = 0.16f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isDownloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.4.dp,
                                color = ElectricSky
                            )
                        } else {
                            Icon(
                                imageVector = if (allReady) Icons.Default.CheckCircle else AppIcons.CloudDownload,
                                contentDescription = "ملف الإضافات الشامل",
                                tint = if (allReady) EmeraldSuccess else ElectricSky,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "ملف الإضافات الشامل",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                isDownloading -> status.statusMessage ?: "جارٍ تنزيل ملف الإضافات الشامل ($progressPct%)..."
                                allReady -> "محمّل وجاهز بالكامل (${status.installedSizeFormatted}) ✓"
                                anyReady -> "محمّل جزئياً (${status.readyCount}/${status.totalCount}) • اضغط للاستكمال"
                                else -> "ملف واحد اختياري يضم الترجمة وكل إضافات التطبيق"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                allReady -> EmeraldSuccess
                                isDownloading -> ElectricSky
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (allReady) EmeraldSuccess.copy(alpha = 0.14f) else ElectricSky.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = when {
                            isDownloading -> "$progressPct%"
                            allReady -> "محمّل ✓"
                            else -> "اختياري"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (allReady) EmeraldSuccess else ElectricSky,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Friendly single summary of everything included inside this single add-on pack
            Text(
                text = "يشمل بملف واحد: ترجمة 4 لغات (العربية، الإنجليزية، الصينية، الصينية المبسطة) + إيموجي آيفون + القاموس 50K + خط اليد + الصوت وتصحيح Ai بدون نت.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Compact status chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                UnifiedPackStatusChip(
                    label = "الترجمة ($downloadedLangCount/$totalLangCount)",
                    ready = translationsReady,
                    downloading = status.anyTranslationDownloading
                )
                UnifiedPackStatusChip("إيموجي آيفون", status.iosEmojiReady, status.iosEmojiDownloading)
                UnifiedPackStatusChip("القاموس 50K", status.lexiconReady, status.lexiconDownloading)
                UnifiedPackStatusChip("خط اليد", status.handwritingReady, status.handwritingDownloading)
                UnifiedPackStatusChip("الصوت بدون نت", status.voiceReady, status.voiceDownloading)
                UnifiedPackStatusChip("تصحيح Ai", status.aiProofreadReady, status.aiProofreadDownloading)
            }

            if (isDownloading) {
                LinearProgressIndicator(
                    progress = { status.overallProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag("progress_all_extra_packs")
                )
            }

            if (!status.errorMessage.isNullOrBlank()) {
                Text(
                    text = status.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            // Single unified primary action button
            if (!allReady) {
                Button(
                    onClick = onDownloadAll,
                    enabled = !isDownloading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_download_all_extra_packs")
                ) {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isDownloading -> "جارٍ التنزيل ($progressPct%)..."
                            anyReady -> "استكمال تنزيل ملف الإضافات الشامل"
                            else -> "تنزيل ملف الإضافات الشامل"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (anyReady && !isDownloading) {
                OutlinedButton(
                    onClick = onDeleteAll,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_delete_all_extra_packs")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("حذف ملف الإضافات لتوفير المساحة (${status.installedSizeFormatted})")
                }
            }

            // Collapsible contents preview (kept collapsed by default for simplicity)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { detailsExpanded = !detailsExpanded }
                    .heightIn(min = 48.dp)
                    .testTag("btn_toggle_pack_details")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.GTranslate,
                            contentDescription = "تفاصيل الملف الإضافي",
                            tint = ElectricSky,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "محتويات ملف الإضافات الشامل",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Icon(
                        imageVector = if (detailsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (detailsExpanded) "إخفاء التفاصيل" else "عرض التفاصيل",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = detailsExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .testTag("unified_pack_details_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "لغات الترجمة المضمّنة (4 لغات):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ElectricSky
                    )
                    effectiveLanguages.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("row_trans_lang_${item.pack.code}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${item.pack.flag} ${item.pack.languageNameAr} (${item.pack.nativeName})",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = when {
                                    item.isDownloaded -> "جاهز ✓"
                                    item.isDownloading -> "${(item.progress * 100).roundToInt()}%"
                                    else -> "ضمن الملف"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (item.isDownloaded) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    Text(
                        text = "الإضافات المضمّنة:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ElectricSky
                    )
                    UnifiedDetailRow("إيموجي آيفون HD", status.iosEmojiReady)
                    UnifiedDetailRow("القاموس الموسّع 50K", status.lexiconReady)
                    UnifiedDetailRow("خط اليد الذكي (عربي / إنجليزي)", status.handwritingReady)
                    UnifiedDetailRow("الإملاء الصوتي بدون نت", status.voiceReady)
                    UnifiedDetailRow("تصحيح Ai بدون نت + دعم Gemini Nano", status.aiProofreadReady)
                }
            }
        }
    }
}

@Composable
private fun UnifiedPackStatusChip(
    label: String,
    ready: Boolean,
    downloading: Boolean
) {
    val tint: Color = when {
        ready -> EmeraldSuccess
        downloading -> ElectricSky
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = tint.copy(alpha = if (ready || downloading) 0.14f else 0.08f)
    ) {
        Text(
            text = if (ready) "✓ $label" else label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (ready) FontWeight.Bold else FontWeight.Medium,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun UnifiedDetailRow(
    title: String,
    ready: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "• $title",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = if (ready) "جاهز ✓" else "ضمن الملف",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (ready) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
