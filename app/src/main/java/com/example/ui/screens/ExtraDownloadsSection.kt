package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.ExtraPackStatus
import com.example.engine.InkModelState
import com.example.engine.TranslationLanguagePack
import com.example.engine.TranslationLanguagePackItem
import com.example.engine.TranslationPackDownloadState
import com.example.ui.theme.AppIcons
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.EmeraldSuccess
import kotlin.math.roundToInt

/**
 * Organized, 100% OPTIONAL Downloads Center card for Settings:
 * - Collapsible ("مطوية") official Google Translation Language Packs section shared identically
 *   between the Floating Instant Translation Lens and the In-Keyboard Instant Translator
 *   (Arabic, Chinese, English first, followed by 12 major world languages).
 * - Individual optional extra feature packs (iOS Emoji HD, 50K Lexicon, Smart Handwriting,
 *   Offline Voice, Offline AI Proofread) with per-pack Download / Delete controls.
 */
@Composable
fun ExtraDownloadsCenterCard(
    extraPackStatus: ExtraPackStatus? = null,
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
    var translationExpanded by rememberSaveable { mutableStateOf(false) }
    var extraFeaturesExpanded by rememberSaveable { mutableStateOf(false) }

    val arInkReady = arabicInkState == InkModelState.READY
    val enInkReady = englishInkState == InkModelState.READY
    val arInkDownloading = arabicInkState == InkModelState.DOWNLOADING
    val enInkDownloading = englishInkState == InkModelState.DOWNLOADING

    val useUnifiedStatus = extraPackStatus != null
    val totalCount = if (useUnifiedStatus) extraPackStatus!!.totalCount else 4
    val readyCount = if (useUnifiedStatus) {
        extraPackStatus!!.readyCount
    } else {
        listOf(isTranslatorReady, isVoicePackReady, arInkReady, enInkReady).count { it }
    }
    val downloadedLangCount = translationLanguagePacks.count { it.isDownloaded }
        .coerceAtLeast(extraPackStatus?.downloadedTranslationCount ?: 0)
    val totalLangCount = translationLanguagePacks.size
        .coerceAtLeast(extraPackStatus?.totalTranslationCount ?: TranslationLanguagePack.entries.size)
    val anyLangDownloading = translationLanguagePacks.any { it.isDownloading } ||
        (extraPackStatus?.anyTranslationDownloading == true)

    val allReady = readyCount == totalCount
    val anyReady = readyCount > 0 || downloadedLangCount > 0
    val isDownloading = if (useUnifiedStatus) {
        extraPackStatus!!.isDownloading
    } else {
        isTranslatorDownloading || isVoicePackDownloading || arInkDownloading || enInkDownloading
    }
    val combinedProgress = if (useUnifiedStatus) {
        extraPackStatus!!.overallProgress
    } else {
        (
            (if (isTranslatorReady) 1f else if (isTranslatorDownloading) 0.5f else 0f) +
                (if (isVoicePackReady) 1f else voicePackProgress.coerceIn(0f, 1f)) +
                (if (arInkReady) 1f else if (arInkDownloading) 0.5f else 0f) +
                (if (enInkReady) 1f else if (enInkDownloading) 0.5f else 0f)
            ) / 4f
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (allReady) EmeraldSuccess.copy(alpha = 0.5f) else ElectricSky.copy(alpha = 0.45f),
                shape = MaterialTheme.shapes.large
            )
            .testTag("card_extra_offline_pack")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            ElectricSky.copy(alpha = 0.09f),
                            ChampagneGold.copy(alpha = 0.05f)
                        )
                    )
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Card Header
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
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (allReady) EmeraldSuccess.copy(alpha = 0.16f)
                                else ElectricSky.copy(alpha = 0.16f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (allReady) Icons.Default.CheckCircle else AppIcons.CloudDownload,
                            contentDescription = "مركز التنزيلات الاختيارية",
                            tint = if (allReady) EmeraldSuccess else ElectricSky,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "التنزيلات والميزات الإضافية",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                color = ChampagneGold.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "اختياري",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ChampagneGold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val sizeSuffix = extraPackStatus?.takeIf { it.installedSizeBytes > 0L }
                            ?.let { " • ${it.installedSizeFormatted}" } ?: ""
                        Text(
                            text = when {
                                isDownloading && !extraPackStatus?.statusMessage.isNullOrBlank() ->
                                    extraPackStatus!!.statusMessage!!
                                !extraPackStatus?.errorMessage.isNullOrBlank() ->
                                    extraPackStatus!!.errorMessage!!
                                allReady ->
                                    "الحزم الإضافية جاهزة ($readyCount/$totalCount$sizeSuffix) • لغات الترجمة: $downloadedLangCount/$totalLangCount"
                                else ->
                                    "التطبيق الأساسي خفيف الحجم • التنزيلات اختيارية بالكامل"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = when {
                                allReady -> EmeraldSuccess
                                !extraPackStatus?.errorMessage.isNullOrBlank() -> MaterialTheme.colorScheme.error
                                isDownloading -> ElectricSky
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                if (allReady && !isDownloading) {
                    Surface(
                        color = EmeraldSuccess.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("badge_extra_pack_downloaded")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "محمل",
                                color = EmeraldSuccess,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Compact 2-column toggle row: [ملفات الترجمة (مطوية)] | [الميزات الإضافية (مطوية)]
            val transArrowRotation by animateFloatAsState(
                targetValue = if (translationExpanded) 180f else 0f,
                label = "translation_accordion_arrow"
            )
            val featuresArrowRotation by animateFloatAsState(
                targetValue = if (extraFeaturesExpanded) 180f else 0f,
                label = "features_accordion_arrow"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (translationExpanded) {
                        ElectricSky.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .border(
                            width = 1.dp,
                            color = if (translationExpanded || downloadedLangCount > 0) {
                                ElectricSky.copy(alpha = 0.52f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            },
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { translationExpanded = !translationExpanded }
                        .testTag("btn_toggle_translation_packs")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.GTranslate,
                                contentDescription = "ملفات الترجمة",
                                tint = ElectricSky,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "ملفات الترجمة",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (anyLangDownloading) "جارٍ التحميل..." else "$downloadedLangCount/$totalLangCount لغة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (downloadedLangCount > 0) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = if (translationExpanded) "طي ملفات الترجمة" else "فتح ملفات الترجمة",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(transArrowRotation)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (extraFeaturesExpanded) {
                        ChampagneGold.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .border(
                            width = 1.dp,
                            color = if (extraFeaturesExpanded || allReady) {
                                ChampagneGold.copy(alpha = 0.52f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            },
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { extraFeaturesExpanded = !extraFeaturesExpanded }
                        .testTag("btn_toggle_feature_packs")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.AutoFixHigh,
                                contentDescription = "حزم الميزات الإضافية",
                                tint = ChampagneGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "الميزات الإضافية",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$readyCount/$totalCount حزم",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (allReady) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = if (extraFeaturesExpanded) "طي الميزات الإضافية" else "فتح الميزات الإضافية",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(featuresArrowRotation)
                        )
                    }
                }
            }

            // 1. Expandable Unified Translation Language Packs Drawer (Floating Lens + Instant Keyboard Translator)
            AnimatedVisibility(
                visible = translationExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                            .testTag("translation_packs_list"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "ملفات الترجمة الكاملة والدقيقة (مشتركة للنافذة العائمة والترجمة الفورية بدون نت — اختياري):",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricSky,
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                        )
                        val itemsToShow = translationLanguagePacks.ifEmpty {
                            TranslationLanguagePack.entries.map { TranslationLanguagePackItem(it) }
                        }
                        itemsToShow.forEach { item ->
                            TranslationLanguageRow(
                                item = item,
                                onDownload = { onDownloadTranslationLanguage(item.pack) },
                                onDelete = { onDeleteTranslationLanguage(item.pack) }
                            )
                        }
                    }
                }
            }

            // 2. Expandable Optional Extra Feature Packs Drawer (Individual Download & Delete per pack)
            AnimatedVisibility(
                visible = extraFeaturesExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val st = extraPackStatus
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                            .testTag("feature_packs_list"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OptionalFeaturePackRow(
                            title = "إيموجي آيفون HD",
                            subtitle = "أيقونات Apple عالية الدقة 64px (~4.2 MB)",
                            icon = AppIcons.Outlined.EmojiEmotions,
                            ready = st?.iosEmojiReady == true,
                            downloading = st?.iosEmojiDownloading == true,
                            downloadTag = "btn_pack_ios_emoji",
                            deleteTag = "btn_del_pack_ios_emoji",
                            onDownload = onDownloadIosEmoji,
                            onDelete = onDeleteIosEmoji
                        )
                        OptionalFeaturePackRow(
                            title = "القاموس الموسّع 50K",
                            subtitle = "50 ألف كلمة عربية وإنجليزية للتصحيح والتنبؤ (~1.2 MB)",
                            icon = AppIcons.Book,
                            ready = st?.lexiconReady ?: isTranslatorReady,
                            downloading = st?.lexiconDownloading ?: isTranslatorDownloading,
                            downloadTag = "btn_pack_lexicon",
                            deleteTag = "btn_del_pack_lexicon",
                            onDownload = onDownloadLexicon,
                            onDelete = onDeleteLexicon
                        )
                        OptionalFeaturePackRow(
                            title = "خط اليد الذكي",
                            subtitle = "التعرف على الكتابة اليدوية العربية والإنجليزية",
                            icon = AppIcons.Draw,
                            ready = st?.handwritingReady ?: (arInkReady && enInkReady),
                            downloading = st?.handwritingDownloading ?: (arInkDownloading || enInkDownloading),
                            downloadTag = "btn_pack_handwriting",
                            deleteTag = "btn_del_pack_handwriting",
                            onDownload = onDownloadHandwriting,
                            onDelete = onDeleteHandwriting
                        )
                        OptionalFeaturePackRow(
                            title = "الإملاء الصوتي بدون إنترنت",
                            subtitle = "حزمة الصوت المحلية من النظام (عربي وإنجليزي)",
                            icon = AppIcons.Mic,
                            ready = st?.voiceReady ?: isVoicePackReady,
                            downloading = st?.voiceDownloading ?: isVoicePackDownloading,
                            downloadTag = "btn_pack_voice",
                            deleteTag = "btn_del_pack_voice",
                            onDownload = onDownloadVoice,
                            onDelete = onDeleteVoice
                        )
                        OptionalFeaturePackRow(
                            title = "تصحيح Ai بدون إنترنت (النظام المزدوج)",
                            subtitle = when (st?.onDeviceAiStatus) {
                                com.example.engine.OnDeviceAiStatus.READY ->
                                    "المصحح الذكي المطوّر + Gemini Nano المحلي جاهزان معاً ✓"
                                com.example.engine.OnDeviceAiStatus.DOWNLOADING ->
                                    st.onDeviceAiLabel
                                com.example.engine.OnDeviceAiStatus.DOWNLOADABLE ->
                                    "مصحح ذكي لـ 4 لهجات + نموذج Gemini Nano متاح للتنزيل"
                                else ->
                                    "مصحح ذكي مطوّر (فصل كلمات + تقارب حروف + 4 لهجات) + دعم Gemini Nano"
                            },
                            icon = AppIcons.AutoFixHigh,
                            ready = st?.aiProofreadReady == true,
                            downloading = st?.aiProofreadDownloading == true ||
                                st?.onDeviceAiStatus == com.example.engine.OnDeviceAiStatus.DOWNLOADING,
                            downloadTag = "btn_pack_ai_proofread",
                            deleteTag = "btn_del_pack_ai_proofread",
                            onDownload = onDownloadAiProofread,
                            onDelete = onDeleteAiProofread
                        )
                    }
                }
            }

            if (isDownloading) {
                LinearProgressIndicator(
                    progress = { combinedProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
            }

            // Footer quick batch controls (optional)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!allReady) {
                    Button(
                        onClick = onDownloadAll,
                        enabled = !isDownloading,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_download_full_extra_pack")
                    ) {
                        if (isDownloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("جارٍ التحميل ${(combinedProgress * 100).roundToInt()}%")
                        } else {
                            Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (readyCount > 0) "استكمال الحزم الإضافية" else "تنزيل الحزم الإضافية (اختياري)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (anyReady && !isDownloading) {
                    OutlinedButton(
                        onClick = onDeleteAll,
                        modifier = Modifier
                            .then(if (allReady) Modifier.fillMaxWidth() else Modifier)
                            .heightIn(min = 48.dp)
                            .testTag("btn_delete_full_extra_pack")
                    ) {
                        Icon(
                            AppIcons.Outlined.DeleteOutline,
                            contentDescription = "حذف التنزيلات لتوفير المساحة",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("حذف لتوفير المساحة", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslationLanguageRow(
    item: TranslationLanguagePackItem,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val pack = item.pack
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("row_trans_lang_${pack.code}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = pack.flag,
                    style = MaterialTheme.typography.titleLarge
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = pack.packTitleAr,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.errorMessage
                            ?: "${pack.nativeName} • ${item.sizeDisplayLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.state == TranslationPackDownloadState.ERROR) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            when (item.state) {
                TranslationPackDownloadState.DOWNLOADED -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            color = EmeraldSuccess.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "محمّل ✓",
                                color = EmeraldSuccess,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("btn_del_trans_lang_${pack.code}")
                        ) {
                            Icon(
                                imageVector = AppIcons.Outlined.DeleteOutline,
                                contentDescription = "حذف ${pack.packTitleAr}",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                TranslationPackDownloadState.DOWNLOADING -> {
                    val pct = (item.progress.coerceIn(0f, 1f) * 100f).roundToInt()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = ElectricSky
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricSky
                        )
                    }
                }

                TranslationPackDownloadState.NOT_DOWNLOADED,
                TranslationPackDownloadState.ERROR -> {
                    FilledTonalButton(
                        onClick = onDownload,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_dl_trans_lang_${pack.code}")
                    ) {
                        Icon(
                            imageVector = AppIcons.Download,
                            contentDescription = "تنزيل ${pack.packTitleAr}",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (item.state == TranslationPackDownloadState.ERROR) "إعادة" else "تنزيل",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionalFeaturePackRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    ready: Boolean,
    downloading: Boolean,
    downloadTag: String,
    deleteTag: String,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (ready) EmeraldSuccess else ElectricSky,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            when {
                ready -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            color = EmeraldSuccess.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "محمّل ✓",
                                color = EmeraldSuccess,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag(deleteTag)
                        ) {
                            Icon(
                                imageVector = AppIcons.Outlined.DeleteOutline,
                                contentDescription = "حذف $title",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                downloading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = ElectricSky
                        )
                        Text(
                            text = "جارٍ...",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricSky
                        )
                    }
                }

                else -> {
                    FilledTonalButton(
                        onClick = onDownload,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(downloadTag)
                    ) {
                        Icon(
                            imageVector = AppIcons.Download,
                            contentDescription = "تنزيل $title",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تنزيل", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
