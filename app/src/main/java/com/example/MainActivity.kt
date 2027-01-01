package com.example

import com.example.ui.theme.AppIcons

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ai.configureAppCheck
import com.example.data.cloud.CloudSyncRepository
import com.example.data.cloud.authStateFlow
import com.example.data.cloud.onGoogleSignInClicked
import com.example.data.cloud.signOutGoogleAccount
import com.example.data.preferences.AppThemeMode
import com.example.ui.CloudSyncViewModel
import com.example.ui.MainViewModel
import com.example.ui.screens.ClipboardFillChatScreen
import com.example.ui.screens.ClipboardScreen
import com.example.ui.screens.CustomizationScreen
import com.example.ui.screens.DictionariesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsAndAboutScreen
import com.example.ui.screens.ShortcutsScreen
import com.example.ui.screens.ThemeStoreScreen
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MrKeyboardTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed class AppDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    data object Home : AppDestination("home", "الرئيسية", Icons.Filled.Home, Icons.Outlined.Home, "nav_home")
    data object Customize : AppDestination("customize", "الحجم والخلفية", AppIcons.Palette, AppIcons.Outlined.Palette, "nav_customize")
    data object Dictionaries : AppDestination("dictionaries", "القواميس", AppIcons.Book, AppIcons.Outlined.Book, "nav_dictionaries")
    data object Clipboard : AppDestination("clipboard", "الحافظة", AppIcons.ContentPaste, AppIcons.Outlined.ContentPaste, "nav_clipboard")
    data object Settings : AppDestination("settings", "الإعدادات", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

private val appDestinations = listOf(
    AppDestination.Home,
    AppDestination.Customize,
    AppDestination.Dictionaries,
    AppDestination.Clipboard,
    AppDestination.Settings
)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val requestedRouteState = mutableStateOf<String?>(null)
    private val requestedSettingsCategoryState = mutableStateOf<String?>(null)
    private val skipAuthForShortcutState = mutableStateOf(false)
    private val requestedMicPermissionState = mutableStateOf(false)

    override fun onResume() {
        super.onResume()
        com.example.ime.DisplayRefreshRateHelper.requestHighRefreshRate(window, this)
        viewModel.refreshImeStatus()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedRouteState.value = intent.getStringExtra("open_route")
        requestedSettingsCategoryState.value = intent.getStringExtra("expand_settings_category")
        if (intent.getBooleanExtra("skip_auth_for_shortcut", false)) {
            skipAuthForShortcutState.value = true
        }
        if (intent.getBooleanExtra("request_mic_permission", false)) {
            requestedMicPermissionState.value = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)
        requestedRouteState.value = intent?.getStringExtra("open_route")
        requestedSettingsCategoryState.value = intent?.getStringExtra("expand_settings_category")
        skipAuthForShortcutState.value = intent?.getBooleanExtra("skip_auth_for_shortcut", false) == true
        requestedMicPermissionState.value = intent?.getBooleanExtra("request_mic_permission", false) == true
        enableEdgeToEdge()
        com.example.ime.DisplayRefreshRateHelper.requestHighRefreshRate(window, this)
        setContent {
            val themePrefsFlow = remember(viewModel) {
                viewModel.settings
                    .map { it.themeMode to it.dynamicColorEnabled }
                    .distinctUntilChanged()
            }
            val themePrefs by themePrefsFlow.collectAsStateWithLifecycle(
                initialValue = viewModel.settings.value.let { it.themeMode to it.dynamicColorEnabled }
            )
            val (themeMode, dynamicColorEnabled) = themePrefs
            val isDark = when (themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            MrKeyboardTheme(
                darkTheme = isDark,
                dynamicColor = dynamicColorEnabled
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MrKeyboardRoot(
                        viewModel = viewModel,
                        requestedRoute = requestedRouteState.value,
                        onRouteConsumed = { requestedRouteState.value = null },
                        requestedSettingsCategory = requestedSettingsCategoryState.value,
                        skipAuthForShortcut = skipAuthForShortcutState.value,
                        requestMicPermission = requestedMicPermissionState.value,
                        onMicPermissionConsumed = { requestedMicPermissionState.value = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun MrKeyboardRoot(
    viewModel: MainViewModel,
    requestedRoute: String?,
    onRouteConsumed: () -> Unit,
    requestedSettingsCategory: String? = null,
    skipAuthForShortcut: Boolean = false,
    requestMicPermission: Boolean = false,
    onMicPermissionConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onMicPermissionConsumed()
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2500L)
        com.example.update.AppUpdateManager.checkForUpdatesIfDue(context)
    }

    LaunchedEffect(requestMicPermission) {
        if (requestMicPermission) {
            val alreadyGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!alreadyGranted) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                onMicPermissionConsumed()
            }
        }
    }

    val initialFirebaseUser = remember {
        try {
            Firebase.auth.currentUser
        } catch (_: Throwable) {
            null
        }
    }
    val authFlow = remember {
        try {
            Firebase.auth.authStateFlow()
        } catch (_: Throwable) {
            flowOf(null)
        }
    }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = initialFirebaseUser)
    var authFeedbackMessage by remember { mutableStateOf<String?>(null) }

    val triggerOptionalGoogleSignIn: () -> Unit = remember(context, scope) {
        {
            val credentialManager = CredentialManager.create(context)
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    authFeedbackMessage = "تم تسجيل الدخول بحساب Google وتفعيل المزامنة السحابية ✓"
                },
                onAuthError = { err ->
                    authFeedbackMessage = err
                },
                onAuthCancelled = { /* user dismissed voluntarily */ },
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        MrKeyboardAppShell(
            viewModel = viewModel,
            cloudSyncViewModel = null,
            userEmail = "",
            userDisplayName = "",
            onSignOut = {},
            onRequestSignIn = triggerOptionalGoogleSignIn,
            authFeedbackMessage = authFeedbackMessage,
            onAuthFeedbackConsumed = { authFeedbackMessage = null },
            requestedRoute = requestedRoute,
            requestedSettingsCategory = requestedSettingsCategory,
            onRouteConsumed = onRouteConsumed
        )
    } else {
        key(user.uid) {
            val cloudSyncViewModel: CloudSyncViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) as MrKeyboardApp
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        CloudSyncViewModel(
                            cloudRepository = CloudSyncRepository(db),
                            localRepository = app.repository,
                            currentUserId = user.uid
                        )
                    }
                }
            )
            MrKeyboardAppShell(
                viewModel = viewModel,
                cloudSyncViewModel = cloudSyncViewModel,
                userEmail = user.email.orEmpty(),
                userDisplayName = user.displayName.orEmpty(),
                onSignOut = {
                    val credentialManager = CredentialManager.create(context)
                    signOutGoogleAccount(credentialManager, scope) {
                        authFeedbackMessage = "تم تسجيل الخروج • يعمل التطبيق الآن بالوضع المحلي"
                    }
                },
                onRequestSignIn = {},
                authFeedbackMessage = authFeedbackMessage,
                onAuthFeedbackConsumed = { authFeedbackMessage = null },
                requestedRoute = requestedRoute,
                requestedSettingsCategory = requestedSettingsCategory,
                onRouteConsumed = onRouteConsumed
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MrKeyboardAppShell(
    viewModel: MainViewModel,
    cloudSyncViewModel: CloudSyncViewModel?,
    userEmail: String,
    userDisplayName: String,
    onSignOut: () -> Unit,
    onRequestSignIn: () -> Unit = {},
    authFeedbackMessage: String? = null,
    onAuthFeedbackConsumed: () -> Unit = {},
    requestedRoute: String? = null,
    requestedSettingsCategory: String? = null,
    onRouteConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppDestination.Home.route

    val emptySyncFlow = remember { kotlinx.coroutines.flow.MutableStateFlow(com.example.ui.CloudSyncStatus()) }
    val syncStatus by (cloudSyncViewModel?.syncStatus ?: emptySyncFlow).collectAsStateWithLifecycle()

    var topMenuExpanded by remember { mutableStateOf(false) }
    var pendingSettingsCategory by remember { mutableStateOf<String?>(requestedSettingsCategory) }
    LaunchedEffect(requestedSettingsCategory) {
        if (requestedSettingsCategory != null) {
            pendingSettingsCategory = requestedSettingsCategory
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = remember(snackbarHostState, scope) {
        { msg: String ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    LaunchedEffect(authFeedbackMessage) {
        if (!authFeedbackMessage.isNullOrBlank()) {
            showMessage(authFeedbackMessage)
            onAuthFeedbackConsumed()
        }
    }

    val navigateTo: (AppDestination) -> Unit = remember(navController) {
        { dest: AppDestination ->
            navController.navigate(dest.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    LaunchedEffect(requestedRoute) {
        if (requestedRoute != null) {
            val target = appDestinations.firstOrNull { it.route == requestedRoute }
            if (target != null) {
                navigateTo(target)
            } else if (requestedRoute in setOf("theme_store", "clipboard_fill_chat", "shortcuts_manage")) {
                navController.navigate(requestedRoute) {
                    launchSingleTop = true
                }
            }
            onRouteConsumed()
        }
    }

    val currentPageLabel = when (currentRoute) {
        "theme_store" -> "متجر الثيمات"
        "clipboard_fill_chat" -> "تعبئة الحافظة"
        "shortcuts_manage" -> "الاختصارات"
        else -> appDestinations.firstOrNull { it.route == currentRoute }?.label ?: "الرئيسية"
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (currentRoute != "clipboard_fill_chat" && currentRoute != "shortcuts_manage") {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    // In RTL layout, navigationIcon sits at the physical TOP-RIGHT corner (like web pages)
                    Box {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { topMenuExpanded = true }
                                .testTag("btn_top_right_menu")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "قائمة الصفحات",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = currentPageLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = topMenuExpanded,
                            onDismissRequest = { topMenuExpanded = false },
                            modifier = Modifier.testTag("top_right_nav_menu")
                        ) {
                            if (userEmail.isNotBlank()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = userDisplayName.ifBlank { "حساب Google" },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HorizontalDivider()
                            }
                            appDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = dest.label,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label,
                                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        topMenuExpanded = false
                                        navigateTo(dest)
                                    },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                            HorizontalDivider()
                            val storeSelected = currentRoute == "theme_store"
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "متجر ثيمات الكيبورد",
                                        fontWeight = if (storeSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (storeSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = AppIcons.Storefront,
                                        contentDescription = "متجر ثيمات الكيبورد",
                                        tint = if (storeSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    topMenuExpanded = false
                                    navController.navigate("theme_store") {
                                        launchSingleTop = true
                                    }
                                },
                                modifier = Modifier.testTag("nav_theme_store")
                            )
                            val shortcutsSelected = currentRoute == "shortcuts_manage"
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "إعدادات الإختصارات",
                                        fontWeight = if (shortcutsSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (shortcutsSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = AppIcons.AutoFixHigh,
                                        contentDescription = "إعدادات الإختصارات",
                                        tint = if (shortcutsSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    topMenuExpanded = false
                                    navController.navigate("shortcuts_manage") {
                                        launchSingleTop = true
                                    }
                                },
                                modifier = Modifier.testTag("nav_shortcuts")
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = "Mr. Keyboard",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    // In RTL, actions sit at the physical top-left corner
                    IconButton(
                        onClick = {
                            if (cloudSyncViewModel == null) {
                                pendingSettingsCategory = "CLOUD"
                                navigateTo(AppDestination.Settings)
                            } else {
                                cloudSyncViewModel.backupNow { res ->
                                    showMessage(
                                        if (res.isSuccess) "تم حفظ الإعدادات والحافظة سحابياً"
                                        else "تعذرت المزامنة السحابية"
                                    )
                                }
                            }
                        },
                        modifier = Modifier.testTag("btn_header_cloud_sync")
                    ) {
                        Icon(
                            imageVector = if (syncStatus.isSyncing) AppIcons.CloudSync else AppIcons.CloudDone,
                            contentDescription = "حالة المزامنة السحابية",
                            tint = when {
                                cloudSyncViewModel == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                syncStatus.errorMessage != null -> MaterialTheme.colorScheme.error
                                else -> EmeraldSuccess
                            }
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = AppDestination.Home.route,
                enterTransition = { fadeIn(animationSpec = tween(140)) },
                exitTransition = { fadeOut(animationSpec = tween(110)) },
                popEnterTransition = { fadeIn(animationSpec = tween(140)) },
                popExitTransition = { fadeOut(animationSpec = tween(110)) }
            ) {
                composable(AppDestination.Home.route) {
                    LaunchedEffect(Unit) { viewModel.ensureHomeLoaded() }
                    val imeStatus by viewModel.imeStatus.collectAsStateWithLifecycle()
                    val extraPackStatus by viewModel.extraPackStatus.collectAsStateWithLifecycle()
                    HomeScreen(
                        imeStatus = imeStatus,
                        extraPackStatus = extraPackStatus,
                        onDownloadExtraPack = viewModel::downloadFullExtraPack
                    )
                }
                composable(AppDestination.Customize.route) {
                    LaunchedEffect(Unit) { viewModel.ensureCustomizeLoaded() }
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    val bgDraft by viewModel.bgDraft.collectAsStateWithLifecycle()
                    val sizeDraft by viewModel.sizeDraft.collectAsStateWithLifecycle()
                    val previewSuggestions by viewModel.previewSuggestions.collectAsStateWithLifecycle()
                    val clipboardItems by viewModel.clipboardItems.collectAsStateWithLifecycle()
                    CustomizationScreen(
                        settings = settings,
                        bgDraft = bgDraft,
                        sizeDraft = sizeDraft,
                        previewSuggestions = previewSuggestions,
                        clipboardItems = clipboardItems,
                        onSelectPreset = viewModel::updateDraftPreset,
                        onPickCustomPhoto = { uri ->
                            viewModel.onCustomBackgroundPicked(uri) { ok ->
                                showMessage(if (ok) "تم تحميل الصورة للمعاينة" else "تعذر قراءة الصورة")
                            }
                        },
                        onBlurChange = viewModel::updateDraftBlur,
                        onDarknessChange = viewModel::updateDraftDarkness,
                        onKeyOpacityChange = viewModel::updateDraftKeyOpacity,
                        onSaveBackground = {
                            viewModel.saveBackgroundDraft {
                                showMessage("تم حفظ إعدادات الخلفية ومزامنتها سحابياً")
                            }
                        },
                        onResetBackground = {
                            viewModel.resetBackgroundToDefault {
                                showMessage("تمت إعادة الخلفية الافتراضية")
                            }
                        },
                        onHeightChange = viewModel::updateDraftHeight,
                        onKeySizeScaleChange = viewModel::updateDraftKeySizeScale,
                        onKeyTextScaleChange = viewModel::updateDraftKeyTextScale,
                        onBottomBarHeightChange = viewModel::updateDraftBottomBarHeight,
                        onSaveSize = {
                            viewModel.saveSizeDraft {
                                showMessage("تم حفظ حجم لوحة المفاتيح ومزامنته سحابياً")
                            }
                        },
                        onResetSize = {
                            viewModel.resetSizeToDefault {
                                showMessage("تمت استعادة الحجم الافتراضي")
                            }
                        },
                        onTogglePreviewLanguage = viewModel::setLanguage,
                        onSelectKeyboardTheme = viewModel::setKeyboardThemeId
                    )
                }
                composable(AppDestination.Dictionaries.route) {
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    val iraqiWords by viewModel.iraqiWords.collectAsStateWithLifecycle()
                    val personalWords by viewModel.personalWords.collectAsStateWithLifecycle()
                    DictionariesScreen(
                        iraqiWords = iraqiWords,
                        personalWords = personalWords,
                        iraqiDialectEnabled = settings.iraqiDialectEnabled,
                        onToggleIraqiDialect = viewModel::setIraqiDialectEnabled,
                        onAddIraqiWord = viewModel::addIraqiWord,
                        onUpdateIraqiWord = viewModel::updateIraqiWord,
                        onToggleIraqiFavorite = viewModel::toggleIraqiFavorite,
                        onDeleteIraqiWord = viewModel::deleteIraqiWord,
                        onExportIraqiJson = viewModel::exportIraqiDictionaryJson,
                        onImportIraqiJson = viewModel::importIraqiDictionaryJson,
                        onAddPersonalWord = viewModel::addPersonalWord,
                        onUpdatePersonalWord = viewModel::updatePersonalWord,
                        onDeletePersonalWord = viewModel::deletePersonalWord,
                        onShowMessage = showMessage
                    )
                }
                composable(AppDestination.Clipboard.route) {
                    val clipboardItems by viewModel.clipboardItems.collectAsStateWithLifecycle()
                    ClipboardScreen(
                        items = clipboardItems,
                        userEmail = userEmail,
                        syncStatus = syncStatus,
                        onSyncNow = {
                            if (cloudSyncViewModel == null) {
                                onRequestSignIn()
                            } else {
                                cloudSyncViewModel.backupNow { res ->
                                    showMessage(
                                        if (res.isSuccess) "تمت مزامنة سجل الحافظة مع حساب Google"
                                        else "تعذرت المزامنة"
                                    )
                                }
                            }
                        },
                        onAddManualClip = { text ->
                            viewModel.addManualClip(text)
                            cloudSyncViewModel?.syncClipboardUpsert(text, pinned = false)
                        },
                        onTogglePin = { item ->
                            viewModel.toggleClipPin(item)
                            cloudSyncViewModel?.syncClipboardUpsert(item.text, pinned = !item.isPinned)
                        },
                        onDelete = { id ->
                            val target = clipboardItems.firstOrNull { it.id == id }
                            viewModel.deleteClip(id)
                            if (target != null) {
                                cloudSyncViewModel?.syncClipboardDelete(target.text)
                            }
                        },
                        onClearUnpinned = {
                            viewModel.clearUnpinnedClips()
                            cloudSyncViewModel?.syncClipboardClearUnpinned()
                        },
                        onClearAll = {
                            viewModel.clearAllClips()
                            cloudSyncViewModel?.syncClipboardClearAll()
                        },
                        onShowMessage = showMessage,
                        onOpenFillChat = {
                            navController.navigate("clipboard_fill_chat") {
                                launchSingleTop = true
                            }
                        }
                    )
                }
                composable(AppDestination.Settings.route) {
                    LaunchedEffect(Unit) { viewModel.ensureSettingsLoaded() }
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    val clipboardItems by viewModel.clipboardItems.collectAsStateWithLifecycle()
                    val arabicInkState by viewModel.arabicInkModelState.collectAsStateWithLifecycle()
                    val englishInkState by viewModel.englishInkModelState.collectAsStateWithLifecycle()
                    val isTranslatorReady by viewModel.isTranslatorReady.collectAsStateWithLifecycle()
                    val isTranslatorDownloading by viewModel.isTranslatorDownloading.collectAsStateWithLifecycle()
                    val translatorMessage by viewModel.translatorMessage.collectAsStateWithLifecycle()
                    val isVoicePackReady by viewModel.isVoicePackReady.collectAsStateWithLifecycle()
                    val isVoiceArabicReady by viewModel.isVoiceArabicReady.collectAsStateWithLifecycle()
                    val isVoiceEnglishReady by viewModel.isVoiceEnglishReady.collectAsStateWithLifecycle()
                    val isVoicePackDownloading by viewModel.isVoicePackDownloading.collectAsStateWithLifecycle()
                    val voicePackProgress by viewModel.voicePackProgress.collectAsStateWithLifecycle()
                    val voicePackMessage by viewModel.voicePackMessage.collectAsStateWithLifecycle()
                    val aiSuggestionsUiState by viewModel.aiSuggestionsUiState.collectAsStateWithLifecycle()
                    val extraPackStatus by viewModel.extraPackStatus.collectAsStateWithLifecycle()
                    val localLlmStatus by viewModel.localLlmStatus.collectAsStateWithLifecycle()
                    val translationLanguagePacks by viewModel.translationLanguagePacks.collectAsStateWithLifecycle()
                    SettingsAndAboutScreen(
                        settings = settings,
                        arabicInkState = arabicInkState,
                        englishInkState = englishInkState,
                        extraPackStatus = extraPackStatus,
                        isTranslatorReady = isTranslatorReady,
                        isTranslatorDownloading = isTranslatorDownloading,
                        translatorMessage = translatorMessage,
                        isVoicePackReady = isVoicePackReady,
                        isVoiceArabicReady = isVoiceArabicReady,
                        isVoiceEnglishReady = isVoiceEnglishReady,
                        isVoicePackDownloading = isVoicePackDownloading,
                        voicePackProgress = voicePackProgress,
                        voicePackMessage = voicePackMessage,
                        userEmail = userEmail,
                        userDisplayName = userDisplayName,
                        syncStatus = syncStatus,
                        onBackupNow = {
                            if (cloudSyncViewModel == null) {
                                onRequestSignIn()
                            } else {
                                cloudSyncViewModel.backupNow { res ->
                                    showMessage(
                                        if (res.isSuccess) "تم رفع الإعدادات والحافظة إلى السحابة"
                                        else "فشل الرفع السحابي"
                                    )
                                }
                            }
                        },
                        onRestoreNow = {
                            if (cloudSyncViewModel == null) {
                                onRequestSignIn()
                            } else {
                                cloudSyncViewModel.restoreNow { res ->
                                    showMessage(
                                        res.fold(
                                            onSuccess = { count -> "تمت الاستعادة بنجاح ($count عنصر وكلمة)" },
                                            onFailure = { "تعذرت الاستعادة من السحابة" }
                                        )
                                    )
                                }
                            }
                        },
                        onSignOut = onSignOut,
                        onSignInRequested = onRequestSignIn,
                        onLanguageChange = viewModel::setLanguage,
                        onThemeModeChange = viewModel::setThemeMode,
                        onVibrationChange = viewModel::setVibrationEnabled,
                        onSoundChange = viewModel::setSoundEnabled,
                        onSoundProfileSelect = viewModel::setSoundProfile,
                        onSoundVolumeChange = viewModel::setSoundVolume,
                        onDistinctSpaceDeleteSoundChange = viewModel::setDistinctSpaceDeleteSound,
                        onPreviewSound = viewModel::previewSoundProfile,
                        onPredictionsChange = viewModel::setPredictionsEnabled,
                        onDisableEmojiSuggestionsChange = viewModel::setDisableEmojiSuggestions,
                        onAiSuggestionsChange = viewModel::setAiSuggestionsEnabled,
                        onAiButtonPositionChange = viewModel::setAiButtonPosition,
                        onAiExecutionModeChange = viewModel::setAiExecutionMode,
                        aiSuggestionsUiState = aiSuggestionsUiState,
                        onTestAiSuggestions = viewModel::testAiContextualSuggestions,
                        onClearAiTest = viewModel::clearAiTestState,
                        onAutoCorrectChange = viewModel::setAutoCorrectEnabled,
                        onIraqiDialectChange = viewModel::setIraqiDialectEnabled,
                        onHandwritingModeChange = viewModel::setHandwritingMode,
                        onSpacebarCursorSwipeChange = viewModel::setSpacebarCursorSwipeEnabled,
                        onBackspaceSwipeDeleteChange = viewModel::setBackspaceSwipeDeleteEnabled,
                        onSwipeDeleteModeChange = viewModel::setSwipeDeleteMode,
                        onShowNumberRowChange = viewModel::setShowNumberRow,
                        onShowTopBarChange = viewModel::setShowTopBar,
                        onOneHandedModeChange = viewModel::setOneHandedModeEnabled,
                        onOneHandedSideChange = viewModel::setOneHandedSide,
                        onFloatingKeyboardChange = viewModel::setFloatingKeyboardEnabled,
                        onFancyFontStyleChange = viewModel::setFancyFontStyle,
                        onIncognitoModeChange = viewModel::setIncognitoModeEnabled,
                        onDynamicColorChange = viewModel::setDynamicColorEnabled,
                        onPerformanceModeChange = viewModel::setPerformanceMode,
                        onToolbarToolVisibleChange = viewModel::setToolbarToolVisible,
                        onMoveToolbarTool = viewModel::moveToolbarTool,
                        onResetToolbarDefault = viewModel::resetToolbarToDefault,
                        onDownloadInkModel = viewModel::downloadInkModel,
                        onDownloadTranslatePack = viewModel::downloadTranslatorPack,
                        onDownloadVoicePack = viewModel::downloadOptionalVoicePack,
                        onDownloadAiProofreadPack = viewModel::downloadAiProofreadPack,
                        translationLanguagePacks = translationLanguagePacks,
                        onDownloadTranslationLanguage = viewModel::downloadTranslationLanguage,
                        onDeleteTranslationLanguage = viewModel::deleteTranslationLanguage,
                        onDownloadIosEmojiPack = viewModel::downloadIosEmojiPack,
                        onDeleteIosEmojiPack = viewModel::deleteIosEmojiPack,
                        onDownloadLexiconPack = viewModel::downloadLexiconPack,
                        onDeleteLexiconPack = viewModel::deleteLexiconPack,
                        onDownloadHandwritingPack = viewModel::downloadHandwritingPack,
                        onDeleteHandwritingPack = viewModel::deleteHandwritingPack,
                        onDeleteVoicePack = viewModel::deleteOptionalVoicePack,
                        onDeleteAiProofreadPack = viewModel::deleteAiProofreadPack,
                        onDownloadFullExtraPack = viewModel::downloadFullExtraPack,
                        onDeleteFullExtraPack = viewModel::deleteFullExtraPack,
                        localLlmStatus = localLlmStatus,
                        onSelectLocalLlmVariant = viewModel::selectLocalLlmVariant,
                        onStartLocalLlmDownload = viewModel::startLocalLlmDownload,
                        onPauseLocalLlmDownload = viewModel::pauseLocalLlmDownload,
                        onToggleLocalLlmEnabled = viewModel::setLocalLlmEnabled,
                        onToggleLocalLlmAutoUnloadIdle = viewModel::setLocalLlmAutoUnloadIdle,
                        onDeleteLocalLlm = viewModel::deleteLocalLlm,
                        onRunLocalRewrite = viewModel::rewriteWithLocalAi,
                        onRunLocalSummarize = viewModel::summarizeWithLocalAi,
                        onRunLocalContextualTranslate = viewModel::contextualTranslateWithLocalAi,
                        onClearLearnedWords = {
                            viewModel.clearLearnedWords()
                            cloudSyncViewModel?.syncClearLearnedWords()
                        },
                        clipboardCount = clipboardItems.size,
                        onNavigateToThemeStore = { navController.navigate("theme_store") },
                        onNavigateToCustomization = { navigateTo(AppDestination.Customize) },
                        onNavigateToDictionaries = { navigateTo(AppDestination.Dictionaries) },
                        onNavigateToClipboard = { navigateTo(AppDestination.Clipboard) },
                        onOpenClipboardFillChat = {
                            navController.navigate("clipboard_fill_chat") {
                                launchSingleTop = true
                            }
                        },
                        onShortcutsEnabledChange = viewModel::setShortcutsEnabled,
                        onShortcutsAutoExpandChange = viewModel::setShortcutsAutoExpandOnSpaceOrEnter,
                        onNavigateToShortcuts = {
                            navController.navigate("shortcuts_manage") {
                                launchSingleTop = true
                            }
                        },
                        onUpdateMrGestureSettings = viewModel::updateMrGestureSettings,
                        onSetMrShowFirstUseHint = viewModel::setMrShowFirstUseHint,
                        onToggleMrNotificationShortcut = { enabled ->
                            viewModel.setMrNotificationShortcutEnabled(enabled)
                            val appCtx = viewModel.getApplication<android.app.Application>()
                            if (enabled) {
                                com.example.overlay.MrQuickSettingsTileService.requestAddToControlCenter(
                                    context = appCtx,
                                    onFeedback = showMessage
                                )
                            } else {
                                com.example.overlay.MrFloatingCaptureService.sendAction(
                                    appCtx,
                                    com.example.engine.MrOverlayActions.ACTION_HIDE_NOTIFICATION
                                )
                                com.example.overlay.MrQuickSettingsTileService.requestTileSync(appCtx)
                                showMessage("يمكنك إزالة زر (ترجمة Mr) من تعديل مركز التحكم")
                            }
                        },
                        initialExpandedCategoryKey = pendingSettingsCategory ?: requestedSettingsCategory,
                        onShowMessage = showMessage
                    )
                }
                composable("shortcuts_manage") {
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    ShortcutsScreen(
                        shortcuts = settings.textShortcuts,
                        shortcutsEnabled = settings.shortcutsEnabled,
                        autoExpandOnSpaceOrEnter = settings.shortcutsAutoExpandOnSpaceOrEnter,
                        onToggleShortcutsEnabled = viewModel::setShortcutsEnabled,
                        onToggleAutoExpand = viewModel::setShortcutsAutoExpandOnSpaceOrEnter,
                        onSaveShortcut = viewModel::addOrUpdateShortcut,
                        onDeleteShortcut = viewModel::deleteShortcut,
                        onResetDefaults = viewModel::resetShortcutsToDefault,
                        onClearAll = viewModel::clearAllShortcuts,
                        onBack = { navController.popBackStack() },
                        onShowMessage = showMessage
                    )
                }
                composable("clipboard_fill_chat") {
                    val clipboardItems by viewModel.clipboardItems.collectAsStateWithLifecycle()
                    ClipboardFillChatScreen(
                        items = clipboardItems,
                        onSaveText = { text ->
                            viewModel.addManualClip(text)
                            cloudSyncViewModel?.syncClipboardUpsert(text, pinned = false)
                        },
                        onTogglePin = { item ->
                            viewModel.toggleClipPin(item)
                            cloudSyncViewModel?.syncClipboardUpsert(item.text, pinned = !item.isPinned)
                        },
                        onDelete = { id ->
                            val target = clipboardItems.firstOrNull { it.id == id }
                            viewModel.deleteClip(id)
                            if (target != null) {
                                cloudSyncViewModel?.syncClipboardDelete(target.text)
                            }
                        },
                        onBack = { navController.popBackStack() },
                        onShowMessage = showMessage
                    )
                }
                composable("theme_store") {
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    ThemeStoreScreen(
                        activeThemeId = settings.keyboardThemeId,
                        onSelectTheme = { themeId ->
                            viewModel.setKeyboardThemeId(themeId)
                            showMessage("تم تطبيق ثيم: ${themeId.labelAr}")
                        },
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
