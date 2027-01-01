package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.ClipboardEntity
import com.example.data.local.IraqiWordEntity
import com.example.data.local.LearnedWordEntity
import com.example.data.local.MrKeyboardDatabase
import com.example.data.local.PersonalWordEntity
import com.example.data.preferences.AiButtonPosition
import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.BackgroundPreset
import com.example.data.preferences.HandwritingMode
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.KeyboardPreferences
import com.example.data.preferences.KeyboardSettings
import com.example.data.preferences.KeyboardThemeId
import com.example.data.preferences.MrCaptureTargetLanguage
import com.example.data.preferences.MrGestureSettings
import com.example.data.preferences.MrPostCaptureAction
import com.example.data.preferences.MrRowDisplayOption
import com.example.data.preferences.OneHandedSide
import com.example.data.preferences.PerformanceMode
import com.example.data.preferences.SoundProfile
import com.example.data.preferences.SwipeDeleteMode
import com.example.data.preferences.ToolbarToolId
import com.example.engine.FancyFontStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object ArabicNormalizer {
    private val diacriticsRegex = Regex("[\u064B-\u065F\u0670\u0640]")

    fun normalize(input: String): String {
        return input.trim()
            .replace(diacriticsRegex, "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .lowercase()
    }
}

object ClipboardOrdering {
    const val TOP_RECENT_COPIED_COUNT = 2

    /**
     * Places the last 2 copied texts at the top of the clipboard list (filling the first row
     * of the 2-column clipboard grid), followed by pinned items (newest first), followed by
     * remaining older unpinned items (newest first).
     */
    fun sortForDisplay(items: List<ClipboardEntity>): List<ClipboardEntity> {
        if (items.size <= 1) return items

        val byRecency = items.sortedWith(
            compareByDescending<ClipboardEntity> { it.timestamp }
                .thenByDescending { it.id }
        )

        val topRecent = byRecency.take(TOP_RECENT_COPIED_COUNT)
        if (byRecency.size <= TOP_RECENT_COPIED_COUNT) return topRecent

        val remaining = byRecency.drop(TOP_RECENT_COPIED_COUNT)
        val remainingPinned = remaining.filter { it.isPinned }
        val remainingUnpinned = remaining.filterNot { it.isPinned }

        return buildList(items.size) {
            addAll(topRecent)
            addAll(remainingPinned)
            addAll(remainingUnpinned)
        }
    }
}

class KeyboardRepository(
    private val context: Context,
    private val database: MrKeyboardDatabase,
    val preferences: KeyboardPreferences
) {
    private val clipboardDao = database.clipboardDao()
    private val iraqiWordDao = database.iraqiWordDao()
    private val personalWordDao = database.personalWordDao()
    private val learnedWordDao = database.learnedWordDao()

    val settingsFlow: Flow<KeyboardSettings> = preferences.settingsFlow
    val clipboardItems: Flow<List<ClipboardEntity>> = clipboardDao.observeAll().map { items ->
        ClipboardOrdering.sortForDisplay(items)
    }
    val iraqiWords: Flow<List<IraqiWordEntity>> = iraqiWordDao.observeAll()
    val personalWords: Flow<List<PersonalWordEntity>> = personalWordDao.observeAll()
    val learnedWords: Flow<List<LearnedWordEntity>> = learnedWordDao.observeAll()

    suspend fun ensureIraqiDictionarySeeded() = withContext(Dispatchers.IO) {
        val seedPrefs = context.getSharedPreferences("mr_keyboard_seed_prefs", Context.MODE_PRIVATE)
        val alreadySeeded = seedPrefs.getInt("iraqi_dict_seed_version", 0) == IRAQI_DICT_SEED_VERSION
        if (alreadySeeded && iraqiWordDao.count() > 0) {
            return@withContext
        }

        val jsonText = context.assets.open("iraqi_dictionary.json").bufferedReader().use { it.readText() }
        val array = JSONArray(jsonText)
        val existingWords = iraqiWordDao.getAllSnapshot().map { it.word }.toHashSet()
        val entities = buildList {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val word = obj.getString("word").trim()
                if (word.isNotEmpty() && !existingWords.contains(word)) {
                    existingWords.add(word)
                    add(
                        IraqiWordEntity(
                            word = word,
                            normalizedWord = ArabicNormalizer.normalize(word),
                            meaning = obj.optString("meaning", ""),
                            category = obj.optString("category", "يومية"),
                            isFavorite = false,
                            frequency = obj.optInt("frequency", 700),
                            isUserAdded = false
                        )
                    )
                }
            }
        }
        if (entities.isNotEmpty()) {
            iraqiWordDao.insertAll(entities)
        }
        seedPrefs.edit().putInt("iraqi_dict_seed_version", IRAQI_DICT_SEED_VERSION).apply()
    }

    private companion object {
        const val IRAQI_DICT_SEED_VERSION = 1
    }

    // --- Clipboard ---
    suspend fun saveClipText(rawText: String) = withContext(Dispatchers.IO) {
        val text = rawText.trim()
        if (text.isBlank()) return@withContext
        val existing = clipboardDao.findByText(text)
        if (existing != null) {
            clipboardDao.update(existing.copy(timestamp = System.currentTimeMillis()))
        } else {
            clipboardDao.insert(ClipboardEntity(text = text))
        }
    }

    suspend fun toggleClipPin(item: ClipboardEntity) = withContext(Dispatchers.IO) {
        clipboardDao.update(item.copy(isPinned = !item.isPinned))
    }

    suspend fun deleteClip(id: Long) = withContext(Dispatchers.IO) {
        clipboardDao.deleteById(id)
    }

    suspend fun clearUnpinnedClips() = withContext(Dispatchers.IO) {
        clipboardDao.clearUnpinned()
    }

    suspend fun clearAllClips() = withContext(Dispatchers.IO) {
        clipboardDao.clearAll()
    }

    suspend fun mergeRemoteClipboardItems(remoteItems: List<ClipboardEntity>) = withContext(Dispatchers.IO) {
        for (remote in remoteItems) {
            val clean = remote.text.trim()
            if (clean.isEmpty()) continue
            val existing = clipboardDao.findByText(clean)
            if (existing == null) {
                clipboardDao.insert(
                    ClipboardEntity(
                        text = clean,
                        isPinned = remote.isPinned,
                        timestamp = remote.timestamp
                    )
                )
            } else if (remote.timestamp > existing.timestamp || remote.isPinned != existing.isPinned) {
                clipboardDao.update(
                    existing.copy(
                        isPinned = remote.isPinned || existing.isPinned,
                        timestamp = maxOf(existing.timestamp, remote.timestamp)
                    )
                )
            }
        }
    }

    // --- Iraqi Dictionary ---
    suspend fun addIraqiWord(word: String, meaning: String, category: String) = withContext(Dispatchers.IO) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return@withContext
        val norm = ArabicNormalizer.normalize(trimmed)
        preferences.unhideSuggestion(norm)
        iraqiWordDao.insert(
            IraqiWordEntity(
                word = trimmed,
                normalizedWord = norm,
                meaning = meaning.trim(),
                category = category.ifBlank { "مضافة" },
                isFavorite = false,
                frequency = 900,
                isUserAdded = true
            )
        )
    }

    suspend fun updateIraqiWord(entity: IraqiWordEntity) = withContext(Dispatchers.IO) {
        iraqiWordDao.update(
            entity.copy(normalizedWord = ArabicNormalizer.normalize(entity.word))
        )
    }

    suspend fun toggleIraqiFavorite(entity: IraqiWordEntity) = withContext(Dispatchers.IO) {
        iraqiWordDao.update(entity.copy(isFavorite = !entity.isFavorite))
    }

    suspend fun deleteIraqiWord(id: Long) = withContext(Dispatchers.IO) {
        iraqiWordDao.deleteById(id)
    }

    suspend fun exportIraqiDictionaryJson(): String = withContext(Dispatchers.IO) {
        val all = iraqiWordDao.getAllSnapshot()
        val array = JSONArray()
        all.forEach { w ->
            array.put(
                JSONObject().apply {
                    put("word", w.word)
                    put("meaning", w.meaning)
                    put("category", w.category)
                    put("frequency", w.frequency)
                    put("isFavorite", w.isFavorite)
                }
            )
        }
        array.toString(2)
    }

    suspend fun importIraqiDictionaryJson(jsonString: String): Int = withContext(Dispatchers.IO) {
        val array = JSONArray(jsonString)
        val existingSet = iraqiWordDao.getAllSnapshot().map { it.word }.toHashSet()
        val toInsert = mutableListOf<IraqiWordEntity>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val word = obj.optString("word").trim()
            if (word.isNotEmpty() && !existingSet.contains(word)) {
                toInsert.add(
                    IraqiWordEntity(
                        word = word,
                        normalizedWord = ArabicNormalizer.normalize(word),
                        meaning = obj.optString("meaning", ""),
                        category = obj.optString("category", "مضافة"),
                        isFavorite = obj.optBoolean("isFavorite", false),
                        frequency = obj.optInt("frequency", 800),
                        isUserAdded = true
                    )
                )
            }
        }
        if (toInsert.isNotEmpty()) {
            iraqiWordDao.insertAll(toInsert)
        }
        toInsert.size
    }

    // --- Personal Dictionary ---
    suspend fun addPersonalWord(
        word: String,
        shortcut: String,
        category: String,
        notes: String
    ) = withContext(Dispatchers.IO) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return@withContext
        val norm = ArabicNormalizer.normalize(trimmed)
        preferences.unhideSuggestion(norm)
        personalWordDao.insert(
            PersonalWordEntity(
                word = trimmed,
                normalizedWord = norm,
                shortcut = shortcut.trim().lowercase(),
                category = category.ifBlank { "كلمات شخصية" },
                notes = notes.trim()
            )
        )
    }

    suspend fun updatePersonalWord(entity: PersonalWordEntity) = withContext(Dispatchers.IO) {
        personalWordDao.update(
            entity.copy(
                normalizedWord = ArabicNormalizer.normalize(entity.word),
                shortcut = entity.shortcut.trim().lowercase()
            )
        )
    }

    suspend fun deletePersonalWord(id: Long) = withContext(Dispatchers.IO) {
        personalWordDao.deleteById(id)
    }

    // --- Learned Words & Deleted Suggestions ---
    suspend fun learnWord(
        word: String,
        language: KeyboardLanguage,
        previousWord: String = ""
    ): LearnedWordEntity? = withContext(Dispatchers.IO) {
        val clean = word.trim().trim { it in ".,!?،؛:()[]\"'«»“”‘’" }
        if (clean.length < 2 || clean.length > 40) return@withContext null
        if (!clean.any { it.isLetter() }) return@withContext null
        val norm = ArabicNormalizer.normalize(clean)
        if (norm.isEmpty()) return@withContext null

        val (hiddenSet, _) = preferences.snapshotExtras()
        if (hiddenSet.contains(norm)) return@withContext null

        val resolvedLanguage = when {
            clean.any { it in '\u0600'..'\u06FF' } -> KeyboardLanguage.ARABIC
            clean.any { it in 'a'..'z' || it in 'A'..'Z' } -> KeyboardLanguage.ENGLISH
            else -> language
        }

        val existing = learnedWordDao.find(norm, resolvedLanguage.code)
        val savedEntity = if (existing != null) {
            existing.copy(
                word = clean,
                frequency = (existing.frequency + 1).coerceAtMost(50_000),
                lastUsed = System.currentTimeMillis()
            )
        } else {
            LearnedWordEntity(
                word = clean,
                normalizedWord = norm,
                language = resolvedLanguage.code,
                frequency = 1,
                lastUsed = System.currentTimeMillis()
            )
        }
        learnedWordDao.upsert(savedEntity)

        val prevClean = previousWord.trim().trim { it in ".,!?،؛:()[]\"'«»“”‘’" }
        if (prevClean.length >= 2 && prevClean.any { it.isLetter() }) {
            val prevNorm = ArabicNormalizer.normalize(prevClean)
            if (prevNorm.isNotEmpty() && prevNorm != norm && !hiddenSet.contains(prevNorm)) {
                preferences.recordUserBigram(prevNorm, clean)
            }
        }
        savedEntity
    }

    suspend fun getLearnedWordsSnapshot(): List<LearnedWordEntity> = withContext(Dispatchers.IO) {
        learnedWordDao.getAllSnapshot()
    }

    suspend fun mergeRemoteLearnedWords(remoteWords: List<LearnedWordEntity>): Int = withContext(Dispatchers.IO) {
        if (remoteWords.isEmpty()) return@withContext 0
        val (hiddenSet, _) = preferences.snapshotExtras()
        var mergedCount = 0
        for (remote in remoteWords) {
            val cleanWord = remote.word.trim()
            val cleanNorm = remote.normalizedWord.trim().ifEmpty { ArabicNormalizer.normalize(cleanWord) }
            if (cleanWord.length < 2 || cleanWord.length > 60 || cleanNorm.isEmpty()) continue
            if (hiddenSet.contains(cleanNorm)) continue

            val safeLang = if (remote.language == KeyboardLanguage.ENGLISH.code) {
                KeyboardLanguage.ENGLISH.code
            } else {
                KeyboardLanguage.ARABIC.code
            }
            val existing = learnedWordDao.find(cleanNorm, safeLang)
            if (existing == null) {
                learnedWordDao.upsert(
                    LearnedWordEntity(
                        word = cleanWord,
                        normalizedWord = cleanNorm,
                        language = safeLang,
                        frequency = remote.frequency.coerceIn(1, 50_000),
                        lastUsed = remote.lastUsed.coerceAtLeast(1L)
                    )
                )
                mergedCount++
            } else {
                val mergedFreq = maxOf(existing.frequency, remote.frequency).coerceIn(1, 50_000)
                val mergedLastUsed = maxOf(existing.lastUsed, remote.lastUsed)
                val preferredWord = if (remote.lastUsed > existing.lastUsed) cleanWord else existing.word
                if (mergedFreq != existing.frequency || mergedLastUsed != existing.lastUsed || preferredWord != existing.word) {
                    learnedWordDao.upsert(
                        existing.copy(
                            word = preferredWord,
                            frequency = mergedFreq,
                            lastUsed = mergedLastUsed
                        )
                    )
                    mergedCount++
                }
            }
        }
        mergedCount
    }

    suspend fun deleteAndHideSuggestion(word: String) = withContext(Dispatchers.IO) {
        val norm = ArabicNormalizer.normalize(word)
        if (norm.isEmpty()) return@withContext
        learnedWordDao.deleteByNormalized(norm)
        preferences.hideSuggestion(norm)
    }

    suspend fun clearLearnedWords() = withContext(Dispatchers.IO) {
        learnedWordDao.clearAll()
        preferences.clearLearnedExtras()
    }

    suspend fun getSnapshotForPrediction(): PredictionDictionarySnapshot = withContext(Dispatchers.IO) {
        val (hidden, bigrams) = preferences.snapshotExtras()
        PredictionDictionarySnapshot(
            iraqiWords = iraqiWordDao.getAllSnapshot(),
            personalWords = personalWordDao.getAllSnapshot(),
            learnedWords = learnedWordDao.getAllSnapshot(),
            hiddenNormalized = hidden,
            userBigrams = bigrams
        )
    }

    // --- Background Image Persistence ---
    suspend fun saveCustomBackgroundFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val destFile = File(context.filesDir, "mr_keyboard_custom_bg.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            destFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    // --- Preference Wrappers ---
    suspend fun setLanguage(language: KeyboardLanguage) = preferences.setLanguage(language)
    suspend fun setThemeMode(mode: AppThemeMode) = preferences.setThemeMode(mode)
    suspend fun setKeyboardThemeId(themeId: KeyboardThemeId) = preferences.setKeyboardThemeId(themeId)
    suspend fun saveBackgroundSettings(
        preset: BackgroundPreset,
        customPath: String,
        blur: Float,
        darkness: Float,
        keyOpacity: Float
    ) = preferences.saveBackgroundSettings(preset, customPath, blur, darkness, keyOpacity)

    suspend fun resetBackgroundToDefault() = preferences.resetBackgroundToDefault()
    suspend fun saveSizeSettings(
        keyboardHeightDp: Float,
        keySizeScale: Float,
        keyTextScale: Float,
        bottomBarHeightDp: Float
    ) = preferences.saveSizeSettings(keyboardHeightDp, keySizeScale, keyTextScale, bottomBarHeightDp)
    suspend fun resetSizeToDefault() = preferences.resetSizeToDefault()
    suspend fun setKeyboardHeight(heightDp: Float) = preferences.setKeyboardHeight(heightDp)
    suspend fun setKeyTextScale(scale: Float) = preferences.setKeyTextScale(scale)
    suspend fun setVibrationEnabled(enabled: Boolean) = preferences.setVibrationEnabled(enabled)
    suspend fun setSoundEnabled(enabled: Boolean) = preferences.setSoundEnabled(enabled)
    suspend fun setSoundProfile(profile: SoundProfile) = preferences.setSoundProfile(profile)
    suspend fun setSoundVolume(volume: Float) = preferences.setSoundVolume(volume)
    suspend fun setDistinctSpaceDeleteSound(enabled: Boolean) = preferences.setDistinctSpaceDeleteSound(enabled)
    suspend fun setAutoCorrectEnabled(enabled: Boolean) = preferences.setAutoCorrectEnabled(enabled)
    suspend fun setPredictionsEnabled(enabled: Boolean) = preferences.setPredictionsEnabled(enabled)
    suspend fun setDisableEmojiSuggestions(disabled: Boolean) = preferences.setDisableEmojiSuggestions(disabled)
    suspend fun setAiSuggestionsEnabled(enabled: Boolean) = preferences.setAiSuggestionsEnabled(enabled)
    suspend fun setAiButtonPosition(position: AiButtonPosition) = preferences.setAiButtonPosition(position)
    suspend fun setAiExecutionMode(mode: com.example.data.preferences.AiExecutionMode) = preferences.setAiExecutionMode(mode)
    suspend fun setAiProofreadDialect(dialect: AiProofreadDialect) = preferences.setAiProofreadDialect(dialect)
    suspend fun setIraqiDialectEnabled(enabled: Boolean) = preferences.setIraqiDialectEnabled(enabled)
    suspend fun setHandwritingMode(mode: HandwritingMode) = preferences.setHandwritingMode(mode)
    suspend fun setSpacebarCursorSwipeEnabled(enabled: Boolean) = preferences.setSpacebarCursorSwipeEnabled(enabled)
    suspend fun setBackspaceSwipeDeleteEnabled(enabled: Boolean) = preferences.setBackspaceSwipeDeleteEnabled(enabled)
    suspend fun setSwipeDeleteMode(mode: SwipeDeleteMode) = preferences.setSwipeDeleteMode(mode)
    suspend fun setShowNumberRow(visible: Boolean) = preferences.setShowNumberRow(visible)
    suspend fun setShowTopBar(visible: Boolean) = preferences.setShowTopBar(visible)
    suspend fun setSavedDeletedUndoChunks(chunks: List<String>) = preferences.setSavedDeletedUndoChunks(chunks)
    suspend fun getSavedDeletedUndoChunks(): List<String> = preferences.getSavedDeletedUndoChunks()
    suspend fun setOneHandedModeEnabled(enabled: Boolean) = preferences.setOneHandedModeEnabled(enabled)
    suspend fun setOneHandedSide(side: OneHandedSide) = preferences.setOneHandedSide(side)
    suspend fun setFloatingKeyboardEnabled(enabled: Boolean) = preferences.setFloatingKeyboardEnabled(enabled)
    suspend fun setFloatingKeyboardOffset(offsetXFraction: Float, offsetYDp: Float) =
        preferences.setFloatingKeyboardOffset(offsetXFraction, offsetYDp)
    suspend fun setFancyFontStyle(style: FancyFontStyle) = preferences.setFancyFontStyle(style)
    suspend fun setIncognitoModeEnabled(enabled: Boolean) = preferences.setIncognitoModeEnabled(enabled)
    suspend fun setDynamicColorEnabled(enabled: Boolean) = preferences.setDynamicColorEnabled(enabled)
    suspend fun setPerformanceMode(mode: PerformanceMode) = preferences.setPerformanceMode(mode)
    suspend fun setToolbarToolVisible(tool: ToolbarToolId, visible: Boolean) =
        preferences.setToolbarToolVisible(tool, visible)
    suspend fun moveToolbarTool(tool: ToolbarToolId, delta: Int) =
        preferences.moveToolbarTool(tool, delta)
    suspend fun resetToolbarToDefault() = preferences.resetToolbarToDefault()
    suspend fun setShortcutsEnabled(enabled: Boolean) = preferences.setShortcutsEnabled(enabled)
    suspend fun setShortcutsAutoExpandOnSpaceOrEnter(enabled: Boolean) =
        preferences.setShortcutsAutoExpandOnSpaceOrEnter(enabled)
    suspend fun addOrUpdateShortcut(trigger: String, expansion: String, existingId: String? = null) =
        preferences.addOrUpdateShortcut(trigger, expansion, existingId)
    suspend fun deleteShortcut(id: String) = preferences.deleteShortcut(id)
    suspend fun clearAllShortcuts() = preferences.clearAllShortcuts()
    suspend fun resetShortcutsToDefault() = preferences.resetShortcutsToDefault()
    suspend fun recordRecentEmoji(emoji: String) = preferences.recordRecentEmoji(emoji)
    suspend fun recordWordEmojiUsage(word: String, emoji: String) = preferences.recordWordEmojiUsage(word, emoji)
    suspend fun setLastEmojiCategory(categoryId: String) = preferences.setLastEmojiCategory(categoryId)
    suspend fun setEmojiSkinTone(baseEmoji: String, chosenVariant: String) =
        preferences.setEmojiSkinTone(baseEmoji, chosenVariant)
    suspend fun setVoiceListeningLevelPercent(percent: Int) = preferences.setVoiceListeningLevelPercent(percent)
    suspend fun updateMrGestureSettings(transform: (MrGestureSettings) -> MrGestureSettings) =
        preferences.updateMrGestureSettings(transform)
    suspend fun setMrCaptureTargetLanguage(language: MrCaptureTargetLanguage) =
        preferences.setMrCaptureTargetLanguage(language)
    suspend fun setMrPostCaptureAction(action: MrPostCaptureAction) =
        preferences.setMrPostCaptureAction(action)
    suspend fun setMrNotificationShortcutEnabled(enabled: Boolean) =
        preferences.setMrNotificationShortcutEnabled(enabled)
    suspend fun setMrRowDisplayOptions(options: List<MrRowDisplayOption>) =
        preferences.setMrRowDisplayOptions(options)
    suspend fun dismissMrFirstUseHint() = preferences.dismissMrFirstUseHint()
    suspend fun setMrShowFirstUseHint(show: Boolean) = preferences.setMrShowFirstUseHint(show)
    suspend fun applyCloudSettings(cloud: KeyboardSettings) = preferences.applyCloudSettings(cloud)
}

data class PredictionDictionarySnapshot(
    val iraqiWords: List<IraqiWordEntity>,
    val personalWords: List<PersonalWordEntity>,
    val learnedWords: List<LearnedWordEntity>,
    val hiddenNormalized: Set<String> = emptySet(),
    val userBigrams: Map<String, List<String>> = emptyMap()
)
