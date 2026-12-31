package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.AppIcons
import com.example.ui.theme.ElectricSky
import com.example.ui.theme.EmeraldSuccess
import com.example.update.AppUpdateCheckState
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateReleaseInfo
import kotlinx.coroutines.launch

@Composable
fun SettingsUpdatesSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    overrideUpdateState: AppUpdateCheckState? = null,
    overrideAutoCheckEnabled: Boolean? = null,
    overrideLastCheckMillis: Long? = null,
    onCheckNowOverride: (() -> Unit)? = null,
    onToggleAutoCheckOverride: ((Boolean) -> Unit)? = null,
    onDownloadClickOverride: ((AppUpdateReleaseInfo) -> Unit)? = null,
    onOpenReleasesClickOverride: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(context) {
        if (overrideUpdateState == null) {
            AppUpdateManager.initialize(context)
        }
    }

    val liveUpdateState by AppUpdateManager.state.collectAsStateWithLifecycle()
    val liveAutoCheck by AppUpdateManager.autoCheckEnabled.collectAsStateWithLifecycle()
    val liveLastCheck by AppUpdateManager.lastCheckMillis.collectAsStateWithLifecycle()

    val updateState = overrideUpdateState ?: liveUpdateState
    val autoCheckEnabled = overrideAutoCheckEnabled ?: liveAutoCheck
    val lastCheckMillis = overrideLastCheckMillis ?: liveLastCheck

    val accentColor = when (updateState) {
        is AppUpdateCheckState.UpdateAvailable -> EmeraldSuccess
        is AppUpdateCheckState.Error -> MaterialTheme.colorScheme.error
        else -> ElectricSky
    }

    val statusBadgeText = when (updateState) {
        is AppUpdateCheckState.UpdateAvailable -> "تحديث v${updateState.release.versionName}"
        is AppUpdateCheckState.UpToDate -> "محدّث"
        is AppUpdateCheckState.Checking -> "جارٍ الفحص..."
        is AppUpdateCheckState.Error -> "تعذر الفحص"
        is AppUpdateCheckState.Idle -> "v${BuildConfig.VERSION_NAME}"
    }

    val statusBadgeColor = when (updateState) {
        is AppUpdateCheckState.UpdateAvailable -> EmeraldSuccess
        is AppUpdateCheckState.UpToDate -> EmeraldSuccess
        is AppUpdateCheckState.Error -> MaterialTheme.colorScheme.error
        else -> ElectricSky
    }

    val summaryText = when (updateState) {
        is AppUpdateCheckState.UpdateAvailable -> "يتوفر الإصدار الجديد v${updateState.release.versionName}"
        is AppUpdateCheckState.UpToDate -> "أنت تستخدم أحدث إصدار • v${BuildConfig.VERSION_NAME}"
        is AppUpdateCheckState.Checking -> "جارٍ التحقق من GitHub Releases..."
        is AppUpdateCheckState.Error -> "تحقق من التحديثات عبر GitHub Releases"
        is AppUpdateCheckState.Idle -> "الإصدار الحالي v${BuildConfig.VERSION_NAME} • GitHub Releases"
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "updates_chevron_rotation"
    )

    val triggerOpenReleases: (String) -> Unit = { url ->
        if (onOpenReleasesClickOverride != null) {
            onOpenReleasesClickOverride(url)
        } else {
            val opened = AppUpdateManager.openReleasesPage(context, url)
            if (!opened) {
                onShowMessage("تعذر فتح المتصفح لعرض صفحة الإصدارات")
            }
        }
    }

    val triggerDownloadApk: (AppUpdateReleaseInfo) -> Unit = { release ->
        if (onDownloadClickOverride != null) {
            onDownloadClickOverride(release)
        } else {
            val opened = AppUpdateManager.openApkDownload(context, release)
            if (!opened) {
                onShowMessage("تعذر فتح رابط تنزيل التحديث")
            }
        }
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (expanded) accentColor.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                shape = MaterialTheme.shapes.large
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Collapsible Header Row (collapsed by default)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("settings_cat_updates"),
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
                        imageVector = AppIcons.CloudDownload,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "تحديثات التطبيق",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    color = statusBadgeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = statusBadgeText,
                        color = statusBadgeColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("updates_status_badge")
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
                enter = expandVertically(animationSpec = tween(170)) + fadeIn(tween(150)),
                exit = shrinkVertically(animationSpec = tween(150)) + fadeOut(tween(120))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // App Version & Build Info + Last Check Time
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("updates_version_info")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "الإصدار ${BuildConfig.VERSION_NAME} (بناء ${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "آخر فحص: ${AppUpdateManager.formatRelativeLastCheckArabic(lastCheckMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("updates_last_check_text")
                            )
                        }
                    }

                    // Primary Check Now Button
                    Button(
                        onClick = {
                            if (onCheckNowOverride != null) {
                                onCheckNowOverride()
                            } else {
                                scope.launch {
                                    AppUpdateManager.checkForUpdatesNow(context)
                                }
                            }
                        },
                        enabled = updateState !is AppUpdateCheckState.Checking,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_check_updates")
                    ) {
                        if (updateState is AppUpdateCheckState.Checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("جارٍ البحث عن التحديثات...")
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("البحث عن التحديثات")
                        }
                    }

                    // Dynamic Status Result Card
                    when (updateState) {
                        is AppUpdateCheckState.UpdateAvailable -> {
                            UpdateAvailableCard(
                                release = updateState.release,
                                onDownloadClick = { triggerDownloadApk(updateState.release) },
                                onOpenReleasesClick = { triggerOpenReleases(updateState.release.releasePageUrl) }
                            )
                        }

                        is AppUpdateCheckState.UpToDate -> {
                            Surface(
                                color = EmeraldSuccess.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        EmeraldSuccess.copy(alpha = 0.35f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .testTag("updates_up_to_date_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldSuccess,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "تطبيقك محدّث إلى أحدث إصدار",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "الإصدار الحالي v${updateState.currentVersion} هو الأحدث المتاح حالياً.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        is AppUpdateCheckState.Error -> {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .testTag("updates_error_card")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Warning,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = updateState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { triggerOpenReleases(AppUpdateManager.RELEASES_PAGE_URL) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("btn_error_open_releases")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("فتح صفحة الإصدارات")
                                    }
                                }
                            }
                        }

                        is AppUpdateCheckState.Idle,
                        is AppUpdateCheckState.Checking -> Unit
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // Auto-check toggle switch (min 48.dp touch target)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val next = !autoCheckEnabled
                                if (onToggleAutoCheckOverride != null) {
                                    onToggleAutoCheckOverride(next)
                                } else {
                                    AppUpdateManager.setAutoCheckEnabled(context, next)
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "الفحص التلقائي عن التحديثات",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "فحص هادئ في الخلفية بحد أقصى مرة كل 30 دقيقة",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoCheckEnabled,
                            onCheckedChange = { checked ->
                                if (onToggleAutoCheckOverride != null) {
                                    onToggleAutoCheckOverride(checked)
                                } else {
                                    AppUpdateManager.setAutoCheckEnabled(context, checked)
                                }
                            },
                            modifier = Modifier.testTag("switch_auto_check_updates")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableCard(
    release: AppUpdateReleaseInfo,
    onDownloadClick: () -> Unit,
    onOpenReleasesClick: () -> Unit
) {
    Surface(
        color = EmeraldSuccess.copy(alpha = 0.11f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = EmeraldSuccess.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp)
            )
            .testTag("updates_available_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = release.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "الإصدار الجديد v${release.versionName} • الحجم: ${AppUpdateManager.formatApkSize(release.apkSizeBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldSuccess,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (release.changelog.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = release.changelog,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(10.dp)
                            .testTag("updates_changelog_text")
                    )
                }
            }

            Button(
                onClick = onDownloadClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_download_update")
            ) {
                Icon(
                    imageVector = AppIcons.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("تنزيل التحديث (${AppUpdateManager.formatApkSize(release.apkSizeBytes)})")
            }

            OutlinedButton(
                onClick = onOpenReleasesClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_open_releases_page")
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("فتح صفحة الإصدارات")
            }
        }
    }
}
