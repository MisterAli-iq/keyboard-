package com.example.ui.screens

import com.example.ui.theme.AppIcons

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.preferences.AiButtonPosition
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.HandwritingMode
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.KeyboardThemeId
import com.example.data.preferences.MrGestureSettings
import com.example.data.preferences.OneHandedSide
import com.example.data.preferences.PerformanceMode
import com.example.data.preferences.SoundProfile
import com.example.data.preferences.SwipeDeleteMode
import com.example.data.preferences.ToolbarToolId
import com.example.engine.ExtraPackStatus
import com.example.engine.FancyFontStyle
import com.example.engine.GoogleTranslationModelManager
import com.example.engine.InkModelState
import com.example.engine.SoundKeyKind
import com.example.engine.TranslationLanguagePack
import com.example.engine.TranslationLanguagePackItem
import com.example.ime.ComposingSyncHelper
import com.example.ime.DevicePerformanceProfile
import com.example.ime.KeyboardThemeStore
import com.example.ui.AiSuggestionsUiState
import com.example.ui.CloudSyncStatus
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.EmeraldSuccess
import kotlin.math.roundToInt

private enum class SettingsCategoryKey {
    CLOUD,
    CLIPBOARD,
    SHORTCUTS,
    LANGUAGE,
    APPEARANCE,
    SOUND,
    MR_CAPTURE,
    GESTURES_MODES,
    SMART,
    UPDATES,
    ABOUT
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAndAboutScreen(
    settings: KeyboardSettings,
    arabicInkState: InkModelState,
    englishInkState: InkModelState,
    extraPackStatus: ExtraPackStatus? = null,
    isTranslatorReady: Boolean = false,
    isTranslatorDownloading: Boolean = false,
    translatorMessage: String? = null,
    isVoicePackReady: Boolean = false,
    isVoiceArabicReady: Boolean = false,
    isVoiceEnglishReady: Boolean = false,
    isVoicePackDownloading: Boolean = false,
    voicePackProgress: Float = 0f,
    voicePackMessage: String? = null,
    userEmail: String = "",
    userDisplayName: String = "",
    syncStatus: CloudSyncStatus = CloudSyncStatus(),
    onBackupNow: () -> Unit = {},
    onRestoreNow: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onSignInRequested: () -> Unit = {},
    onLanguageChange: (KeyboardLanguage) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
    onSoundChange: (Boolean) -> Unit,
    onSoundProfileSelect: (SoundProfile) -> Unit,
    onSoundVolumeChange: (Float) -> Unit,
    onDistinctSpaceDeleteSoundChange: (Boolean) -> Unit,
    onPreviewSound: (SoundProfile, SoundKeyKind) -> Unit,
    onPredictionsChange: (Boolean) -> Unit,
    onDisableEmojiSuggestionsChange: (Boolean) -> Unit = {},
    onAiSuggestionsChange: (Boolean) -> Unit = {},
    onAiButtonPositionChange: (AiButtonPosition) -> Unit = {},
    onAiExecutionModeChange: (com.example.data.preferences.AiExecutionMode) -> Unit = {},
    aiSuggestionsUiState: AiSuggestionsUiState = AiSuggestionsUiState.Idle,
    onTestAiSuggestions: (String) -> Unit = {},
    onClearAiTest: () -> Unit = {},
    onAutoCorrectChange: (Boolean) -> Unit,
    onIraqiDialectChange: (Boolean) -> Unit,
    onHandwritingModeChange: (HandwritingMode) -> Unit,
    onSpacebarCursorSwipeChange: (Boolean) -> Unit = {},
    onBackspaceSwipeDeleteChange: (Boolean) -> Unit = {},
    onSwipeDeleteModeChange: (SwipeDeleteMode) -> Unit = {},
    onShowNumberRowChange: (Boolean) -> Unit = {},
    onShowTopBarChange: (Boolean) -> Unit = {},
    onOneHandedModeChange: (Boolean) -> Unit = {},
    onOneHandedSideChange: (OneHandedSide) -> Unit = {},
    onFloatingKeyboardChange: (Boolean) -> Unit = {},
    onFancyFontStyleChange: (FancyFontStyle) -> Unit = {},
    onIncognitoModeChange: (Boolean) -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit = {},
    onPerformanceModeChange: (PerformanceMode) -> Unit = {},
    onToolbarToolVisibleChange: (ToolbarToolId, Boolean) -> Unit = { _, _ -> },
    onMoveToolbarTool: (ToolbarToolId, Int) -> Unit = { _, _ -> },
    onResetToolbarDefault: () -> Unit = {},
    onDownloadInkModel: (KeyboardLanguage) -> Unit,
    onDownloadTranslatePack: () -> Unit = {},
    onDownloadVoicePack: () -> Unit = {},
    onDownloadAiProofreadPack: () -> Unit = {},
    translationLanguagePacks: List<TranslationLanguagePackItem> = GoogleTranslationModelManager.defaultPackItems(),
    onDownloadTranslationLanguage: (TranslationLanguagePack) -> Unit = {},
    onDeleteTranslationLanguage: (TranslationLanguagePack) -> Unit = {},
    onDownloadIosEmojiPack: () -> Unit = {},
    onDeleteIosEmojiPack: () -> Unit = {},
    onDownloadLexiconPack: () -> Unit = onDownloadTranslatePack,
    onDeleteLexiconPack: () -> Unit = {},
    onDownloadHandwritingPack: () -> Unit = { onDownloadInkModel(KeyboardLanguage.ARABIC) },
    onDeleteHandwritingPack: () -> Unit = {},
    onDeleteVoicePack: () -> Unit = {},
    onDeleteAiProofreadPack: () -> Unit = {},
    onDownloadFullExtraPack: () -> Unit = {},
    onDeleteFullExtraPack: () -> Unit = {},
    localLlmStatus: com.example.engine.LocalLlmStatus = com.example.engine.LocalLlmStatus(),
    onSelectLocalLlmVariant: (com.example.engine.LocalLlmModelVariant) -> Unit = {},
    onStartLocalLlmDownload: () -> Unit = {},
    onPauseLocalLlmDownload: () -> Unit = {},
    onToggleLocalLlmEnabled: (Boolean) -> Unit = {},
    onToggleLocalLlmAutoUnloadIdle: (Boolean) -> Unit = {},
    onDeleteLocalLlm: () -> Unit = {},
    onRunLocalRewrite: suspend (String, com.example.engine.LocalRewriteStyle) -> com.example.engine.LocalAiToolResult = { t, s ->
        com.example.engine.LocalAiToolResult(t, false, s.labelAr)
    },
    onRunLocalSummarize: suspend (String) -> com.example.engine.LocalAiToolResult = { t ->
        com.example.engine.LocalAiToolResult(t, false, "تلخيص")
    },
    onRunLocalContextualTranslate: suspend (String, com.example.engine.LocalTranslateTarget) -> com.example.engine.LocalAiToolResult = { t, tg ->
        com.example.engine.LocalAiToolResult(t, false, tg.labelAr)
    },
    onClearLearnedWords: () -> Unit,
    clipboardCount: Int = 0,
    onNavigateToThemeStore: () -> Unit,
    onNavigateToCustomization: () -> Unit,
    onNavigateToDictionaries: () -> Unit,
    onNavigateToClipboard: () -> Unit,
    onOpenClipboardFillChat: () -> Unit = onNavigateToClipboard,
    onShortcutsEnabledChange: (Boolean) -> Unit = {},
    onShortcutsAutoExpandChange: (Boolean) -> Unit = {},
    onNavigateToShortcuts: () -> Unit = {},
    onUpdateMrGestureSettings: ((MrGestureSettings) -> MrGestureSettings) -> Unit = {},
    onSetMrShowFirstUseHint: (Boolean) -> Unit = {},
    onToggleMrNotificationShortcut: (Boolean) -> Unit = {},
    initialExpandedCategoryKey: String? = null,
    onShowMessage: (String) -> Unit
) {
    var expandedCategoryName by rememberSaveable(initialExpandedCategoryKey) {
        mutableStateOf<String?>(
            when (initialExpandedCategoryKey?.lowercase()) {
                "mr_capture" -> SettingsCategoryKey.MR_CAPTURE.name
                "cloud" -> SettingsCategoryKey.CLOUD.name
                else -> SettingsCategoryKey.entries.firstOrNull {
                    it.name.equals(initialExpandedCategoryKey, ignoreCase = true)
                }?.name
            }
        )
    }
    val toggleCategory: (SettingsCategoryKey) -> Unit = { key ->
        expandedCategoryName = if (expandedCategoryName == key.name) null else key.name
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("settings_lazy_column"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Modern Compact Settings Header
            item {
                SettingsHeaderBanner(
                    settings = settings,
                    isSignedIn = userEmail.isNotBlank()
                )
            }

            // Organized Optional In-App Downloads Center (Translation Languages + Extra Features)
            item {
                ExtraDownloadsCenterCard(
                    extraPackStatus = extraPackStatus,
                    translationLanguagePacks = translationLanguagePacks,
                    isTranslatorReady = isTranslatorReady,
                    isTranslatorDownloading = isTranslatorDownloading,
                    isVoicePackReady = isVoicePackReady,
                    isVoicePackDownloading = isVoicePackDownloading,
                    voicePackProgress = voicePackProgress,
                    arabicInkState = arabicInkState,
                    englishInkState = englishInkState,
                    onDownloadTranslationLanguage = onDownloadTranslationLanguage,
                    onDeleteTranslationLanguage = { pack ->
                        onDeleteTranslationLanguage(pack)
                        onShowMessage("تم حذف ${pack.packTitleAr}")
                    },
                    onDownloadIosEmoji = onDownloadIosEmojiPack,
                    onDeleteIosEmoji = {
                        onDeleteIosEmojiPack()
                        onShowMessage("تم حذف حزمة إيموجي آيفون HD")
                    },
                    onDownloadLexicon = onDownloadLexiconPack,
                    onDeleteLexicon = {
                        onDeleteLexiconPack()
                        onShowMessage("تم حذف القاموس الموسّع 50K")
                    },
                    onDownloadHandwriting = onDownloadHandwritingPack,
                    onDeleteHandwriting = {
                        onDeleteHandwritingPack()
                        onShowMessage("تم حذف حزمة خط اليد الذكي")
                    },
                    onDownloadVoice = onDownloadVoicePack,
                    onDeleteVoice = {
                        onDeleteVoicePack()
                        onShowMessage("تم حذف حزمة الصوت بدون نت")
                    },
                    onDownloadAiProofread = onDownloadAiProofreadPack,
                    onDeleteAiProofread = {
                        onDeleteAiProofreadPack()
                        onShowMessage("تم حذف حزمة تصحيح Ai بدون نت")
                    },
                    onDownloadAll = onDownloadFullExtraPack,
                    onDeleteAll = {
                        onDeleteFullExtraPack()
                        onShowMessage("تم حذف جميع الملفات الإضافية وتوفير مساحة التخزين")
                    }
                )
            }

            // Independent full offline local LLM pack (completely separate from ExtraDownloadsCenterCard)
            item {
                LocalLlmDownloadCard(
                    status = localLlmStatus,
                    onSelectVariant = onSelectLocalLlmVariant,
                    onStartDownload = onStartLocalLlmDownload,
                    onPauseDownload = onPauseLocalLlmDownload,
                    onToggleEnabled = onToggleLocalLlmEnabled,
                    onToggleAutoUnloadIdle = onToggleLocalLlmAutoUnloadIdle,
                    onDelete = {
                        onDeleteLocalLlm()
                        onShowMessage("تم حذف نموذج الذكاء المحلي وتوفير المساحة")
                    },
                    onRunRewrite = onRunLocalRewrite,
                    onRunSummarize = onRunLocalSummarize,
                    onRunContextualTranslate = onRunLocalContextualTranslate,
                    onShowMessage = onShowMessage
                )
            }

            // 1. Cloud Sync & Account (Optional)
            item {
                val cloudSummary = if (userEmail.isBlank()) {
                    "اختياري • الوضع المحلي مفعّل"
                } else {
                    "متصل • ${userDisplayName.ifBlank { userEmail }}"
                }
                CollapsibleSettingsCategory(
                    title = "الحساب والحفظ السحابي (اختياري)",
                    summary = cloudSummary,
                    icon = AppIcons.CloudDone,
                    accentColor = ElectricSky,
                    expanded = expandedCategoryName == SettingsCategoryKey.CLOUD.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.CLOUD) },
                    testTag = "settings_cat_cloud"
                ) {
                    if (userEmail.isBlank()) {
                        Text(
                            text = "تسجيل الدخول اختياري بالكامل. يعمل التطبيق بجميع ميزاته محلياً بدون حساب، ويمكنك ربط حساب Google هنا فقط إذا رغبت بمزامنة الإعدادات والحافظة والكلمات المتعلّمة سحابياً.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onSignInRequested,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_settings_google_sign_in")
                        ) {
                            Icon(AppIcons.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تسجيل الدخول بحساب Google")
                        }
                    } else {
                        Text(
                            text = "الحساب: ${userDisplayName.ifBlank { "مستخدم Google" }} ($userEmail)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = syncStatus.errorMessage
                                ?: syncStatus.lastMessage
                                ?: "تتم مزامنة الإعدادات وسجل الحافظة والكلمات المتعلّمة تلقائياً.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (syncStatus.errorMessage != null) MaterialTheme.colorScheme.error else EmeraldSuccess
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onBackupNow,
                                enabled = !syncStatus.isSyncing,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_cloud_backup_now")
                            ) {
                                if (syncStatus.isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(AppIcons.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("حفظ سحابي")
                            }
                            OutlinedButton(
                                onClick = onRestoreNow,
                                enabled = !syncStatus.isSyncing,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_cloud_restore_now")
                            ) {
                                Icon(AppIcons.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("استعادة")
                            }
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_google_sign_out")
                        ) {
                            Icon(AppIcons.AutoMirrored.Logout, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تسجيل الخروج من Google", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // 2. Clipboard (تعبئة الحافظة وإضافة نصوص)
            item(key = "cat_clipboard") {
                val clipSummary = if (clipboardCount > 0) {
                    "$clipboardCount نص محفوظ • تعبئة سريعة بواجهة دردشة"
                } else {
                    "تعبئة الحافظة وإضافة نصوص بواجهة دردشة"
                }
                CollapsibleSettingsCategory(
                    title = "الحافظة",
                    summary = clipSummary,
                    icon = AppIcons.ContentPaste,
                    accentColor = ChampagneGold,
                    expanded = expandedCategoryName == SettingsCategoryKey.CLIPBOARD.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.CLIPBOARD) },
                    testTag = "settings_cat_clipboard"
                ) {
                    Text(
                        text = "يمكنك تعبئة الحافظة وإضافة نصوصك بسرعة عبر واجهة تشبه الدردشة مع إمكانية اختيار أي كيبورد للكتابة وحفظ النصوص بضغطة واحدة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenClipboardFillChat,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_open_clipboard_fill_chat")
                    ) {
                        Icon(AppIcons.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("تعبئة الحافظة (إضافة نصوص)")
                    }
                    OutlinedButton(
                        onClick = onNavigateToClipboard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_settings_open_clipboard_history")
                    ) {
                        Text("عرض وإدارة سجل الحافظة ($clipboardCount)")
                    }
                }
            }

            // 2.5 Text Shortcuts (إعدادات الإختصارات)
            item(key = "cat_shortcuts") {
                val shortcutsSummary = if (settings.shortcutsEnabled) {
                    "مفعّلة • ${settings.textShortcuts.size} اختصار محفوظ"
                } else {
                    "متوقفة • ${settings.textShortcuts.size} اختصار محفوظ"
                }
                CollapsibleSettingsCategory(
                    title = "إعدادات الإختصارات",
                    summary = shortcutsSummary,
                    icon = AppIcons.AutoFixHigh,
                    accentColor = ElectricSky,
                    expanded = expandedCategoryName == SettingsCategoryKey.SHORTCUTS.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.SHORTCUTS) },
                    testTag = "settings_cat_shortcuts"
                ) {
                    SettingsToggleRow(
                        title = "تفعيل الإختصارات",
                        subtitle = "استبدال الاختصارات السريعة بنصوصها الكاملة أثناء الكتابة",
                        checked = settings.shortcutsEnabled,
                        onCheckedChange = onShortcutsEnabledChange,
                        switchTag = "switch_shortcuts_enabled"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onNavigateToShortcuts)
                            .testTag("btn_manage_shortcuts")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "إدارة الإختصارات",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "إضافة أو حذف إختصار (${settings.textShortcuts.size})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "إدارة الإختصارات",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.rotate(90f)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    SettingsToggleRow(
                        title = "مفتاح المسافة او الإرسال لإدخال الإختصار تلقائياً",
                        subtitle = "تحويل الاختصار تلقائياً فور الضغط على المسافة أو الإرسال",
                        checked = settings.shortcutsAutoExpandOnSpaceOrEnter,
                        onCheckedChange = onShortcutsAutoExpandChange,
                        switchTag = "switch_shortcuts_auto_expand"
                    )
                }
            }

            // 3. Language & Iraqi Dialect
            item {
                val dialectStatus = if (settings.iraqiDialectEnabled) "العراقية مفعّلة" else "العراقية متوقفة"
                CollapsibleSettingsCategory(
                    title = "اللغة واللهجة",
                    summary = "${settings.activeLanguage.flag} ${settings.activeLanguage.labelAr} • $dialectStatus",
                    icon = AppIcons.Language,
                    accentColor = EmeraldSuccess,
                    expanded = expandedCategoryName == SettingsCategoryKey.LANGUAGE.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.LANGUAGE) },
                    testTag = "settings_cat_language"
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        KeyboardLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.activeLanguage == lang,
                                onClick = { onLanguageChange(lang) },
                                label = { Text("${lang.flag} ${lang.labelAr}") }
                            )
                        }
                    }
                    Text(
                        text = "داخل الكيبورد: اسحب بسرعة على زر المسافة للتبديل الفوري بين العربية والإنجليزية. عند التبديل للإنجليزية تبدأ بأحرف كبيرة ثم تتحول تلقائياً لأحرف صغيرة بعد أول حرف.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsToggleRow(
                        title = "تفعيل اللهجة العراقية",
                        subtitle = "اقتراح وحماية الكلمات العراقية تلقائياً",
                        checked = settings.iraqiDialectEnabled,
                        onCheckedChange = onIraqiDialectChange
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        text = "جميع ملفات الترجمة (العربية، الإنجليزية، الصينية، الصينية المبسطة) مع الصوت وتصحيح Ai بدون نت مدمجة الآن في «ملف الإضافات الشامل» أعلى هذه الصفحة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 3. Appearance, Themes & Tools
            item(key = "cat_appearance") {
                val activePalette = remember(settings.keyboardThemeId) {
                    KeyboardThemeStore.paletteFor(settings.keyboardThemeId)
                }
                CollapsibleSettingsCategory(
                    title = "المظهر والثيمات والحجم",
                    summary = buildString {
                        append(settings.keyboardThemeId.labelAr)
                        append(" • الارتفاع ")
                        append(settings.keyboardHeightDp.roundToInt())
                        append(" dp • ")
                        append(settings.themeMode.labelAr)
                        if (settings.dynamicColorEnabled) append(" • ألوان ديناميكية")
                    },
                    icon = AppIcons.Palette,
                    accentColor = ChampagneGold,
                    expanded = expandedCategoryName == SettingsCategoryKey.APPEARANCE.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.APPEARANCE) },
                    testTag = "settings_cat_appearance"
                ) {
                    MiniKeyboardThemePreview(palette = activePalette)
                    Button(
                        onClick = onNavigateToThemeStore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_open_theme_store")
                    ) {
                        Icon(AppIcons.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("متجر الثيمات (${KeyboardThemeId.entries.size} ثيمات)")
                    }
                    Text(
                        text = "يمكنك أيضاً تغيير الثيم سريعاً أو تعديل الحجم (بالسحب المطوّل أو بأزرار + و - درجة بدرجة) مباشرة من قائمة الأدوات عند الضغط المطوّل على زر MR.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsToggleRow(
                        title = "الألوان الديناميكية (Material You)",
                        subtitle = "تناسق تلقائي لألوان التطبيق والكيبورد مع خلفية جهازك (أندرويد 12+)",
                        checked = settings.dynamicColorEnabled,
                        onCheckedChange = onDynamicColorChange,
                        switchTag = "switch_dynamic_color"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        text = "مظهر التطبيق",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = { Text(mode.labelAr) }
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onNavigateToCustomization, modifier = Modifier.weight(1f)) {
                            Text("الحجم والخلفية", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = onNavigateToDictionaries, modifier = Modifier.weight(1f)) {
                            Text("القواميس", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = onNavigateToClipboard, modifier = Modifier.weight(1f)) {
                            Text("الحافظة", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // 4. Sound & Vibration
            item {
                val soundText = if (settings.soundEnabled) {
                    "${settings.soundProfile.labelAr} (${(settings.soundVolume * 100).roundToInt()}%)"
                } else {
                    "صامت"
                }
                val vibText = if (settings.vibrationEnabled) "اهتزاز مفعّل" else "بدون اهتزاز"
                CollapsibleSettingsCategory(
                    title = "الأصوات والاهتزاز",
                    summary = "$soundText • $vibText",
                    icon = AppIcons.AutoMirrored.VolumeUp,
                    accentColor = MaterialTheme.colorScheme.primary,
                    expanded = expandedCategoryName == SettingsCategoryKey.SOUND.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.SOUND) },
                    testTag = "settings_cat_sound"
                ) {
                    SettingsToggleRow(
                        title = "الاهتزاز عند الضغط",
                        subtitle = "استجابة لمسية لطيفة أثناء الكتابة",
                        checked = settings.vibrationEnabled,
                        onCheckedChange = onVibrationChange
                    )
                    SettingsToggleRow(
                        title = "صوت المفاتيح",
                        subtitle = "إيقاف الصوت يجعل اللوحة صامتة تماماً",
                        checked = settings.soundEnabled,
                        onCheckedChange = onSoundChange
                    )
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("مستوى الصوت", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${(settings.soundVolume * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = settings.soundVolume,
                            onValueChange = onSoundVolumeChange,
                            valueRange = 0.1f..1.0f,
                            enabled = settings.soundEnabled,
                            modifier = Modifier.testTag("slider_sound_volume")
                        )
                    }
                    SettingsToggleRow(
                        title = "نغمة مميزة للمسافة والحذف",
                        subtitle = "تمييز صوتي بين الأزرار الأساسية والأحرف",
                        checked = settings.distinctSpaceDeleteSound,
                        onCheckedChange = onDistinctSpaceDeleteSoundChange
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text("نوع الصوت:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SoundProfile.entries.forEach { profile ->
                            val selected = settings.soundProfile == profile
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onSoundProfileSelect(profile)
                                        onPreviewSound(profile, SoundKeyKind.NORMAL)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (selected) AppIcons.RadioButtonChecked else AppIcons.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(profile.labelAr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        profile.descriptionAr,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onPreviewSound(profile, SoundKeyKind.NORMAL) },
                                    modifier = Modifier.testTag("btn_preview_sound_${profile.code}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "معاينة صوت ${profile.labelAr}",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onPreviewSound(settings.soundProfile, SoundKeyKind.SPACE) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("معاينة المسافة")
                        }
                        OutlinedButton(
                            onClick = { onPreviewSound(settings.soundProfile, SoundKeyKind.DELETE) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("معاينة الحذف")
                        }
                    }
                }
            }

            // 4.5. Advanced Gestures, Fancy Fonts, Privacy & Keyboard Modes
            item(key = "cat_gestures_modes") {
                val activeCount = listOf(
                    settings.oneHandedModeEnabled,
                    settings.floatingKeyboardEnabled,
                    settings.incognitoModeEnabled,
                    settings.fancyFontStyle != FancyFontStyle.OFF
                ).count { it }
                val modeSummary = if (activeCount == 0) {
                    "السحب للحذف مفعّل دائماً"
                } else {
                    "$activeCount ميزات مفعّلة • السحب للحذف دائم"
                }
                CollapsibleSettingsCategory(
                    title = "الإيماءات وأوضاع الكيبورد",
                    summary = modeSummary,
                    icon = AppIcons.SwapHoriz,
                    accentColor = ChampagneGold,
                    expanded = expandedCategoryName == SettingsCategoryKey.GESTURES_MODES.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.GESTURES_MODES) },
                    testTag = "settings_cat_gestures_modes"
                ) {
                    Text(
                        text = "الإيماءات المتقدمة",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "طريقة الحذف بالسحب (ميزة السحب للحذف والاسترجاع مفعّلة دائماً — ويمكن تغيير الطريقة بالضغط المطوّل على «ظ»):",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SwipeDeleteMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.swipeDeleteMode == mode,
                                    onClick = { onSwipeDeleteModeChange(mode) },
                                    label = { Text(mode.labelAr) },
                                    modifier = Modifier.testTag("chip_swipe_delete_mode_${mode.code}")
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    SettingsToggleRow(
                        title = "إظهار صف الأرقام وزر الأدوات (MR)",
                        subtitle = "يحتوي على زر MR قبل الرقم 1: نقرة واحدة للتبديل بين الأرقام والاقتراحات بدون إطارات، وضغطة مطوّلة لفتح جميع الأدوات وتغيير الحجم والثيمات",
                        checked = settings.showNumberRow,
                        onCheckedChange = onShowNumberRowChange,
                        switchTag = "switch_show_number_row"
                    )
                    SettingsToggleRow(
                        title = "إظهار شريط الاقتراحات العلوي عند إخفاء صف الأرقام",
                        subtitle = "يظهر تلقائياً عند إخفاء صف الأرقام، كما يمكن التحكم به بالضغط المطوّل على «؟123»",
                        checked = settings.showTopBar,
                        onCheckedChange = onShowTopBarChange,
                        switchTag = "switch_show_top_bar"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Text(
                        text = "الزخرفة والخصوصية",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    SettingsToggleRow(
                        title = "وضع الخصوصية المؤقت (Incognito)",
                        subtitle = "إيقاف تعلّم الكلمات وحفظ الحافظة التلقائي مؤقتاً لحماية خصوصيتك",
                        checked = settings.incognitoModeEnabled,
                        onCheckedChange = onIncognitoModeChange,
                        switchTag = "switch_incognito_mode"
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "نمط الزخرفة والخطوط الحية أثناء الكتابة:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FancyFontStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = settings.fancyFontStyle == style,
                                    onClick = { onFancyFontStyleChange(style) },
                                    label = {
                                        Text(
                                            if (style == FancyFontStyle.OFF) style.labelAr
                                            else "${style.labelAr} (${style.previewSample})"
                                        )
                                    },
                                    modifier = Modifier.testTag("chip_fancy_font_${style.code}")
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Text(
                        text = "أوضاع الكيبورد",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    SettingsToggleRow(
                        title = "وضع اليد الواحدة",
                        subtitle = "تصغير عرض الكيبورد ومحاذاته لجهة اليمين أو اليسار لسهولة الكتابة بيد واحدة",
                        checked = settings.oneHandedModeEnabled,
                        onCheckedChange = onOneHandedModeChange,
                        switchTag = "switch_one_handed_mode"
                    )
                    AnimatedVisibility(visible = settings.oneHandedModeEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "جهة وضع اليد الواحدة:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OneHandedSide.entries.forEach { side ->
                                    FilterChip(
                                        selected = settings.oneHandedSide == side,
                                        onClick = { onOneHandedSideChange(side) },
                                        label = { Text(side.labelAr) },
                                        modifier = Modifier.testTag("chip_one_handed_${side.code}")
                                    )
                                }
                            }
                        }
                    }
                    SettingsToggleRow(
                        title = "الكيبورد العائم",
                        subtitle = "تحويل الكيبورد إلى نافذة عائمة قابلة للسحب لأي مكان على الشاشة مع زر تثبيت فوري",
                        checked = settings.floatingKeyboardEnabled,
                        onCheckedChange = onFloatingKeyboardChange,
                        switchTag = "switch_floating_keyboard"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_performance_mode_section"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "تسريع الأداء والأجهزة الضعيفة",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = DevicePerformanceProfile.summaryBadgeAr(settings.performanceMode),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = settings.performanceMode.subtitleAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PerformanceMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.performanceMode == mode,
                                    onClick = { onPerformanceModeChange(mode) },
                                    label = { Text(mode.labelAr) },
                                    modifier = Modifier.testTag("chip_performance_mode_${mode.code}")
                                )
                            }
                        }
                    }
                }
            }

            // 5. Smart Predictions & Handwriting
            item {
                val smartState = when {
                    !settings.predictionsEnabled -> "التنبؤ متوقف"
                    settings.aiSuggestionsEnabled -> "ذكاء اصطناعي مفعّل"
                    else -> "تنبؤ محلي مفعّل"
                }
                CollapsibleSettingsCategory(
                    title = "الذكاء والكتابة اليدوية",
                    summary = "$smartState • ${settings.handwritingMode.labelAr}",
                    icon = AppIcons.AutoFixHigh,
                    accentColor = ElectricSky,
                    expanded = expandedCategoryName == SettingsCategoryKey.SMART.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.SMART) },
                    testTag = "settings_cat_smart"
                ) {
                    SettingsToggleRow(
                        title = "التنبؤ بالكلمات",
                        subtitle = "عرض اقتراحات نظيفة بدون إطارات داخل صف الأرقام (عبر زر MR) أو أعلى الكيبورد",
                        checked = settings.predictionsEnabled,
                        onCheckedChange = onPredictionsChange,
                        switchTag = "switch_predictions"
                    )
                    SettingsToggleRow(
                        title = "عدم اقتراح إيموجي مع الاقتراحات",
                        subtitle = "عند تفعيله لا يتم اقتراح أي إيموجي مع الكلمات في شريط الاقتراحات",
                        checked = settings.disableEmojiSuggestions,
                        onCheckedChange = onDisableEmojiSuggestionsChange,
                        switchTag = "switch_disable_emoji_suggestions"
                    )
                    SettingsToggleRow(
                        title = "اقتراحات الذكاء الاصطناعي (تفهم السياق)",
                        subtitle = "قراءة معنى الجملة وتقديم إكمالات واقتراحات ذكية بالعربية والعراقية والإنجليزية، مع إيقاف تلقائي في كلمات المرور والوضع المخفي",
                        checked = settings.aiSuggestionsEnabled,
                        onCheckedChange = onAiSuggestionsChange,
                        switchTag = "switch_ai_suggestions"
                    )
                    Text(
                        text = "زر Ai المتناسق مع ثيم الكيبورد يدعم التصحيح الذكي بالضغط، والرجوع للنص الأصلي بالضغط الثاني، والأدوات السريعة والبدائل بالضغط المطوّل.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "وضع تشغيل أدوات الذكاء:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        com.example.data.preferences.AiExecutionMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.aiExecutionMode == mode,
                                onClick = { onAiExecutionModeChange(mode) },
                                label = { Text(mode.labelAr, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("chip_ai_mode_${mode.code}")
                            )
                        }
                    }
                    Text(
                        text = settings.aiExecutionMode.shortDescAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldSuccess
                    )
                    AiSuggestionsTestCard(
                        uiState = aiSuggestionsUiState,
                        onTest = onTestAiSuggestions,
                        onClear = onClearAiTest
                    )
                    SettingsToggleRow(
                        title = "التصحيح التلقائي",
                        subtitle = "تصحيح الأخطاء دون تغيير الكلمات العراقية",
                        checked = settings.autoCorrectEnabled,
                        onCheckedChange = onAutoCorrectChange
                    )
                    OutlinedButton(
                        onClick = {
                            onClearLearnedWords()
                            onShowMessage("تم مسح سجل الكلمات المتعلّمة")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("إعادة ضبط الكلمات المتعلّمة")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text("طريقة الكتابة اليدوية:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HandwritingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.handwritingMode == mode,
                                onClick = { onHandwritingModeChange(mode) },
                                label = { Text(mode.labelAr) }
                            )
                        }
                    }
                    Text(
                        text = "نماذج خط اليد (العربية والإنجليزية) مدمجة تلقائياً داخل «ملف الإضافات الشامل».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 6. App Updates (GitHub Releases)
            item {
                SettingsUpdatesSection(
                    expanded = expandedCategoryName == SettingsCategoryKey.UPDATES.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.UPDATES) },
                    onShowMessage = onShowMessage
                )
            }

            // 7. Privacy & About
            item {
                CollapsibleSettingsCategory(
                    title = "الخصوصية وحول التطبيق",
                    summary = "خصوصية محلية آمنة • ✪Mister Ali",
                    icon = AppIcons.Security,
                    accentColor = ChampagneGold,
                    expanded = expandedCategoryName == SettingsCategoryKey.ABOUT.name,
                    onToggle = { toggleCategory(SettingsCategoryKey.ABOUT) },
                    testTag = "settings_cat_about"
                ) {
                    Text(
                        text = "• يتم إيقاف التنبؤ وحفظ الحافظة تلقائياً داخل حقول كلمات المرور.\n" +
                            "• تُحفظ إعداداتك وسجل الحافظة سحابياً لحساب Google الخاص بك فقط.\n" +
                            "• القواميس تعمل محلياً بالكامل دون إرسال نصوصك لجهات خارجية.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                            .border(1.dp, ChampagneGold.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .padding(14.dp)
                            .testTag("about_developer_card")
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Mr. Keyboard — الإصدار ${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Surface(
                                color = ChampagneGold.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "حقوق المطور: ✪Mister Ali",
                                    color = ChampagneGold,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsHeaderBanner(
    settings: KeyboardSettings,
    isSignedIn: Boolean
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                MaterialTheme.shapes.extraLarge
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .border(1.dp, ChampagneGold.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_mr_luxury_fg),
                    contentDescription = "شعار Mr. Keyboard",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "إعدادات Mr. Keyboard",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${settings.activeLanguage.labelAr} • ${settings.keyboardThemeId.labelAr} • ${settings.keyboardHeightDp.roundToInt()} dp • ${if (isSignedIn) "سحابي" else "محلي"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CollapsibleSettingsCategory(
    title: String,
    summary: String,
    icon: ImageVector,
    accentColor: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "chevron_rotation"
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (expanded) accentColor.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                shape = MaterialTheme.shapes.large
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag(testTag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "طي القسم" else "فتح القسم",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .rotate(chevronRotation)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 170)
                ) + fadeIn(animationSpec = tween(durationMillis = 150)),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 150)
                ) + fadeOut(animationSpec = tween(durationMillis = 120))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    content()
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (switchTag != null) Modifier.testTag(switchTag) else Modifier
        )
    }
}

@Composable
private fun InkModelRow(
    label: String,
    state: InkModelState,
    onDownload: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        when (state) {
            InkModelState.READY -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("محمل", color = EmeraldSuccess, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
            InkModelState.DOWNLOADING -> {
                Text("جارٍ التحميل...", color = ElectricSky, style = MaterialTheme.typography.labelLarge)
            }
            else -> {
                Button(onClick = onDownload) {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("تنزيل")
                }
            }
        }
    }
}

@Composable
private fun OfflineTranslatePackRow(
    isReady: Boolean,
    isDownloading: Boolean,
    statusMessage: String?,
    onDownload: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.GTranslate,
                    contentDescription = null,
                    tint = ElectricSky,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "ملف الترجمة عالي الدقة بدون نت",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "محرك عصبي شامل العربية ⇄ الإنجليزية مع جسر اللهجة العراقية والعربية لأعلى دقة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            when {
                isReady -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("محمل", color = EmeraldSuccess, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
                isDownloading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("جارٍ التنزيل...", color = ElectricSky, style = MaterialTheme.typography.labelLarge)
                    }
                }
                else -> {
                    Button(
                        onClick = onDownload,
                        modifier = Modifier.testTag("btn_download_translate_pack")
                    ) {
                        Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تنزيل")
                    }
                }
            }
        }
        if (!statusMessage.isNullOrBlank() && !isReady) {
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = ElectricSky
            )
        }
    }
}

@Composable
private fun OfflineVoicePackRow(
    isReady: Boolean,
    isArabicReady: Boolean,
    isEnglishReady: Boolean,
    isDownloading: Boolean,
    progress: Float,
    statusMessage: String?,
    onDownload: () -> Unit
) {
    val langSummary = buildString {
        append(if (isArabicReady) "العربية ✓" else "العربية")
        append(" • ")
        append(if (isEnglishReady) "الإنجليزية ✓" else "الإنجليزية")
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Mic,
                    contentDescription = null,
                    tint = ElectricSky,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "ملف الكتابة بالصوت بدون نت",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "التعرف الصوتي بدون إنترنت ($langSummary)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            when {
                isReady -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("محمل", color = EmeraldSuccess, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
                isDownloading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${(progress * 100).roundToInt()}%",
                            color = ElectricSky,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                else -> {
                    Button(
                        onClick = onDownload,
                        modifier = Modifier.testTag("btn_download_voice_pack")
                    ) {
                        Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تنزيل")
                    }
                }
            }
        }
        if (isDownloading) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
        }
        if (!statusMessage.isNullOrBlank() && !isReady) {
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = ElectricSky
            )
        }
    }
}

@Composable
private fun OfflineAiProofreadPackRow(
    isReady: Boolean,
    isDownloading: Boolean,
    onDownload: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("row_offline_ai_proofread_pack"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = AppIcons.AutoFixHigh,
                contentDescription = null,
                tint = ElectricSky,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = "ملف تصحيح Ai بدون نت",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "تصحيح ذكي وتعديل الصياغة لـ 4 لهجات (فصحى، عراقية، مصرية، خليجية) عند ضعف أو انقطاع الإنترنت",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        when {
            isReady -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("badge_ai_proofread_pack_downloaded")
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = EmeraldSuccess,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("محمل", color = EmeraldSuccess, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
            isDownloading -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("جارٍ التنزيل...", color = ElectricSky, style = MaterialTheme.typography.labelLarge)
                }
            }
            else -> {
                Button(
                    onClick = onDownload,
                    modifier = Modifier.testTag("btn_download_ai_proofread_pack")
                ) {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("تنزيل")
                }
            }
        }
    }
}



@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSuggestionsTestCard(
    uiState: AiSuggestionsUiState,
    onTest: (String) -> Unit,
    onClear: () -> Unit
) {
    var sampleText by rememberSaveable { mutableStateOf("شلونك حبيبي اليوم الجو ") }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = ElectricSky.copy(alpha = 0.35f),
                shape = RoundedCornerShape(14.dp)
            )
            .testTag("card_ai_suggestions_tester")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = AppIcons.AutoFixHigh,
                    contentDescription = null,
                    tint = ElectricSky,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "جرّب فهم الذكاء الاصطناعي للسياق",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "اكتب بداية جملة (بالعراقية أو الفصحى أو الإنجليزية) وشاهد كيف يفهم السياق ويقترح الإكمال المناسب.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = sampleText,
                onValueChange = {
                    sampleText = it
                    if (uiState !is AiSuggestionsUiState.Idle) {
                        onClear()
                    }
                },
                placeholder = { Text("مثال: هسه رايح للسوك وراح اشتري ") },
                singleLine = false,
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_ai_suggestion_test")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onTest(sampleText) },
                    enabled = uiState !is AiSuggestionsUiState.Loading,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_run_ai_suggestion_test")
                ) {
                    if (uiState is AiSuggestionsUiState.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("جارٍ فهم السياق...")
                    } else {
                        Icon(AppIcons.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("اقترح بالذكاء الاصطناعي")
                    }
                }
            }

            when (uiState) {
                is AiSuggestionsUiState.Idle -> Unit
                is AiSuggestionsUiState.Loading -> {
                    Text(
                        text = "يقرأ الذكاء الاصطناعي معنى الجملة الآن...",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElectricSky,
                        modifier = Modifier.testTag("ai_test_loading_label")
                    )
                }
                is AiSuggestionsUiState.Success -> {
                    Text(
                        text = "الاقتراحات المقترحة (اضغط على أي اقتراح لتطبيقه):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_test_results_row")
                    ) {
                        uiState.suggestions.forEachIndexed { index, item ->
                            Surface(
                                onClick = {
                                    val plan = ComposingSyncHelper.computeSuggestionReplacement(
                                        textBeforeCursor = sampleText,
                                        textAfterCursor = "",
                                        composingWord = "",
                                        lastDisplayedComposing = "",
                                        replaceBeforeComposingChars = 0,
                                        preserveCurrentWord = true
                                    )
                                    sampleText = buildString {
                                        append(sampleText)
                                        if (plan.prependLeadingSpace) append(' ')
                                        append(item.text)
                                        append(' ')
                                    }
                                    onTest(sampleText)
                                },
                                color = ElectricSky.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, ElectricSky.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                    .testTag("ai_test_chip_$index")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.AutoFixHigh,
                                        contentDescription = null,
                                        tint = ElectricSky,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = item.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
                is AiSuggestionsUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_test_error_box")
                    ) {
                        Text(
                            text = uiState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}


