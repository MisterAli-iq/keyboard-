package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.overlay.MrScreenCaptureAccessibilityService
import com.example.ui.theme.EmeraldSuccess

internal enum class ScreenReadPermissionState {
    NOT_SUPPORTED,
    READY,
    ENABLED_DISCONNECTED,
    DISABLED
}

private fun evaluateScreenReadPermissionState(context: Context): ScreenReadPermissionState {
    if (!MrScreenCaptureAccessibilityService.isSupportedOnDevice()) {
        return ScreenReadPermissionState.NOT_SUPPORTED
    }
    return when {
        MrScreenCaptureAccessibilityService.isReady() -> ScreenReadPermissionState.READY
        MrScreenCaptureAccessibilityService.isEnabledInSettings(context) ->
            ScreenReadPermissionState.ENABLED_DISCONNECTED
        else -> ScreenReadPermissionState.DISABLED
    }
}

/**
 * Compact, live (ON_RESUME-refreshed) status card showing whether the unified
 * AccessibilityService ("Mr. Keyboard — قراءة الشاشة والترجمة (إذن دائم)") is ready,
 * enabled-but-disconnected, or disabled — with direct one-tap buttons for Accessibility Settings
 * and App Info (Android 13–16 Restricted Settings).
 */
@Composable
fun ScreenReadPermissionStatusCard(
    modifier: Modifier = Modifier,
    testTagPrefix: String = "screen_read_perm"
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val serviceLabel = stringResource(R.string.mr_accessibility_capture_label)
    var state by remember { mutableStateOf(evaluateScreenReadPermissionState(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state = evaluateScreenReadPermissionState(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (state == ScreenReadPermissionState.NOT_SUPPORTED) return

    val warnAmber = Color(0xFFF59E0B)
    val accent = when (state) {
        ScreenReadPermissionState.READY -> EmeraldSuccess
        ScreenReadPermissionState.ENABLED_DISCONNECTED -> warnAmber
        ScreenReadPermissionState.DISABLED -> MaterialTheme.colorScheme.error
        ScreenReadPermissionState.NOT_SUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusBadge = when (state) {
        ScreenReadPermissionState.READY -> "جاهزة ✓"
        ScreenReadPermissionState.ENABLED_DISCONNECTED -> "تحتاج إعادة تشغيل"
        ScreenReadPermissionState.DISABLED -> "غير مفعّلة"
        ScreenReadPermissionState.NOT_SUPPORTED -> ""
    }
    val bodyText = when (state) {
        ScreenReadPermissionState.READY ->
            "الخدمة «$serviceLabel» متصلة الآن وتعمل للردود الذكية المحلية (الضغط المطوّل على Ai) والترجمة العائمة دون إعادة طلب الإذن."
        ScreenReadPermissionState.ENABLED_DISCONNECTED ->
            "الخدمة «$serviceLabel» مفعّلة لكن أوقفها النظام مؤقتاً. أطفئها ثم أعد تشغيلها من إمكانية الوصول لتتصل فوراً."
        ScreenReadPermissionState.DISABLED ->
            "لقراءة المحادثات محلياً بالضغط المطوّل على Ai أو الترجمة العائمة، فعّل «$serviceLabel» مرة واحدة فقط. على أندرويد 13–16: إذا كان الخيار مقفلاً افتح «معلومات التطبيق ← القائمة ⋮ ← السماح بالإعدادات المقيّدة»."
        ScreenReadPermissionState.NOT_SUPPORTED -> ""
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.08f),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = accent.copy(alpha = 0.38f),
                shape = RoundedCornerShape(14.dp)
            )
            .testTag("${testTagPrefix}_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (state == ScreenReadPermissionState.READY) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.Warning
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "إذن قراءة الشاشة (إمكانية الوصول)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = statusBadge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    modifier = Modifier
                        .background(accent.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state == ScreenReadPermissionState.READY) {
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
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_btn_a11y")
                    ) {
                        Text("إدارة الخدمة في إمكانية الوصول", maxLines = 1)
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
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_btn_a11y")
                    ) {
                        Text(
                            text = if (state == ScreenReadPermissionState.ENABLED_DISCONNECTED) {
                                "إعادة تشغيل الخدمة"
                            } else {
                                "فتح إمكانية الوصول"
                            },
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    MrScreenCaptureAccessibilityService.buildOpenAppInfoIntent(context)
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_btn_app_info")
                    ) {
                        Text("معلومات التطبيق", maxLines = 1)
                    }
                }
            }
        }
    }
}
