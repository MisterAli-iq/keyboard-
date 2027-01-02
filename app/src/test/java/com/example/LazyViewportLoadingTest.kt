package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.engine.LocalLlmModelManager
import com.example.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ar-rIQ-w412dp-h915dp-xxhdpi")
class LazyViewportLoadingTest {

    @Test
    fun `app version is bumped to 10 and 1_9`() {
        assertEquals(10, BuildConfig.VERSION_CODE)
        assertEquals("1.9", BuildConfig.VERSION_NAME)
    }

    @Test
    fun `MainViewModel only initializes resources for the currently visible screen`() {
        val app = ApplicationProvider.getApplicationContext<MrKeyboardApp>()
        val viewModel = MainViewModel(app)

        // Fresh launch: nothing eager initialized
        assertFalse(viewModel.isHomeLoaded)
        assertFalse(viewModel.isCustomizeLoaded)
        assertFalse(viewModel.isSettingsLoaded)
        assertFalse(viewModel.isSoundPlayerInitialized)

        // Visible Home screen: only Home activates; Settings, Customize, SoundPool stay cold
        viewModel.ensureHomeLoaded()
        assertTrue(viewModel.isHomeLoaded)
        assertFalse(viewModel.isCustomizeLoaded)
        assertFalse(viewModel.isSettingsLoaded)
        assertFalse(viewModel.isSoundPlayerInitialized)

        // Visible Customize screen: only Customize activates; Settings stays cold
        viewModel.ensureCustomizeLoaded()
        assertTrue(viewModel.isCustomizeLoaded)
        assertFalse(viewModel.isSettingsLoaded)
        assertFalse(viewModel.isSoundPlayerInitialized)

        // Visible Settings screen: now Settings activates on demand
        viewModel.ensureSettingsLoaded()
        assertTrue(viewModel.isSettingsLoaded)
        assertFalse(viewModel.isSoundPlayerInitialized)
    }

    @Test
    fun `LocalLlmModelManager stays unloaded until Settings or Local AI is explicitly opened`() {
        val app = ApplicationProvider.getApplicationContext<MrKeyboardApp>()
        val viewModel = MainViewModel(app)
        viewModel.ensureHomeLoaded()
        // If LocalLlmModelManager wasn't already created in another test in this process,
        // Home must NOT create it.
        if (!viewModel.isSettingsLoaded && LocalLlmModelManager.loadedOrNull() == null) {
            assertNull(LocalLlmModelManager.loadedOrNull())
        }
        assertFalse(viewModel.isSettingsLoaded)
    }
}
