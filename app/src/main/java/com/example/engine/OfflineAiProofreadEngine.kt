package com.example.engine

import com.example.data.preferences.AiProofreadDialect
import com.example.data.preferences.KeyboardLanguage
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Local offline AI proofreading & 4-dialect rewriting engine backed by the
 * downloadable JSON linguistic pack stored in `filesDir/extra_packs/ai_proofread/ai_proofread_pack.json`.
 *
 * Used automatically whenever internet is unavailable or weak/slow so the `Ai` key
 * continues correcting spelling, punctuation, and generating 2–6 dialect-aware
 * suggestions across MSA (فصحى), Iraqi (عراقية), Egyptian (مصرية), and Gulf (خليجية).
 */
object OfflineAiProofreadEngine {

    private data class PackData(
        val version: Int,
        val arabicTypos: Map<String, String>,
        val englishTypos: Map<String, String>,
        val dialectPhrases: Map<AiProofreadDialect, List<Pair<String, String>>>,
        val dialectWords: Map<AiProofreadDialect, Map<String, String>>,
        val arabicFillers: Set<String>,
        val englishFillers: Set<String>
    )

    @Volatile
    private var loadedPack: PackData? = null

    private val builtInPack: PackData by lazy { buildBuiltInPack() }

    private fun activePack(): PackData = loadedPack ?: builtInPack

    fun isLoaded(): Boolean = loadedPack != null

    fun clear() {
        loadedPack = null
    }

    private fun buildBuiltInPack(): PackData {
        val phrasesMap = LinkedHashMap<AiProofreadDialect, List<Pair<String, String>>>()
        val wordsMap = LinkedHashMap<AiProofreadDialect, Map<String, String>>()
        for (dialect in AiProofreadDialect.entries) {
            phrasesMap[dialect] = defaultDialectPhrases(dialect).sortedByDescending { it.first.length }
            wordsMap[dialect] = defaultDialectWords(dialect)
        }
        return PackData(
            version = 3,
            arabicTypos = defaultArabicTypos(),
            englishTypos = defaultEnglishTypos(),
            dialectPhrases = phrasesMap,
            dialectWords = wordsMap,
            arabicFillers = setOf("يعني", "بصراحة", "الصراحة", "حقيقة", "فعليا", "فعلياً", "اصلا", "أصلاً", "طبعا", "طبعاً"),
            englishFillers = setOf("actually", "basically", "literally", "really", "just", "very")
        )
    }

    /**
     * Loads the downloaded offline AI proofread JSON pack into memory.
     * Returns true if valid and loaded successfully.
     */
    fun loadFromFile(packFile: File): Boolean {
        if (!packFile.exists() || packFile.length() < 64L) return false
        return try {
            val raw = packFile.readText(Charsets.UTF_8)
            parsePackJson(raw)?.let { data ->
                loadedPack = data
                true
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Builds the full structured JSON linguistic pack file written to device storage
     * by [ExtraPackManager] during extra pack download/installation.
     */
    fun buildDownloadablePackJson(): String {
        val root = JSONObject()
        root.put("version", 2)
        root.put("name", "MrKeyboard Offline AI Proofread & 4-Dialect Pack")

        root.put("arabicTypos", JSONObject().apply {
            defaultArabicTypos().forEach { (k, v) -> put(k, v) }
        })
        root.put("englishTypos", JSONObject().apply {
            defaultEnglishTypos().forEach { (k, v) -> put(k, v) }
        })

        val dialectsObj = JSONObject()
        for (dialect in AiProofreadDialect.entries) {
            val dObj = JSONObject()
            val phrasesObj = JSONObject()
            defaultDialectPhrases(dialect).forEach { (src, dst) -> phrasesObj.put(src, dst) }
            val wordsObj = JSONObject()
            defaultDialectWords(dialect).forEach { (src, dst) -> wordsObj.put(src, dst) }
            dObj.put("phrases", phrasesObj)
            dObj.put("words", wordsObj)
            dialectsObj.put(dialect.code, dObj)
        }
        root.put("dialects", dialectsObj)
        return root.toString()
    }

    private fun parsePackJson(raw: String): PackData? {
        val obj = JSONObject(raw)
        val version = obj.optInt("version", 1)
        val arTypos = LinkedHashMap<String, String>()
        obj.optJSONObject("arabicTypos")?.let { mapObj ->
            val keys = mapObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = mapObj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) arTypos[k] = v
            }
        }
        val enTypos = LinkedHashMap<String, String>()
        obj.optJSONObject("englishTypos")?.let { mapObj ->
            val keys = mapObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = mapObj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) enTypos[k] = v
            }
        }

        val phrasesMap = LinkedHashMap<AiProofreadDialect, List<Pair<String, String>>>()
        val wordsMap = LinkedHashMap<AiProofreadDialect, Map<String, String>>()
        val dialectsObj = obj.optJSONObject("dialects")
        for (dialect in AiProofreadDialect.entries) {
            val dObj = dialectsObj?.optJSONObject(dialect.code)
            val phraseList = mutableListOf<Pair<String, String>>()
            dObj?.optJSONObject("phrases")?.let { pObj ->
                val keys = pObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = pObj.optString(k)
                    if (k.isNotBlank() && v.isNotBlank()) phraseList.add(k to v)
                }
            }
            // Match longer multi-word phrases first so shorter fragments don't shadow them
            phrasesMap[dialect] = phraseList.sortedByDescending { it.first.length }

            val wordMap = LinkedHashMap<String, String>()
            dObj?.optJSONObject("words")?.let { wObj ->
                val keys = wObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = wObj.optString(k)
                    if (k.isNotBlank() && v.isNotBlank()) wordMap[k] = v
                }
            }
            wordsMap[dialect] = wordMap
        }

        if (arTypos.isEmpty() && enTypos.isEmpty()) return null
        return PackData(
            version = version,
            arabicTypos = arTypos,
            englishTypos = enTypos,
            dialectPhrases = phrasesMap,
            dialectWords = wordsMap,
            arabicFillers = setOf("يعني", "بصراحة", "الصراحة", "حقيقة", "فعليا", "فعلياً", "اصلا", "أصلاً", "طبعا", "طبعاً"),
            englishFillers = setOf("actually", "basically", "literally", "really", "just", "very")
        )
    }

    /**
     * Performs immediate offline proofreading on [text] in the chosen [dialect].
     * Uses the downloaded linguistic pack when installed, or falls back seamlessly to the
     * built-in offline engine so the Ai button ALWAYS works offline without errors.
     */
    fun proofread(
        text: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): String {
        val pack = activePack()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return trimmed

        val effectiveArabic = isPrimarilyArabic(trimmed, language)
        return trimmed.split('\n').joinToString("\n") { rawLine ->
            if (rawLine.isBlank()) return@joinToString ""
            val cleaned = if (effectiveArabic) {
                correctArabicText(rawLine, pack)
            } else {
                correctEnglishText(rawLine, pack)
            }
            if (effectiveArabic) {
                adaptArabicToDialect(cleaned, dialect, pack).let { normalizeArabicPunctuation(it) }
            } else {
                normalizeEnglishPunctuation(cleaned)
            }
        }
    }

    /**
     * Lightweight orthography & punctuation polish applied after On-Device Generative AI
     * output so both engines work together cleanly without overriding contextual rewrites.
     */
    fun polishOnDeviceAiOutput(
        aiText: String,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): String {
        val trimmed = aiText.trim()
        if (trimmed.isEmpty()) return trimmed
        val pack = activePack()
        val effectiveArabic = isPrimarilyArabic(trimmed, language)
        return trimmed.split('\n').joinToString("\n") { rawLine ->
            if (rawLine.isBlank()) return@joinToString ""
            val spaced = OfflineSmartSpellEngine.separateArabicLatinGlues(collapseSpaces(rawLine))
            if (effectiveArabic) {
                val fixed = correctArabicText(spaced, pack)
                normalizeArabicPunctuation(adaptArabicToDialect(fixed, dialect, pack))
            } else {
                normalizeEnglishPunctuation(correctEnglishText(spaced, pack))
            }
        }
    }

    /**
     * Generates between 2 and 6 distinct, meaningful correction & rewriting suggestions
     * tailored to [dialect] using the downloaded or built-in offline AI pack.
     */
    fun generateAlternatives(
        originalText: String,
        currentCorrection: String?,
        language: KeyboardLanguage,
        dialect: AiProofreadDialect
    ): List<AiProofreadAlternative> {
        val pack = activePack()
        val trimmed = originalText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val effectiveArabic = isPrimarilyArabic(trimmed, language)
        return if (effectiveArabic) {
            buildArabicAlternatives(trimmed, currentCorrection, dialect, pack)
        } else {
            buildEnglishAlternatives(trimmed, currentCorrection, pack)
        }
    }

    private fun buildArabicAlternatives(
        original: String,
        currentCorrection: String?,
        dialect: AiProofreadDialect,
        pack: PackData
    ): List<AiProofreadAlternative> {
        val spellingClean = normalizeArabicPunctuation(correctArabicText(original, pack))
        val dialectPrimary = normalizeArabicPunctuation(adaptArabicToDialect(spellingClean, dialect, pack))
        val coreSentence = stripTrailingPunctuation(dialectPrimary)
        val cleanOriginalCore = stripTrailingPunctuation(spellingClean)
        val isQuestion = isArabicQuestion(dialectPrimary)
        val endMark = if (isQuestion) "؟" else "."

        val candidates = mutableListOf<AiProofreadAlternative>()
        val seenNormalized = LinkedHashSet<String>()

        fun addCandidate(title: String, text: String) {
            val cleaned = collapseSpaces(text).trim()
            if (cleaned.isEmpty()) return
            val key = cleaned.replace(" ", "").lowercase(Locale.ROOT)
            if (seenNormalized.add(key)) {
                candidates.add(AiProofreadAlternative(title = title, text = cleaned))
            }
        }

        // 1. Primary dialect-adapted accurate correction
        addCandidate(
            title = "صياغة ${dialect.labelAr}",
            text = dialectPrimary
        )

        // 2. Pure spelling & grammar correction preserving original wording
        if (spellingClean != dialectPrimary) {
            addCandidate(
                title = "تصحيح إملائي دقيق",
                text = spellingClean
            )
        } else {
            val polishedPunct = ensureSentenceEnding(coreSentence, endMark)
            addCandidate(
                title = "تصحيح إملائي ومنسّق",
                text = polishedPunct
            )
        }

        // 3. Concise & direct phrasing (drops filler words or tightens phrasing)
        val conciseCore = removeArabicFillers(coreSentence, pack)
        if (conciseCore.isNotBlank() && conciseCore != coreSentence) {
            addCandidate(
                title = "صياغة مختصرة ومباشرة",
                text = ensureSentenceEnding(conciseCore, endMark)
            )
        } else {
            val tightened = buildConciseDialectVariant(coreSentence, dialect, endMark)
            addCandidate(
                title = "صياغة مختصرة ومباشرة",
                text = tightened
            )
        }

        // 4. Polite & respectful phrasing tailored to the selected dialect
        addCandidate(
            title = "أسلوب لبق (${dialect.shortLabelAr})",
            text = buildPoliteArabicVariant(coreSentence, dialect, isQuestion)
        )

        // 5. Warm / expressive phrasing tailored to the selected dialect
        addCandidate(
            title = "أسلوب ودي (${dialect.shortLabelAr})",
            text = buildWarmArabicVariant(coreSentence, dialect, isQuestion)
        )

        // 6. Clear structured / formal-balanced phrasing (using clean core)
        addCandidate(
            title = "صياغة واضحة ومتوازنة",
            text = buildStructuredArabicVariant(
                if (dialect == AiProofreadDialect.MSA) cleanOriginalCore else coreSentence,
                dialect,
                isQuestion
            )
        )

        // Ensure we never return more than 6 and prioritize distinctness against currentCorrection
        val trimmedCurrent = currentCorrection?.trim().orEmpty()
        val prioritized = if (trimmedCurrent.isNotEmpty() && candidates.size > 2) {
            val different = candidates.filterNot { it.text == trimmedCurrent }
            if (different.size >= 2) different.take(6) else candidates.take(6)
        } else {
            candidates.take(6)
        }
        return prioritized.take(6)
    }

    private fun buildEnglishAlternatives(
        original: String,
        currentCorrection: String?,
        pack: PackData
    ): List<AiProofreadAlternative> {
        val spellingClean = normalizeEnglishPunctuation(correctEnglishText(original, pack))
        val core = stripTrailingPunctuation(spellingClean)
        val isQuestion = isEnglishQuestion(spellingClean)
        val endMark = if (isQuestion) "?" else "."
        val loweredFirst = lowercaseLeadingWordIfSafe(core)

        val candidates = mutableListOf<AiProofreadAlternative>()
        val seen = LinkedHashSet<String>()

        fun addCandidate(title: String, text: String) {
            val cleaned = collapseSpaces(text).trim()
            if (cleaned.isEmpty()) return
            if (seen.add(cleaned.lowercase(Locale.US))) {
                candidates.add(AiProofreadAlternative(title = title, text = cleaned))
            }
        }

        addCandidate("Accurate Correction", ensureSentenceEnding(core, endMark))

        val concise = removeEnglishFillers(core, pack)
        if (concise.isNotBlank() && !concise.equals(core, ignoreCase = true)) {
            addCandidate("Concise & Direct", ensureSentenceEnding(capitalizeSentence(concise), endMark))
        } else {
            addCandidate("Clear & Direct", ensureSentenceEnding(core, if (isQuestion) "?" else "!"))
        }

        addCandidate(
            "Polite & Professional",
            if (isQuestion) "Could you please let me know: $loweredFirst?"
            else "Kindly note that $loweredFirst."
        )
        addCandidate(
            "Warm & Friendly",
            if (isQuestion) "Hey there, $loweredFirst?"
            else "Just wanted to share: $loweredFirst!"
        )
        addCandidate(
            "Formal Revision",
            if (isQuestion) "I would appreciate your clarification regarding whether $loweredFirst?"
            else "Please be advised that $loweredFirst."
        )
        addCandidate(
            "Natural Flow",
            if (isQuestion) "Quick question — $loweredFirst?"
            else "$core, thank you."
        )

        val trimmedCurrent = currentCorrection?.trim().orEmpty()
        val prioritized = if (trimmedCurrent.isNotEmpty() && candidates.size > 2) {
            val different = candidates.filterNot { it.text.equals(trimmedCurrent, ignoreCase = true) }
            if (different.size >= 2) different.take(6) else candidates.take(6)
        } else {
            candidates.take(6)
        }
        return prioritized.take(6)
    }

    private fun correctArabicText(input: String, pack: PackData): String {
        var text = collapseSpaces(OfflineSmartSpellEngine.separateArabicLatinGlues(input))
        // Multi-word Arabic typo phrases first
        val phraseFixes = listOf(
            "انشاءالله" to "إن شاء الله",
            "انشاء الله" to "إن شاء الله",
            "انشالله" to "إن شاء الله",
            "ان شاءالله" to "إن شاء الله",
            "ماشاءالله" to "ما شاء الله",
            "ماشاء الله" to "ما شاء الله",
            "السلام علكم" to "السلام عليكم",
            "السام عليكم" to "السلام عليكم",
            "السلم عليكم" to "السلام عليكم",
            "وعليكم السام" to "وعليكم السلام",
            "وعليكم السلم" to "وعليكم السلام",
            "ورحمه الله" to "ورحمة الله",
            "جزاك اللة" to "جزاك الله",
            "الحمداللة" to "الحمد لله",
            "الحمدللة" to "الحمد لله",
            "الحمد للة" to "الحمد لله",
            "الحمدلله" to "الحمد لله",
            "اهلا وسهلا" to "أهلاً وسهلاً",
            "لوسمحت" to "لو سمحت",
            "بلازحمه" to "بلا زحمة",
            "بلا زحمه" to "بلا زحمة",
            "يعطيك العافيه" to "يعطيك العافية",
            "الله يعطيك العافيه" to "الله يعطيك العافية",
            "بالنسبه" to "بالنسبة",
            "مع السلامه" to "مع السلامة",
            "صباح النور" to "صباح النور",
            "بأي وقت" to "في أي وقت",
            "باي وقت" to "في أي وقت",
            "في اي وقت" to "في أي وقت"
        )
        for ((bad, good) in phraseFixes) {
            text = replaceWholeArabicPhrase(text, bad, good)
        }

        val rawTokens = text.split(' ')
        val outTokens = ArrayList<String>(rawTokens.size + 4)
        var prevWord: String? = null

        for (rawToken in rawTokens) {
            val (lead, word, trail) = splitPunctuation(rawToken)
            if (word.isEmpty()) {
                outTokens.add(rawToken)
                continue
            }

            // Preserve intentional Latin words/acronyms (e.g. "Ai", "Mr", "WiFi")
            if (word.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }) {
                outTokens.add(rawToken)
                prevWord = word
                continue
            }

            // Collapse accidental 3+ repeated Arabic characters (e.g., شلوونك -> شلونك, مرحبااا -> مرحبا)
            val collapsed = collapseExcessiveRepeats(word)

            // 1. Direct typo map first
            val direct = pack.arabicTypos[word]
                ?: pack.arabicTypos[collapsed]
                ?: resolvePrefixedArabicTypo(collapsed, pack.arabicTypos)
            if (direct != null) {
                outTokens.add(lead + direct + trail)
                prevWord = direct.substringAfterLast(' ')
                continue
            }

            // 2. Glued / run-on word splitting (e.g., "لاصحح" -> ["لا", "يصحح"], "لاتضهر" -> ["لا", "تظهر"])
            val splitParts = OfflineSmartSpellEngine.trySplitGluedArabicToken(collapsed, pack.arabicTypos)
            if (splitParts != null && splitParts.size >= 2) {
                val fixedParts = splitParts.mapIndexed { idx, part ->
                    val pPrev = if (idx == 0) prevWord else splitParts[idx - 1]
                    val fixedPart = pack.arabicTypos[part]
                        ?: resolvePrefixedArabicTypo(part, pack.arabicTypos)
                        ?: OfflineSmartSpellEngine.smartCorrectArabicWord(part, pPrev, pack.arabicTypos)
                        ?: part
                    fixedPart
                }
                val joined = fixedParts.joinToString(" ")
                outTokens.add(lead + joined + trail)
                prevWord = fixedParts.last()
                continue
            }

            // 3. Smart keyboard-proximity + phonetic Damerau-Levenshtein + 50K lexicon + user vocab
            val smartFix = OfflineSmartSpellEngine.smartCorrectArabicWord(
                word = collapsed,
                previousWord = prevWord,
                directTypos = pack.arabicTypos
            )
                ?: fuzzyCorrectArabicWord(collapsed, pack.arabicTypos)
                ?: collapsed

            outTokens.add(lead + smartFix + trail)
            prevWord = smartFix
        }
        return collapseSpaces(outTokens.joinToString(" "))
    }

    private fun fuzzyCorrectArabicWord(word: String, typos: Map<String, String>): String? {
        if (word.length < 4 || word.any { it !in '\u0600'..'\u06FF' }) return null
        val norm = normalizeArabicLookup(word)
        if (ExtraLexiconStore.arabicValidNormalized.contains(norm)) return null
        if (typos.values.any { normalizeArabicLookup(it) == norm }) {
            return typos.values.first { normalizeArabicLookup(it) == norm }
        }
        // Check 1-character typo against high-frequency known Arabic targets
        var best: String? = null
        var bestDist = 2
        for (candidate in typos.values) {
            if (candidate.contains(' ')) continue
            if (kotlin.math.abs(candidate.length - word.length) > 1) continue
            val d = editDistanceAtMostOne(norm, normalizeArabicLookup(candidate))
            if (d < bestDist) {
                bestDist = d
                best = candidate
                if (d == 0) break
            }
        }
        return best
    }

    private fun editDistanceAtMostOne(a: String, b: String): Int {
        if (a == b) return 0
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1) return 2
        var i = 0
        var j = 0
        var diffs = 0
        while (i < la && j < lb) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                diffs++
                if (diffs > 1) return 2
                when {
                    la > lb -> i++
                    lb > la -> j++
                    else -> {
                        // Also allow adjacent character transposition (e.g. "السالم" -> "السلام")
                        if (i + 1 < la && j + 1 < lb && a[i] == b[j + 1] && a[i + 1] == b[j]) {
                            i += 2
                            j += 2
                        } else {
                            i++
                            j++
                        }
                    }
                }
            }
        }
        if (i < la || j < lb) diffs++
        return diffs
    }

    private fun resolvePrefixedArabicTypo(word: String, typos: Map<String, String>): String? {
        if (word.length < 4) return null
        val prefixes = listOf("وال", "بال", "فال", "كال", "لل", "ال", "و", "ب", "ف", "ل")
        for (prefix in prefixes) {
            if (word.startsWith(prefix) && word.length - prefix.length >= 3) {
                val stem = word.removePrefix(prefix)
                val fixed = typos[stem]
                if (fixed != null && !fixed.contains(' ')) {
                    return prefix + fixed
                }
            }
        }
        return null
    }

    private fun adaptArabicToDialect(
        text: String,
        dialect: AiProofreadDialect,
        pack: PackData
    ): String {
        var result = text
        val phrases = pack.dialectPhrases[dialect].orEmpty()
        for ((src, dst) in phrases) {
            result = replaceWholeArabicPhrase(result, src, dst)
        }
        val words = pack.dialectWords[dialect].orEmpty()
        if (words.isEmpty()) return result

        val tokens = result.split(' ')
        val adapted = tokens.map { rawToken ->
            val (lead, word, trail) = splitPunctuation(rawToken)
            if (word.isEmpty()) return@map rawToken
            val replacement = words[word] ?: words[normalizeArabicLookup(word)] ?: word
            lead + replacement + trail
        }
        return collapseSpaces(adapted.joinToString(" "))
    }

    private fun correctEnglishText(input: String, pack: PackData): String {
        val tokens = collapseSpaces(input).split(' ')
        val outTokens = ArrayList<String>(tokens.size + 4)
        var prevWord: String? = null

        tokens.forEachIndexed { index, rawToken ->
            val (lead, word, trail) = splitPunctuation(rawToken)
            if (word.isEmpty()) {
                outTokens.add(rawToken)
                return@forEachIndexed
            }
            val lower = word.lowercase(Locale.US)
            val collapsed = collapseExcessiveRepeats(lower)

            val direct = pack.englishTypos[lower] ?: pack.englishTypos[collapsed]
            if (direct != null) {
                val cased = applyEnglishCasing(direct, word, isSentenceStart = index == 0)
                outTokens.add(lead + cased + trail)
                prevWord = direct.substringAfterLast(' ')
                return@forEachIndexed
            }

            // Glued English words (e.g., "howareyou" -> "how are you")
            val splitParts = OfflineSmartSpellEngine.trySplitGluedEnglishToken(collapsed)
            if (splitParts != null && splitParts.size >= 2) {
                val joined = splitParts.mapIndexed { partIdx, part ->
                    val fixed = pack.englishTypos[part] ?: part
                    applyEnglishCasing(fixed, part, isSentenceStart = index == 0 && partIdx == 0)
                }.joinToString(" ")
                outTokens.add(lead + joined + trail)
                prevWord = splitParts.last()
                return@forEachIndexed
            }

            val fixedLower = OfflineSmartSpellEngine.smartCorrectEnglishWord(collapsed, prevWord)
                ?: fuzzyCorrectEnglishWord(collapsed, pack.englishTypos)
                ?: lower

            val cased = applyEnglishCasing(fixedLower, word, isSentenceStart = index == 0)
            outTokens.add(lead + cased + trail)
            prevWord = fixedLower
        }
        return collapseSpaces(outTokens.joinToString(" "))
    }

    private fun applyEnglishCasing(fixedLower: String, originalWord: String, isSentenceStart: Boolean): String {
        return when {
            fixedLower == "i" -> "I"
            fixedLower.startsWith("i'") -> "I" + fixedLower.substring(1)
            isSentenceStart -> fixedLower.replaceFirstChar { it.titlecase(Locale.US) }
            originalWord.length > 1 && originalWord.all { it.isUpperCase() } -> fixedLower.uppercase(Locale.US)
            originalWord.first().isUpperCase() -> fixedLower.replaceFirstChar { it.titlecase(Locale.US) }
            else -> fixedLower
        }
    }

    private fun fuzzyCorrectEnglishWord(word: String, typos: Map<String, String>): String? {
        if (word.length < 4 || word.any { it !in 'a'..'z' }) return null
        if (typos.values.any { it.equals(word, ignoreCase = true) }) return null
        for (candidate in typos.values) {
            if (candidate.contains(' ') || candidate.contains('\'')) continue
            val lowerCand = candidate.lowercase(Locale.US)
            if (editDistanceAtMostOne(word, lowerCand) == 1) {
                return lowerCand
            }
        }
        return null
    }

    private fun buildConciseDialectVariant(core: String, dialect: AiProofreadDialect, endMark: String): String {
        val base = stripGreetingPrefix(core)
        val chosen = if (base.length >= 4 && base != core) base else core
        return when (dialect) {
            AiProofreadDialect.MSA -> ensureSentenceEnding("باختصار: $chosen", endMark)
            AiProofreadDialect.IRAQI -> ensureSentenceEnding("على السريع، $chosen", endMark)
            AiProofreadDialect.EGYPTIAN -> ensureSentenceEnding("بالمختصر، $chosen", endMark)
            AiProofreadDialect.GULF -> ensureSentenceEnding("باختصار، $chosen", endMark)
            AiProofreadDialect.SYRIAN -> ensureSentenceEnding("ع السريع، $chosen", endMark)
        }
    }

    private fun buildPoliteArabicVariant(core: String, dialect: AiProofreadDialect, isQuestion: Boolean): String {
        val endMark = if (isQuestion) "؟" else "."
        val alreadyPolite = core.startsWith("من فضلك") || core.startsWith("لطفاً") ||
            core.startsWith("بلا زحمة") || core.startsWith("لو سمحت") || core.startsWith("لا هنت")
        return when (dialect) {
            AiProofreadDialect.MSA -> if (alreadyPolite) {
                "$core، ولكم جزيل الشكر."
            } else {
                "لطفاً، $core$endMark"
            }
            AiProofreadDialect.IRAQI -> if (alreadyPolite) {
                "$core، وممنون منك هوايه."
            } else {
                "بلا زحمة، $core$endMark"
            }
            AiProofreadDialect.EGYPTIAN -> if (alreadyPolite) {
                "$core، ومتشكر جداً ليك."
            } else {
                "لو سمحت، $core$endMark"
            }
            AiProofreadDialect.GULF -> if (alreadyPolite) {
                "$core، ويعطيك العافية."
            } else {
                "لا هنت، $core$endMark"
            }
            AiProofreadDialect.SYRIAN -> if (alreadyPolite) {
                "$core، ويسلمو إيديك كتير."
            } else {
                "لو سمحت، $core$endMark"
            }
        }
    }

    private fun buildWarmArabicVariant(core: String, dialect: AiProofreadDialect, isQuestion: Boolean): String {
        val endMark = if (isQuestion) "؟" else "."
        val hasGreeting = core.startsWith("السلام") || core.startsWith("مرحبا") ||
            core.startsWith("مرحباً") || core.startsWith("أهلاً") || core.startsWith("هلا") ||
            core.startsWith("صباح") || core.startsWith("مساء")
        return when (dialect) {
            AiProofreadDialect.MSA -> if (hasGreeting) {
                "$core، أتمنى لك يوماً طيباً."
            } else {
                "تحية طيبة، $core$endMark"
            }
            AiProofreadDialect.IRAQI -> if (hasGreeting) {
                "$core، عاشت إيدك يا غالي."
            } else {
                "هلا وغلا، $core$endMark"
            }
            AiProofreadDialect.EGYPTIAN -> if (hasGreeting) {
                "$core، تسلم إيدك يا غالي."
            } else {
                "أهلاً بيك، $core$endMark"
            }
            AiProofreadDialect.GULF -> if (hasGreeting) {
                "$core، تسلم وما قصرت."
            } else {
                "حياك الله، $core$endMark"
            }
            AiProofreadDialect.SYRIAN -> if (hasGreeting) {
                "$core، تكرم عينك يا غالي."
            } else {
                "يا أهلاً وسهلاً، $core$endMark"
            }
        }
    }

    private fun buildStructuredArabicVariant(core: String, dialect: AiProofreadDialect, isQuestion: Boolean): String {
        val endMark = if (isQuestion) "؟" else "."
        return when (dialect) {
            AiProofreadDialect.MSA -> if (isQuestion) {
                "أود الاستفسار: $core؟"
            } else {
                "أود إبلاغكم بأن $core."
            }
            AiProofreadDialect.IRAQI -> if (isQuestion) {
                "حبيت أسألك، $core؟"
            } else {
                "$core، وشكراً جزيلاً."
            }
            AiProofreadDialect.EGYPTIAN -> if (isQuestion) {
                "كنت حابب أسأل، $core؟"
            } else {
                "$core، وشكراً لحضرتك."
            }
            AiProofreadDialect.GULF -> if (isQuestion) {
                "بغيت أسألك، $core؟"
            } else {
                "$core، وبيض الله وجهك$endMark"
            }
            AiProofreadDialect.SYRIAN -> if (isQuestion) {
                "حبيت أسألك، $core؟"
            } else {
                "$core، ويعطيك ألف عافية$endMark"
            }
        }
    }

    private fun removeArabicFillers(text: String, pack: PackData): String {
        val kept = text.split(' ').filterNot { raw ->
            val (_, word, _) = splitPunctuation(raw)
            word in pack.arabicFillers
        }
        return collapseSpaces(kept.joinToString(" "))
    }

    private fun removeEnglishFillers(text: String, pack: PackData): String {
        val kept = text.split(' ').filterNot { raw ->
            val (_, word, _) = splitPunctuation(raw)
            word.lowercase(Locale.US) in pack.englishFillers
        }
        return collapseSpaces(kept.joinToString(" "))
    }

    private fun stripGreetingPrefix(text: String): String {
        val prefixes = listOf(
            "السلام عليكم، ", "السلام عليكم ", "مرحباً، ", "مرحباً ", "أهلاً، ", "أهلاً ",
            "هلا وغلا، ", "هلا، ", "هلا ", "صباح الخير، ", "صباح الخير ", "مساء الخير، ", "مساء الخير "
        )
        for (p in prefixes) {
            if (text.startsWith(p) && text.length > p.length + 3) {
                return text.removePrefix(p).trim()
            }
        }
        return text
    }

    private fun normalizeArabicPunctuation(text: String): String {
        var s = collapseSpaces(text)
        s = s.replace(" ,", "،").replace(",", "،")
            .replace(" ?", "؟").replace("?", "؟")
            .replace(" ،", "،")
            .replace(" ؟", "؟")
            .replace(" .", ".")
            .replace(" !", "!")
            .replace("،", "، ")
        return collapseSpaces(s)
    }

    private fun normalizeEnglishPunctuation(text: String): String {
        var s = collapseSpaces(text)
        s = s.replace(" ,", ",").replace(" .", ".").replace(" ?", "?").replace(" !", "!")
        return capitalizeSentence(s)
    }

    private fun capitalizeSentence(text: String): String {
        val t = text.trim()
        if (t.isEmpty()) return t
        return t.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    }

    private fun lowercaseLeadingWordIfSafe(text: String): String {
        if (text.isEmpty()) return text
        val firstWord = text.substringBefore(' ')
        return if (firstWord == "I" || firstWord.startsWith("I'")) {
            text
        } else {
            text.replaceFirstChar { it.lowercase(Locale.US) }
        }
    }

    private fun ensureSentenceEnding(core: String, endMark: String): String {
        val t = core.trim()
        if (t.isEmpty()) return t
        val last = t.last()
        return if (last == '.' || last == '؟' || last == '?' || last == '!') t else t + endMark
    }

    private fun stripTrailingPunctuation(text: String): String {
        return text.trim().trimEnd('.', '؟', '?', '!', '،', ',')
    }

    private fun isArabicQuestion(text: String): Boolean {
        val t = text.trim()
        if (t.endsWith("؟") || t.endsWith("?")) return true
        val starters = listOf(
            "هل ", "كيف ", "متى ", "أين ", "اين ", "لماذا ", "ماذا ", "من ", "كم ",
            "شلون", "شكو", "شنو ", "ليش ", "وين ", "إزيك", "ازيك", "إيه ", "ايه ",
            "فين ", "ليه ", "شحالك", "شخبارك", "وش "
        )
        return starters.any { t.startsWith(it) }
    }

    private fun isEnglishQuestion(text: String): Boolean {
        val lower = text.trim().lowercase(Locale.US)
        if (lower.endsWith("?")) return true
        val starters = listOf("what ", "why ", "how ", "when ", "where ", "who ", "can ", "could ", "would ", "will ", "do ", "does ", "did ", "is ", "are ")
        return starters.any { lower.startsWith(it) }
    }

    private fun isPrimarilyArabic(text: String, language: KeyboardLanguage): Boolean {
        var ar = 0
        var en = 0
        for (c in text) {
            if (c in '\u0600'..'\u06FF') ar++
            else if (c in 'A'..'Z' || c in 'a'..'z') en++
        }
        return when {
            ar > 0 && ar >= en -> true
            en > 0 && en > ar -> false
            else -> language == KeyboardLanguage.ARABIC
        }
    }

    private fun collapseSpaces(text: String): String =
        text.trim().replace(Regex("[ \\t\\u00A0]+"), " ")

    private fun collapseExcessiveRepeats(word: String): String {
        if (word.length < 3) return word
        val sb = StringBuilder(word.length)
        var repeatCount = 1
        var prev = '\u0000'
        for (c in word) {
            if (c == prev) {
                repeatCount++
                if (repeatCount <= 2) sb.append(c)
            } else {
                repeatCount = 1
                sb.append(c)
                prev = c
            }
        }
        val pass1 = sb.toString()
        // If 2-char repeat is still a known typo (e.g., شلوونك -> شلونك), also check single-collapse
        if (pass1 != word) {
            val singleSb = StringBuilder(word.length)
            var last = '\u0000'
            for (c in word) {
                if (c != last) {
                    singleSb.append(c)
                    last = c
                }
            }
            val single = singleSb.toString()
            if (ExtraLexiconStore.arabicValidNormalized.contains(normalizeArabicLookup(single))) {
                return single
            }
        }
        return pass1
    }

    private fun splitPunctuation(token: String): Triple<String, String, String> {
        var start = 0
        var end = token.length
        while (start < end && isPunct(token[start])) start++
        while (end > start && isPunct(token[end - 1])) end--
        return Triple(
            token.substring(0, start),
            token.substring(start, end),
            token.substring(end)
        )
    }

    private fun isPunct(c: Char): Boolean =
        c in ".,،؛;:!?؟()[]{}\"'«»-"

    private fun replaceWholeArabicPhrase(text: String, target: String, replacement: String): String {
        if (!text.contains(target)) return text
        val escaped = Regex.escape(target)
        val regex = Regex("(?<=^|[\\s،,.!?؟])$escaped(?=$|[\\s،,.!?؟])")
        return regex.replace(text, Regex.escapeReplacement(replacement))
    }

    private fun normalizeArabicLookup(word: String): String {
        return word
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
    }

    private fun defaultArabicTypos(): Map<String, String> = linkedMapOf(
        "علكم" to "عليكم",
        "حاكم" to "حالكم",
        "نضام" to "نظام",
        "النضام" to "النظام",
        "تضهر" to "تظهر",
        "يضهر" to "يظهر",
        "اضهر" to "أظهر",
        "اضهار" to "إظهار",
        "حافض" to "حافظ",
        "حافضة" to "حافظة",
        "حافضه" to "حافظة",
        "الحافضة" to "الحافظة",
        "الحافضه" to "الحافظة",
        "منضمه" to "منظمة",
        "منضمة" to "منظمة",
        "ملاحضه" to "ملاحظة",
        "ملاحضة" to "ملاحظة",
        "لحضه" to "لحظة",
        "لحضة" to "لحظة",
        "اضن" to "أظن",
        "نضر" to "نظر",
        "ضروف" to "ظروف",
        "الضروف" to "الظروف",
        "مضلم" to "مظلم",
        "ملث" to "مثل",
        "لاصحح" to "لا يصحح",
        "لاتضهر" to "لا تظهر",
        "لاتظهر" to "لا تظهر",
        "لايعمل" to "لا يعمل",
        "لايمكن" to "لا يمكن",
        "لايوجد" to "لا يوجد",
        "لااعرف" to "لا أعرف",
        "لااريد" to "لا أريد",
        "انتضار" to "انتظار",
        "لاكن" to "لكن",
        "لاكنني" to "لكنني",
        "سوال" to "سؤال",
        "مسؤل" to "مسؤول",
        "مسوول" to "مسؤول",
        "مسولية" to "مسؤولية",
        "مسؤلية" to "مسؤولية",
        "اللة" to "الله",
        "هاذا" to "هذا",
        "هاذه" to "هذه",
        "هاؤلاء" to "هؤلاء",
        "ذالك" to "ذلك",
        "كذالك" to "كذلك",
        "الرحمان" to "الرحمن",
        "شلوونك" to "شلونك",
        "شلوننك" to "شلونك",
        "تديق" to "تدقيق",
        "مرحبا" to "مرحباً",
        "اهلا" to "أهلاً",
        "شكرا" to "شكراً",
        "عفوا" to "عفواً",
        "ايضا" to "أيضاً",
        "جدا" to "جداً",
        "طبعا" to "طبعاً",
        "فعلا" to "فعلاً",
        "دائما" to "دائماً",
        "ابدا" to "أبداً",
        "كثيرا" to "كثيراً",
        "قليلا" to "قليلاً",
        "سريعا" to "سريعاً",
        "اخيرا" to "أخيراً",
        "مسبقا" to "مسبقاً",
        "حاليا" to "حالياً",
        "تقريبا" to "تقريباً",
        "فعليا" to "فعلياً",
        "الى" to "إلى",
        "الي" to "إلى",
        "فى" to "في",
        "حتي" to "حتى",
        "متي" to "متى",
        "لدي" to "لدى",
        "اذهب" to "أذهب",
        "اذا" to "إذا",
        "الا" to "إلا",
        "ان" to "إن",
        "انه" to "إنه",
        "انها" to "إنها",
        "انهم" to "إنهم",
        "انك" to "إنك",
        "انني" to "إنني",
        "اسف" to "آسف",
        "اعتذر" to "أعتذر",
        "اتمنى" to "أتمنى",
        "اريد" to "أريد",
        "احب" to "أحب",
        "اعرف" to "أعرف",
        "افهم" to "أفهم",
        "استطيع" to "أستطيع",
        "احتاج" to "أحتاج",
        "اكتب" to "أكتب",
        "ارسل" to "أرسل",
        "ارسلت" to "أرسلت",
        "اخبرني" to "أخبرني",
        "اعطني" to "أعطني",
        "اخي" to "أخي",
        "اختي" to "أختي",
        "امي" to "أمي",
        "ابي" to "أبي",
        "اهلي" to "أهلي",
        "اصدقائي" to "أصدقائي",
        "اليك" to "إليك",
        "اليكم" to "إليكم",
        "اول" to "أول",
        "اولا" to "أولاً",
        "اخر" to "آخر",
        "او" to "أو",
        "اما" to "أما",
        "انت" to "أنت",
        "انتي" to "أنتِ",
        "انتم" to "أنتم",
        "اين" to "أين",
        "اكيد" to "أكيد",
        "الان" to "الآن",
        "امس" to "أمس",
        "غدا" to "غداً",
        "احسن" to "أحسن",
        "افضل" to "أفضل",
        "اكثر" to "أكثر",
        "اكبر" to "أكبر",
        "اصغر" to "أصغر",
        "اجمل" to "أجمل",
        "اسرع" to "أسرع",
        "اسهل" to "أسهل",
        "اهم" to "أهم",
        "ايام" to "أيام",
        "اسبوع" to "أسبوع",
        "اشهر" to "أشهر",
        "الاربعاء" to "الأربعاء",
        "الاحد" to "الأحد",
        "الاثنين" to "الإثنين",
        "انترنت" to "إنترنت",
        "اميل" to "إيميل",
        "ايميل" to "إيميل",
        "ادارة" to "إدارة",
        "اجتماع" to "اجتماع",
        "اتصال" to "اتصال",
        "الاخبار" to "الأخبار",
        "الامور" to "الأمور",
        "الاوقات" to "الأوقات",
        "الاصدقاء" to "الأصدقاء",
        "ممتازة" to "ممتازة",
        "رائعه" to "رائعة",
        "جميله" to "جميلة",
        "كبيره" to "كبيرة",
        "صغيره" to "صغيرة",
        "جديده" to "جديدة",
        "قديمه" to "قديمة",
        "سريعه" to "سريعة",
        "بسيطه" to "بسيطة",
        "مهمه" to "مهمة",
        "رساله" to "رسالة",
        "مشكله" to "مشكلة",
        "فكره" to "فكرة",
        "صوره" to "صورة",
        "فرصه" to "فرصة",
        "معلومه" to "معلومة",
        "دقيقه" to "دقيقة",
        "ساعه" to "ساعة",
        "ليله" to "ليلة",
        "عافيه" to "عافية",
        "رحمه" to "رحمة",
        "بركه" to "بركة",
        "نعمه" to "نعمة",
        "خدمه" to "خدمة",
        "تجربه" to "تجربة",
        "نتيجه" to "نتيجة",
        "طريقه" to "طريقة",
        "جمله" to "جملة",
        "كلمه" to "كلمة",
        "صفحه" to "صفحة",
        "قائمه" to "قائمة",
        "شاشه" to "شاشة",
        "لوحه" to "لوحة"
    )

    private fun defaultEnglishTypos(): Map<String, String> = linkedMapOf(
        "teh" to "the",
        "helo" to "hello",
        "wprld" to "world",
        "dont" to "don't",
        "cant" to "can't",
        "wont" to "won't",
        "im" to "I'm",
        "ive" to "I've",
        "ill" to "I'll",
        "youre" to "you're",
        "theyre" to "they're",
        "hes" to "he's",
        "shes" to "she's",
        "didnt" to "didn't",
        "doesnt" to "doesn't",
        "isnt" to "isn't",
        "arent" to "aren't",
        "wasnt" to "wasn't",
        "werent" to "weren't",
        "havent" to "haven't",
        "hasnt" to "hasn't",
        "hadnt" to "hadn't",
        "wouldnt" to "wouldn't",
        "couldnt" to "couldn't",
        "shouldnt" to "shouldn't",
        "recieve" to "receive",
        "beleive" to "believe",
        "becuase" to "because",
        "definately" to "definitely",
        "seperate" to "separate",
        "occured" to "occurred",
        "untill" to "until",
        "tommorow" to "tomorrow",
        "freind" to "friend",
        "thier" to "their",
        "goverment" to "government",
        "adress" to "address",
        "alot" to "a lot",
        "thankyou" to "thank you",
        "pleas" to "please",
        "bussiness" to "business",
        "diferent" to "different",
        "importent" to "important",
        "langauge" to "language",
        "mesage" to "message",
        "minuts" to "minutes",
        "neccessary" to "necessary",
        "peopel" to "people",
        "probly" to "probably",
        "realy" to "really",
        "sentance" to "sentence",
        "speach" to "speech",
        "sucess" to "success",
        "togehter" to "together",
        "truely" to "truly",
        "usefull" to "useful",
        "wich" to "which",
        "writting" to "writing",
        "gud" to "good",
        "thx" to "thanks",
        "pls" to "please",
        "plz" to "please",
        "u" to "you",
        "ur" to "your",
        "r" to "are",
        "msg" to "message",
        "tmrw" to "tomorrow"
    )

    private fun defaultDialectPhrases(dialect: AiProofreadDialect): List<Pair<String, String>> = when (dialect) {
        AiProofreadDialect.MSA -> listOf(
            "شكو ماكو" to "ما الجديد",
            "عامل إيه" to "كيف حالك",
            "عامل ايه" to "كيف حالك",
            "إيه الأخبار" to "ما الأخبار",
            "ايه الاخبار" to "ما الأخبار",
            "بلا زحمة" to "من فضلك",
            "لو سمحت" to "من فضلك",
            "لا هنت" to "من فضلك",
            "عاشت إيدك" to "أحسنت صنعاً",
            "عاشت ايدك" to "أحسنت صنعاً",
            "يعطيك العافية" to "بارك الله في جهودك",
            "ما فيه" to "لا يوجد",
            "ما في" to "لا يوجد",
            "على السريع" to "بسرعة"
        )
        AiProofreadDialect.IRAQI -> listOf(
            "كيف حالك" to "شلونك",
            "كيف حالكم" to "شلونكم",
            "ما الأخبار" to "شكو ماكو",
            "ما الجديد" to "شكو ماكو",
            "إيه الأخبار" to "شكو ماكو",
            "عامل إيه" to "شلونك",
            "عامل ايه" to "شلونك",
            "لا يوجد" to "ماكو",
            "ما فيه" to "ماكو",
            "من فضلك" to "بلا زحمة",
            "لو سمحت" to "بلا زحمة",
            "لا هنت" to "بلا زحمة",
            "شكراً جزيلاً" to "مشكور هوايه",
            "متشكر جداً" to "مشكور هوايه",
            "أحسنت صنعاً" to "عاشت إيدك"
        )
        AiProofreadDialect.EGYPTIAN -> listOf(
            "كيف حالك" to "إزيك",
            "كيف حالكم" to "إزيكم",
            "ما الأخبار" to "إيه الأخبار",
            "ما الجديد" to "إيه الجديد",
            "شكو ماكو" to "إيه الأخبار",
            "لا يوجد" to "مفيش",
            "ما فيه" to "مفيش",
            "من فضلك" to "لو سمحت",
            "بلا زحمة" to "لو سمحت",
            "لا هنت" to "لو سمحت",
            "شكراً جزيلاً" to "متشكر جداً",
            "عاشت إيدك" to "تسلم إيدك",
            "يعطيك العافية" to "ربنا يعافيك"
        )
        AiProofreadDialect.GULF -> listOf(
            "كيف حالك" to "شحالك",
            "كيف حالكم" to "شحالكم",
            "ما الأخبار" to "شخبارك",
            "ما الجديد" to "شخبارك",
            "شكو ماكو" to "شخبارك",
            "عامل إيه" to "شحالك",
            "عامل ايه" to "شحالك",
            "إيه الأخبار" to "شخبارك",
            "لا يوجد" to "ما فيه",
            "من فضلك" to "لا هنت",
            "بلا زحمة" to "لا هنت",
            "لو سمحت" to "لا هنت",
            "شكراً جزيلاً" to "يعطيك العافية",
            "متشكر جداً" to "يعطيك العافية"
        )
        AiProofreadDialect.SYRIAN -> listOf(
            "كيف حالك" to "كيفك",
            "كيف حالكم" to "كيفكن",
            "ما الأخبار" to "شو الأخبار",
            "ما الجديد" to "شو في ما في",
            "شكو ماكو" to "شو في ما في",
            "عامل إيه" to "كيفك",
            "عامل ايه" to "كيفك",
            "لا يوجد" to "ما في",
            "ماكو" to "ما في",
            "مفيش" to "ما في",
            "من فضلك" to "لو سمحت",
            "بلا زحمة" to "لو سمحت",
            "لا هنت" to "لو سمحت",
            "شكراً جزيلاً" to "يسلمو كتير",
            "عاشت إيدك" to "يسلمو إيديك"
        )
    }

    private fun defaultDialectWords(dialect: AiProofreadDialect): Map<String, String> = when (dialect) {
        AiProofreadDialect.MSA -> linkedMapOf(
            "شلونك" to "كيف حالك",
            "شلونكم" to "كيف حالكم",
            "إزيك" to "كيف حالك",
            "ازيك" to "كيف حالك",
            "إزيكم" to "كيف حالكم",
            "شحالك" to "كيف حالك",
            "شحالكم" to "كيف حالكم",
            "شخبارك" to "ما أخبارك",
            "هسه" to "الآن",
            "دلوقتي" to "الآن",
            "الحين" to "الآن",
            "ماكو" to "لا يوجد",
            "مفيش" to "لا يوجد",
            "اكو" to "يوجد",
            "كلش" to "جداً",
            "وايد" to "كثيراً",
            "أوي" to "جداً",
            "اوي" to "جداً",
            "هواي" to "كثير",
            "هوايه" to "كثيراً",
            "كتير" to "كثير",
            "شنو" to "ماذا",
            "وش" to "ماذا",
            "إيه" to "ماذا",
            "ليش" to "لماذا",
            "ليه" to "لماذا",
            "وين" to "أين",
            "فين" to "أين",
            "زين" to "جيد",
            "كويس" to "جيد",
            "خوش" to "ممتاز",
            "باچر" to "غداً",
            "باجر" to "غداً",
            "بكرة" to "غداً",
            "بكره" to "غداً",
            "البارحة" to "أمس",
            "البارح" to "أمس",
            "إمبارح" to "أمس",
            "امبارح" to "أمس",
            "مو" to "ليس",
            "مش" to "ليس",
            "مب" to "ليس",
            "عايز" to "أريد",
            "ابغى" to "أريد",
            "أبغى" to "أريد",
            "ابي" to "أريد",
            "مشكور" to "شكراً",
            "متشكر" to "شكراً",
            "إنزين" to "حسناً",
            "انزين" to "حسناً",
            "ماشي" to "حسناً",
            "علشان" to "من أجل",
            "عشان" to "من أجل",
            "بجد" to "حقاً",
            "صج" to "حقاً",
            "بس" to "فقط",
            "كده" to "هكذا",
            "يلا" to "هيا",
            "أيوه" to "نعم",
            "ايوه" to "نعم"
        )
        AiProofreadDialect.IRAQI -> linkedMapOf(
            "إزيك" to "شلونك",
            "ازيك" to "شلونك",
            "إزيكم" to "شلونكم",
            "شحالك" to "شلونك",
            "شحالكم" to "شلونكم",
            "شخبارك" to "شكو ماكو",
            "الآن" to "هسه",
            "دلوقتي" to "هسه",
            "الحين" to "هسه",
            "مفيش" to "ماكو",
            "يوجد" to "اكو",
            "جداً" to "كلش",
            "كثيراً" to "هوايه",
            "وايد" to "كلش",
            "أوي" to "كلش",
            "اوي" to "كلش",
            "كتير" to "هوايه",
            "ماذا" to "شنو",
            "وش" to "شنو",
            "إيه" to "شنو",
            "لماذا" to "ليش",
            "ليه" to "ليش",
            "أين" to "وين",
            "فين" to "وين",
            "جيد" to "زين",
            "كويس" to "زين",
            "ممتاز" to "خوش",
            "غداً" to "باچر",
            "باجر" to "باچر",
            "بكرة" to "باچر",
            "بكره" to "باچر",
            "أمس" to "البارحة",
            "إمبارح" to "البارحة",
            "امبارح" to "البارحة",
            "البارح" to "البارحة",
            "ليس" to "مو",
            "مش" to "مو",
            "مب" to "مو",
            "عايز" to "أريد",
            "أبغى" to "أريد",
            "ابغى" to "أريد",
            "شكراً" to "مشكور",
            "متشكر" to "مشكور",
            "حسناً" to "تمام",
            "إنزين" to "تمام",
            "فقط" to "بس",
            "هيا" to "يلا",
            "نعم" to "أي",
            "أيوه" to "أي"
        )
        AiProofreadDialect.EGYPTIAN -> linkedMapOf(
            "شلونك" to "إزيك",
            "شلونكم" to "إزيكم",
            "شحالك" to "إزيك",
            "شحالكم" to "إزيكم",
            "شخبارك" to "إيه الأخبار",
            "الآن" to "دلوقتي",
            "هسه" to "دلوقتي",
            "الحين" to "دلوقتي",
            "ماكو" to "مفيش",
            "اكو" to "فيه",
            "يوجد" to "فيه",
            "جداً" to "أوي",
            "كلش" to "أوي",
            "وايد" to "أوي",
            "كثيراً" to "كتير",
            "هواي" to "كتير",
            "هوايه" to "كتير",
            "ماذا" to "إيه",
            "شنو" to "إيه",
            "وش" to "إيه",
            "لماذا" to "ليه",
            "ليش" to "ليه",
            "أين" to "فين",
            "وين" to "فين",
            "جيد" to "كويس",
            "زين" to "كويس",
            "خوش" to "جميل أوي",
            "غداً" to "بكرة",
            "باچر" to "بكرة",
            "باجر" to "بكرة",
            "أمس" to "إمبارح",
            "البارحة" to "إمبارح",
            "البارح" to "إمبارح",
            "ليس" to "مش",
            "مو" to "مش",
            "مب" to "مش",
            "أريد" to "عايز",
            "أبغى" to "عايز",
            "ابغى" to "عايز",
            "شكراً" to "متشكر",
            "مشكور" to "متشكر",
            "حسناً" to "ماشي",
            "إنزين" to "ماشي",
            "هكذا" to "كده",
            "حقاً" to "بجد",
            "صج" to "بجد",
            "فقط" to "بس",
            "نعم" to "أيوه"
        )
        AiProofreadDialect.GULF -> linkedMapOf(
            "شلونك" to "شحالك",
            "شلونكم" to "شحالكم",
            "إزيك" to "شحالك",
            "ازيك" to "شحالك",
            "إزيكم" to "شحالكم",
            "الآن" to "الحين",
            "هسه" to "الحين",
            "دلوقتي" to "الحين",
            "ماكو" to "ما فيه",
            "مفيش" to "ما فيه",
            "جداً" to "وايد",
            "كثيراً" to "وايد",
            "كلش" to "وايد",
            "أوي" to "وايد",
            "اوي" to "وايد",
            "هواي" to "وايد",
            "هوايه" to "وايد",
            "كتير" to "وايد",
            "ماذا" to "وش",
            "شنو" to "وش",
            "إيه" to "وش",
            "لماذا" to "ليش",
            "ليه" to "ليش",
            "أين" to "وين",
            "فين" to "وين",
            "جيد" to "زين",
            "كويس" to "زين",
            "ممتاز" to "كفو",
            "غداً" to "باجر",
            "باچر" to "باجر",
            "بكرة" to "باجر",
            "بكره" to "باجر",
            "أمس" to "البارح",
            "البارحة" to "البارح",
            "إمبارح" to "البارح",
            "امبارح" to "البارح",
            "ليس" to "مب",
            "مو" to "مب",
            "مش" to "مب",
            "أريد" to "أبغى",
            "عايز" to "أبغى",
            "شكراً" to "يعطيك العافية",
            "متشكر" to "يعطيك العافية",
            "حسناً" to "إنزين",
            "ماشي" to "إنزين",
            "حقاً" to "صج",
            "بجد" to "صج",
            "فقط" to "بس",
            "نعم" to "إي",
            "أيوه" to "إي"
        )
        AiProofreadDialect.SYRIAN -> linkedMapOf(
            "شلونك" to "كيفك",
            "شلونكم" to "كيفكن",
            "إزيك" to "كيفك",
            "ازيك" to "كيفك",
            "شحالك" to "كيفك",
            "الآن" to "هلق",
            "هسه" to "هلق",
            "دلوقتي" to "هلق",
            "الحين" to "هلق",
            "ماكو" to "ما في",
            "مفيش" to "ما في",
            "جداً" to "كتير",
            "كثيراً" to "كتير",
            "كلش" to "كتير",
            "وايد" to "كتير",
            "أوي" to "كتير",
            "هوايه" to "كتير",
            "ماذا" to "شو",
            "شنو" to "شو",
            "وش" to "شو",
            "إيه" to "شو",
            "لماذا" to "ليش",
            "ليه" to "ليش",
            "أين" to "وين",
            "فين" to "وين",
            "جيد" to "منيح",
            "زين" to "منيح",
            "كويس" to "منيح",
            "غداً" to "بكرا",
            "باچر" to "بكرا",
            "باجر" to "بكرا",
            "بكرة" to "بكرا",
            "أمس" to "امبارح",
            "البارحة" to "امبارح",
            "ليس" to "مو",
            "مش" to "مو",
            "مب" to "مو",
            "أريد" to "بدي",
            "عايز" to "بدي",
            "أبغى" to "بدي",
            "شكراً" to "يسلمو",
            "مشكور" to "يسلمو",
            "حسناً" to "ماشي",
            "فقط" to "بس",
            "نعم" to "إي"
        )
    }
}
