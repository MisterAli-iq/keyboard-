package com.example.data.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

// App Check contract keys defined by the Firebase SDK and runtime harness.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private val appCheckLock = Any()

@Volatile
private var appCheckProviderInstalled = false

@Volatile
private var installedUsingDebugProvider = false

/**
 * Configures Firebase App Check for both debug harnesses (with synchronous Intent debug-token
 * persistence) and real user devices (reCAPTCHA Enterprise via `recaptcha_site_key` resource).
 *
 * Important real-device note:
 * - When launched by an emulator/test harness with `FIREBASE_APPCHECK_DEBUG_TOKEN` (or when a
 *   harness debug token was already persisted), installs [DebugAppCheckProviderFactory] after
 *   synchronously committing the token via `.commit()`.
 * - When a debug APK (e.g. from GitHub Releases) is installed directly on a user's physical phone
 *   with NO debug token extra, installing [DebugAppCheckProviderFactory] would generate a random
 *   unregistered UUID that Firebase rejects with HTTP 403. In that case, we automatically install
 *   [RecaptchaAppCheckProviderFactory] using the bundled `recaptcha_site_key` so Gemini AI works
 *   reliably on real phones too, while still allowing a subsequent launch with a debug token extra
 *   to switch cleanly to [DebugAppCheckProviderFactory].
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    synchronized(appCheckLock) {
        try {
            val appContext = context.applicationContext ?: context

            // 1. Ensure FirebaseApp is initialized
            val firebaseApp = if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            } else {
                FirebaseApp.getInstance()
            }
            if (firebaseApp == null) {
                Log.w(TAG, "FirebaseApp could not be initialized; skipping App Check setup.")
                return
            }

            if (BuildConfig.DEBUG) {
                val persistenceKey = firebaseApp.persistenceKey
                val prefs = appContext.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                val debugTokenFromIntent = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
                val savedDebugToken = prefs.getString(DEBUG_SECRET_KEY, null)
                var tokenUpdated = false

                if (!debugTokenFromIntent.isNullOrEmpty()) {
                    // CRITICAL: MUST use commit() instead of apply() so the secret is written
                    // synchronously before DebugAppCheckProviderFactory reads it.
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, debugTokenFromIntent)
                        .commit()
                    tokenUpdated = savedDebugToken != debugTokenFromIntent
                    Log.d(TAG, "App Check debug secret configured successfully.")
                }

                val hasRegisteredDebugToken = !debugTokenFromIntent.isNullOrEmpty() || !savedDebugToken.isNullOrEmpty()

                if (hasRegisteredDebugToken) {
                    if (!appCheckProviderInstalled || !installedUsingDebugProvider || tokenUpdated) {
                        FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                            DebugAppCheckProviderFactory.getInstance()
                        )
                        appCheckProviderInstalled = true
                        installedUsingDebugProvider = true
                        Log.d(TAG, "DebugAppCheckProviderFactory installed.")
                    }
                    return
                }

                // Real physical device running a debug APK without a harness debug token:
                // prefer bundled reCAPTCHA Enterprise key so Firebase AI Logic attestation succeeds.
                if (appCheckProviderInstalled) return
                val siteKey = resolveRecaptchaSiteKey(appContext)
                if (!siteKey.isNullOrBlank()) {
                    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckProviderInstalled = true
                    installedUsingDebugProvider = false
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed for standalone device build.")
                } else {
                    Log.w(TAG, "No debug token and no recaptcha_site_key; falling back to DebugAppCheckProviderFactory.")
                    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    appCheckProviderInstalled = true
                    installedUsingDebugProvider = true
                }
            } else {
                if (appCheckProviderInstalled) return

                // 3. Release: Look up recaptcha_site_key safely without throwing Resources.NotFoundException
                val siteKey = resolveRecaptchaSiteKey(appContext)
                if (!siteKey.isNullOrBlank()) {
                    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckProviderInstalled = true
                    installedUsingDebugProvider = false
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key string resource not found or blank in package.")
                }
            }
        } catch (t: Throwable) {
            // Catch Throwable so linkage/init errors never crash MainActivity or the IME service
            Log.e(TAG, "Failed to initialize Firebase App Check", t)
        }
    }
}

private fun resolveRecaptchaSiteKey(appContext: Context): String? {
    val resId = appContext.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        appContext.packageName
    )
    if (resId == 0) return null
    return appContext.getString(resId).trim().ifEmpty { null }
}

/**
 * Triggers a best-effort background App Check token fetch so the first Gemini AI request
 * doesn't pay a 1-2s cold attestation penalty when the user taps Smart Reply or Gemini Chat.
 */
fun prewarmAppCheckToken(context: Context) {
    runCatching {
        val appContext = context.applicationContext ?: context
        if (FirebaseApp.getApps(appContext).isEmpty()) return
        FirebaseAppCheck.getInstance().getAppCheckToken(false)
    }
}
