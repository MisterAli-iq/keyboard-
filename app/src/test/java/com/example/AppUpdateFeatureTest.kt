package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.SettingsUpdatesSection
import com.example.ui.theme.MrKeyboardTheme
import com.example.update.AppUpdateCheckState
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateReleaseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateFeatureTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun setUp() {
        AppUpdateManager.resetForTesting()
    }

    @Test
    fun `semantic version comparison compares numeric segments and strips v prefix`() {
        assertTrue(AppUpdateManager.isNewerVersion("1.10", "1.2"))
        assertTrue(AppUpdateManager.isNewerVersion("v1.10", "1.2"))
        assertTrue(AppUpdateManager.isNewerVersion("V2.0.0", "1.9.9"))
        assertTrue(AppUpdateManager.isNewerVersion("1.2.1", "1.2"))
        assertFalse(AppUpdateManager.isNewerVersion("1.2", "1.10"))
        assertFalse(AppUpdateManager.isNewerVersion("v1.1", "1.1.0"))
        assertEquals(0, AppUpdateManager.compareVersions("v1.1", "1.1.0"))
        assertTrue(AppUpdateManager.isNewerVersion("1.2.0", "1.2.0-beta"))
    }

    @Test
    fun `parseReleaseJson skips drafts and selects first https apk asset`() {
        val draftJson = """
            {
              "tag_name": "v2.0",
              "name": "Draft Release",
              "draft": true,
              "body": "Hidden draft",
              "html_url": "https://github.com/MisterAli-iq/mr-keyboard/releases/tag/v2.0",
              "assets": [
                {
                  "name": "MrKeyboard-v2.0.apk",
                  "size": 10485760,
                  "browser_download_url": "https://github.com/MisterAli-iq/mr-keyboard/releases/download/v2.0/MrKeyboard-v2.0.apk"
                }
              ]
            }
        """.trimIndent()
        assertNull(AppUpdateManager.parseReleaseJson(draftJson))

        val validJson = """
            {
              "tag_name": "v1.10",
              "name": "Mr. Keyboard v1.10",
              "draft": false,
              "body": "تحسينات سرعة وإصلاح أخطاء",
              "published_at": "2026-12-31T10:00:00Z",
              "html_url": "https://github.com/MisterAli-iq/mr-keyboard/releases/tag/v1.10",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 512,
                  "browser_download_url": "https://github.com/MisterAli-iq/mr-keyboard/releases/download/v1.10/checksums.txt"
                },
                {
                  "name": "insecure.apk",
                  "size": 1024,
                  "browser_download_url": "http://example.com/insecure.apk"
                },
                {
                  "name": "MrKeyboard-v1.10.apk",
                  "size": 15728640,
                  "browser_download_url": "https://github.com/MisterAli-iq/mr-keyboard/releases/download/v1.10/MrKeyboard-v1.10.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateManager.parseReleaseJson(validJson)
        assertNotNull(parsed)
        assertEquals("v1.10", parsed!!.tagName)
        assertEquals("1.10", parsed.versionName)
        assertEquals("Mr. Keyboard v1.10", parsed.title)
        assertEquals("تحسينات سرعة وإصلاح أخطاء", parsed.changelog)
        assertEquals("MrKeyboard-v1.10.apk", parsed.apkFileName)
        assertEquals(15728640L, parsed.apkSizeBytes)
        assertTrue(parsed.apkDownloadUrl.startsWith("https://"))
    }

    @Test
    fun `formatting helpers and test environment guard work correctly`() {
        assertEquals("15.0 MB", AppUpdateManager.formatApkSize(15L * 1024L * 1024L))
        assertEquals("512 KB", AppUpdateManager.formatApkSize(512L * 1024L))
        assertEquals("لم يتم الفحص بعد", AppUpdateManager.formatRelativeLastCheckArabic(0L))

        val now = 1_700_000_000_000L
        assertEquals("الآن", AppUpdateManager.formatRelativeLastCheckArabic(now - 20_000L, now))
        assertEquals("منذ 5 دقائق", AppUpdateManager.formatRelativeLastCheckArabic(now - 5L * 60_000L, now))
        assertEquals("منذ ساعتين", AppUpdateManager.formatRelativeLastCheckArabic(now - 2L * 3_600_000L, now))

        assertTrue(AppUpdateManager.isRunningInTestEnvironment())

        val context = ApplicationProvider.getApplicationContext<Context>()
        AppUpdateManager.setAutoCheckEnabled(context, false)
        assertFalse(AppUpdateManager.autoCheckEnabled.value)
        AppUpdateManager.setAutoCheckEnabled(context, true)
        assertTrue(AppUpdateManager.autoCheckEnabled.value)
    }

    @Test
    fun `settings updates section starts collapsed and renders UpdateAvailable UpToDate and Error states`() {
        var expandedState by mutableStateOf(false)
        var updateState by mutableStateOf<AppUpdateCheckState>(AppUpdateCheckState.Idle)
        var autoCheckState by mutableStateOf(true)
        var checkClicks = 0
        var downloadUrlClicked: String? = null
        var releasesUrlClicked: String? = null

        val sampleRelease = AppUpdateReleaseInfo(
            tagName = "v2.0",
            versionName = "2.0",
            title = "Mr. Keyboard v2.0",
            changelog = "ميزات جديدة وتحسينات في الأداء",
            publishedAtIso = "2026-12-31T10:00:00Z",
            apkDownloadUrl = "https://github.com/MisterAli-iq/mr-keyboard/releases/download/v2.0/MrKeyboard-v2.0.apk",
            apkFileName = "MrKeyboard-v2.0.apk",
            apkSizeBytes = 12L * 1024L * 1024L,
            releasePageUrl = "https://github.com/MisterAli-iq/mr-keyboard/releases/tag/v2.0"
        )

        composeTestRule.setContent {
            MrKeyboardTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        SettingsUpdatesSection(
                            expanded = expandedState,
                            onToggle = { expandedState = !expandedState },
                            overrideUpdateState = updateState,
                            overrideAutoCheckEnabled = autoCheckState,
                            overrideLastCheckMillis = 0L,
                            onCheckNowOverride = { checkClicks++ },
                            onToggleAutoCheckOverride = { autoCheckState = it },
                            onDownloadClickOverride = { downloadUrlClicked = it.apkDownloadUrl },
                            onOpenReleasesClickOverride = { releasesUrlClicked = it }
                        )
                    }
                }
            }
        }

        // Collapsed by default
        composeTestRule.onNodeWithTag("settings_cat_updates").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("btn_check_updates").assertCountEquals(0)

        // Expand section -> shows version info, check button, and auto-check switch
        composeTestRule.onNodeWithTag("settings_cat_updates").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("updates_version_info").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_check_updates").assertIsDisplayed().performClick()
        assertEquals(1, checkClicks)

        // Toggle auto-check switch
        composeTestRule.onNodeWithTag("switch_auto_check_updates").performClick()
        composeTestRule.waitForIdle()
        assertFalse(autoCheckState)

        // UpdateAvailable state
        updateState = AppUpdateCheckState.UpdateAvailable(
            currentVersion = BuildConfig.VERSION_NAME,
            release = sampleRelease,
            checkedAtMillis = System.currentTimeMillis()
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("updates_status_badge", useUnmergedTree = true)
            .assertTextContains("v2.0", substring = true)
        composeTestRule.onNodeWithTag("updates_available_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("updates_changelog_text").assertTextContains("ميزات جديدة", substring = true)
        composeTestRule.onNodeWithTag("btn_download_update").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(sampleRelease.apkDownloadUrl, downloadUrlClicked)
        composeTestRule.onNodeWithTag("btn_open_releases_page").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(sampleRelease.releasePageUrl, releasesUrlClicked)

        // UpToDate state
        updateState = AppUpdateCheckState.UpToDate(
            currentVersion = BuildConfig.VERSION_NAME,
            checkedAtMillis = System.currentTimeMillis()
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("updates_up_to_date_card").performScrollTo().assertIsDisplayed()

        // Error state
        releasesUrlClicked = null
        updateState = AppUpdateCheckState.Error(
            message = "لا توجد إصدارات منشورة بعد",
            checkedAtMillis = System.currentTimeMillis()
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("updates_error_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_error_open_releases").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(AppUpdateManager.RELEASES_PAGE_URL, releasesUrlClicked)
    }
}
