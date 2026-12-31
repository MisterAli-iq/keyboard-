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

/**
 * Configures Firebase App Check for debug (with synchronous Intent debug-token persistence)
 * and release (reCAPTCHA Enterprise via `recaptcha_site_key` resource) builds.
 * Safe to invoke from both `MainActivity.onCreate()` and `MrKeyboardService.onCreate()`.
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
                // 2. Debug: Read debug token from Intent extra when launched with one
                val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
                var tokenUpdated = false

                if (!debugToken.isNullOrEmpty()) {
                    val persistenceKey = firebaseApp.persistenceKey
                    val prefs = appContext.getSharedPreferences(
                        "$DEBUG_STORE_PREFIX$persistenceKey",
                        Context.MODE_PRIVATE
                    )
                    val previousToken = prefs.getString(DEBUG_SECRET_KEY, null)
                    // CRITICAL: MUST use commit() instead of apply() so the secret is written
                    // synchronously before DebugAppCheckProviderFactory reads it.
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, debugToken)
                        .commit()
                    tokenUpdated = previousToken != debugToken
                    Log.d(TAG, "App Check debug secret configured successfully.")
                } else if (!appCheckProviderInstalled) {
                    Log.w(TAG, "No debug token found in Intent extra.")
                }

                if (!appCheckProviderInstalled || tokenUpdated) {
                    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    appCheckProviderInstalled = true
                    Log.d(TAG, "DebugAppCheckProviderFactory installed.")
                }
            } else {
                if (appCheckProviderInstalled) return

                // 3. Release: Look up recaptcha_site_key safely without throwing Resources.NotFoundException
                val resId = appContext.resources.getIdentifier(
                    RECAPTCHA_SITE_KEY_RES,
                    "string",
                    appContext.packageName
                )
                if (resId != 0) {
                    val siteKey = appContext.getString(resId)
                    if (siteKey.isNotBlank()) {
                        FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                            RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                        )
                        appCheckProviderInstalled = true
                        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    } else {
                        Log.e(TAG, "recaptcha_site_key resource string is blank.")
                    }
                } else {
                    Log.e(TAG, "recaptcha_site_key string resource not found in package.")
                }
            }
        } catch (t: Throwable) {
            // Catch Throwable so linkage/init errors never crash MainActivity or the IME service
            Log.e(TAG, "Failed to initialize Firebase App Check", t)
        }
    }
}
