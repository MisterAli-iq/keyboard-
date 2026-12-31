package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale

data class AppUpdateReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val changelog: String,
    val publishedAtIso: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val releasePageUrl: String
)

sealed interface AppUpdateCheckState {
    data object Idle : AppUpdateCheckState
    data object Checking : AppUpdateCheckState
    data class UpToDate(
        val currentVersion: String,
        val checkedAtMillis: Long,
        val latestRelease: AppUpdateReleaseInfo? = null
    ) : AppUpdateCheckState

    data class UpdateAvailable(
        val currentVersion: String,
        val release: AppUpdateReleaseInfo,
        val checkedAtMillis: Long
    ) : AppUpdateCheckState

    data class Error(
        val message: String,
        val checkedAtMillis: Long
    ) : AppUpdateCheckState
}

object AppUpdateManager {

    const val GITHUB_OWNER = "MisterAli-iq"
    const val GITHUB_REPO = "mr-keyboard"
    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

    private const val PREFS_NAME = "mr_keyboard_app_updates"
    private const val KEY_AUTO_CHECK_ENABLED = "auto_check_enabled"
    private const val KEY_LAST_CHECK_MILLIS = "last_check_millis"
    private const val KEY_LAST_SUCCESS_JSON = "last_success_json"

    private const val AUTO_CHECK_MIN_INTERVAL_MS = 30L * 60L * 1000L
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 15_000

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<AppUpdateCheckState>(AppUpdateCheckState.Idle)
    val state: StateFlow<AppUpdateCheckState> = _state.asStateFlow()

    private val _autoCheckEnabled = MutableStateFlow(true)
    val autoCheckEnabled: StateFlow<Boolean> = _autoCheckEnabled.asStateFlow()

    private val _lastCheckMillis = MutableStateFlow(0L)
    val lastCheckMillis: StateFlow<Long> = _lastCheckMillis.asStateFlow()

    @Volatile
    private var initializedFromPrefs = false

    @Volatile
    private var inFlight = false

    fun initialize(context: Context, currentVersion: String = BuildConfig.VERSION_NAME) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_AUTO_CHECK_ENABLED, true)
        val lastChecked = prefs.getLong(KEY_LAST_CHECK_MILLIS, 0L)
        _autoCheckEnabled.value = enabled
        _lastCheckMillis.value = lastChecked

        if (!initializedFromPrefs) {
            initializedFromPrefs = true
            val cachedJson = prefs.getString(KEY_LAST_SUCCESS_JSON, null)
            if (!cachedJson.isNullOrBlank() && _state.value is AppUpdateCheckState.Idle) {
                val cachedRelease = parseReleaseJson(cachedJson)
                if (cachedRelease != null) {
                    _state.value = if (isNewerVersion(cachedRelease.versionName, currentVersion)) {
                        AppUpdateCheckState.UpdateAvailable(
                            currentVersion = currentVersion,
                            release = cachedRelease,
                            checkedAtMillis = lastChecked
                        )
                    } else {
                        AppUpdateCheckState.UpToDate(
                            currentVersion = currentVersion,
                            checkedAtMillis = lastChecked,
                            latestRelease = cachedRelease
                        )
                    }
                }
            }
        }
    }

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        _autoCheckEnabled.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CHECK_ENABLED, enabled)
            .apply()
    }

    /**
     * Performs a quiet background check at most once every 30 minutes when auto-check is enabled.
     * Automatically skipped under Robolectric/unit test environments.
     */
    fun checkForUpdatesIfDue(
        context: Context,
        currentVersion: String = BuildConfig.VERSION_NAME,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (isRunningInTestEnvironment()) return
        val appContext = context.applicationContext
        initialize(appContext, currentVersion)
        if (!_autoCheckEnabled.value) return
        val lastChecked = _lastCheckMillis.value
        if (lastChecked > 0L && (nowMillis - lastChecked) < AUTO_CHECK_MIN_INTERVAL_MS) {
            return
        }
        backgroundScope.launch {
            checkForUpdatesInternal(
                context = appContext,
                currentVersion = currentVersion,
                silent = true
            )
        }
    }

    suspend fun checkForUpdatesNow(
        context: Context,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): AppUpdateCheckState {
        val appContext = context.applicationContext
        initialize(appContext, currentVersion)
        return checkForUpdatesInternal(
            context = appContext,
            currentVersion = currentVersion,
            silent = false
        )
    }

    private suspend fun checkForUpdatesInternal(
        context: Context,
        currentVersion: String,
        silent: Boolean
    ): AppUpdateCheckState = withContext(Dispatchers.IO) {
        if (inFlight) return@withContext _state.value
        inFlight = true
        val previousState = _state.value
        if (!silent) {
            _state.value = AppUpdateCheckState.Checking
        }

        val checkedAt = System.currentTimeMillis()
        try {
            val response = fetchLatestReleaseJson()
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

            when (response) {
                is FetchResult.Success -> {
                    val release = parseReleaseJson(response.body)
                    if (release == null) {
                        val next = AppUpdateCheckState.Error(
                            message = "لا يوجد إصدار APK جاهز للتحميل في أحدث إصدار على GitHub.",
                            checkedAtMillis = checkedAt
                        )
                        if (!silent) {
                            _state.value = next
                        }
                        return@withContext if (silent) previousState else next
                    }

                    prefs.edit()
                        .putLong(KEY_LAST_CHECK_MILLIS, checkedAt)
                        .putString(KEY_LAST_SUCCESS_JSON, response.body)
                        .apply()
                    _lastCheckMillis.value = checkedAt

                    val next = if (isNewerVersion(release.versionName, currentVersion)) {
                        AppUpdateCheckState.UpdateAvailable(
                            currentVersion = currentVersion,
                            release = release,
                            checkedAtMillis = checkedAt
                        )
                    } else {
                        AppUpdateCheckState.UpToDate(
                            currentVersion = currentVersion,
                            checkedAtMillis = checkedAt,
                            latestRelease = release
                        )
                    }
                    _state.value = next
                    next
                }

                is FetchResult.Failure -> {
                    val next = AppUpdateCheckState.Error(
                        message = response.arabicMessage,
                        checkedAtMillis = checkedAt
                    )
                    if (!silent) {
                        _state.value = next
                    }
                    if (silent) previousState else next
                }
            }
        } finally {
            inFlight = false
        }
    }

    private sealed interface FetchResult {
        data class Success(val body: String) : FetchResult
        data class Failure(val arabicMessage: String) : FetchResult
    }

    private fun fetchLatestReleaseJson(): FetchResult {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(LATEST_RELEASE_API_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "MrKeyboard-Android/${BuildConfig.VERSION_NAME}")
            }

            val statusCode = connection.responseCode
            when (statusCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    FetchResult.Success(body)
                }

                HttpURLConnection.HTTP_NOT_FOUND -> FetchResult.Failure(
                    "لا توجد إصدارات منشورة بعد على GitHub أو أن المستودع خاص."
                )

                HttpURLConnection.HTTP_FORBIDDEN -> FetchResult.Failure(
                    "تم الوصول إلى حد الفحص المؤقت من GitHub، يرجى المحاولة لاحقاً."
                )

                else -> FetchResult.Failure(
                    "تعذر التحقق من التحديثات حالياً (رمز الاستجابة: $statusCode)."
                )
            }
        } catch (_: UnknownHostException) {
            FetchResult.Failure("لا يوجد اتصال بالإنترنت. تحقق من الشبكة وحاول مجدداً.")
        } catch (_: SocketTimeoutException) {
            FetchResult.Failure("انتهت مهلة الاتصال بالخادم. تحقق من الإنترنت وحاول مجدداً.")
        } catch (_: IOException) {
            FetchResult.Failure("حدث خطأ في الاتصال بالإنترنت أثناء فحص التحديثات.")
        } catch (_: Throwable) {
            FetchResult.Failure("تعذر إتمام فحص التحديثات. يمكنك فتح صفحة الإصدارات يدوياً.")
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Parses a GitHub Release JSON payload.
     * - Ignores draft releases.
     * - Picks the first asset whose filename ends with `.apk` and whose download URL starts with `https://`.
     */
    fun parseReleaseJson(rawJson: String): AppUpdateReleaseInfo? {
        return try {
            val root = JSONObject(rawJson)
            if (root.optBoolean("draft", false)) {
                return null
            }
            val tagName = root.optString("tag_name", "").trim()
            if (tagName.isEmpty()) return null

            val normalizedVersion = normalizeVersionName(tagName)
            val title = root.optString("name", "").trim().ifEmpty { tagName }
            val changelog = root.optString("body", "").trim()
            val publishedAtIso = root.optString("published_at", "").trim()
            val htmlUrl = root.optString("html_url", "").trim()
                .takeIf { it.startsWith("https://", ignoreCase = true) }
                ?: RELEASES_PAGE_URL

            val assets = root.optJSONArray("assets") ?: JSONArray()
            var apkUrl = ""
            var apkFileName = ""
            var apkSizeBytes = 0L

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val downloadUrl = asset.optString("browser_download_url", "").trim()
                if (name.endsWith(".apk", ignoreCase = true) &&
                    downloadUrl.startsWith("https://", ignoreCase = true)
                ) {
                    apkUrl = downloadUrl
                    apkFileName = name
                    apkSizeBytes = asset.optLong("size", 0L).coerceAtLeast(0L)
                    break
                }
            }

            if (apkUrl.isEmpty()) return null

            AppUpdateReleaseInfo(
                tagName = tagName,
                versionName = normalizedVersion,
                title = title,
                changelog = changelog,
                publishedAtIso = publishedAtIso,
                apkDownloadUrl = apkUrl,
                apkFileName = apkFileName,
                apkSizeBytes = apkSizeBytes,
                releasePageUrl = htmlUrl
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun normalizeVersionName(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("v", ignoreCase = true)) {
            trimmed.substring(1).trim()
        } else {
            trimmed
        }
    }

    /**
     * Numeric Semantic Version comparison.
     * Strips leading `v`/`V` and compares numeric components sequentially so e.g. `1.10` > `1.2`.
     * Returns > 0 if [remoteVersion] > [currentVersion], 0 if equal, < 0 if older.
     */
    fun compareVersions(remoteVersion: String, currentVersion: String): Int {
        val remoteCore = normalizeVersionName(remoteVersion)
            .substringBefore('+')
            .substringBefore('-')
        val currentCore = normalizeVersionName(currentVersion)
            .substringBefore('+')
            .substringBefore('-')

        val remoteParts = remoteCore.split('.').map { extractLeadingInt(it) }
        val currentParts = currentCore.split('.').map { extractLeadingInt(it) }
        val maxLen = maxOf(remoteParts.size, currentParts.size)

        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }

        val remoteHasPre = normalizeVersionName(remoteVersion).substringBefore('+').contains('-')
        val currentHasPre = normalizeVersionName(currentVersion).substringBefore('+').contains('-')
        return when {
            !remoteHasPre && currentHasPre -> 1
            remoteHasPre && !currentHasPre -> -1
            else -> 0
        }
    }

    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        return compareVersions(remoteVersion, currentVersion) > 0
    }

    private fun extractLeadingInt(segment: String): Int {
        val digits = segment.trim().takeWhile { it.isDigit() }
        return digits.toIntOrNull() ?: 0
    }

    fun openApkDownload(context: Context, release: AppUpdateReleaseInfo): Boolean {
        return openExternalHttpsUrl(context, release.apkDownloadUrl)
    }

    fun openReleasesPage(context: Context, url: String = RELEASES_PAGE_URL): Boolean {
        val target = if (url.startsWith("https://", ignoreCase = true)) url else RELEASES_PAGE_URL
        return openExternalHttpsUrl(context, target)
    }

    private fun openExternalHttpsUrl(context: Context, url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun formatApkSize(bytes: Long): String {
        if (bytes <= 0L) return "غير محدد"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatRelativeLastCheckArabic(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (timestampMillis <= 0L) return "لم يتم الفحص بعد"
        val diffMs = (nowMillis - timestampMillis).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L

        return when {
            minutes < 1L -> "الآن"
            minutes == 1L -> "منذ دقيقة واحدة"
            minutes == 2L -> "منذ دقيقتين"
            minutes in 3L..10L -> "منذ $minutes دقائق"
            minutes < 60L -> "منذ $minutes دقيقة"
            hours == 1L -> "منذ ساعة واحدة"
            hours == 2L -> "منذ ساعتين"
            hours in 3L..10L -> "منذ $hours ساعات"
            hours < 24L -> "منذ $hours ساعة"
            days == 1L -> "منذ يوم واحد"
            days == 2L -> "منذ يومين"
            days in 3L..10L -> "منذ $days أيام"
            else -> "منذ $days يوماً"
        }
    }

    fun isRunningInTestEnvironment(): Boolean {
        val fingerprint = Build.FINGERPRINT?.lowercase(Locale.US).orEmpty()
        if (fingerprint.contains("robolectric")) return true
        return try {
            Class.forName("org.robolectric.Robolectric")
            true
        } catch (_: ClassNotFoundException) {
            false
        }
    }

    /** Test helper to reset in-memory state cleanly between unit tests. */
    internal fun resetForTesting() {
        initializedFromPrefs = false
        inFlight = false
        _state.value = AppUpdateCheckState.Idle
        _autoCheckEnabled.value = true
        _lastCheckMillis.value = 0L
    }
}
