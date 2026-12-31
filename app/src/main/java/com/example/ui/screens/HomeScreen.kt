package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import com.example.engine.ExtraPackStatus
import com.example.ui.ImeStatus
import com.example.ui.theme.AppIcons
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.EmeraldSuccess
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    imeStatus: ImeStatus,
    extraPackStatus: ExtraPackStatus = ExtraPackStatus(),
    onDownloadExtraPack: () -> Unit = {}
) {
    val context = LocalContext.current
    var textTestInput by remember { mutableStateOf("") }
    var numericTestInput by remember { mutableStateOf("") }
    var usePhoneNumericMode by remember { mutableStateOf(false) }

    val isReady = imeStatus.isEnabled && imeStatus.isDefault
    val activationHeaderBrush = remember(isReady) {
        Brush.horizontalGradient(
            if (isReady) {
                listOf(EmeraldSuccess.copy(alpha = 0.14f), ElectricSky.copy(alpha = 0.08f))
            } else {
                listOf(ElectricSky.copy(alpha = 0.14f), EmeraldSuccess.copy(alpha = 0.06f))
            }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("home_screen_list"),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. تفعيل الكيبورد واختيار الكيبورد
            item(key = "activation", contentType = "activation") {
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = if (isReady) {
                                EmeraldSuccess.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            },
                            shape = MaterialTheme.shapes.extraLarge
                        )
                        .testTag("card_home_activation")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(activationHeaderBrush)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isReady) EmeraldSuccess.copy(alpha = 0.18f)
                                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Keyboard,
                                        contentDescription = "تفعيل الكيبورد",
                                        tint = if (isReady) EmeraldSuccess else MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "تفعيل واختيار الكيبورد",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Surface(
                                color = if (isReady) {
                                    EmeraldSuccess.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                },
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text(
                                    text = if (isReady) "جاهزة" else "إعداد",
                                    color = if (isReady) EmeraldSuccess else MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ActivationStepRow(
                                stepNumber = "1",
                                title = "تفعيل Mr. Keyboard من إعدادات النظام",
                                isDone = imeStatus.isEnabled,
                                buttonLabel = if (imeStatus.isEnabled) "مفعّلة" else "تفعيل الكيبورد",
                                testTag = "btn_enable_ime",
                                onClick = {
                                    context.startActivity(
                                        Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            )

                            ActivationStepRow(
                                stepNumber = "2",
                                title = "اختيار Mr. Keyboard كلوحة مفاتيح افتراضية",
                                isDone = imeStatus.isDefault,
                                buttonLabel = if (imeStatus.isDefault) "الافتراضية" else "اختيار الكيبورد",
                                testTag = "btn_select_ime",
                                onClick = {
                                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                                    imm?.showInputMethodPicker()
                                }
                            )
                        }
                    }
                }
            }

            // 1.5. الملف الإضافي التلقائي للميزات الكاملة (ينزل تلقائياً بعد التثبيت)
            item(key = "extra_pack_home", contentType = "extra_pack_home") {
                HomeExtraPackCard(
                    status = extraPackStatus,
                    onDownloadClick = onDownloadExtraPack
                )
            }

            // 2. اكتب لتجربة الكيبورد
            item(key = "text_test", contentType = "text_test") {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_home_text_test")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Keyboard,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "اكتب لتجربة الكيبورد",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedTextField(
                            value = textTestInput,
                            onValueChange = { textTestInput = it },
                            label = { Text("اكتب هنا لتجربة الكيبورد...") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            minLines = 2,
                            maxLines = 4,
                            trailingIcon = if (textTestInput.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = { textTestInput = "" },
                                        modifier = Modifier.testTag("btn_clear_text_test")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "مسح النص"
                                        )
                                    }
                                }
                            } else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("live_keyboard_test_field")
                        )
                    }
                }
            }

            // 3. تجربة طريقة عرض كتابة الأرقام (أسفل حقل تجربة الكتابة)
            item(key = "numeric_test", contentType = "numeric_test") {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = ElectricSky.copy(alpha = 0.28f),
                            shape = MaterialTheme.shapes.large
                        )
                        .testTag("card_home_numbers_test")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Calculate,
                                contentDescription = null,
                                tint = ElectricSky,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "تجربة طريقة عرض كتابة الأرقام",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Text(
                            text = "اضغط داخل الحقل لإظهار لوحة الأرقام تلقائياً ومعاينة شكل كتابتها",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NumericModeChip(
                                label = "أرقام فقط (0-9)",
                                selected = !usePhoneNumericMode,
                                testTag = "chip_numeric_mode_number",
                                onClick = { usePhoneNumericMode = false }
                            )
                            NumericModeChip(
                                label = "لوحة الهاتف",
                                selected = usePhoneNumericMode,
                                testTag = "chip_numeric_mode_phone",
                                onClick = { usePhoneNumericMode = true }
                            )
                        }

                        OutlinedTextField(
                            value = numericTestInput,
                            onValueChange = { numericTestInput = it },
                            label = {
                                Text(
                                    if (usePhoneNumericMode) {
                                        "اضغط لتجربة لوحة أرقام الهاتف..."
                                    } else {
                                        "اضغط لتجربة لوحة الأرقام فقط..."
                                    }
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (usePhoneNumericMode) KeyboardType.Phone else KeyboardType.Number
                            ),
                            singleLine = true,
                            trailingIcon = if (numericTestInput.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = { numericTestInput = "" },
                                        modifier = Modifier.testTag("btn_clear_numeric_test")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "مسح الأرقام"
                                        )
                                    }
                                }
                            } else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("numeric_keyboard_test_field")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NumericModeChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) ElectricSky.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(
                width = 1.dp,
                color = if (selected) ElectricSky.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) ElectricSky else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ActivationStepRow(
    stepNumber: String,
    title: String,
    isDone: Boolean,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isDone) Icons.Default.CheckCircle else AppIcons.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (isDone) EmeraldSuccess else MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "الخطوة $stepNumber",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (isDone) {
            OutlinedButton(
                onClick = onClick,
                modifier = Modifier.testTag(testTag)
            ) {
                Text(buttonLabel)
            }
        } else {
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag(testTag)
            ) {
                Text(buttonLabel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeExtraPackCard(
    status: ExtraPackStatus,
    onDownloadClick: () -> Unit
) {
    val allReady = status.allReady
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
            .testTag("card_home_extra_pack")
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
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (allReady) EmeraldSuccess.copy(alpha = 0.16f)
                                else ElectricSky.copy(alpha = 0.16f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (status.isDownloading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.2.dp,
                                color = ElectricSky
                            )
                        } else {
                            Icon(
                                imageVector = if (allReady) Icons.Default.CheckCircle else AppIcons.CloudDownload,
                                contentDescription = "حالة الملف الإضافي",
                                tint = if (allReady) EmeraldSuccess else ElectricSky,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "التنزيلات والميزات الإضافية (اختياري)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                status.isDownloading -> status.statusMessage ?: "جارٍ تنزيل الحزم المختارة ($progressPct%)..."
                                allReady -> "محمل (${status.readyCount}/${status.totalCount} • ${status.installedSizeFormatted}) • لغات الترجمة: ${status.downloadedTranslationCount}/${status.totalTranslationCount}"
                                status.errorMessage != null -> status.errorMessage
                                else -> "التطبيق الأساسي خفيف الحجم • الإضافات وملفات الترجمة اختيارية ويمكن تنزيلها من الإعدادات"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                allReady -> EmeraldSuccess
                                status.errorMessage != null -> MaterialTheme.colorScheme.error
                                status.isDownloading -> ElectricSky
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                Surface(
                    color = if (allReady) EmeraldSuccess.copy(alpha = 0.14f) else ElectricSky.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = when {
                            status.isDownloading -> "$progressPct%"
                            allReady -> "محمل ✓"
                            else -> "اختياري"
                        },
                        color = if (allReady) EmeraldSuccess else ElectricSky,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HomeExtraPackBadge(
                    label = "ملفات الترجمة (${status.downloadedTranslationCount}/${status.totalTranslationCount})",
                    ready = status.downloadedTranslationCount > 0,
                    downloading = status.anyTranslationDownloading
                )
                HomeExtraPackBadge("إيموجي آيفون", status.iosEmojiReady, status.iosEmojiDownloading)
                HomeExtraPackBadge("القاموس 50K", status.lexiconReady, status.lexiconDownloading)
                HomeExtraPackBadge("خط اليد الذكي", status.handwritingReady, status.handwritingDownloading)
                HomeExtraPackBadge("الصوت بدون نت", status.voiceReady, status.voiceDownloading)
                HomeExtraPackBadge("تصحيح Ai بدون نت", status.aiProofreadReady, status.aiProofreadDownloading)
            }

            if (status.isDownloading) {
                LinearProgressIndicator(
                    progress = { status.overallProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag("progress_home_extra_pack")
                )
            }

            if (!allReady && !status.isDownloading) {
                Button(
                    onClick = onDownloadClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_home_download_extra_pack")
                ) {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (status.anyReady) "استكمال التنزيلات الإضافية" else "تنزيل الميزات الإضافية (اختياري)")
                }
            }
        }
    }
}

@Composable
private fun HomeExtraPackBadge(
    label: String,
    ready: Boolean,
    downloading: Boolean
) {
    val tint = when {
        ready -> EmeraldSuccess
        downloading -> ElectricSky
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = when {
                ready -> "✓ $label • محمل"
                downloading -> "↓ $label..."
                else -> "• $label"
            },
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = if (ready || downloading) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

