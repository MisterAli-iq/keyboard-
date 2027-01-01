package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import com.example.ui.theme.AppIcons
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ai.PersonalGeminiClient
import com.example.data.ai.PersonalGeminiConfig
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.EmeraldSuccess
import kotlinx.coroutines.launch

/**
 * Clean Settings card letting users on physical/sideloaded phones (e.g. GitHub Releases APK)
 * optionally enter a free personal Google AI Studio Gemini API key and run a live connection test.
 * When left empty, all AI features continue using Firebase AI Logic automatically.
 */
@Composable
fun PersonalGeminiConnectionCard(
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(context) {
        PersonalGeminiConfig.init(context)
    }

    val hasPersonalKey by PersonalGeminiConfig.hasPersonalKeyFlow.collectAsStateWithLifecycle()
    val maskedKey by PersonalGeminiConfig.maskedKeyFlow.collectAsStateWithLifecycle()

    var keyInput by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var testResultText by remember { mutableStateOf<String?>(null) }
    var testSucceeded by remember { mutableStateOf<Boolean?>(null) }

    val borderColor = if (hasPersonalKey) {
        EmeraldSuccess.copy(alpha = 0.45f)
    } else {
        ElectricSky.copy(alpha = 0.35f)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .testTag("card_personal_gemini_connection")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (hasPersonalKey) Icons.Default.CheckCircle else AppIcons.Security,
                        contentDescription = "اتصال جيمناي",
                        tint = if (hasPersonalKey) EmeraldSuccess else ElectricSky,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "اتصال ذكاء جيمناي (للهواتف الحقيقية)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (hasPersonalKey) {
                                "مفتاح Gemini الشخصي مفعّل ($maskedKey)"
                            } else {
                                "الوضع التلقائي (Firebase AI) — اختياري للهواتف المثبّتة من GitHub"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasPersonalKey) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (hasPersonalKey) {
                        EmeraldSuccess.copy(alpha = 0.14f)
                    } else {
                        ElectricSky.copy(alpha = 0.14f)
                    }
                ) {
                    Text(
                        text = if (hasPersonalKey) "مفتاح شخصي ✓" else "تلقائي",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (hasPersonalKey) EmeraldSuccess else ElectricSky,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "إذا ظهرت رسالة تعذّر التحقق أو تعذّر فهم المحادثة على هاتفك، احصل على مفتاح مجاني من aistudio.google.com/apikey وألصقه هنا ليعمل الرد الذكي وجيمناي مباشرة على كل الهواتف.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                singleLine = true,
                label = { Text(if (hasPersonalKey) "تغيير مفتاح Gemini الشخصي" else "مفتاح Gemini API المجاني (اختياري)") },
                placeholder = { Text("AIza...") },
                visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val pasted = clipboardManager.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotBlank()) {
                                    keyInput = pasted
                                    onShowMessage("تم لصق المفتاح — اضغط حفظ لتفعيله")
                                } else {
                                    onShowMessage("الحافظة فارغة")
                                }
                            },
                            modifier = Modifier.testTag("btn_paste_gemini_key")
                        ) {
                            Icon(
                                imageVector = AppIcons.ContentPaste,
                                contentDescription = "لصق المفتاح"
                            )
                        }
                        IconButton(
                            onClick = { showKeyText = !showKeyText },
                            modifier = Modifier.testTag("btn_toggle_gemini_key_visibility")
                        ) {
                            Icon(
                                imageVector = if (showKeyText) Icons.Default.Lock else AppIcons.AutoFixHigh,
                                contentDescription = if (showKeyText) "إخفاء المفتاح" else "إظهار المفتاح"
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_personal_gemini_key")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val trimmed = keyInput.trim()
                        if (trimmed.length < 15) {
                            onShowMessage("يرجى إدخال مفتاح Gemini صحيح أولاً")
                            return@Button
                        }
                        PersonalGeminiConfig.setApiKey(context, trimmed)
                        keyInput = ""
                        testResultText = "تم حفظ مفتاح Gemini الشخصي بنجاح ✓ اضغط «اختبار الاتصال» للتأكد."
                        testSucceeded = true
                        onShowMessage("تم تفعيل مفتاح Gemini الشخصي ✓")
                    },
                    enabled = keyInput.trim().isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_save_gemini_key")
                ) {
                    Text("حفظ المفتاح")
                }

                OutlinedButton(
                    onClick = {
                        if (isTesting) return@OutlinedButton
                        isTesting = true
                        testResultText = null
                        testSucceeded = null
                        scope.launch {
                            val res = PersonalGeminiClient.testConnection(context)
                            isTesting = false
                            res.fold(
                                onSuccess = { okMsg ->
                                    testSucceeded = true
                                    testResultText = okMsg
                                    onShowMessage(okMsg)
                                },
                                onFailure = { err ->
                                    testSucceeded = false
                                    testResultText = err.message ?: "تعذّر الاتصال بخدمة جيمناي."
                                }
                            )
                        }
                    },
                    enabled = !isTesting,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_test_gemini_connection")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("جارٍ الاختبار...")
                    } else {
                        Text("اختبار الاتصال")
                    }
                }
            }

            if (hasPersonalKey) {
                OutlinedButton(
                    onClick = {
                        PersonalGeminiConfig.clearApiKey(context)
                        testResultText = "تم حذف المفتاح الشخصي والعودة للوضع التلقائي (Firebase AI)."
                        testSucceeded = null
                        onShowMessage("تم حذف المفتاح الشخصي")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_clear_gemini_key")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إزالة المفتاح الشخصي (العودة للتلقائي)")
                }
            }

            val resultMsg = testResultText
            if (!resultMsg.isNullOrBlank()) {
                val bgColor = when (testSucceeded) {
                    true -> EmeraldSuccess.copy(alpha = 0.12f)
                    false -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                    null -> MaterialTheme.colorScheme.surfaceVariant
                }
                val txtColor = when (testSucceeded) {
                    true -> EmeraldSuccess
                    false -> MaterialTheme.colorScheme.onErrorContainer
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bgColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = resultMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = txtColor,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { testResultText = null }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق الرسالة",
                            tint = txtColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
