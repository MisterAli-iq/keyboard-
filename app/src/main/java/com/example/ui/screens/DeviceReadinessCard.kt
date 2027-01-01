package com.example.ui.screens

import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.PersonalGeminiClient
import com.example.data.ai.configureAppCheck
import com.example.engine.LocalLlmModelManager
import com.example.engine.MrCapturedTextBridge
import com.example.overlay.MrScreenCaptureAccessibilityService
import com.example.ui.theme.AppIcons
import com.example.ui.theme.EmeraldSuccess
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private enum class ReadinessLevel { OK, WARN, FAIL }

private data class ReadinessRowData(
    val titleAr: String,
    val detailAr: String,
    val level: ReadinessLevel
)

private data class DeviceReadinessReport(
    val screenRead: ReadinessRowData,
    val localLlm: ReadinessRowData,
    val cloudAppCheck: ReadinessRowData,
    val needsAccessibilityHelp: Boolean
)

/**
 * On-demand real-device diagnostic card that checks the 3 exact pillars that behave differently
 * between an emulator and a physical phone:
 * 1. AccessibilityService / MediaProjection screen reading (plus Android 13-16 Restricted Settings).
 * 2. Local LiteRT-LM native engine + installed model on the phone's actual CPU ABI.
 * 3. Firebase App Check / reCAPTCHA cloud verification status.
 *
 * Zero cold-start cost: probes run strictly on IO/Default threads only when the user taps the button.
 */
@Composable
fun DeviceReadinessCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<DeviceReadinessReport?>(null) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_device_readiness"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "فحص الجاهزية على جهازك",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "يكشف فوراً سبب توقف قراءة الشاشة أو الذكاء المحلي أو السحابة على هاتفك.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = {
                    if (isRunning) return@Button
                    isRunning = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runDeviceReadinessProbe(context.applicationContext)
                        }
                        report = result
                        isRunning = false
                    }
                },
                enabled = !isRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_run_device_readiness_check")
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("جارٍ الفحص...")
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (report == null) "تشغيل الفحص الآن" else "إعادة الفحص")
                }
            }

            report?.let { current ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ReadinessStatusRow(current.screenRead, testTag = "readiness_row_screen")
                ReadinessStatusRow(current.localLlm, testTag = "readiness_row_local")
                ReadinessStatusRow(current.cloudAppCheck, testTag = "readiness_row_cloud")

                if (current.needsAccessibilityHelp) {
                    Text(
                        text = "ملاحظة لهواتف أندرويد 13–16: عند تثبيت التطبيق خارج المتجر افتح «معلومات التطبيق ← القائمة ⋮ ← السماح بالإعدادات المقيّدة» ثم فعّل الخدمة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        MrScreenCaptureAccessibilityService.buildOpenAccessibilitySettingsIntent(context)
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_readiness_open_a11y")
                        ) {
                            Text("إمكانية الوصول", maxLines = 1)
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
                                .testTag("btn_readiness_open_app_info")
                        ) {
                            Text("معلومات التطبيق", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessStatusRow(
    item: ReadinessRowData,
    testTag: String
) {
    val tint = when (item.level) {
        ReadinessLevel.OK -> EmeraldSuccess
        ReadinessLevel.WARN -> Color(0xFFF59E0B)
        ReadinessLevel.FAIL -> MaterialTheme.colorScheme.error
    }
    val icon = when (item.level) {
        ReadinessLevel.OK -> Icons.Default.CheckCircle
        ReadinessLevel.WARN -> Icons.Default.Warning
        ReadinessLevel.FAIL -> Icons.Default.Close
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.titleAr,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = item.detailAr,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private suspend fun runDeviceReadinessProbe(context: Context): DeviceReadinessReport {
    // 1. Screen reading & AccessibilityService
    val a11yReady = MrScreenCaptureAccessibilityService.isReady()
    val a11yEnabled = MrScreenCaptureAccessibilityService.isEnabledInSettings(context)
    val hasProjection = MrCapturedTextBridge.hasMediaProjectionGrant()
    val screenRow = when {
        a11yReady -> ReadinessRowData(
            titleAr = "قراءة الشاشة وإمكانية الوصول: جاهزة",
            detailAr = "الخدمة متصلة وتقرأ النص العربي والإنجليزي بدون إنترنت وبدون إعادة طلب الإذن.",
            level = ReadinessLevel.OK
        )
        a11yEnabled -> ReadinessRowData(
            titleAr = "قراءة الشاشة: مفعّلة لكن غير متصلة",
            detailAr = "أطفئ الخدمة ثم أعد تشغيلها من إعدادات إمكانية الوصول لتتصل فوراً.",
            level = ReadinessLevel.WARN
        )
        hasProjection -> ReadinessRowData(
            titleAr = "قراءة الشاشة: إذن تصوير مؤقت فقط",
            detailAr = "يعمل سحابياً فقط ولا يستخرج نصاً للوضع المحلي. فعّل إمكانية الوصول للثبات الدائم.",
            level = ReadinessLevel.WARN
        )
        else -> ReadinessRowData(
            titleAr = "قراءة الشاشة: غير مفعّلة",
            detailAr = "لن يعمل اقتراح الردود محلياً بدون تفعيل خدمة إمكانية الوصول.",
            level = ReadinessLevel.FAIL
        )
    }

    // 2. Local LLM engine & native library
    val manager = LocalLlmModelManager.getInstance(context)
    val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "غير معروف" }
    val supported64 = manager.isDeviceSupported64Bit()
    val nativeOk = if (supported64) manager.checkNativeLibraryAvailable() else false
    val installed = manager.installedVariants()
    val localRow = when {
        !supported64 -> ReadinessRowData(
            titleAr = "الذكاء المحلي: غير مدعوم ($abi)",
            detailAr = "المعالج 32-بت ولا يدعم نماذج LiteRT-LM المحلية.",
            level = ReadinessLevel.FAIL
        )
        !nativeOk -> ReadinessRowData(
            titleAr = "الذكاء المحلي: فشل تحميل المحرك ($abi)",
            detailAr = manager.getLastLoadErrorAr() ?: "المكتبة الأصلية غير متاحة على هذا الجهاز.",
            level = ReadinessLevel.FAIL
        )
        installed.isEmpty() -> ReadinessRowData(
            titleAr = "الذكاء المحلي: المحرك جاهز ($abi) — بدون نموذج",
            detailAr = "حمّل النسخة الخفيفة (0.6B) أو الكاملة (1.5B) من البطاقة أعلاه.",
            level = ReadinessLevel.WARN
        )
        !manager.isEnabled() -> ReadinessRowData(
            titleAr = "الذكاء المحلي: محمّل لكن موقوف",
            detailAr = "فعّل مفتاح تشغيل النموذج المحلي من البطاقة أعلاه.",
            level = ReadinessLevel.WARN
        )
        else -> {
            val names = installed.joinToString(" + ") { it.shortLabelAr }
            val extraErr = manager.getLastLoadErrorAr()
            if (extraErr != null) {
                ReadinessRowData(
                    titleAr = "الذكاء المحلي: تنبيه ($names)",
                    detailAr = extraErr,
                    level = ReadinessLevel.WARN
                )
            } else {
                ReadinessRowData(
                    titleAr = "الذكاء المحلي: جاهز للعمل ($abi)",
                    detailAr = "النماذج المثبتة: $names • وضع التشغيل: ${manager.getExecutionMode().labelAr}.",
                    level = ReadinessLevel.OK
                )
            }
        }
    }

    // 3. Firebase App Check cloud attestation
    val cloudRow = probeFirebaseAppCheck(context)

    return DeviceReadinessReport(
        screenRead = screenRow,
        localLlm = localRow,
        cloudAppCheck = cloudRow,
        needsAccessibilityHelp = !a11yReady
    )
}

private suspend fun probeFirebaseAppCheck(context: Context): ReadinessRowData {
    return try {
        configureAppCheck(context, null)
        if (FirebaseApp.getApps(context).isEmpty()) {
            return ReadinessRowData(
                titleAr = "السحابة (App Check): Firebase غير مهيّأ",
                detailAr = "اعتمد على الوضع المحلي داخل الإعدادات للعمل بدون نت.",
                level = ReadinessLevel.FAIL
            )
        }
        val tokenResult = withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine<Result<String>> { cont ->
                FirebaseAppCheck.getInstance()
                    .getAppCheckToken(false)
                    .addOnSuccessListener { tok ->
                        if (cont.isActive) cont.resume(Result.success(tok.token))
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }
        }
        when {
            tokenResult == null -> ReadinessRowData(
                titleAr = "السحابة (App Check): انتهت المهلة",
                detailAr = "الاتصال بطيء أو محجوب؛ جرّب شبكة أخرى أو فعّل الوضع المحلي.",
                level = ReadinessLevel.FAIL
            )
            tokenResult.isSuccess -> ReadinessRowData(
                titleAr = "السحابة (App Check): متصلة وجاهزة",
                detailAr = "تم توثيق الجهاز بنجاح ويمكن استخدام الذكاء السحابي.",
                level = ReadinessLevel.OK
            )
            else -> {
                val err = tokenResult.exceptionOrNull() ?: IllegalStateException("خطأ تحقق")
                val diag = PersonalGeminiClient.diagnoseArabicError(
                    t = err,
                    fallbackAr = "فشل تحقق الجهاز السحابي (App Check)."
                )
                ReadinessRowData(
                    titleAr = "السحابة (App Check): مرفوضة على هذا الجهاز",
                    detailAr = diag,
                    level = ReadinessLevel.FAIL
                )
            }
        }
    } catch (t: Throwable) {
        ReadinessRowData(
            titleAr = "السحابة (App Check): غير متاحة",
            detailAr = PersonalGeminiClient.diagnoseArabicError(
                t = t,
                fallbackAr = "تعذّر اختبار الاتصال السحابي."
            ),
            level = ReadinessLevel.FAIL
        )
    }
}
