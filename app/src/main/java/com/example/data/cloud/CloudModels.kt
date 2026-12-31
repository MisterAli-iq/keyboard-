package com.example.data.cloud

import androidx.annotation.Keep
import com.example.data.local.ClipboardEntity
import com.example.data.local.LearnedWordEntity
import com.example.data.preferences.AiButtonPosition
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.BackgroundPreset
import com.example.data.preferences.DefaultKeyboardSizes
import com.example.data.preferences.HandwritingMode
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardPreferences
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.KeyboardThemeId
import com.example.data.preferences.OneHandedSide
import com.example.data.preferences.SoundProfile
import com.example.data.preferences.SwipeDeleteMode
import com.example.data.preferences.ToolbarToolId
import com.example.engine.FancyFontStyle
import com.example.engine.TextShortcutEngine
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.MessageDigest

@Keep
@IgnoreExtraProperties
data class CloudKeyboardSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val activeLanguage: String = KeyboardLanguage.ARABIC.code,
    val themeMode: String = AppThemeMode.DARK.code,
    val keyboardThemeId: String = KeyboardThemeId.PEARL_LIGHT.code,
    val backgroundPreset: String = BackgroundPreset.DEFAULT.code,
    val backgroundBlur: Double = 0.0,
    val backgroundDarkness: Double = 0.35,
    val keyOpacity: Double = 0.88,
    val keyboardHeightDp: Double = DefaultKeyboardSizes.HEIGHT_DP.toDouble(),
    val keySizeScale: Double = DefaultKeyboardSizes.KEY_SIZE_SCALE.toDouble(),
    val keyTextScale: Double = DefaultKeyboardSizes.KEY_TEXT_SCALE.toDouble(),
    val bottomBarHeightDp: Double = DefaultKeyboardSizes.BOTTOM_BAR_HEIGHT_DP.toDouble(),
    val vibrationEnabled: Boolean = true,
    val soundEnabled: Boolean = false,
    val soundProfile: String = SoundProfile.SOFT_CLICK.code,
    val soundVolume: Double = 0.65,
    val distinctSpaceDeleteSound: Boolean = true,
    val autoCorrectEnabled: Boolean = true,
    val predictionsEnabled: Boolean = true,
    val iraqiDialectEnabled: Boolean = true,
    val handwritingMode: String = HandwritingMode.PAD.code,
    val recentEmojis: List<String> = emptyList(),
    val spacebarCursorSwipeEnabled: Boolean? = null,
    val backspaceSwipeDeleteEnabled: Boolean? = null,
    val swipeDeleteMode: String? = null,
    val showNumberRow: Boolean? = null,
    val showTopBar: Boolean? = null,
    val oneHandedModeEnabled: Boolean? = null,
    val oneHandedSide: String? = null,
    val floatingKeyboardEnabled: Boolean? = null,
    val floatingOffsetXFraction: Double? = null,
    val floatingOffsetYDp: Double? = null,
    val fancyFontStyle: String? = null,
    val incognitoModeEnabled: Boolean? = null,
    val dynamicColorEnabled: Boolean? = null,
    val toolbarOrder: String? = null,
    val toolbarVisibleTools: String? = null,
    val shortcutsEnabled: Boolean? = null,
    val shortcutsAutoExpandOnSpaceOrEnter: Boolean? = null,
    val textShortcutsJson: String? = null,
    val hiddenSuggestions: List<String>? = null,
    val userBigramsEncoded: String? = null,
    val aiSuggestionsEnabled: Boolean? = null,
    val aiButtonPosition: String? = null,
    val aiProofreadDialect: String? = null,
    val disableEmojiSuggestions: Boolean? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toLocalSettings(currentCustomPath: String): KeyboardSettings =
        toLocalSettings(KeyboardSettings(customBackgroundPath = currentCustomPath))

    fun toLocalSettings(currentLocal: KeyboardSettings): KeyboardSettings {
        val currentCustomPath = currentLocal.customBackgroundPath
        val parsedBg = BackgroundPreset.fromCode(backgroundPreset)
        // Custom file path is device-local; preserve local path if present, otherwise fall back safely
        val effectiveBg = if (parsedBg == BackgroundPreset.CUSTOM && currentCustomPath.isBlank()) {
            BackgroundPreset.DEFAULT
        } else {
            parsedBg
        }
        return currentLocal.copy(
            activeLanguage = KeyboardLanguage.fromCode(activeLanguage),
            themeMode = AppThemeMode.fromCode(themeMode),
            keyboardThemeId = KeyboardThemeId.fromCode(keyboardThemeId),
            backgroundPreset = effectiveBg,
            customBackgroundPath = if (effectiveBg == BackgroundPreset.CUSTOM) currentCustomPath else "",
            backgroundBlur = backgroundBlur.toFloat().coerceIn(0f, 25f),
            backgroundDarkness = backgroundDarkness.toFloat().coerceIn(0f, 0.85f),
            keyOpacity = keyOpacity.toFloat().coerceIn(0.25f, 1.0f),
            keyboardHeightDp = keyboardHeightDp.toFloat().coerceIn(
                DefaultKeyboardSizes.MIN_HEIGHT_DP,
                DefaultKeyboardSizes.MAX_HEIGHT_DP
            ),
            keySizeScale = keySizeScale.toFloat().coerceIn(0.75f, 1.15f),
            keyTextScale = keyTextScale.toFloat().coerceIn(0.80f, 1.60f),
            bottomBarHeightDp = bottomBarHeightDp.toFloat().coerceIn(36f, 62f),
            vibrationEnabled = vibrationEnabled,
            soundEnabled = soundEnabled,
            soundProfile = SoundProfile.fromCode(soundProfile),
            soundVolume = soundVolume.toFloat().coerceIn(0.1f, 1.0f),
            distinctSpaceDeleteSound = distinctSpaceDeleteSound,
            autoCorrectEnabled = autoCorrectEnabled,
            predictionsEnabled = predictionsEnabled,
            iraqiDialectEnabled = iraqiDialectEnabled,
            handwritingMode = HandwritingMode.fromCode(handwritingMode),
            recentEmojis = recentEmojis.filter { it.isNotBlank() }.take(KeyboardPreferences.MAX_RECENT_EMOJIS)
                .ifEmpty { currentLocal.recentEmojis },
            spacebarCursorSwipeEnabled = spacebarCursorSwipeEnabled ?: currentLocal.spacebarCursorSwipeEnabled,
            backspaceSwipeDeleteEnabled = backspaceSwipeDeleteEnabled ?: currentLocal.backspaceSwipeDeleteEnabled,
            swipeDeleteMode = swipeDeleteMode?.let { SwipeDeleteMode.fromCode(it) } ?: currentLocal.swipeDeleteMode,
            showNumberRow = showNumberRow ?: currentLocal.showNumberRow,
            showTopBar = showTopBar ?: currentLocal.showTopBar,
            oneHandedModeEnabled = oneHandedModeEnabled ?: currentLocal.oneHandedModeEnabled,
            oneHandedSide = oneHandedSide?.let { OneHandedSide.fromCode(it) } ?: currentLocal.oneHandedSide,
            floatingKeyboardEnabled = floatingKeyboardEnabled ?: currentLocal.floatingKeyboardEnabled,
            floatingOffsetXFraction = floatingOffsetXFraction?.toFloat()?.coerceIn(0f, 1f)
                ?: currentLocal.floatingOffsetXFraction,
            floatingOffsetYDp = floatingOffsetYDp?.toFloat()?.coerceIn(0f, 120f)
                ?: currentLocal.floatingOffsetYDp,
            fancyFontStyle = fancyFontStyle?.let { FancyFontStyle.fromCode(it) } ?: currentLocal.fancyFontStyle,
            incognitoModeEnabled = incognitoModeEnabled ?: currentLocal.incognitoModeEnabled,
            dynamicColorEnabled = dynamicColorEnabled ?: currentLocal.dynamicColorEnabled,
            toolbarOrder = toolbarOrder?.let { ToolbarToolId.decodeOrder(it) } ?: currentLocal.toolbarOrder,
            toolbarVisibleTools = toolbarVisibleTools?.let { ToolbarToolId.decodeVisible(it) }
                ?: currentLocal.toolbarVisibleTools,
            shortcutsEnabled = shortcutsEnabled ?: currentLocal.shortcutsEnabled,
            shortcutsAutoExpandOnSpaceOrEnter = shortcutsAutoExpandOnSpaceOrEnter
                ?: currentLocal.shortcutsAutoExpandOnSpaceOrEnter,
            textShortcuts = textShortcutsJson?.let { TextShortcutEngine.decodeShortcuts(it) }
                ?: currentLocal.textShortcuts,
            hiddenSuggestions = hiddenSuggestions?.filter { it.isNotBlank() }?.take(500)?.toSet()
                ?: currentLocal.hiddenSuggestions,
            userBigrams = userBigramsEncoded?.let { KeyboardPreferences.decodeUserBigrams(it) }
                ?: currentLocal.userBigrams,
            aiSuggestionsEnabled = aiSuggestionsEnabled ?: currentLocal.aiSuggestionsEnabled,
            aiButtonPosition = aiButtonPosition?.let { AiButtonPosition.fromCode(it) } ?: currentLocal.aiButtonPosition,
            aiProofreadDialect = aiProofreadDialect?.let { AiProofreadDialect.fromCode(it) } ?: currentLocal.aiProofreadDialect,
            disableEmojiSuggestions = disableEmojiSuggestions ?: currentLocal.disableEmojiSuggestions
        )
    }

    companion object {
        fun buildCreatePayload(userId: String, settings: KeyboardSettings): Map<String, Any> {
            return buildUpdateFields(settings) + mapOf(
                "userId" to userId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }

        fun buildUpdateFields(settings: KeyboardSettings): Map<String, Any> {
            return mapOf(
                "activeLanguage" to settings.activeLanguage.code,
                "themeMode" to settings.themeMode.code,
                "keyboardThemeId" to settings.keyboardThemeId.code.take(40),
                "backgroundPreset" to settings.backgroundPreset.code,
                "backgroundBlur" to settings.backgroundBlur.coerceIn(0f, 25f).toDouble(),
                "backgroundDarkness" to settings.backgroundDarkness.coerceIn(0f, 0.85f).toDouble(),
                "keyOpacity" to settings.keyOpacity.coerceIn(0.25f, 1.0f).toDouble(),
                "keyboardHeightDp" to settings.keyboardHeightDp.coerceIn(
                    DefaultKeyboardSizes.MIN_HEIGHT_DP,
                    DefaultKeyboardSizes.MAX_HEIGHT_DP
                ).toDouble(),
                "keySizeScale" to settings.keySizeScale.coerceIn(0.75f, 1.15f).toDouble(),
                "keyTextScale" to settings.keyTextScale.coerceIn(0.80f, 1.60f).toDouble(),
                "bottomBarHeightDp" to settings.bottomBarHeightDp.coerceIn(36f, 62f).toDouble(),
                "vibrationEnabled" to settings.vibrationEnabled,
                "soundEnabled" to settings.soundEnabled,
                "soundProfile" to settings.soundProfile.code,
                "soundVolume" to settings.soundVolume.coerceIn(0.1f, 1.0f).toDouble(),
                "distinctSpaceDeleteSound" to settings.distinctSpaceDeleteSound,
                "autoCorrectEnabled" to settings.autoCorrectEnabled,
                "predictionsEnabled" to settings.predictionsEnabled,
                "iraqiDialectEnabled" to settings.iraqiDialectEnabled,
                "handwritingMode" to settings.handwritingMode.code,
                "recentEmojis" to settings.recentEmojis.filter { it.isNotBlank() }.take(KeyboardPreferences.MAX_RECENT_EMOJIS),
                "spacebarCursorSwipeEnabled" to settings.spacebarCursorSwipeEnabled,
                "backspaceSwipeDeleteEnabled" to settings.backspaceSwipeDeleteEnabled,
                "swipeDeleteMode" to settings.swipeDeleteMode.code,
                "showNumberRow" to settings.showNumberRow,
                "showTopBar" to settings.showTopBar,
                "oneHandedModeEnabled" to settings.oneHandedModeEnabled,
                "oneHandedSide" to settings.oneHandedSide.code,
                "floatingKeyboardEnabled" to settings.floatingKeyboardEnabled,
                "floatingOffsetXFraction" to settings.floatingOffsetXFraction.coerceIn(0f, 1f).toDouble(),
                "floatingOffsetYDp" to settings.floatingOffsetYDp.coerceIn(0f, 120f).toDouble(),
                "fancyFontStyle" to settings.fancyFontStyle.code,
                "incognitoModeEnabled" to settings.incognitoModeEnabled,
                "dynamicColorEnabled" to settings.dynamicColorEnabled,
                "toolbarOrder" to ToolbarToolId.encodeOrder(settings.toolbarOrder).take(200),
                "toolbarVisibleTools" to ToolbarToolId.encodeVisible(settings.toolbarVisibleTools).take(200),
                "shortcutsEnabled" to settings.shortcutsEnabled,
                "shortcutsAutoExpandOnSpaceOrEnter" to settings.shortcutsAutoExpandOnSpaceOrEnter,
                "textShortcutsJson" to TextShortcutEngine.encodeShortcuts(settings.textShortcuts).take(12000),
                "hiddenSuggestions" to settings.hiddenSuggestions.filter { it.isNotBlank() }.take(500),
                "userBigramsEncoded" to KeyboardPreferences.encodeUserBigrams(settings.userBigrams).take(30000),
                "aiSuggestionsEnabled" to settings.aiSuggestionsEnabled,
                "aiButtonPosition" to settings.aiButtonPosition.code,
                "aiProofreadDialect" to settings.aiProofreadDialect.code,
                "disableEmojiSuggestions" to settings.disableEmojiSuggestions,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CloudClipboardItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val text: String = "",
    val pinned: Boolean = false,
    val timestampMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toLocalEntity(): ClipboardEntity = ClipboardEntity(
        text = text,
        isPinned = pinned,
        timestamp = if (timestampMs > 0L) timestampMs else (updatedAt?.toDate()?.time ?: System.currentTimeMillis())
    )

    companion object {
        fun stableDocId(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(text.trim().toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            return "clip_${digest.take(32)}"
        }

        fun buildCreatePayload(
            userId: String,
            text: String,
            pinned: Boolean,
            timestampMs: Long
        ): Map<String, Any> {
            val cleanText = text.trim().take(4000)
            val safeTs = timestampMs.coerceAtLeast(1L)
            return mapOf(
                "userId" to userId,
                "text" to cleanText,
                "pinned" to pinned,
                "timestampMs" to safeTs,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }

        fun buildUpdatePayload(
            text: String,
            pinned: Boolean,
            timestampMs: Long
        ): Map<String, Any> {
            val cleanText = text.trim().take(4000)
            val safeTs = timestampMs.coerceAtLeast(1L)
            return mapOf(
                "text" to cleanText,
                "pinned" to pinned,
                "timestampMs" to safeTs,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CloudLearnedWord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val word: String = "",
    val normalizedWord: String = "",
    val language: String = KeyboardLanguage.ARABIC.code,
    val frequency: Int = 1,
    val lastUsedMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toLocalEntity(): LearnedWordEntity = LearnedWordEntity(
        word = word.trim().take(60),
        normalizedWord = normalizedWord.trim().take(60),
        language = if (language == KeyboardLanguage.ENGLISH.code) {
            KeyboardLanguage.ENGLISH.code
        } else {
            KeyboardLanguage.ARABIC.code
        },
        frequency = frequency.coerceIn(1, 50_000),
        lastUsed = if (lastUsedMs > 0L) lastUsedMs else (updatedAt?.toDate()?.time ?: System.currentTimeMillis())
    )

    companion object {
        fun stableDocId(normalizedWord: String, language: String): String {
            val langCode = if (language == KeyboardLanguage.ENGLISH.code) {
                KeyboardLanguage.ENGLISH.code
            } else {
                KeyboardLanguage.ARABIC.code
            }
            val key = "${langCode}_${normalizedWord.trim()}"
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(key.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            return "lw_${digest.take(32)}"
        }

        fun buildCreatePayload(
            userId: String,
            entity: LearnedWordEntity
        ): Map<String, Any> {
            val cleanWord = entity.word.trim().take(60)
            val cleanNorm = entity.normalizedWord.trim().take(60)
            val safeLang = if (entity.language == KeyboardLanguage.ENGLISH.code) {
                KeyboardLanguage.ENGLISH.code
            } else {
                KeyboardLanguage.ARABIC.code
            }
            return mapOf(
                "userId" to userId,
                "word" to cleanWord,
                "normalizedWord" to cleanNorm,
                "language" to safeLang,
                "frequency" to entity.frequency.coerceIn(1, 50_000),
                "lastUsedMs" to entity.lastUsed.coerceAtLeast(1L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }

        fun buildUpdatePayload(entity: LearnedWordEntity): Map<String, Any> {
            val cleanWord = entity.word.trim().take(60)
            return mapOf(
                "word" to cleanWord,
                "frequency" to entity.frequency.coerceIn(1, 50_000),
                "lastUsedMs" to entity.lastUsed.coerceAtLeast(1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }
    }
}
