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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.LocalAiToolResult
import com.example.engine.LocalLlmModelVariant
import com.example.engine.LocalLlmStatus
import com.example.engine.LocalRewriteStyle
import com.example.engine.LocalTranslateTarget
import com.example.ui.theme.AppIcons
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.EmeraldSuccess
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Independent optional download & tools card for the standalone on-device LLM.
 * Completely separate from [ExtraDownloadsCenterCard] ("ملف الإضافات الشامل").
 *
 * Includes:
 * 1. Dual variant selector: Full `Qwen 2.5 (1.5B)` (~1.49 GB) & Lite `Qwen 3 (0.6B)` (~585 MB)
 * 2. Pause / Resume / Delete controls + Enable switch
 * 3. Auto-unload idle RAM switch (60s inactivity) for battery & performance
 * 4. Collapsible Local AI Tools drawer: one-tap style rewrite, 2-line summarizer, and contextual translator
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalLlmDownloadCard(
    status: LocalLlmStatus,
    onSelectVariant: (LocalLlmModelVariant) -> Unit = {},
    onStartDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleAutoUnloadIdle: (Boolean) -> Unit = {},
    onDelete: () -> Unit,
    onRunRewrite: suspend (String, LocalRewriteStyle) -> LocalAiToolResult = { txt, style ->
        LocalAiToolResult(txt, false, style.labelAr)
    },
    onRunSummarize: suspend (String) -> LocalAiToolResult = { txt ->
        LocalAiToolResult(txt, false, "تلخيص")
    },
    onRunContextualTranslate: suspend (String, LocalTranslateTarget) -> LocalAiToolResult = { txt, target ->
        LocalAiToolResult(txt, false, target.labelAr)
    },
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accent = ChampagneGold
    val progressPct = (status.progress * 100f).roundToInt()
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var toolsExpanded by rememberSaveable { mutableStateOf(false) }
    var toolInput by rememberSaveable { mutableStateOf("") }
    var toolRunning by remember { mutableStateOf(false) }
    var toolResult by remember { mutableStateOf<LocalAiToolResult?>(null) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (status.isInstalled && status.isEnabled) {
                    EmeraldSuccess.copy(alpha = 0.45f)
                } else {
                    accent.copy(alpha = 0.48f)
                },
                shape = MaterialTheme.shapes.large
            )
            .testTag("card_local_llm_download")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            accent.copy(alpha = 0.12f),
                            ElectricSky.copy(alpha = 0.06f)
                        )
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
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
                                if (status.isInstalled && status.isEnabled) {
                                    EmeraldSuccess.copy(alpha = 0.16f)
                                } else {
                                    accent.copy(alpha = 0.18f)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (status.isDownloading || status.isInitializing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.4.dp,
                                color = accent
                            )
                        } else {
                            Icon(
                                imageVector = if (status.isInstalled) Icons.Default.CheckCircle else AppIcons.AutoFixHigh,
                                contentDescription = "نموذج الذكاء المحلي الكامل",
                                tint = if (status.isInstalled && status.isEnabled) EmeraldSuccess else accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "نموذج الذكاء المحلي الكامل",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                !status.isDeviceSupported -> "غير مدعوم على أجهزة 32-بت"
                                status.isDownloading -> {
                                    val speedPart = if (status.speedFormatted.isNotBlank()) " • ${status.speedFormatted}" else ""
                                    "${status.downloadedFormatted} / ${status.totalFormatted}$speedPart"
                                }
                                status.isInitializing -> "جارٍ إيقاظ الذكاء المحلي..."
                                status.isInstalled && status.isEnabled -> "${status.modelName} • جاهز بدون نت أو مفاتيح ✓"
                                status.isInstalled -> "${status.modelName} (${status.totalFormatted}) • متوقف مؤقتاً"
                                status.canResume -> "تنزيل غير مكتمل (${status.downloadedFormatted} / ${status.totalFormatted})"
                                else -> "ملف مستقل • اختر النسخة الكاملة أو الخفيفة"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                !status.isDeviceSupported -> MaterialTheme.colorScheme.error
                                status.isInstalled && status.isEnabled -> EmeraldSuccess
                                status.isDownloading || status.isInitializing -> accent
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (status.isInstalled && status.isEnabled) {
                        EmeraldSuccess.copy(alpha = 0.14f)
                    } else {
                        accent.copy(alpha = 0.18f)
                    }
                ) {
                    Text(
                        text = when {
                            status.isDownloading -> "$progressPct%"
                            status.isInstalled -> "محمّل ✓"
                            else -> status.totalFormatted
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (status.isInstalled && status.isEnabled) EmeraldSuccess else accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Dual model selector: Full (1.49 GB) vs Lite (585 MB) with real device RAM recommendation
            val localContext = androidx.compose.ui.platform.LocalContext.current
            val totalRamGb = remember(localContext) {
                runCatching {
                    val am = localContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                    val info = android.app.ActivityManager.MemoryInfo()
                    am?.getMemoryInfo(info)
                    if (info.totalMem > 0L) (info.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).roundToInt() else 0
                }.getOrDefault(0)
            }
            val recommendedVariant = remember(totalRamGb) {
                if (totalRamGb in 1..5) {
                    LocalLlmModelVariant.LITE_QWEN3_0_6B
                } else {
                    LocalLlmModelVariant.FULL_QWEN25_1_5B
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LocalLlmModelVariant.entries.forEach { variant ->
                    val selected = status.selectedVariant == variant
                    val installed = status.installedVariants.contains(variant)
                    val isRecommended = totalRamGb > 0 && variant == recommendedVariant
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectVariant(variant) },
                        label = {
                            val prefix = if (installed) "✓ " else ""
                            val suffix = if (isRecommended && !installed) " • موصى به" else ""
                            Text(
                                text = "$prefix${variant.shortLabelAr}$suffix",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected || isRecommended) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chip_llm_variant_${variant.id}")
                    )
                }
            }

            val ramLine = if (totalRamGb > 0) {
                "ذاكرة جهازك: ${totalRamGb} GB — نوصي بـ «${recommendedVariant.shortLabelAr}». "
            } else {
                ""
            }
            Text(
                text = "${ramLine}النسخة الكاملة (1.49 GB، ${LocalLlmModelVariant.FULL_QWEN25_1_5B.recommendedRamAr}) للردود والدردشة، والنسخة الخفيفة (585 MB، ${LocalLlmModelVariant.LITE_QWEN3_0_6B.recommendedRamAr}) للتصحيح السريع. يعملان بدون نت أو مفاتيح.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = EmeraldSuccess.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("badge_local_llm_privacy")
            ) {
                Text(
                    text = "🔒 خصوصية كاملة: رسائلك لا تغادر هاتفك عند استخدام الوضع المحلي",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = EmeraldSuccess,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            if (status.isDownloading || (status.canResume && !status.isInstalled)) {
                LinearProgressIndicator(
                    progress = { status.progress.coerceIn(0.02f, 1f) },
                    color = accent,
                    trackColor = accent.copy(alpha = 0.18f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag("progress_local_llm")
                )
            }

            if (!status.errorMessage.isNullOrBlank()) {
                Text(
                    text = status.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (!status.statusMessage.isNullOrBlank() && !status.isDownloading) {
                Text(
                    text = status.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status.isInstalled) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!status.isInstalled) {
                if (status.isDownloading) {
                    OutlinedButton(
                        onClick = onPauseDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_pause_local_llm")
                    ) {
                        Text("إيقاف مؤقت (يمكن الاستكمال لاحقاً)", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onStartDownload,
                        enabled = status.isDeviceSupported,
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_download_local_llm")
                    ) {
                        Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (status.canResume) {
                                "استكمال تنزيل ${status.selectedVariant.shortLabelAr} (${status.downloadedFormatted})"
                            } else {
                                "تنزيل ${status.modelName} (${status.totalFormatted})"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (status.canResume) {
                        OutlinedButton(
                            onClick = onDelete,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_cancel_local_llm")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("إلغاء وحذف الملف الجزئي")
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "تفعيل النموذج المحلي تلقائياً",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "يعمل فوراً عند انقطاع الإنترنت أو تعذّر السحابة",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = status.isEnabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("switch_local_llm_enabled")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "إفراغ الذاكرة بعد دقيقة خمول",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "يحمي البطارية ويخفف استهلاك RAM عند عدم الاستخدام",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = status.autoUnloadIdleEnabled,
                        onCheckedChange = onToggleAutoUnloadIdle,
                        modifier = Modifier.testTag("switch_local_llm_auto_unload")
                    )
                }

                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_delete_local_llm")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("حذف ${status.modelName} (${status.totalFormatted})")
                }
            }

            // Always-visible live Accessibility permission status for local smart-reply screen reading
            ScreenReadPermissionStatusCard(testTagPrefix = "local_llm_screen_perm")

            // Collapsible interactive Local AI Tools drawer (rewrite styles + 2-line summarizer + contextual translate)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { toolsExpanded = !toolsExpanded }
                    .heightIn(min = 48.dp)
                    .testTag("btn_toggle_local_ai_tools")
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
                            imageVector = AppIcons.AutoFixHigh,
                            contentDescription = "أدوات الذكاء المحلي",
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "أدوات الذكاء المحلي (صياغة • تلخيص • ترجمة بالسياق)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Icon(
                        imageVector = if (toolsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (toolsExpanded) "إخفاء الأدوات" else "عرض الأدوات",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = toolsExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("local_ai_tools_panel"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = toolInput,
                        onValueChange = { toolInput = it },
                        label = { Text("اكتب جملة أو الصق محادثة طويلة...") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_local_ai_tools")
                    )

                    Text(
                        text = "إعادة صياغة بلمسة زر:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LocalRewriteStyle.entries.forEach { style ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = accent.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = !toolRunning && toolInput.isNotBlank()) {
                                        scope.launch {
                                            toolRunning = true
                                            toolResult = onRunRewrite(toolInput, style)
                                            toolRunning = false
                                        }
                                    }
                                    .testTag("btn_local_rewrite_${style.id}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = style.labelAr,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    Button(
                        onClick = {
                            scope.launch {
                                toolRunning = true
                                toolResult = onRunSummarize(toolInput)
                                toolRunning = false
                            }
                        },
                        enabled = !toolRunning && toolInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_local_summarize")
                    ) {
                        Text(
                            text = if (toolRunning) "جارٍ المعالجة..." else "تلخيص المحادثة بسطرين",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "الترجمة الذكية بالسياق (بدون نت):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ElectricSky
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LocalTranslateTarget.entries.forEach { target ->
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        toolRunning = true
                                        toolResult = onRunContextualTranslate(toolInput, target)
                                        toolRunning = false
                                    }
                                },
                                enabled = !toolRunning && toolInput.isNotBlank(),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_local_translate_${target.code}")
                            ) {
                                Text(target.labelAr, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    toolResult?.let { result ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("local_ai_tool_result_box")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = result.badgeAr,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (result.usedLocalLlm) EmeraldSuccess else accent
                                    )
                                    TextButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(result.outputText))
                                            onShowMessage("تم نسخ النتيجة إلى الحافظة")
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("نسخ")
                                    }
                                }
                                Text(
                                    text = result.outputText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
