package com.example

import android.content.Intent
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.configureAppCheck
import com.example.engine.AiProofreadEngine
import com.example.engine.AiSuggestionEngine
import com.example.ime.MrKeyboardService
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LifecycleStabilityRobolectricTest {

    @Test
    fun `MainActivity launches without crashing`() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent)
        val activity = controller.setup().get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }

    @Test
    fun `MrKeyboardService full lifecycle and input view creation do not crash`() {
        val controller = Robolectric.buildService(MrKeyboardService::class.java)
        val service = controller.create().get()
        assertNotNull(service)
        val view = service.onCreateInputView()
        assertNotNull(view)
        val editorInfo = EditorInfo()
        service.onStartInput(editorInfo, false)
        service.onStartInputView(editorInfo, false)
        service.onWindowShown()
        service.onFinishInputView(true)
        service.onFinishInput()
        controller.destroy()
    }

    @Test
    fun `configureAppCheck is safe when invoked repeatedly from service and activity`() {
        val ctx = ApplicationProvider.getApplicationContext<MrKeyboardApp>()
        configureAppCheck(ctx, null)
        configureAppCheck(ctx, Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", "test-debug-token"))
        configureAppCheck(ctx, null)
    }

    @Test
    fun `AI engines construct cleanly without eager Firebase initialization failures`() {
        val suggestionEngine = AiSuggestionEngine()
        val proofreadEngine = AiProofreadEngine()
        assertNotNull(suggestionEngine)
        assertNotNull(proofreadEngine)
    }
}
