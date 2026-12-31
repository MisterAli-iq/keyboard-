package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.preferences.MrCaptureLanguageSwap
import com.example.data.preferences.MrCaptureSourceLanguage
import com.example.data.preferences.MrCaptureTargetLanguage
import com.example.data.preferences.MrGestureSettings
import com.example.data.preferences.MrPostCaptureAction
import com.example.data.preferences.MrSwipeSensitivity
import com.example.overlay.MrScreenCaptureAccessibilityService
import kotlin.math.roundToInt

/**
 * Full persistent settings panel for Mr button gestures (fast swipe down -> Tools Grid,
 * long-press + drag up -> floating screen-text capture & pin) and notification shortcut.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MrCaptureSettingsContent(
    mr: MrGestureSettings,
    onUpdateMrSettings: ((MrGestureSettings) -> MrGestureSettings) -> Unit,
    onSetShowFirstUseHint: (Boolean) -> Unit,
    onToggleNotificationShortcut: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val permanentCaptureSupported = remember { MrScreenCaptureAccessibilityService.isSupportedOnDevice() }
    var permanentCaptureEnabled by remember {
        mutableStateOf(
            MrScreenCaptureAccessibilityService.isReady() ||
                MrScreenCaptureAccessibilityService.isEnabledInSettings(context)
        )
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permanentCaptureEnabled = MrScreenCaptureAccessibilityService.isReady() ||
                    MrScreenCaptureAccessibilityService.isEnabledInSettings(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // --- 0. Permanent One-Time Screen Capture Permission (Android 11+) ---
        if (permanentCaptureSupported) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (permanentCaptureEnabled) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_mr_permanent_screen_capture")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "إذن التقاط الشاشة الدائم (مرة واحدة)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (permanentCaptureEnabled) "مفعّل دائم ✓" else "غير مفعّل",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (permanentCaptureEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Text(
                        text = if (permanentCaptureEnabled) {
                            "النظام يتذكر إذن التقاط الشاشة للترجمة العائمة بشكل دائم ولن يُعاد طلبه مجدداً حتى بعد قفل الشاشة أو إغلاق النافذة."
                        } else {
                            "فعّل «ترجمة Mr العائمة (إذن دائم)» مرة واحدة فقط من إمكانية الوصول ليتذكر النظام الإذن دائماً دون تكرار طلب تسجيل الشاشة."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (permanentCaptureEnabled) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        MrScreenCaptureAccessibilityService.buildOpenAccessibilitySettingsIntent(context)
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_mr_permanent_screen_capture")
                        ) {
                            Text("إدارة الإذن الدائم في إمكانية الوصول")
                        }
                    } else {
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        MrScreenCaptureAccessibilityService.buildOpenAccessibilitySettingsIntent(context)
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_mr_permanent_screen_capture")
                        ) {
                            Text("تفعيل دائم مرة واحدة فقط")
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        }

        // --- 1. Fast Swipe Down -> Tools Grid ---
        MrSettingsSwitchRow(
            title = "السحب السريع للأسفل لفتح الأدوات",
            subtitle = "اسحب زر Mr سحبة سريعة وقصيرة للأسفل لفتح شبكة الأدوات (لا يتأثر بالنقر أو السحب البطيء)",
            checked = mr.swipeDownToolsEnabled,
            onCheckedChange = { enabled ->
                onUpdateMrSettings { it.copy(swipeDownToolsEnabled = enabled) }
            },
            testTag = "switch_mr_swipe_down"
        )

        if (mr.swipeDownToolsEnabled) {
            Text(
                text = "حساسية السحب للأسفل",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MrSwipeSensitivity.entries.forEach { sensitivity ->
                    FilterChip(
                        selected = mr.swipeDownSensitivity == sensitivity,
                        onClick = {
                            onUpdateMrSettings { it.copy(swipeDownSensitivity = sensitivity) }
                        },
                        label = { Text(sensitivity.labelAr) },
                        modifier = Modifier.testTag("chip_mr_sensitivity_${sensitivity.code}")
                    )
                }
            }

            MrSettingsSliderRow(
                title = "سرعة السحب المطلوبة",
                valueLabel = "${mr.swipeDownMinVelocityDpPerSec.roundToInt()} dp/ث",
                value = mr.swipeDownMinVelocityDpPerSec.coerceIn(80f, 1200f),
                valueRange = 80f..1200f,
                onValueChange = { v ->
                    onUpdateMrSettings { it.copy(swipeDownMinVelocityDpPerSec = v) }
                },
                testTag = "slider_mr_swipe_velocity"
            )

            MrSettingsSliderRow(
                title = "مسافة السحب المطلوبة",
                valueLabel = "${mr.swipeDownMinDistanceDp.roundToInt()} dp",
                value = mr.swipeDownMinDistanceDp.coerceIn(10f, 60f),
                valueRange = 10f..60f,
                onValueChange = { d ->
                    onUpdateMrSettings { it.copy(swipeDownMinDistanceDp = d) }
                },
                testTag = "slider_mr_swipe_distance"
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // --- 2. Long Press + Drag Up -> Floating Screen-Text Capture & Pin ---
        MrSettingsSwitchRow(
            title = "الضغط المطول والسحب للأعلى لالتقاط النص",
            subtitle = "فصل زر Mr وتحريكه فوق الشاشة لالتقاط النص أو الصور، أو إفلاته على زر التثبيت",
            checked = mr.longPressDragCaptureEnabled,
            onCheckedChange = { enabled ->
                onUpdateMrSettings { it.copy(longPressDragCaptureEnabled = enabled) }
            },
            testTag = "switch_mr_long_press_drag"
        )

        MrSettingsSliderRow(
            title = "مدة الضغط المطول قبل السحب",
            valueLabel = "${mr.longPressDurationMs} مللي ثانية",
            value = mr.longPressDurationMs.toFloat(),
            valueRange = 200f..800f,
            onValueChange = { ms ->
                onUpdateMrSettings { it.copy(longPressDurationMs = ms.roundToInt().toLong()) }
            },
            testTag = "slider_mr_long_press_duration"
        )

        MrSettingsSliderRow(
            title = "حجم منطقة التقاط النص",
            valueLabel = "${mr.captureBoxSizeDp.roundToInt()} dp",
            value = mr.captureBoxSizeDp,
            valueRange = 120f..320f,
            onValueChange = { size ->
                onUpdateMrSettings { it.copy(captureBoxSizeDp = size) }
            },
            testTag = "slider_mr_capture_box_size"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // --- 3. Default Post-Capture Action & Translation Language ---
        Text(
            text = "الإجراء الافتراضي بعد التقاط النص",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MrPostCaptureAction.entries.forEach { action ->
                FilterChip(
                    selected = mr.defaultPostCaptureAction == action,
                    onClick = {
                        onUpdateMrSettings { it.copy(defaultPostCaptureAction = action) }
                    },
                    label = { Text(action.shortLabelAr) },
                    modifier = Modifier.testTag("chip_mr_post_action_${action.code}")
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "لغات الترجمة العائمة (${mr.captureSourceLanguage.shortLabelAr} ← ${mr.captureTargetLanguage.shortLabelAr})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = {
                    val (newSource, newTarget) = MrCaptureLanguageSwap.swap(
                        mr.captureSourceLanguage,
                        mr.captureTargetLanguage
                    )
                    onUpdateMrSettings {
                        it.copy(
                            captureSourceLanguage = newSource,
                            captureTargetLanguage = newTarget
                        )
                    }
                },
                modifier = Modifier.testTag("btn_mr_swap_languages")
            ) {
                Text("⇄ عكس")
            }
        }

        Text(
            text = "من لغة (المصدر)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MrCaptureSourceLanguage.entries.forEach { src ->
                FilterChip(
                    selected = mr.captureSourceLanguage == src,
                    onClick = {
                        onUpdateMrSettings { it.copy(captureSourceLanguage = src) }
                    },
                    label = { Text(src.shortLabelAr) },
                    modifier = Modifier.testTag("chip_mr_source_lang_${src.code}")
                )
            }
        }

        Text(
            text = "إلى لغة (الترجمة)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MrCaptureTargetLanguage.entries.forEach { lang ->
                FilterChip(
                    selected = mr.captureTargetLanguage == lang,
                    onClick = {
                        onUpdateMrSettings { it.copy(captureTargetLanguage = lang) }
                    },
                    label = { Text(lang.shortLabelAr) },
                    modifier = Modifier.testTag("chip_mr_target_lang_${lang.code}")
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // --- 4. Floating Orb Appearance, Haptics, Persistence & Notification Shortcut ---
        MrSettingsSwitchRow(
            title = "الاهتزاز عند بدء السحب والتثبيت والتقاط النص",
            subtitle = "تنبيه لمسي خفيف يميز تفعيل الضغط المطول والتثبيت والالتقاط",
            checked = mr.captureHapticsEnabled,
            onCheckedChange = { enabled ->
                onUpdateMrSettings { it.copy(captureHapticsEnabled = enabled) }
            },
            testTag = "switch_mr_haptics"
        )

        MrSettingsSliderRow(
            title = "حجم زر Mr العائم",
            valueLabel = "${mr.floatingButtonSizeDp.roundToInt()} dp",
            value = mr.floatingButtonSizeDp,
            valueRange = 44f..72f,
            onValueChange = { sz ->
                onUpdateMrSettings { it.copy(floatingButtonSizeDp = sz) }
            },
            testTag = "slider_mr_floating_size"
        )

        MrSettingsSliderRow(
            title = "شفافية زر Mr العائم",
            valueLabel = "${(mr.floatingButtonAlpha * 100f).roundToInt()}%",
            value = mr.floatingButtonAlpha,
            valueRange = 0.45f..1.0f,
            onValueChange = { alpha ->
                onUpdateMrSettings { it.copy(floatingButtonAlpha = alpha) }
            },
            testTag = "slider_mr_floating_alpha"
        )

        MrSettingsSwitchRow(
            title = "بقاء الزر العائم بعد إغلاق الكيبورد",
            subtitle = "يستمر زر Mr المثبّت بالعمل فوق التطبيقات حتى بعد إخفاء الكيبورد",
            checked = mr.keepFloatingAfterKeyboardClose,
            onCheckedChange = { keep ->
                onUpdateMrSettings { it.copy(keepFloatingAfterKeyboardClose = keep) }
            },
            testTag = "switch_mr_keep_floating"
        )

        MrSettingsSwitchRow(
            title = "إضافة زر Mr إلى مركز التحكم",
            subtitle = "إضافة زر (ترجمة Mr) في لوحة الأدوات بمركز التحكم السريع بدلاً من شريط الإشعارات لتشغيل وإخفاء مربع الترجمة العائم",
            checked = mr.notificationShortcutEnabled,
            onCheckedChange = onToggleNotificationShortcut,
            testTag = "switch_mr_notification_shortcut"
        )

        MrSettingsSwitchRow(
            title = "إظهار تلميح شرح وظائف زر Mr",
            subtitle = "يعرض شريطاً مختصراً يشرح النقر والسحب للأسفل والالتقاط العائم مع إمكانية إخفائه",
            checked = mr.showFirstUseHint && !mr.firstUseHintDismissed,
            onCheckedChange = onSetShowFirstUseHint,
            testTag = "switch_mr_first_use_hint"
        )
    }
}

@Composable
private fun MrSettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun MrSettingsSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
