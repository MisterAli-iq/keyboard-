package com.example.engine

import androidx.compose.runtime.Immutable
import com.example.data.preferences.KeyboardLanguage
import com.example.data.repository.ArabicNormalizer
import com.example.data.repository.PredictionDictionarySnapshot
import kotlin.math.abs
import kotlin.math.min

enum class SuggestionSource {
    PERSONAL,
    IRAQI,
    LEARNED,
    LEXICON,
    SHORTCUT,
    AI,
    AI_SMART_REPLY,
    EMOJI_WORD
}

@Immutable
data class SuggestionItem(
    val text: String,
    val source: SuggestionSource,
    val isCorrection: Boolean = false,
    val badgeLabel: String = "",
    val replaceBeforeComposingChars: Int = 0,
    val baseWord: String = "",
    val associatedEmoji: String = ""
)

class PredictionEngine {

    private data class CandidateEntry(
        val word: String,
        val normalized: String,
        val weight: Int,
        val source: SuggestionSource
    )

    private data class PoolBundle(
        val arWithIraqi: List<CandidateEntry>,
        val arWithIraqiSet: HashSet<String>,
        val arStandard: List<CandidateEntry>,
        val arStandardSet: HashSet<String>,
        val en: List<CandidateEntry>,
        val enSet: HashSet<String>
    )

    @Volatile
    private var snapshot: PredictionDictionarySnapshot = PredictionDictionarySnapshot(
        iraqiWords = emptyList(),
        personalWords = emptyList(),
        learnedWords = emptyList()
    )

    @Volatile
    private var cachedPools: PoolBundle = buildPoolsFor(snapshot)

    @Volatile
    private var cachedSegIndex: RunOnSentenceSegmenter.VocabIndex = RunOnSentenceSegmenter.defaultIndex()

    fun updateSnapshot(newSnapshot: PredictionDictionarySnapshot) {
        snapshot = newSnapshot
        cachedPools = buildPoolsFor(newSnapshot)
        cachedSegIndex = RunOnSentenceSegmenter.buildIndex(
            iraqiWords = newSnapshot.iraqiWords,
            personalWords = newSnapshot.personalWords,
            learnedWords = newSnapshot.learnedWords
        )
    }

    fun getTranslationSuggestions(
        sourceText: String,
        direction: TranslationDirection
    ): List<TranslationSuggestion> {
        return TranslationSuggestionEngine.suggest(
            sourceText = sourceText,
            direction = direction,
            iraqiWords = snapshot.iraqiWords,
            learnedWords = snapshot.learnedWords,
            hiddenNormalized = snapshot.hiddenNormalized,
            vocabIndex = cachedSegIndex,
            userBigrams = snapshot.userBigrams
        )
    }

    fun getSuggestions(
        currentWord: String,
        previousWord: String,
        language: KeyboardLanguage,
        iraqiDialectEnabled: Boolean,
        predictionsEnabled: Boolean,
        autoCorrectEnabled: Boolean,
        maxResults: Int = 16,
        recentContext: String = ""
    ): List<SuggestionItem> {
        if (!predictionsEnabled) return emptyList()

        val trimmed = currentWord.trim()
        if (trimmed.isEmpty()) {
            return suggestNextWords(
                previousWord = previousWord,
                language = language,
                iraqiDialectEnabled = iraqiDialectEnabled,
                maxResults = maxResults,
                recentContext = recentContext
            )
        }

        val normInput = ArabicNormalizer.normalize(trimmed)
        if (normInput.isEmpty()) return emptyList()

        val hiddenSet = snapshot.hiddenNormalized
        val results = ArrayList<SuggestionItem>(maxResults)
        val seenNorm = HashSet<String>(maxResults * 2)

        fun addUnique(item: SuggestionItem) {
            if (results.size >= maxResults) return
            val key = ArabicNormalizer.normalize(item.text)
            if (hiddenSet.contains(key)) return
            if (seenNorm.add(key)) {
                results.add(item)
            }
        }

        // 1. Check Personal Shortcuts first (exact shortcut match)
        val lowerTrimmed = trimmed.lowercase()
        snapshot.personalWords.forEach { pw ->
            if (pw.shortcut.isNotEmpty() && pw.shortcut == lowerTrimmed) {
                addUnique(SuggestionItem(pw.word, SuggestionSource.SHORTCUT, isCorrection = false))
            }
        }

        // 2. Matching & close user-learned words ("كلماتك") — shown ONLY when typed text matches or is close
        val isArabicWord = language == KeyboardLanguage.ARABIC || trimmed.any { it in '\u0600'..'\u06FF' }
        val activeConcepts = if (isArabicWord) {
            DialectSynonymCatalog.findConcepts(trimmed)
        } else {
            DialectSynonymCatalog.findEnglishConcepts(lowerTrimmed)
        }
        val matchedLearned = matchLearnedWords(
            learnedWords = snapshot.learnedWords,
            normInput = normInput,
            languageCode = language.code,
            isArabic = isArabicWord,
            activeConcepts = activeConcepts,
            hiddenSet = hiddenSet
        )

        // 2b. Missing-space sentence segmentation ("هسهاروحللمستشفى" -> "هسه اروح للمستشفى")
        val pools = cachedPools
        val (pool, knownSet) = when {
            language == KeyboardLanguage.ARABIC && iraqiDialectEnabled -> pools.arWithIraqi to pools.arWithIraqiSet
            language == KeyboardLanguage.ARABIC -> pools.arStandard to pools.arStandardSet
            else -> pools.en to pools.enSet
        }

        val minRunOnLen = if (isArabicWord) 4 else 3
        if (normInput.length >= minRunOnLen && !knownSet.contains(normInput)) {
            val segmented = RunOnSentenceSegmenter.segment(
                rawInput = trimmed,
                isArabic = isArabicWord,
                index = cachedSegIndex,
                userBigrams = snapshot.userBigrams,
                hiddenNormalized = hiddenSet
            )
            segmented.forEach { seg ->
                addUnique(
                    SuggestionItem(
                        text = seg.spacedText,
                        source = SuggestionSource.LEXICON,
                        isCorrection = false,
                        badgeLabel = "مسافات"
                    )
                )
                if (isArabicWord) {
                    RunOnSentenceSegmenter.toMsaSpacedCandidate(seg.spacedText)?.let { msaPhrase ->
                        addUnique(
                            SuggestionItem(
                                text = msaPhrase,
                                source = SuggestionSource.LEXICON,
                                isCorrection = false,
                                badgeLabel = "فصحى"
                            )
                        )
                    }
                }
            }
        }

        // 2c. Add matching/close "كلماتك" suggestions (prioritized right after exact shortcuts/spacing)
        matchedLearned.take(4).forEach { lw ->
            addUnique(
                SuggestionItem(
                    text = lw.word,
                    source = SuggestionSource.LEARNED,
                    isCorrection = false,
                    badgeLabel = "كلماتك"
                )
            )
        }

        // 3. Single-pass prefix matches (personal words + exact/high-freq matches)
        val allPrefixMatches = ArrayList<CandidateEntry>(24)
        for (i in pool.indices) {
            val entry = pool[i]
            if (entry.source != SuggestionSource.LEARNED &&
                entry.normalized.startsWith(normInput) &&
                !hiddenSet.contains(entry.normalized)
            ) {
                allPrefixMatches.add(entry)
            }
        }
        if (allPrefixMatches.size > 1) {
            allPrefixMatches.sortWith(
                compareByDescending<CandidateEntry> { it.normalized == normInput }
                    .thenByDescending { it.weight }
                    .thenBy { it.word.length }
            )
        }
        val primaryLimit = min(6, allPrefixMatches.size)
        for (i in 0 until primaryLimit) {
            if (results.size >= maxResults) break
            val entry = allPrefixMatches[i]
            addUnique(SuggestionItem(entry.word, entry.source, isCorrection = false))
        }

        // 3b. Google-Search-style popular & trending phrase completions (e.g., "رحمة" -> "رحمة رياض", "رحمة الله")
        if (results.size < maxResults && normInput.length >= 2) {
            val popularPhrases = PopularSearchCatalog.activeWordPhraseCompletions(
                currentWord = trimmed,
                language = language,
                maxResults = 4
            )
            // Keep exact typed word visible if not already added, then show crisp popular phrase completions
            if (popularPhrases.isNotEmpty() && !seenNorm.contains(normInput)) {
                addUnique(SuggestionItem(trimmed, SuggestionSource.LEXICON, isCorrection = false))
            }
            popularPhrases.forEach { phrase ->
                addUnique(SuggestionItem(phrase, SuggestionSource.LEXICON, isCorrection = false))
            }
        }

        // 4. Rich MSA, similar words, other dialects & Western suggestions for active word / 2-word phrase
        if (language == KeyboardLanguage.ARABIC) {
            val prevClean = previousWord.trim()
            if (prevClean.isNotEmpty()) {
                val twoWord = "$prevClean $trimmed"
                val twoConcepts = DialectSynonymCatalog.findConcepts(twoWord)
                val replacePrevLen = prevClean.length + 1
                twoConcepts.forEach { c ->
                    c.msa.forEach { m ->
                        addUnique(
                            SuggestionItem(
                                text = m,
                                source = SuggestionSource.LEXICON,
                                badgeLabel = "فصحى",
                                replaceBeforeComposingChars = replacePrevLen
                            )
                        )
                    }
                    c.similar.forEach { s ->
                        addUnique(
                            SuggestionItem(
                                text = s,
                                source = SuggestionSource.LEXICON,
                                badgeLabel = "مشابه",
                                replaceBeforeComposingChars = replacePrevLen
                            )
                        )
                    }
                    c.dialects.forEach { d ->
                        addUnique(
                            SuggestionItem(
                                text = d,
                                source = SuggestionSource.IRAQI,
                                badgeLabel = "لهجة",
                                replaceBeforeComposingChars = replacePrevLen
                            )
                        )
                    }
                }
            }

            activeConcepts.forEach { c ->
                c.msa.forEach { m ->
                    addUnique(SuggestionItem(m, SuggestionSource.LEXICON, badgeLabel = "فصحى"))
                }
                c.similar.forEach { s ->
                    addUnique(SuggestionItem(s, SuggestionSource.LEXICON, badgeLabel = "مشابه"))
                }
                if (iraqiDialectEnabled) {
                    c.iraqi.forEach { iq ->
                        addUnique(SuggestionItem(iq, SuggestionSource.IRAQI, badgeLabel = "عراقي"))
                    }
                }
                c.dialects.forEach { d ->
                    addUnique(SuggestionItem(d, SuggestionSource.IRAQI, badgeLabel = "لهجة"))
                }
                c.western.filter { w -> w.any { it in '\u0600'..'\u06FF' } }.forEach { w ->
                    addUnique(SuggestionItem(w, SuggestionSource.LEXICON, badgeLabel = "غربي"))
                }
            }
        } else {
            activeConcepts.forEach { c ->
                c.englishSimilar.forEach { syn ->
                    addUnique(SuggestionItem(syn, SuggestionSource.LEXICON, badgeLabel = "مشابه"))
                }
            }
        }

        // 5. More prefix completions to make horizontal swiping rich (reuses single-pass matches)
        if (results.size < maxResults && allPrefixMatches.size > primaryLimit) {
            val extraLimit = min(14, allPrefixMatches.size)
            for (i in primaryLimit until extraLimit) {
                if (results.size >= maxResults) break
                val entry = allPrefixMatches[i]
                addUnique(SuggestionItem(entry.word, entry.source, isCorrection = false))
            }
        }

        // 6. Smart fuzzy & common-typo spell-correction matches (keyboard-proximity + phonetic weighted)
        val inputIsKnownValid = isKnownValidWord(normInput, isArabicWord, knownSet)

        if (!inputIsKnownValid && isAutoCorrectEligible(trimmed)) {
            val quickTypo = lookupCommonTypo(
                trimmed = trimmed,
                normInput = normInput,
                isArabicWord = isArabicWord,
                hiddenSet = hiddenSet
            )
            if (quickTypo != null) {
                addUnique(
                    SuggestionItem(
                        text = quickTypo,
                        source = SuggestionSource.LEXICON,
                        isCorrection = autoCorrectEnabled,
                        badgeLabel = ""
                    )
                )
            }
        }

        if (results.size < 3 && normInput.length >= 2) {
            val maxDist = if (normInput.length <= 4) 1 else 2
            val maxCost = maxAllowedTypoCost(normInput.length, forAutoCorrect = false)
            val contextBonusSet = collectContextNextWordSet(previousWord, language)
            val topEntries = arrayOfNulls<CandidateEntry>(4)
            val topScores = IntArray(4) { Int.MIN_VALUE }
            var topCount = 0

            for (entry in pool) {
                if (hiddenSet.contains(entry.normalized)) continue
                if (abs(entry.normalized.length - normInput.length) > maxDist) continue
                val cost = weightedTypoCost(normInput, entry.normalized, isArabicWord)
                if (cost in 1..maxCost) {
                    val ctxBonus = if (contextBonusSet.contains(entry.normalized)) 550 else 0
                    val score = entry.weight + ctxBonus - cost * 8
                    var insertAt = -1
                    for (k in 0 until 4) {
                        if (k >= topCount || score > topScores[k]) {
                            insertAt = k
                            break
                        }
                    }
                    if (insertAt >= 0) {
                        val limit = min(topCount, 3)
                        for (k in limit downTo insertAt + 1) {
                            topEntries[k] = topEntries[k - 1]
                            topScores[k] = topScores[k - 1]
                        }
                        topEntries[insertAt] = entry
                        topScores[insertAt] = score
                        if (topCount < 4) topCount++
                    }
                }
            }

            for (k in 0 until topCount) {
                if (results.size >= maxResults) break
                val entry = topEntries[k] ?: continue
                val badge = if (entry.source == SuggestionSource.LEARNED) "كلماتك" else ""
                val displayText = preserveCaseIfEnglish(trimmed, entry.word, isArabicWord)
                addUnique(
                    SuggestionItem(
                        text = displayText,
                        source = entry.source,
                        isCorrection = autoCorrectEnabled && !inputIsKnownValid,
                        badgeLabel = badge
                    )
                )
            }
        }

        return if (results.size > maxResults) results.subList(0, maxResults) else results
    }

    /**
     * Resolves an auto-correction replacement when the user presses Space or punctuation.
     * Uses keyboard-layout proximity, Arabic phonetic/orthographic weighting, clitic/inflection
     * protection, repeated-key collapse, common typo/contraction maps, and previous-word context.
     * Returns null if the typed word is already valid (including Iraqi dialect & personal words),
     * not safely eligible, or if no high-confidence replacement exists.
     */
    fun resolveAutoCorrect(
        typedWord: String,
        language: KeyboardLanguage,
        iraqiDialectEnabled: Boolean,
        autoCorrectEnabled: Boolean,
        previousWord: String = ""
    ): String? {
        if (!autoCorrectEnabled) return null
        val trimmed = typedWord.trim()
        if (trimmed.length < 2) return null

        // 1. Check personal shortcut expansion first
        val shortcutMatch = snapshot.personalWords.firstOrNull {
            it.shortcut.isNotEmpty() && it.shortcut.equals(trimmed, ignoreCase = true)
        }
        if (shortcutMatch != null) return shortcutMatch.word

        // 2. Never corrupt URLs, numbers, emails, acronyms, or mixed-script tokens
        if (!isAutoCorrectEligible(trimmed)) return null

        val isArabicWord = language == KeyboardLanguage.ARABIC || trimmed.any { it in '\u0600'..'\u06FF' }
        val normInput = ArabicNormalizer.normalize(trimmed)
        if (normInput.length < 2) return null

        val hiddenSet = snapshot.hiddenNormalized
        val pools = cachedPools
        val (pool, knownSet) = when {
            language == KeyboardLanguage.ARABIC && iraqiDialectEnabled -> pools.arWithIraqi to pools.arWithIraqiSet
            language == KeyboardLanguage.ARABIC -> pools.arStandard to pools.arStandardSet
            else -> pools.en to pools.enSet
        }

        // 3. Respect explicit user personal words before any typo map
        if (snapshot.personalWords.any { it.normalizedWord == normInput }) {
            return null
        }

        // 4. High-confidence common Arabic & English typo / contraction fixes (only when NOT already a valid word)
        val alreadyValidKnown = isKnownValidWord(normInput, isArabicWord, knownSet)
        if (!alreadyValidKnown) {
            lookupCommonTypo(
                trimmed = trimmed,
                normInput = normInput,
                isArabicWord = isArabicWord,
                hiddenSet = hiddenSet
            )?.let { return it }
        }

        // 5. CRITICAL: Never alter any already-valid word (personal, Iraqi, learned, popular names/entities,
        // standard lexicon, or valid Arabic/English morphological inflections)
        if (alreadyValidKnown) {
            return null
        }

        // 7. Accidental repeated-key collapse (e.g. "شلوونك" -> "شلونك", "helllo" -> "hello")
        resolveCollapsedRepeatedChars(
            trimmed = trimmed,
            normInput = normInput,
            pool = pool,
            knownSet = knownSet,
            hiddenSet = hiddenSet,
            isArabicWord = isArabicWord
        )?.let { return it }

        // 8. Conservative high-precision weighted typo search (never corrupt plausible valid words
        // via unrelated non-adjacent substitutions like رحمة->رحلة or رياض->ريال)
        if (normInput.length >= 3) {
            val maxDist = if (normInput.length >= 5) 2 else 1
            val maxAllowedCost = maxAllowedTypoCost(normInput.length, forAutoCorrect = true)
            val contextBonusSet = collectContextNextWordSet(previousWord, language)

            var bestEntry: CandidateEntry? = null
            var bestScore = Int.MIN_VALUE
            var secondBestScore = Int.MIN_VALUE
            var bestCost = Int.MAX_VALUE
            for (entry in pool) {
                if (hiddenSet.contains(entry.normalized)) continue
                if (entry.normalized.length < 2) continue
                if (abs(entry.normalized.length - normInput.length) > maxDist) continue

                val cost = weightedTypoCost(normInput, entry.normalized, isArabicWord)
                if (cost !in 1..maxAllowedCost) continue

                val isContextMatch = contextBonusSet.contains(entry.normalized)
                // Reject distant/unrelated letter swaps (cost >= 115) unless backed by strong sentence context.
                // Single missing/extra letter (cost = 95, e.g. "شلنك" -> "شلونك") is allowed only for high-frequency words.
                if (!isContextMatch) {
                    if (normInput.length <= 4 && cost > 95) continue
                    if (normInput.length >= 5 && cost > 110) continue
                    if (normInput.length <= 4 && cost > 75 && entry.weight < 850) continue
                    if (normInput.length >= 5 && cost > 75 && entry.weight < 650) continue
                }

                val contextBonus = if (isContextMatch) 700 else 0
                val score = entry.weight + contextBonus - cost * 8
                if (score > bestScore) {
                    secondBestScore = bestScore
                    bestScore = score
                    bestEntry = entry
                    bestCost = cost
                } else if (score > secondBestScore) {
                    secondBestScore = score
                }
            }

            // Require clear confidence margin so ambiguous words are left untouched
            val confident = bestEntry != null &&
                bestScore >= 180 &&
                (bestCost <= 70 || (bestScore - secondBestScore) >= 120)
            if (confident && bestEntry != null) {
                return preserveCaseIfEnglish(trimmed, bestEntry.word, isArabicWord)
            }
        }

        // 9. Arabic prefixed-stem typo correction (e.g., "بالنضام" -> "بالنظام", "والسللام" -> "والسلام")
        if (isArabicWord && normInput.length >= 5) {
            resolveArabicPrefixedCorrection(
                trimmed = trimmed,
                pool = pool,
                knownSet = knownSet,
                hiddenSet = hiddenSet
            )?.let { return it }
        }

        // 10. Glued run-on sentence segmentation (e.g., "هسهاروحللمستشفى" -> "هسه اروح للمستشفى")
        if (trimmed.length >= 6) {
            val fullSeg = RunOnSentenceSegmenter.segment(
                rawInput = trimmed,
                isArabic = isArabicWord,
                index = cachedSegIndex,
                userBigrams = snapshot.userBigrams,
                hiddenNormalized = hiddenSet,
                maxSuggestions = 1
            ).firstOrNull { !it.isPartialTailCompletion }
            if (fullSeg != null) {
                return fullSeg.spacedText
            }
        }

        return null
    }

    private fun collectContextNextWordSet(
        previousWord: String,
        language: KeyboardLanguage
    ): Set<String> {
        val prevClean = previousWord.trim()
        if (prevClean.isEmpty()) return emptySet()
        val prevNorm = ArabicNormalizer.normalize(prevClean)
        if (prevNorm.isEmpty()) return emptySet()
        val set = HashSet<String>(12)
        snapshot.userBigrams[prevNorm]?.forEach { w ->
            val n = ArabicNormalizer.normalize(w)
            if (n.isNotEmpty()) set.add(n)
        }
        val staticBigrams = if (language == KeyboardLanguage.ARABIC) {
            BaseLexicon.arabicBigrams[prevClean] ?: BaseLexicon.arabicBigrams[prevNorm]
        } else {
            BaseLexicon.englishBigrams[prevClean.lowercase()]
        }
        staticBigrams?.forEach { w ->
            val n = ArabicNormalizer.normalize(w)
            if (n.isNotEmpty()) set.add(n)
        }
        return set
    }

    private fun resolveCollapsedRepeatedChars(
        trimmed: String,
        normInput: String,
        pool: List<CandidateEntry>,
        knownSet: HashSet<String>,
        hiddenSet: Set<String>,
        isArabicWord: Boolean
    ): String? {
        var hasRepeat = false
        for (i in 1 until normInput.length) {
            if (normInput[i] == normInput[i - 1]) {
                hasRepeat = true
                break
            }
        }
        if (!hasRepeat) return null

        val candidates = LinkedHashSet<String>(4)
        // Collapse all runs of 2+ identical chars down to 1 (e.g. "شلوونك" -> "شلونك", "سللام" -> "سلام")
        val singleCollapsed = buildString(normInput.length) {
            for (i in normInput.indices) {
                if (i == 0 || normInput[i] != normInput[i - 1]) append(normInput[i])
            }
        }
        if (singleCollapsed.length >= 2 && singleCollapsed != normInput) {
            candidates.add(singleCollapsed)
        }
        // Collapse runs of 3+ down to 2 (e.g. "helllo" -> "hello", "goood" -> "good")
        val doubleCollapsed = buildString(normInput.length) {
            var run = 0
            for (i in normInput.indices) {
                val c = normInput[i]
                run = if (i > 0 && c == normInput[i - 1]) run + 1 else 1
                if (run <= 2) append(c)
            }
        }
        if (doubleCollapsed.length >= 2 && doubleCollapsed != normInput) {
            candidates.add(doubleCollapsed)
        }

        // Also try removing just ONE char from each repeated pair (handles e.g. "hellloo" or "شلوونك")
        for (i in 1 until normInput.length) {
            if (normInput[i] == normInput[i - 1]) {
                val variant = normInput.removeRange(i, i + 1)
                if (variant.length >= 2) candidates.add(variant)
            }
        }

        var best: CandidateEntry? = null
        for (candNorm in candidates) {
            if (hiddenSet.contains(candNorm) || !knownSet.contains(candNorm)) continue
            for (entry in pool) {
                if (entry.normalized == candNorm) {
                    if (best == null || entry.weight > best.weight) {
                        best = entry
                    }
                    break
                }
            }
        }
        return best?.let { preserveCaseIfEnglish(trimmed, it.word, isArabicWord) }
    }

    private fun resolveArabicPrefixedCorrection(
        trimmed: String,
        pool: List<CandidateEntry>,
        knownSet: HashSet<String>,
        hiddenSet: Set<String>
    ): String? {
        for (prefix in ARABIC_CLITIC_PREFIXES) {
            if (trimmed.startsWith(prefix) && trimmed.length - prefix.length >= 3) {
                val rawStem = trimmed.substring(prefix.length)
                val stemNorm = ArabicNormalizer.normalize(rawStem)
                if (stemNorm.length < 3 || knownSet.contains(stemNorm)) continue

                // 1. Common Arabic typo on stem (e.g., "بالنضام" -> "بالنظام")
                commonArabicTypos[stemNorm]?.let { fixed ->
                    if (!fixed.contains(' ') && !hiddenSet.contains(ArabicNormalizer.normalize(fixed))) {
                        return prefix + fixed
                    }
                }

                // 2. Repeated-char collapse on stem (e.g., "والسللام" -> "والسلام")
                resolveCollapsedRepeatedChars(
                    trimmed = rawStem,
                    normInput = stemNorm,
                    pool = pool,
                    knownSet = knownSet,
                    hiddenSet = hiddenSet,
                    isArabicWord = true
                )?.let { fixed ->
                    if (!fixed.contains(' ')) return prefix + fixed
                }

                // 3. Tight single-edit weighted match on stem (cost <= 95, strong weight)
                var bestStem: CandidateEntry? = null
                var bestScore = Int.MIN_VALUE
                for (entry in pool) {
                    if (hiddenSet.contains(entry.normalized)) continue
                    if (entry.weight < 600) continue
                    if (abs(entry.normalized.length - stemNorm.length) > 1) continue
                    val cost = weightedTypoCost(stemNorm, entry.normalized, isArabic = true)
                    if (cost in 1..95) {
                        val score = entry.weight - cost * 9
                        if (score > bestScore) {
                            bestScore = score
                            bestStem = entry
                        }
                    }
                }
                if (bestStem != null && bestScore >= 150 && !bestStem.word.contains(' ')) {
                    return prefix + bestStem.word
                }
            }
        }
        return null
    }

    private fun suggestNextWords(
        previousWord: String,
        language: KeyboardLanguage,
        iraqiDialectEnabled: Boolean,
        maxResults: Int = 16,
        recentContext: String = ""
    ): List<SuggestionItem> {
        val prevClean = previousWord.trim()
        val prevNorm = ArabicNormalizer.normalize(prevClean)
        val prevLastNorm = if (prevNorm.contains(' ')) prevNorm.substringAfterLast(' ') else prevNorm
        val hiddenSet = snapshot.hiddenNormalized

        val results = ArrayList<SuggestionItem>(maxResults)
        val seen = HashSet<String>(maxResults * 2)
        // Never suggest back the exact word the user just tapped/committed
        if (prevNorm.isNotEmpty()) {
            seen.add(prevNorm)
        }

        fun addNext(item: SuggestionItem): Boolean {
            if (results.size >= maxResults) return false
            val key = ArabicNormalizer.normalize(item.text)
            if (key.isEmpty() || hiddenSet.contains(key)) return false
            return if (seen.add(key)) {
                results.add(item)
                true
            } else {
                false
            }
        }

        fun addCapped(items: Sequence<SuggestionItem>, limit: Int) {
            var added = 0
            for (item in items) {
                if (results.size >= maxResults || added >= limit) break
                if (addNext(item)) added++
            }
        }

        // 1. Remembered next-word pairs learned from the user's own typing
        if (prevNorm.isNotEmpty()) {
            val userPairs = sequence {
                yieldAll(snapshot.userBigrams[prevNorm].orEmpty())
                if (prevLastNorm != prevNorm) {
                    yieldAll(snapshot.userBigrams[prevLastNorm].orEmpty())
                }
            }.map { SuggestionItem(it, SuggestionSource.LEXICON) }
            addCapped(userPairs, 3)
        }

        // 2. Google-Search-style popular & trending real-world sentence continuations (e.g., "رحمة " -> "رياض", "الله", "والديك")
        val continuationQueue = ArrayList<SuggestionItem>()
        val relatedQueue = ArrayList<SuggestionItem>()
        if (prevClean.isNotEmpty() || recentContext.isNotBlank()) {
            val popularNext = PopularSearchCatalog.nextPhraseCompletions(
                previousWord = prevClean,
                recentContext = recentContext,
                language = language,
                maxResults = 6
            )
            popularNext.forEach { cont ->
                continuationQueue.add(SuggestionItem(cont, SuggestionSource.LEXICON))
            }
        }

        // 3. Static conversational bigrams & dialect continuations
        if (prevClean.isNotEmpty()) {
            val directBigrams = if (language == KeyboardLanguage.ARABIC) {
                BaseLexicon.arabicBigrams[prevClean]
                    ?: BaseLexicon.arabicBigrams[prevNorm]
                    ?: if (prevLastNorm != prevNorm) BaseLexicon.arabicBigrams[prevLastNorm] else null
            } else {
                BaseLexicon.englishBigrams[prevClean.lowercase()]
                    ?: if (prevLastNorm != prevNorm.lowercase()) BaseLexicon.englishBigrams[prevLastNorm.lowercase()] else null
            }.orEmpty()

            val contSource = if (language == KeyboardLanguage.ARABIC && iraqiDialectEnabled) {
                SuggestionSource.IRAQI
            } else {
                SuggestionSource.LEXICON
            }
            directBigrams.forEach { continuationQueue.add(SuggestionItem(it, contSource)) }

            val concepts = if (language == KeyboardLanguage.ARABIC) {
                val primary = DialectSynonymCatalog.findConcepts(prevClean)
                if (primary.isNotEmpty()) primary
                else if (prevClean.contains(' ')) DialectSynonymCatalog.findConcepts(prevClean.substringAfterLast(' '))
                else emptyList()
            } else {
                DialectSynonymCatalog.findEnglishConcepts(prevClean.lowercase())
            }

            concepts.forEach { c ->
                if (language == KeyboardLanguage.ARABIC) {
                    (c.iraqi + c.msa).forEach { form ->
                        val formNorm = ArabicNormalizer.normalize(form)
                        BaseLexicon.arabicBigrams[formNorm]?.take(2)?.forEach { cont ->
                            continuationQueue.add(SuggestionItem(cont, contSource))
                        }
                    }
                    c.msa.forEach { m -> relatedQueue.add(SuggestionItem(m, SuggestionSource.LEXICON, badgeLabel = "فصحى")) }
                    c.similar.forEach { s -> relatedQueue.add(SuggestionItem(s, SuggestionSource.LEXICON, badgeLabel = "مشابه")) }
                    c.dialects.forEach { d -> relatedQueue.add(SuggestionItem(d, SuggestionSource.IRAQI, badgeLabel = "لهجة")) }
                    if (iraqiDialectEnabled) {
                        c.iraqi.forEach { iq -> relatedQueue.add(SuggestionItem(iq, SuggestionSource.IRAQI, badgeLabel = "عراقي")) }
                    }
                    c.western.filter { w -> w.any { it in '\u0600'..'\u06FF' } }.forEach { w ->
                        relatedQueue.add(SuggestionItem(w, SuggestionSource.LEXICON, badgeLabel = "غربي"))
                    }
                } else {
                    c.englishSimilar.forEach { syn ->
                        relatedQueue.add(SuggestionItem(syn, SuggestionSource.LEXICON, badgeLabel = "مشابه"))
                    }
                }
            }

            // Only pull Iraqi dictionary category siblings when we don't already have strong sentence continuations
            if (continuationQueue.size < 3 && language == KeyboardLanguage.ARABIC && iraqiDialectEnabled) {
                val matchedEntry = snapshot.iraqiWords.firstOrNull {
                    it.normalizedWord == prevNorm || it.normalizedWord == prevLastNorm
                }
                if (matchedEntry != null) {
                    snapshot.iraqiWords.asSequence()
                        .filter { it.category == matchedEntry.category && it.normalizedWord != prevNorm }
                        .take(3)
                        .forEach { sibling ->
                            relatedQueue.add(SuggestionItem(sibling.word, SuggestionSource.IRAQI, badgeLabel = "قريب"))
                        }
                }
            }

            // Prioritize true sentence continuations first (up to 6) before secondary related synonyms
            addCapped(continuationQueue.asSequence(), 6)
            addCapped(relatedQueue.asSequence(), 3)
        }

        // 3. Personal dictionary shortcuts / quick phrases matching active language
        addCapped(
            snapshot.personalWords
                .asSequence()
                .filter { pw ->
                    val isAr = pw.word.any { it in '\u0600'..'\u06FF' }
                    if (language == KeyboardLanguage.ARABIC) isAr else !isAr
                }
                .map { SuggestionItem(it.word, SuggestionSource.PERSONAL) },
            2
        )

        // 4. Fill remaining swipeable slots with overflow continuations, related variants & starters
        continuationQueue.forEach { addNext(it) }
        relatedQueue.forEach { addNext(it) }

        val starters = if (language == KeyboardLanguage.ARABIC) {
            if (iraqiDialectEnabled) {
                listOf(
                    SuggestionItem("شلونك", SuggestionSource.IRAQI),
                    SuggestionItem("هسه", SuggestionSource.IRAQI),
                    SuggestionItem("ماشي", SuggestionSource.IRAQI),
                    SuggestionItem("اكلك", SuggestionSource.IRAQI),
                    SuggestionItem("اريد", SuggestionSource.IRAQI),
                    SuggestionItem("شكو ماكو", SuggestionSource.IRAQI),
                    SuggestionItem("حبيبي", SuggestionSource.IRAQI),
                    SuggestionItem("اليوم", SuggestionSource.LEXICON),
                    SuggestionItem("تمام", SuggestionSource.LEXICON),
                    SuggestionItem("إن شاء الله", SuggestionSource.LEXICON),
                    SuggestionItem("شكراً", SuggestionSource.LEXICON),
                    SuggestionItem("مرحباً", SuggestionSource.LEXICON)
                )
            } else {
                listOf(
                    SuggestionItem("السلام", SuggestionSource.LEXICON),
                    SuggestionItem("مرحبا", SuggestionSource.LEXICON),
                    SuggestionItem("شكرا", SuggestionSource.LEXICON),
                    SuggestionItem("أريد", SuggestionSource.LEXICON),
                    SuggestionItem("كيف", SuggestionSource.LEXICON),
                    SuggestionItem("اليوم", SuggestionSource.LEXICON),
                    SuggestionItem("حسناً", SuggestionSource.LEXICON),
                    SuggestionItem("نعم", SuggestionSource.LEXICON),
                    SuggestionItem("لا", SuggestionSource.LEXICON),
                    SuggestionItem("إن شاء الله", SuggestionSource.LEXICON)
                )
            }
        } else {
            listOf(
                SuggestionItem("Hello", SuggestionSource.LEXICON),
                SuggestionItem("Thanks", SuggestionSource.LEXICON),
                SuggestionItem("Okay", SuggestionSource.LEXICON),
                SuggestionItem("Please", SuggestionSource.LEXICON),
                SuggestionItem("How", SuggestionSource.LEXICON),
                SuggestionItem("Good", SuggestionSource.LEXICON),
                SuggestionItem("Sure", SuggestionSource.LEXICON),
                SuggestionItem("Today", SuggestionSource.LEXICON),
                SuggestionItem("Call", SuggestionSource.LEXICON),
                SuggestionItem("Send", SuggestionSource.LEXICON)
            )
        }
        starters.forEach { addNext(it) }

        return results
    }

    private fun buildPoolsFor(snap: PredictionDictionarySnapshot): PoolBundle {
        val hidden = snap.hiddenNormalized
        val personalAr = ArrayList<CandidateEntry>()
        val personalEn = ArrayList<CandidateEntry>()
        snap.personalWords.forEach { pw ->
            if (!hidden.contains(pw.normalizedWord)) {
                val isAr = pw.word.any { it in '\u0600'..'\u06FF' }
                val entry = CandidateEntry(
                    word = pw.word,
                    normalized = pw.normalizedWord,
                    weight = 2600,
                    source = SuggestionSource.PERSONAL
                )
                if (isAr) personalAr.add(entry) else personalEn.add(entry)
            }
        }

        val learnedAr = ArrayList<CandidateEntry>()
        val learnedEn = ArrayList<CandidateEntry>()
        snap.learnedWords.forEachIndexed { idx, lw ->
            if (!hidden.contains(lw.normalizedWord)) {
                val recencyBonus = if (idx < 20) (20 - idx) * 15 else 0
                val entry = CandidateEntry(
                    word = lw.word,
                    normalized = lw.normalizedWord,
                    weight = 2050 + (lw.frequency * 45).coerceAtMost(900) + recencyBonus,
                    source = SuggestionSource.LEARNED
                )
                if (lw.language == KeyboardLanguage.ARABIC.code) learnedAr.add(entry) else learnedEn.add(entry)
            }
        }

        val arStandard = ArrayList<CandidateEntry>(
            personalAr.size + learnedAr.size + preNormalizedArabicLexicon.size + preNormalizedMsaCatalogLexicon.size
        )
        arStandard.addAll(personalAr)
        arStandard.addAll(learnedAr)
        arStandard.addAll(preNormalizedArabicLexicon)
        arStandard.addAll(preNormalizedMsaCatalogLexicon)

        val arIraqi = ArrayList<CandidateEntry>(
            arStandard.size + snap.iraqiWords.size + preNormalizedDialectCatalogLexicon.size
        )
        arIraqi.addAll(personalAr)
        arIraqi.addAll(learnedAr)
        snap.iraqiWords.forEach { iw ->
            if (!hidden.contains(iw.normalizedWord)) {
                val favBoost = if (iw.isFavorite) 250 else 0
                arIraqi.add(
                    CandidateEntry(
                        word = iw.word,
                        normalized = iw.normalizedWord,
                        weight = 1000 + iw.frequency + favBoost,
                        source = SuggestionSource.IRAQI
                    )
                )
            }
        }
        arIraqi.addAll(preNormalizedDialectCatalogLexicon)
        arIraqi.addAll(preNormalizedArabicLexicon)

        val en = ArrayList<CandidateEntry>(personalEn.size + learnedEn.size + preNormalizedEnglishLexicon.size)
        en.addAll(personalEn)
        en.addAll(learnedEn)
        en.addAll(preNormalizedEnglishLexicon)

        return PoolBundle(
            arWithIraqi = arIraqi,
            arWithIraqiSet = HashSet<String>(arIraqi.size).apply { arIraqi.forEach { add(it.normalized) } },
            arStandard = arStandard,
            arStandardSet = HashSet<String>(arStandard.size).apply { arStandard.forEach { add(it.normalized) } },
            en = en,
            enSet = HashSet<String>(en.size).apply { en.forEach { add(it.normalized) } }
        )
    }

    internal companion object {
        fun warmUp() {
            preNormalizedArabicLexicon.size +
                preNormalizedMsaCatalogLexicon.size +
                preNormalizedDialectCatalogLexicon.size +
                preNormalizedEnglishLexicon.size
            RunOnSentenceSegmenter.defaultIndex()
        }

        private val preNormalizedArabicLexicon: List<CandidateEntry> by lazy {
            BaseLexicon.arabicWords.map { (w, freq) ->
                CandidateEntry(
                    word = w,
                    normalized = ArabicNormalizer.normalize(w),
                    weight = freq,
                    source = SuggestionSource.LEXICON
                )
            }
        }

        private val preNormalizedMsaCatalogLexicon: List<CandidateEntry> by lazy {
            DialectSynonymCatalog.allMsaSingleWords.map { w ->
                CandidateEntry(
                    word = w,
                    normalized = ArabicNormalizer.normalize(w),
                    weight = 900,
                    source = SuggestionSource.LEXICON
                )
            }
        }

        private val preNormalizedDialectCatalogLexicon: List<CandidateEntry> by lazy {
            DialectSynonymCatalog.allKnownLexiconWords.map { (w, freq) ->
                CandidateEntry(
                    word = w,
                    normalized = ArabicNormalizer.normalize(w),
                    weight = freq,
                    source = SuggestionSource.IRAQI
                )
            }
        }

        private val preNormalizedEnglishLexicon: List<CandidateEntry> by lazy {
            BaseLexicon.englishWords.map { (w, freq) ->
                CandidateEntry(
                    word = w,
                    normalized = w.lowercase(),
                    weight = freq,
                    source = SuggestionSource.LEXICON
                )
            }
        }

        fun matchLearnedWords(
            learnedWords: List<com.example.data.local.LearnedWordEntity>,
            normInput: String,
            languageCode: String,
            isArabic: Boolean,
            activeConcepts: List<DialectConcept>,
            hiddenSet: Set<String>
        ): List<com.example.data.local.LearnedWordEntity> {
            if (learnedWords.isEmpty() || normInput.isEmpty()) return emptyList()

            val inputStripped = if (isArabic) stripArabicClitic(normInput) else normInput
            val conceptForms: Set<String> = if (activeConcepts.isNotEmpty() && normInput.length >= 2) {
                buildSet {
                    activeConcepts.forEach { c ->
                        if (isArabic) {
                            (c.msa + c.iraqi + c.dialects + c.similar + c.western)
                                .forEach { add(ArabicNormalizer.normalize(it)) }
                        } else {
                            add(c.english.lowercase())
                            c.englishSimilar.forEach { add(it.lowercase()) }
                        }
                    }
                }
            } else {
                emptySet()
            }

            val maxDist = if (normInput.length <= 4) 1 else 2
            return learnedWords.asSequence()
                .filter { lw ->
                    lw.language == languageCode &&
                        !hiddenSet.contains(lw.normalizedWord) &&
                        lw.normalizedWord.isNotEmpty()
                }
                .mapIndexedNotNull { idx, lw ->
                    val lwNorm = lw.normalizedWord
                    val lwStripped = if (isArabic) stripArabicClitic(lwNorm) else lwNorm
                    val tierScore = when {
                        lwNorm == normInput -> 10_000
                        lwNorm.startsWith(normInput) -> 8_500 - (lwNorm.length - normInput.length) * 10
                        isArabic && inputStripped.length >= 2 && lwStripped.startsWith(inputStripped) ->
                            7_400 - (lwStripped.length - inputStripped.length) * 10
                        normInput.length >= 3 && lwNorm.length >= normInput.length &&
                            editDistance(normInput, lwNorm.take(normInput.length)) == 1 ->
                            6_600
                        normInput.length >= 2 && abs(lwNorm.length - normInput.length) <= maxDist -> {
                            val d = editDistance(normInput, lwNorm)
                            if (d in 1..maxDist) 6_200 - d * 900 else -1
                        }
                        normInput.length >= 2 && lwNorm.contains(normInput) -> 4_500
                        conceptForms.isNotEmpty() && conceptForms.contains(lwNorm) -> 4_000
                        else -> -1
                    }
                    if (tierScore < 0) null
                    else {
                        val recencyBonus = if (idx < 20) (20 - idx) * 12 else 0
                        val totalScore = tierScore + (lw.frequency * 35).coerceAtMost(700) + recencyBonus
                        lw to totalScore
                    }
                }
                .sortedByDescending { it.second }
                .map { it.first }
                .toList()
        }

        private fun stripArabicClitic(norm: String): String {
            return when {
                norm.startsWith("وال") && norm.length > 4 -> norm.drop(3)
                norm.startsWith("بال") && norm.length > 4 -> norm.drop(3)
                norm.startsWith("كال") && norm.length > 4 -> norm.drop(3)
                norm.startsWith("فال") && norm.length > 4 -> norm.drop(3)
                norm.startsWith("لل") && norm.length > 3 -> norm.drop(2)
                norm.startsWith("ال") && norm.length > 3 -> norm.drop(2)
                (norm.startsWith("و") || norm.startsWith("ب") || norm.startsWith("ل")) && norm.length > 3 -> norm.drop(1)
                else -> norm
            }
        }

        private fun editDistance(a: String, b: String): Int {
            return optimalStringAlignment(a, b)
        }

        private val ARABIC_CLITIC_PREFIXES = listOf(
            "وال", "بال", "فال", "كال", "لل", "ال", "است", "يست", "تست", "نست",
            "و", "ب", "ف", "ل", "ك", "س", "ي", "ت", "ن", "ا"
        )

        private val ARABIC_COMMON_SUFFIXES = listOf(
            "تها", "تهم", "تكم", "تنا", "تي", "تك", "ته",
            "هم", "هن", "كم", "نا", "ها", "ني", "ون", "ين", "ات", "ان", "وا", "تم", "تن",
            "ه", "ي", "ك", "ت", "ج"
        )

        private val commonArabicTypos: Map<String, String> = mapOf(
            "انشاءالله" to "إن شاء الله",
            "انشالله" to "إن شاء الله",
            "السلامعليكم" to "السلام عليكم",
            "الحمدلله" to "الحمد لله",
            "ماشاءالله" to "ما شاء الله",
            "جزاكالله" to "جزاك الله",
            "لاكن" to "لكن",
            "هاذا" to "هذا",
            "هاذه" to "هذه",
            "ذالك" to "ذلك",
            "كذالك" to "كذلك",
            "هولاء" to "هؤلاء",
            "اللذي" to "الذي",
            "اللتي" to "التي",
            "الذيين" to "الذين",
            "انتضار" to "انتظار",
            "نضام" to "نظام",
            "نضامي" to "نظامي",
            "مظبوط" to "مضبوط",
            "مظبوطه" to "مضبوطة",
            "تديق" to "تدقيق",
            "التديق" to "التدقيق",
            "صحصحه" to "صحيحة",
            "املايي" to "إملائي",
            "سوال" to "سؤال",
            "مسؤل" to "مسؤول",
            "مسول" to "مسؤول",
            "مسؤليه" to "مسؤولية",
            "مسوليه" to "مسؤولية",
            "شكرن" to "شكراً",
            "عفون" to "عفواً",
            "مرحبى" to "مرحباً",
            "اهلن" to "أهلاً",
            "طبعن" to "طبعاً",
            "جدن" to "جداً",
            "اصلن" to "أصلاً",
            "فعلن" to "فعلاً",
            "مثلن" to "مثلاً",
            "تقريبن" to "تقريباً",
            "احيانن" to "أحياناً",
            "دائمن" to "دائماً",
            "دايمن" to "دائماً"
        )

        private val commonEnglishTypos: Map<String, String> = mapOf(
            "teh" to "the",
            "adn" to "and",
            "taht" to "that",
            "waht" to "what",
            "wiht" to "with",
            "whcih" to "which",
            "thier" to "their",
            "freind" to "friend",
            "wierd" to "weird",
            "recieve" to "receive",
            "becuase" to "because",
            "becasue" to "because",
            "definately" to "definitely",
            "seperate" to "separate",
            "occured" to "occurred",
            "untill" to "until",
            "tommorow" to "tomorrow",
            "tomorow" to "tomorrow",
            "thnaks" to "thanks",
            "tnanks" to "thanks",
            "plase" to "please",
            "plese" to "please",
            "helo" to "hello",
            "wrld" to "world",
            "wprld" to "world",
            "dont" to "don't",
            "cant" to "can't",
            "wont" to "won't",
            "didnt" to "didn't",
            "doesnt" to "doesn't",
            "isnt" to "isn't",
            "arent" to "aren't",
            "wasnt" to "wasn't",
            "werent" to "weren't",
            "havent" to "haven't",
            "hasnt" to "hasn't",
            "shouldnt" to "shouldn't",
            "wouldnt" to "wouldn't",
            "couldnt" to "couldn't",
            "youre" to "you're",
            "theyre" to "they're",
            "weve" to "we've",
            "ive" to "I've",
            "im" to "I'm"
        )

        // Exact key positions (row, col * 10) for Arabic & English keyboard layouts for proximity scoring
        private val arabicKeyCoords: Map<Char, Int> = mapOf(
            // Row 0: ض ص ث ق ف غ ع ه خ ح ج د
            'ض' to packCoord(0, 0), 'ص' to packCoord(0, 10), 'ث' to packCoord(0, 20),
            'ق' to packCoord(0, 30), 'ف' to packCoord(0, 40), 'غ' to packCoord(0, 50),
            'ع' to packCoord(0, 60), 'ه' to packCoord(0, 70), 'خ' to packCoord(0, 80),
            'ح' to packCoord(0, 90), 'ج' to packCoord(0, 100), 'د' to packCoord(0, 110),
            'ذ' to packCoord(0, 110),
            // Row 1: ش س ي ب ل [Ai] ا ت ن م ك ط
            'ش' to packCoord(1, 0), 'س' to packCoord(1, 10), 'ي' to packCoord(1, 20),
            'ب' to packCoord(1, 30), 'ل' to packCoord(1, 40), 'ا' to packCoord(1, 60),
            'ت' to packCoord(1, 70), 'ن' to packCoord(1, 80), 'م' to packCoord(1, 90),
            'ك' to packCoord(1, 100), 'ط' to packCoord(1, 110),
            // Row 2: ئ ؤ ر لا ى ة و ز ظ
            'ئ' to packCoord(2, 5), 'ء' to packCoord(2, 5), 'ؤ' to packCoord(2, 15),
            'ر' to packCoord(2, 25), 'و' to packCoord(2, 65), 'ز' to packCoord(2, 75),
            'ظ' to packCoord(2, 85)
        )

        private val englishKeyCoords: Map<Char, Int> = mapOf(
            // Row 0: q w e r t y u i o p
            'q' to packCoord(0, 0), 'w' to packCoord(0, 10), 'e' to packCoord(0, 20),
            'r' to packCoord(0, 30), 't' to packCoord(0, 40), 'y' to packCoord(0, 50),
            'u' to packCoord(0, 60), 'i' to packCoord(0, 70), 'o' to packCoord(0, 80),
            'p' to packCoord(0, 90),
            // Row 1: a s d f g [Ai] h j k l
            'a' to packCoord(1, 3), 's' to packCoord(1, 13), 'd' to packCoord(1, 23),
            'f' to packCoord(1, 33), 'g' to packCoord(1, 43), 'h' to packCoord(1, 57),
            'j' to packCoord(1, 67), 'k' to packCoord(1, 77), 'l' to packCoord(1, 87),
            // Row 2: z x c v b n m
            'z' to packCoord(2, 15), 'x' to packCoord(2, 25), 'c' to packCoord(2, 35),
            'v' to packCoord(2, 45), 'b' to packCoord(2, 55), 'n' to packCoord(2, 65),
            'm' to packCoord(2, 75)
        )

        private fun packCoord(row: Int, colTimes10: Int): Int = (row shl 16) or (colTimes10 and 0xFFFF)

        private fun areAdjacentKeys(a: Char, b: Char, isArabic: Boolean): Boolean {
            val map = if (isArabic) arabicKeyCoords else englishKeyCoords
            val pa = map[a] ?: return false
            val pb = map[b] ?: return false
            val dr = abs((pa ushr 16) - (pb ushr 16))
            if (dr > 1) return false
            val dc = abs((pa and 0xFFFF) - (pb and 0xFFFF))
            return if (dr == 0) dc <= 13 else dc <= 12
        }

        private fun areArabicPhoneticConfusable(a: Char, b: Char): Boolean {
            return (a == 'ض' && b == 'ظ') || (a == 'ظ' && b == 'ض') ||
                (a == 'د' && (b == 'ذ' || b == 'ض')) || (b == 'د' && (a == 'ذ' || a == 'ض')) ||
                (a == 'ذ' && b == 'ز') || (a == 'ز' && b == 'ذ') ||
                (a == 'س' && (b == 'ص' || b == 'ث')) || (b == 'س' && (a == 'ص' || a == 'ث')) ||
                (a == 'ت' && (b == 'ط' || b == 'ث')) || (b == 'ت' && (a == 'ط' || a == 'ث')) ||
                (a == 'ق' && (b == 'ك' || b == 'غ')) || (b == 'ق' && (a == 'ك' || a == 'غ')) ||
                (a == 'ح' && (b == 'خ' || b == 'ه')) || (b == 'ح' && (a == 'خ' || a == 'ه')) ||
                (a == 'ع' && b == 'غ') || (a == 'غ' && b == 'ع') ||
                (a == 'ئ' && (b == 'ي' || b == 'ء' || b == 'ا')) || (b == 'ئ' && (a == 'ي' || a == 'ء' || a == 'ا')) ||
                (a == 'ؤ' && (b == 'و' || b == 'ء')) || (b == 'ؤ' && (a == 'و' || a == 'ء'))
        }

        private fun isAutoCorrectEligible(word: String): Boolean {
            var hasArabic = false
            var hasLatin = false
            var allUpperLatin = true
            var latinCount = 0
            for (ch in word) {
                if (ch.isDigit()) return false
                when (ch) {
                    '@', '/', '\\', '_', '#', '.', ':', '=', '+', '*', '&', '%', '$' -> return false
                }
                if (ch in '\u0600'..'\u06FF') {
                    hasArabic = true
                } else if (ch in 'a'..'z' || ch in 'A'..'Z') {
                    hasLatin = true
                    latinCount++
                    if (ch in 'a'..'z') allUpperLatin = false
                }
            }
            if (hasArabic && hasLatin) return false
            // Never corrupt short ALL-CAPS English acronyms (e.g., USA, PDF, AI, OK)
            if (hasLatin && !hasArabic && allUpperLatin && latinCount in 2..4) return false
            return hasArabic || hasLatin
        }

        private fun lookupCommonTypo(
            trimmed: String,
            normInput: String,
            isArabicWord: Boolean,
            hiddenSet: Set<String>
        ): String? {
            val fixed = if (isArabicWord) {
                commonArabicTypos[normInput]
            } else {
                commonEnglishTypos[trimmed.lowercase()]
            } ?: return null
            if (hiddenSet.contains(ArabicNormalizer.normalize(fixed))) return null
            return preserveCaseIfEnglish(trimmed, fixed, isArabicWord)
        }

        private fun preserveCaseIfEnglish(typed: String, replacement: String, isArabicWord: Boolean): String {
            if (isArabicWord || typed.isEmpty() || replacement.isEmpty()) return replacement
            // Contractions starting with capitalized "I'" keep canonical form unless ALL CAPS
            val allUpper = typed.length >= 2 && typed.all { !it.isLetter() || it.isUpperCase() }
            if (allUpper) return replacement.uppercase()
            if (typed[0].isUpperCase() && replacement[0].isLowerCase()) {
                return replacement.replaceFirstChar { it.uppercaseChar() }
            }
            return replacement
        }

        private fun isKnownValidWord(
            norm: String,
            isArabicWord: Boolean,
            knownSet: HashSet<String>
        ): Boolean {
            if (knownSet.contains(norm)) return true
            if (isArabicWord) {
                if (PopularSearchCatalog.knownValidArabicWords.contains(norm)) return true
                if (ExtraLexiconStore.arabicValidNormalized.contains(norm)) return true
                if (isValidArabicMorphology(norm, knownSet)) return true
            } else {
                if (PopularSearchCatalog.knownValidEnglishWords.contains(norm)) return true
                if (ExtraLexiconStore.englishValidLower.contains(norm)) return true
                if (isValidEnglishInflection(norm, knownSet)) return true
            }
            return false
        }

        private fun isKnownArabicStem(stem: String, knownSet: HashSet<String>): Boolean {
            if (stem.length < 2) return false
            if (knownSet.contains(stem) ||
                PopularSearchCatalog.knownValidArabicWords.contains(stem) ||
                ExtraLexiconStore.arabicValidNormalized.contains(stem)
            ) return true
            // Check feminine/masculine taa-marbuta normalized as 'ه' (e.g. "مفيدة" <-> "مفيد", "كلمتي" -> "كلمه")
            if (stem.endsWith("ه") && stem.length >= 4) {
                val masc = stem.dropLast(1)
                if (knownSet.contains(masc) ||
                    PopularSearchCatalog.knownValidArabicWords.contains(masc) ||
                    ExtraLexiconStore.arabicValidNormalized.contains(masc)
                ) return true
            } else if (stem.length >= 3) {
                val fem = stem + "ه"
                if (knownSet.contains(fem) ||
                    PopularSearchCatalog.knownValidArabicWords.contains(fem) ||
                    ExtraLexiconStore.arabicValidNormalized.contains(fem)
                ) return true
            }
            return false
        }

        private fun isValidArabicMorphology(norm: String, knownSet: HashSet<String>): Boolean {
            if (norm.length < 3) return false
            if (isKnownArabicStem(norm, knownSet)) return true

            // Prefix + known stem (e.g., "بالبيت", "واليوم", "للمدرسة", "يكتب", "نكتب")
            for (prefix in ARABIC_CLITIC_PREFIXES) {
                if (norm.startsWith(prefix) && norm.length - prefix.length >= 3) {
                    val stem = norm.substring(prefix.length)
                    if (isKnownArabicStem(stem, knownSet)) return true
                    // Prefix + stem + suffix (e.g., "بسيارتهم", "ولأصدقائنا", "يكتبونها")
                    for (suffix in ARABIC_COMMON_SUFFIXES) {
                        if (stem.endsWith(suffix) && stem.length - suffix.length >= 3) {
                            val core = stem.substring(0, stem.length - suffix.length)
                            if (isKnownArabicStem(core, knownSet)) return true
                        }
                    }
                }
            }
            // Known stem + possessive/plural/feminine suffix (e.g., "سيارتهم", "رحمتي", "موبايلك", "يناسبها")
            for (suffix in ARABIC_COMMON_SUFFIXES) {
                if (norm.endsWith(suffix) && norm.length - suffix.length >= 3) {
                    val core = norm.substring(0, norm.length - suffix.length)
                    if (isKnownArabicStem(core, knownSet)) return true
                }
            }
            return false
        }

        private fun isValidEnglishInflection(norm: String, knownSet: HashSet<String>): Boolean {
            if (norm.length < 4) return false
            if (norm.endsWith("s") && norm.length >= 4 && knownSet.contains(norm.dropLast(1))) return true
            if (norm.endsWith("es") && norm.length >= 5 && knownSet.contains(norm.dropLast(2))) return true
            if (norm.endsWith("ies") && norm.length >= 5 && knownSet.contains(norm.dropLast(3) + "y")) return true
            if (norm.endsWith("ed") && norm.length >= 5) {
                val base = norm.dropLast(2)
                if (knownSet.contains(base) || knownSet.contains(base + "e")) return true
            }
            if (norm.endsWith("ied") && norm.length >= 5 && knownSet.contains(norm.dropLast(3) + "y")) return true
            if (norm.endsWith("ing") && norm.length >= 6) {
                val base = norm.dropLast(3)
                if (knownSet.contains(base) || knownSet.contains(base + "e")) return true
                if (base.length >= 4 && base.last() == base[base.length - 2] && knownSet.contains(base.dropLast(1))) {
                    return true
                }
            }
            if (norm.endsWith("ly") && norm.length >= 5 && knownSet.contains(norm.dropLast(2))) return true
            return false
        }

        private fun maxAllowedTypoCost(length: Int, forAutoCorrect: Boolean): Int {
            return if (forAutoCorrect) {
                when {
                    length <= 3 -> 100
                    length == 4 -> 115
                    length <= 6 -> 165
                    else -> 195
                }
            } else {
                when {
                    length <= 3 -> 115
                    length == 4 -> 130
                    length <= 6 -> 185
                    else -> 215
                }
            }
        }

        /**
         * Computes a weighted Damerau-Levenshtein typo cost (in centi-edits, where ~100 = 1 edit):
         * - Adjacent keyboard substitution: 55
         * - Arabic phonetic/orthographic pair (ض/ظ، د/ذ/ز، س/ص، ت/ط، ق/ك، ح/خ/ه، ئ/ي، ؤ/و): 50
         * - Adjacent character transposition (teh -> the): 60
         * - Doubled/dropped repeated character (helo -> hello, شلوونك -> شلونك): 65
         * - Normal insertion/deletion: 95
         * - Distant unrelated key substitution: 125
         * - Extra +25 penalty if the very first letter differs without being adjacent/phonetic/transposed.
         */
        internal fun weightedTypoCost(typed: String, candidate: String, isArabic: Boolean): Int {
            val m = typed.length
            val n = candidate.length
            if (m == 0) return n * 95
            if (n == 0) return m * 95
            if (typed == candidate) return 0

            val width = n + 1
            var prevPrev = IntArray(width)
            var prev = IntArray(width) { it * 95 }
            var curr = IntArray(width)

            for (i in 1..m) {
                curr[0] = i * 95
                val ai = typed[i - 1]
                val aPrev = if (i > 1) typed[i - 2] else '\u0000'
                for (j in 1..n) {
                    val bj = candidate[j - 1]
                    val bPrev = if (j > 1) candidate[j - 2] else '\u0000'

                    val subCost = when {
                        ai == bj -> 0
                        isArabic && areArabicPhoneticConfusable(ai, bj) -> 50
                        areAdjacentKeys(ai, bj, isArabic) -> 55
                        else -> 125
                    }
                    // Deleting a repeated letter in typed ("شلوونك"->"شلونك") or inserting a repeated letter in candidate ("helo"->"hello")
                    val delCost = if (i > 1 && ai == aPrev) 65 else 95
                    val insCost = if (j > 1 && bj == bPrev) 65 else 95

                    var best = min(
                        min(prev[j] + delCost, curr[j - 1] + insCost),
                        prev[j - 1] + subCost
                    )
                    // Adjacent transposition
                    if (i > 1 && j > 1 && ai == bPrev && aPrev == bj && ai != bj) {
                        best = min(best, prevPrev[j - 2] + 60)
                    }
                    curr[j] = best
                }
                val tmp = prevPrev
                prevPrev = prev
                prev = curr
                curr = tmp
            }

            var total = prev[n]
            // Penalize mismatched first letter unless it's a transposition, adjacent key, or Arabic phonetic pair
            val firstTransposed = m > 1 && n > 1 && typed[0] == candidate[1] && typed[1] == candidate[0]
            if (typed[0] != candidate[0] &&
                !firstTransposed &&
                !areAdjacentKeys(typed[0], candidate[0], isArabic) &&
                !(isArabic && areArabicPhoneticConfusable(typed[0], candidate[0]))
            ) {
                total += 25
            }
            return total
        }

        private fun optimalStringAlignment(a: String, b: String): Int {
            val m = a.length
            val n = b.length
            if (m == 0) return n
            if (n == 0) return m
            if (a == b) return 0

            val width = n + 1
            var prevPrev = IntArray(width)
            var prev = IntArray(width) { it }
            var curr = IntArray(width)

            for (i in 1..m) {
                curr[0] = i
                val ai = a[i - 1]
                val aPrev = if (i > 1) a[i - 2] else '\u0000'
                for (j in 1..n) {
                    val bj = b[j - 1]
                    val cost = if (ai == bj) 0 else 1
                    var best = min(min(prev[j] + 1, curr[j - 1] + 1), prev[j - 1] + cost)
                    if (i > 1 && j > 1 && ai == b[j - 2] && aPrev == bj) {
                        best = min(best, prevPrev[j - 2] + cost)
                    }
                    curr[j] = best
                }
                val tmp = prevPrev
                prevPrev = prev
                prev = curr
                curr = tmp
            }
            return prev[n]
        }
    }

    internal fun damerauLevenshtein(a: String, b: String): Int {
        return optimalStringAlignment(a, b)
    }
}
