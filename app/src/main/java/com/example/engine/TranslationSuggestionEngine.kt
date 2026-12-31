package com.example.engine

import com.example.data.local.IraqiWordEntity
import com.example.data.local.LearnedWordEntity
import com.example.data.repository.ArabicNormalizer
import kotlin.math.abs
import kotlin.math.min

enum class TranslationSuggestionKind {
    MSA,
    CORRECTION,
    SYNONYM,
    DIALECT,
    USER_WORD,
    COMPLETION,
    SPACING
}

data class TranslationSuggestion(
    val text: String,
    val kind: TranslationSuggestionKind,
    val englishHint: String = "",
    val replaceCharLength: Int = 0,
    val trailingPunctuation: String = ""
)

/**
 * Generates spelling corrections, Modern Standard Arabic (الفصحى), similar words,
 * and cross-dialect alternatives during live translation so colloquial or misspelled words
 * translate accurately into English (or Arabic when translating EN -> AR).
 */
object TranslationSuggestionEngine {

    private val diacriticsRegex = Regex("[\u064B-\u065F\u0670\u0640]")
    private val parenRegex = Regex("\\([^)]*\\)")
    private val whitespaceRegex = Regex("\\s+")
    private val leadingPunctChars = setOf('"', '\'', '(', '«', '“', '‘')
    private val trailingPunctChars = setOf('،', '؟', '.', '!', ':', ';', ')', '"', '\'', '»', '”', '’', ',')

    private val colloquialPhraseToMsa: Map<String, List<String>> = mapOf(
        normalizeKey("شكو ماكو") to listOf("ما الأخبار"),
        normalizeKey("عاشت ايدك") to listOf("أحسنت", "شكراً لك"),
        normalizeKey("دير بالك") to listOf("انتبه"),
        normalizeKey("على راسي") to listOf("بكل سرور"),
        normalizeKey("ما ادري") to listOf("لا أعرف"),
        normalizeKey("ما اعرف") to listOf("لا أعرف"),
        normalizeKey("ما اريد") to listOf("لا أريد", "لا أرغب"),
        normalizeKey("كلش زين") to listOf("جيد جداً"),
        normalizeKey("كلش حلو") to listOf("جميل جداً"),
        normalizeKey("ان شاء الله") to listOf("إن شاء الله"),
        normalizeKey("دا اسوي") to listOf("أفعل"),
        normalizeKey("ممنون منك") to listOf("شكراً لك"),
        normalizeKey("رحم الله والديك") to listOf("شكراً جزيلاً"),
        normalizeKey("فدوة لكلبك") to listOf("أشكرك من قلبي"),
        normalizeKey("على طول") to listOf("دائماً")
    )

    private val colloquialWordToMsa: Map<String, List<String>> = mapOf(
        normalizeKey("شلون") to listOf("كيف"),
        normalizeKey("شلونك") to listOf("كيف حالك"),
        normalizeKey("شلونج") to listOf("كيف حالكِ"),
        normalizeKey("شلونكم") to listOf("كيف حالكم"),
        normalizeKey("شخبارك") to listOf("ما أخبارك"),
        normalizeKey("شخباركم") to listOf("ما أخباركم"),
        normalizeKey("شكو") to listOf("ما الأمر", "ماذا هناك"),
        normalizeKey("ماكو") to listOf("لا يوجد"),
        normalizeKey("اكو") to listOf("يوجد"),
        normalizeKey("هسه") to listOf("الآن"),
        normalizeKey("هسة") to listOf("الآن"),
        normalizeKey("اكلك") to listOf("أقول لك", "أخبرك"),
        normalizeKey("احجي") to listOf("تكلم", "أتكلم"),
        normalizeKey("صبلي") to listOf("اسكب لي", "اسكبلي"),
        normalizeKey("انجب") to listOf("اصمت", "اسكت"),
        normalizeKey("نخابرك") to listOf("نتصل بك"),
        normalizeKey("اخابر") to listOf("أتصل"),
        normalizeKey("ماريد") to listOf("لا أريد"),
        normalizeKey("شنو") to listOf("ماذا"),
        normalizeKey("شنهو") to listOf("ماذا"),
        normalizeKey("ايش") to listOf("ماذا"),
        normalizeKey("شو") to listOf("ماذا"),
        normalizeKey("ليش") to listOf("لماذا"),
        normalizeKey("وين") to listOf("أين"),
        normalizeKey("وينك") to listOf("أين أنت"),
        normalizeKey("وينج") to listOf("أين أنتِ"),
        normalizeKey("شوكت") to listOf("متى"),
        normalizeKey("امتى") to listOf("متى"),
        normalizeKey("منو") to listOf("مَن"),
        normalizeKey("شكد") to listOf("كم"),
        normalizeKey("شگد") to listOf("كم"),
        normalizeKey("قديش") to listOf("كم"),
        normalizeKey("باجر") to listOf("غداً"),
        normalizeKey("بكرة") to listOf("غداً"),
        normalizeKey("البارحة") to listOf("أمس"),
        normalizeKey("امبارح") to listOf("أمس"),
        normalizeKey("بعدين") to listOf("لاحقاً"),
        normalizeKey("خوش") to listOf("جيد"),
        normalizeKey("زين") to listOf("جيد", "بخير"),
        normalizeKey("منيح") to listOf("جيد"),
        normalizeKey("كويس") to listOf("جيد"),
        normalizeKey("كلش") to listOf("جداً", "كثيراً"),
        normalizeKey("وايد") to listOf("كثيراً"),
        normalizeKey("كتير") to listOf("كثيراً"),
        normalizeKey("هواية") to listOf("كثيراً"),
        normalizeKey("شوية") to listOf("قليلاً"),
        normalizeKey("صدك") to listOf("حقاً"),
        normalizeKey("صدگ") to listOf("حقاً"),
        normalizeKey("ماشي") to listOf("حسناً"),
        normalizeKey("اوكي") to listOf("حسناً"),
        normalizeKey("يله") to listOf("هيا"),
        normalizeKey("يلا") to listOf("هيا"),
        normalizeKey("كافي") to listOf("يكفي"),
        normalizeKey("هيج") to listOf("هكذا"),
        normalizeKey("هيجي") to listOf("هكذا"),
        normalizeKey("هيك") to listOf("هكذا"),
        normalizeKey("مو") to listOf("ليس"),
        normalizeKey("مش") to listOf("ليس"),
        normalizeKey("يمعود") to listOf("يا صديقي", "من فضلك"),
        normalizeKey("فدوة") to listOf("رجاءً"),
        normalizeKey("عيني") to listOf("عزيزي"),
        normalizeKey("تدلل") to listOf("بكل سرور", "على الرحب"),
        normalizeKey("ممنون") to listOf("شكراً لك", "ممتن"),
        normalizeKey("تسلم") to listOf("شكراً لك"),
        normalizeKey("عفية") to listOf("أحسنت"),
        normalizeKey("خطية") to listOf("مسكين"),
        normalizeKey("كلبي") to listOf("قلبي"),
        normalizeKey("گلبي") to listOf("قلبي"),
        normalizeKey("گلب") to listOf("قلب"),
        normalizeKey("روح") to listOf("اذهب"),
        normalizeKey("اروح") to listOf("أذهب"),
        normalizeKey("نروح") to listOf("نذهب"),
        normalizeKey("تروح") to listOf("تذهب"),
        normalizeKey("اجي") to listOf("آتي"),
        normalizeKey("يجي") to listOf("يأتي"),
        normalizeKey("نجي") to listOf("نأتي"),
        normalizeKey("كاعد") to listOf("جالس"),
        normalizeKey("گاعد") to listOf("جالس"),
        normalizeKey("چان") to listOf("كان"),
        normalizeKey("چا") to listOf("إذن"),
        normalizeKey("لعد") to listOf("إذن"),
        normalizeKey("هم") to listOf("أيضاً"),
        normalizeKey("همين") to listOf("أيضاً"),
        normalizeKey("كمان") to listOf("أيضاً"),
        normalizeKey("برضو") to listOf("أيضاً"),
        normalizeKey("بعدني") to listOf("ما زلت"),
        normalizeKey("بعدك") to listOf("ما زلت"),
        normalizeKey("ميخالف") to listOf("لا بأس"),
        normalizeKey("عادي") to listOf("لا بأس", "طبيعي"),
        normalizeKey("سوة") to listOf("معاً"),
        normalizeKey("سوا") to listOf("معاً"),
        normalizeKey("يم") to listOf("عند", "بجانب"),
        normalizeKey("يمك") to listOf("عندك"),
        normalizeKey("يمي") to listOf("عندي"),
        normalizeKey("شغل") to listOf("عمل"),
        normalizeKey("شغلة") to listOf("عمل", "أمر"),
        normalizeKey("بشغلي") to listOf("في عملي"),
        normalizeKey("بالشغل") to listOf("في العمل"),
        normalizeKey("بالبيت") to listOf("في البيت"),
        normalizeKey("بالطريق") to listOf("في الطريق"),
        normalizeKey("تعبان") to listOf("متعب"),
        normalizeKey("فرحان") to listOf("سعيد"),
        normalizeKey("مبسوط") to listOf("سعيد"),
        normalizeKey("ضايج") to listOf("حزين", "منزعج"),
        normalizeKey("ضوجة") to listOf("ملل"),
        normalizeKey("مشتاقلك") to listOf("أشتاق إليك"),
        normalizeKey("ادري") to listOf("أعلم"),
        normalizeKey("مادري") to listOf("لا أعرف"),
        normalizeKey("ماعرف") to listOf("لا أعرف"),
        normalizeKey("شتسوي") to listOf("ماذا تفعل"),
        normalizeKey("مسوي") to listOf("فعلت"),
        normalizeKey("خلص") to listOf("انتهى"),
        normalizeKey("خلصت") to listOf("انتهيت"),
        normalizeKey("خابرني") to listOf("اتصل بي"),
        normalizeKey("اخابرك") to listOf("أتصل بك"),
        normalizeKey("دزلي") to listOf("أرسل لي"),
        normalizeKey("دزيتلك") to listOf("أرسلت لك"),
        normalizeKey("شوف") to listOf("انظر"),
        normalizeKey("شوفني") to listOf("أرني"),
        normalizeKey("كول") to listOf("قل"),
        normalizeKey("گول") to listOf("قل"),
        normalizeKey("كلي") to listOf("أخبرني"),
        normalizeKey("كتلي") to listOf("قلت لي"),
        normalizeKey("كتلك") to listOf("قلت لك"),
        normalizeKey("هلو") to listOf("مرحباً"),
        normalizeKey("هلا") to listOf("أهلاً"),
        normalizeKey("هلاو") to listOf("مرحباً"),
        normalizeKey("انشالله") to listOf("إن شاء الله"),
        normalizeKey("صباحو") to listOf("صباح الخير"),
        normalizeKey("شبيك") to listOf("ما بك"),
        normalizeKey("شبيج") to listOf("ما بكِ"),
        normalizeKey("جاي") to listOf("شاي", "قادم"),
        normalizeKey("چاي") to listOf("شاي"),
        normalizeKey("كهوة") to listOf("قهوة"),
        normalizeKey("مي") to listOf("ماء"),
        normalizeKey("مويه") to listOf("ماء"),
        normalizeKey("تمن") to listOf("أرز"),
        normalizeKey("صمون") to listOf("خبز"),
        normalizeKey("مركة") to listOf("مرق"),
        normalizeKey("خوي") to listOf("أخي"),
        normalizeKey("هنانة") to listOf("هنا"),
        normalizeKey("بدي") to listOf("أريد"),
        normalizeKey("ابغى") to listOf("أريد"),
        normalizeKey("عايز") to listOf("أريد"),
        normalizeKey("بغيت") to listOf("أريد"),
        normalizeKey("بزاف") to listOf("كثيراً"),
        normalizeKey("مزيان") to listOf("جيد"),
        normalizeKey("واخا") to listOf("حسناً"),
        normalizeKey("دابا") to listOf("الآن"),
        normalizeKey("علاش") to listOf("لماذا"),
        normalizeKey("كيفاش") to listOf("كيف"),
        normalizeKey("شحال") to listOf("كم"),
        normalizeKey("كيفك") to listOf("كيف حالك"),
        normalizeKey("ازيك") to listOf("كيف حالك"),
        normalizeKey("مافي") to listOf("لا يوجد"),
        normalizeKey("مفيش") to listOf("لا يوجد"),
        normalizeKey("اريد") to listOf("أريد", "أطلب"),
        normalizeKey("اعرف") to listOf("أعرف"),
        normalizeKey("اسف") to listOf("آسف"),
        normalizeKey("اكيد") to listOf("أكيد"),
        normalizeKey("انترنت") to listOf("إنترنت"),
        normalizeKey("انجليزي") to listOf("إنجليزي"),
        normalizeKey("شكرا") to listOf("شكراً"),
        normalizeKey("مرحبا") to listOf("مرحباً"),
        normalizeKey("اهلا") to listOf("أهلاً"),
        normalizeKey("عفوا") to listOf("عفواً"),
        normalizeKey("حسنا") to listOf("حسناً"),
        normalizeKey("جدا") to listOf("جداً"),
        normalizeKey("غدا") to listOf("غداً"),
        normalizeKey("امس") to listOf("أمس"),
        normalizeKey("الان") to listOf("الآن"),
        normalizeKey("ايضا") to listOf("أيضاً"),
        normalizeKey("انا") to listOf("أنا"),
        normalizeKey("انت") to listOf("أنت"),
        normalizeKey("اين") to listOf("أين")
    )

    private val englishShortcutToProper: Map<String, String> = mapOf(
        "u" to "you",
        "ur" to "your",
        "plz" to "please",
        "pls" to "please",
        "thx" to "thanks",
        "thnks" to "thanks",
        "idk" to "I don't know",
        "omw" to "on my way",
        "gm" to "good morning",
        "gn" to "good night",
        "cuz" to "because",
        "wanna" to "want to",
        "gonna" to "going to",
        "ok" to "okay",
        "msg" to "message",
        "tmrw" to "tomorrow"
    )

    private data class VocabEntry(
        val word: String,
        val normalized: String,
        val weight: Int
    )

    private val arabicMsaVocab: List<VocabEntry> by lazy {
        val entries = LinkedHashMap<String, VocabEntry>()
        fun addWord(w: String, weight: Int) {
            val clean = w.trim()
            if (clean.length < 2 || clean.contains(' ')) return
            val norm = normalizeKey(clean)
            val existing = entries[norm]
            if (existing == null || weight > existing.weight) {
                entries[norm] = VocabEntry(clean, norm, weight)
            }
        }
        BaseLexicon.arabicWords.forEach { (w, freq) -> addWord(w, freq) }
        OfflineBilingualDictionary.allArabicLexiconWords().forEach { w -> addWord(w, 920) }
        DialectSynonymCatalog.allMsaSingleWords.forEach { w -> addWord(w, 915) }
        colloquialWordToMsa.values.flatten().forEach { msa ->
            if (!msa.contains(' ')) addWord(msa, 910)
        }
        entries.values.toList()
    }

    private val englishVocab: List<VocabEntry> by lazy {
        val entries = LinkedHashMap<String, VocabEntry>()
        fun addWord(w: String, weight: Int) {
            val clean = w.trim()
            if (clean.length < 2 || clean.contains(' ')) return
            val norm = clean.lowercase()
            val existing = entries[norm]
            if (existing == null || weight > existing.weight) {
                entries[norm] = VocabEntry(clean, norm, weight)
            }
        }
        BaseLexicon.englishWords.forEach { (w, freq) -> addWord(w, freq) }
        OfflineBilingualDictionary.allEnglishLexiconWords().forEach { w -> addWord(w, 920) }
        entries.values.toList()
    }

    private val arabicMsaNormSet: HashSet<String> by lazy {
        HashSet<String>(arabicMsaVocab.size).apply { arabicMsaVocab.forEach { add(it.normalized) } }
    }

    private val englishNormSet: HashSet<String> by lazy {
        HashSet<String>(englishVocab.size).apply { englishVocab.forEach { add(it.normalized) } }
    }

    fun suggest(
        sourceText: String,
        direction: TranslationDirection,
        iraqiWords: List<IraqiWordEntity> = emptyList(),
        maxResults: Int = 12,
        learnedWords: List<LearnedWordEntity> = emptyList(),
        hiddenNormalized: Set<String> = emptySet(),
        vocabIndex: RunOnSentenceSegmenter.VocabIndex = RunOnSentenceSegmenter.defaultIndex(),
        userBigrams: Map<String, List<String>> = emptyMap()
    ): List<TranslationSuggestion> {
        val currentLine = sourceText.substringAfterLast('\n')
        if (currentLine.isEmpty() || currentLine.last().isWhitespace()) {
            return suggestFollowUpOrStarter(
                completedLine = currentLine.trim(),
                direction = direction,
                learnedWords = learnedWords,
                hiddenNormalized = hiddenNormalized,
                maxResults = maxResults
            )
        }

        val lastTokenRaw = currentLine.substringAfterLast(' ')
        val trailingPunct = lastTokenRaw.takeLastWhile { it in trailingPunctChars }
        val withoutTrailing = if (trailingPunct.isEmpty()) {
            lastTokenRaw
        } else {
            lastTokenRaw.dropLast(trailingPunct.length)
        }
        val activeWord = withoutTrailing.dropWhile { it in leadingPunctChars }
        if (activeWord.isEmpty()) {
            return suggestFollowUpOrStarter(
                completedLine = currentLine.trim(),
                direction = direction,
                learnedWords = learnedWords,
                hiddenNormalized = hiddenNormalized,
                maxResults = maxResults
            )
        }

        val replaceSingleLen = activeWord.length + trailingPunct.length

        // Check 2-word trailing phrase if present
        val beforeLastToken = currentLine.dropLast(lastTokenRaw.length).trimEnd()
        val prevTokenRaw = if (beforeLastToken.isEmpty()) "" else beforeLastToken.substringAfterLast(' ')
        val prevClean = prevTokenRaw.trim { it in leadingPunctChars || it in trailingPunctChars }
        val twoWordClean = if (prevClean.isNotEmpty()) "$prevClean $activeWord" else ""
        val replaceTwoLen = if (twoWordClean.isNotEmpty()) {
            currentLine.length - (beforeLastToken.length - prevTokenRaw.length)
        } else 0

        val isArabicToken = activeWord.any { it in '\u0600'..'\u06FF' }
        val isEnglishToken = activeWord.any { it in 'a'..'z' || it in 'A'..'Z' }

        val results = mutableListOf<TranslationSuggestion>()
        val seenNorm = HashSet<String>()

        fun addSuggestion(
            text: String,
            kind: TranslationSuggestionKind,
            replaceLen: Int,
            hintDir: TranslationDirection,
            fallbackHint: String = ""
        ) {
            if (results.size >= maxResults) return
            val norm = if (hintDir == TranslationDirection.AR_TO_EN) normalizeKey(text) else text.lowercase()
            if (hiddenNormalized.contains(norm) || hiddenNormalized.contains(ArabicNormalizer.normalize(text))) return
            if (text == activeWord || text == twoWordClean) return
            if (!seenNorm.add(norm)) return
            val hint = computeMeaningHint(text, hintDir).ifEmpty { fallbackHint }
            results.add(
                TranslationSuggestion(
                    text = text,
                    kind = kind,
                    englishHint = hint,
                    replaceCharLength = replaceLen,
                    trailingPunctuation = trailingPunct
                )
            )
        }

        if (isArabicToken) {
            val normActive = normalizeKey(activeWord)

            // 0. Detect run-on missing-space sentence ("هسهاروحللمستشفى" -> "هسه اروح للمستشفى")
            if (normActive.length >= 4 && !arabicMsaNormSet.contains(normActive) && !colloquialWordToMsa.containsKey(normActive)) {
                RunOnSentenceSegmenter.segment(
                    rawInput = activeWord,
                    isArabic = true,
                    index = vocabIndex,
                    userBigrams = userBigrams,
                    hiddenNormalized = hiddenNormalized
                ).forEach { seg ->
                    addSuggestion(seg.spacedText, TranslationSuggestionKind.SPACING, replaceSingleLen, TranslationDirection.AR_TO_EN)
                    RunOnSentenceSegmenter.toMsaSpacedCandidate(seg.spacedText)?.let { msaPhrase ->
                        addSuggestion(msaPhrase, TranslationSuggestionKind.MSA, replaceSingleLen, TranslationDirection.AR_TO_EN)
                    }
                }
            }

            // 1. Two-word colloquial phrase -> MSA + similar + dialects
            if (twoWordClean.isNotEmpty()) {
                val normTwo = normalizeKey(twoWordClean)
                colloquialPhraseToMsa[normTwo]?.forEach { msa ->
                    addSuggestion(msa, TranslationSuggestionKind.MSA, replaceTwoLen, TranslationDirection.AR_TO_EN)
                }
                val twoConcepts = DialectSynonymCatalog.findConcepts(twoWordClean)
                twoConcepts.forEach { c ->
                    c.msa.forEachIndexed { idx, m ->
                        val k = if (idx == 0) TranslationSuggestionKind.MSA else TranslationSuggestionKind.SYNONYM
                        addSuggestion(m, k, replaceTwoLen, TranslationDirection.AR_TO_EN, c.english)
                    }
                    c.similar.forEach { s ->
                        addSuggestion(s, TranslationSuggestionKind.SYNONYM, replaceTwoLen, TranslationDirection.AR_TO_EN, c.english)
                    }
                    c.dialects.forEach { d ->
                        addSuggestion(d, TranslationSuggestionKind.DIALECT, replaceTwoLen, TranslationDirection.AR_TO_EN, c.english)
                    }
                }
            }

            // 2. Single-word colloquial -> MSA (الفصحى) + Similar + Other Dialects
            colloquialWordToMsa[normActive]?.forEach { msa ->
                addSuggestion(msa, TranslationSuggestionKind.MSA, replaceSingleLen, TranslationDirection.AR_TO_EN)
            }
            val singleConcepts = DialectSynonymCatalog.findConcepts(activeWord)
            singleConcepts.forEach { c ->
                c.msa.forEachIndexed { idx, m ->
                    val k = if (idx == 0) TranslationSuggestionKind.MSA else TranslationSuggestionKind.SYNONYM
                    addSuggestion(m, k, replaceSingleLen, TranslationDirection.AR_TO_EN, c.english)
                }
                c.similar.forEach { s ->
                    addSuggestion(s, TranslationSuggestionKind.SYNONYM, replaceSingleLen, TranslationDirection.AR_TO_EN, c.english)
                }
                c.iraqi.forEach { iq ->
                    addSuggestion(iq, TranslationSuggestionKind.DIALECT, replaceSingleLen, TranslationDirection.AR_TO_EN, c.english)
                }
                c.dialects.forEach { d ->
                    addSuggestion(d, TranslationSuggestionKind.DIALECT, replaceSingleLen, TranslationDirection.AR_TO_EN, c.english)
                }
                c.western.filter { w -> w.any { it in '\u0600'..'\u06FF' } }.forEach { w ->
                    addSuggestion(w, TranslationSuggestionKind.DIALECT, replaceSingleLen, TranslationDirection.AR_TO_EN, c.english)
                }
            }

            // 3. Fallback to seeded/custom Iraqi dictionary meanings when clean & concise
            if (results.size < maxResults && iraqiWords.isNotEmpty()) {
                iraqiWords.firstOrNull { it.normalizedWord == normActive }?.let { entity ->
                    extractCleanMsaFromMeaning(entity.meaning).forEach { msa ->
                        addSuggestion(msa, TranslationSuggestionKind.MSA, replaceSingleLen, TranslationDirection.AR_TO_EN)
                    }
                }
            }

            val isKnownExactMsa = arabicMsaNormSet.contains(normActive)
            val isExactColloquial = colloquialWordToMsa.containsKey(normActive) || singleConcepts.isNotEmpty()

            // 4. Fuzzy spelling correction against MSA vocabulary (or fuzzy dialect -> MSA if dialect typo)
            if (!isKnownExactMsa && !isExactColloquial && normActive.length >= 2) {
                val maxDist = if (normActive.length <= 4) 1 else 2

                val msaSpellMatches = arabicMsaVocab.asSequence()
                    .filter { abs(it.normalized.length - normActive.length) <= maxDist }
                    .mapNotNull { entry ->
                        val d = damerauLevenshtein(normActive, entry.normalized)
                        if (d in 1..maxDist) entry to (entry.weight - d * 360) else null
                    }
                    .sortedByDescending { it.second }
                    .take(3)
                    .toList()

                msaSpellMatches.forEach { (entry, _) ->
                    addSuggestion(entry.word, TranslationSuggestionKind.CORRECTION, replaceSingleLen, TranslationDirection.AR_TO_EN)
                }

                // If user mistyped a colloquial word (e.g. "شلنك" -> "شلونك"), offer its MSA & similar forms
                if (results.size < maxResults) {
                    val dialectFuzzy = colloquialWordToMsa.entries.asSequence()
                        .filter { abs(it.key.length - normActive.length) <= 1 }
                        .mapNotNull { entry ->
                            val d = damerauLevenshtein(normActive, entry.key)
                            if (d == 1) entry.value else null
                        }
                        .firstOrNull()
                    dialectFuzzy?.forEach { msa ->
                        addSuggestion(msa, TranslationSuggestionKind.MSA, replaceSingleLen, TranslationDirection.AR_TO_EN)
                    }
                }
            }

            // 5. User-typed remembered words matching or close to typed text & helpful completions
            val matchedLearnedAr = PredictionEngine.matchLearnedWords(
                learnedWords = learnedWords,
                normInput = normActive,
                languageCode = "ar",
                isArabic = true,
                activeConcepts = singleConcepts,
                hiddenSet = hiddenNormalized
            )
            matchedLearnedAr.take(4).forEach { lw ->
                addSuggestion(lw.word, TranslationSuggestionKind.USER_WORD, replaceSingleLen, TranslationDirection.AR_TO_EN)
            }
            if (results.size < maxResults && normActive.length >= 2) {
                arabicMsaVocab.asSequence()
                    .filter { it.normalized.startsWith(normActive) && it.normalized != normActive }
                    .sortedByDescending { it.weight }
                    .take(5)
                    .forEach { entry ->
                        addSuggestion(entry.word, TranslationSuggestionKind.COMPLETION, replaceSingleLen, TranslationDirection.AR_TO_EN)
                    }
            }
        } else if (isEnglishToken || direction == TranslationDirection.EN_TO_AR) {
            val lower = activeWord.lowercase()

            // 0. Detect run-on missing-space English sentence ("howareyou" -> "how are you")
            if (lower.length >= 3 && !englishNormSet.contains(lower) && !englishShortcutToProper.containsKey(lower)) {
                RunOnSentenceSegmenter.segment(
                    rawInput = activeWord,
                    isArabic = false,
                    index = vocabIndex,
                    userBigrams = userBigrams,
                    hiddenNormalized = hiddenNormalized
                ).forEach { seg ->
                    addSuggestion(seg.spacedText, TranslationSuggestionKind.SPACING, replaceSingleLen, TranslationDirection.EN_TO_AR)
                }
            }

            // 1. Expand abbreviations / slang into full standard English for clean translation
            englishShortcutToProper[lower]?.let { proper ->
                addSuggestion(proper, TranslationSuggestionKind.CORRECTION, replaceSingleLen, TranslationDirection.EN_TO_AR)
            }

            // 2. English similar synonyms from DialectSynonymCatalog
            DialectSynonymCatalog.findEnglishConcepts(lower).forEach { c ->
                c.englishSimilar.forEach { syn ->
                    addSuggestion(syn, TranslationSuggestionKind.SYNONYM, replaceSingleLen, TranslationDirection.EN_TO_AR, c.msa.firstOrNull().orEmpty())
                }
            }

            val isKnownValidEn = englishNormSet.contains(lower)

            // 3. English spelling correction via Damerau-Levenshtein
            if (!isKnownValidEn && lower.length >= 2) {
                val maxDist = if (lower.length <= 4) 1 else 2
                englishVocab.asSequence()
                    .filter { abs(it.normalized.length - lower.length) <= maxDist }
                    .mapNotNull { entry ->
                        val d = damerauLevenshtein(lower, entry.normalized)
                        if (d in 1..maxDist) entry to (entry.weight - d * 360) else null
                    }
                    .sortedByDescending { it.second }
                    .take(3)
                    .forEach { (entry, _) ->
                        addSuggestion(entry.word, TranslationSuggestionKind.CORRECTION, replaceSingleLen, TranslationDirection.EN_TO_AR)
                    }
            }

            // 4. User-typed English words matching or close to typed text
            val enConceptsForMatch = DialectSynonymCatalog.findEnglishConcepts(lower)
            val matchedLearnedEn = PredictionEngine.matchLearnedWords(
                learnedWords = learnedWords,
                normInput = lower,
                languageCode = "en",
                isArabic = false,
                activeConcepts = enConceptsForMatch,
                hiddenSet = hiddenNormalized
            )
            matchedLearnedEn.take(4).forEach { lw ->
                addSuggestion(lw.word, TranslationSuggestionKind.USER_WORD, replaceSingleLen, TranslationDirection.EN_TO_AR)
            }
            if (results.size < maxResults && lower.length >= 2) {
                englishVocab.asSequence()
                    .filter { it.normalized.startsWith(lower) && it.normalized != lower }
                    .sortedByDescending { it.weight }
                    .take(5)
                    .forEach { entry ->
                        addSuggestion(entry.word, TranslationSuggestionKind.COMPLETION, replaceSingleLen, TranslationDirection.EN_TO_AR)
                    }
            }
        }

        return results.take(maxResults)
    }

    fun applySuggestion(sourceText: String, suggestion: TranslationSuggestion): String {
        if (suggestion.replaceCharLength <= 0 || suggestion.replaceCharLength > sourceText.length) {
            return if (sourceText.isEmpty()) {
                "${suggestion.text}${suggestion.trailingPunctuation} "
            } else if (sourceText.last().isWhitespace()) {
                "$sourceText${suggestion.text}${suggestion.trailingPunctuation} "
            } else {
                "$sourceText ${suggestion.text}${suggestion.trailingPunctuation} "
            }
        }
        val prefix = sourceText.dropLast(suggestion.replaceCharLength)
        return prefix + suggestion.text + suggestion.trailingPunctuation
    }

    private fun suggestFollowUpOrStarter(
        completedLine: String,
        direction: TranslationDirection,
        learnedWords: List<LearnedWordEntity>,
        hiddenNormalized: Set<String>,
        maxResults: Int
    ): List<TranslationSuggestion> {
        val prevWord = completedLine.substringAfterLast(' ')
            .trim { it in leadingPunctChars || it in trailingPunctChars }
        val prevNorm = normalizeKey(prevWord)
        val isArabic = if (prevWord.isNotEmpty()) {
            prevWord.any { it in '\u0600'..'\u06FF' }
        } else {
            direction == TranslationDirection.AR_TO_EN
        }
        val hintDir = if (isArabic) TranslationDirection.AR_TO_EN else TranslationDirection.EN_TO_AR

        val results = mutableListOf<TranslationSuggestion>()
        val seen = HashSet<String>()
        if (prevNorm.isNotEmpty()) seen.add(prevNorm)

        fun addItem(text: String, kind: TranslationSuggestionKind, fallbackHint: String = ""): Boolean {
            if (results.size >= maxResults) return false
            val norm = if (isArabic) normalizeKey(text) else text.lowercase()
            if (norm.isEmpty() || hiddenNormalized.contains(norm)) return false
            if (!seen.add(norm)) return false
            val hint = computeMeaningHint(text, hintDir).ifEmpty { fallbackHint }
            results.add(
                TranslationSuggestion(
                    text = text,
                    kind = kind,
                    englishHint = hint,
                    replaceCharLength = 0,
                    trailingPunctuation = ""
                )
            )
            return true
        }

        val continuationItems = mutableListOf<String>()
        val relatedItems = mutableListOf<Triple<String, TranslationSuggestionKind, String>>()
        if (prevWord.isNotEmpty()) {
            val bigrams = if (isArabic) {
                (BaseLexicon.arabicBigrams[prevWord] ?: BaseLexicon.arabicBigrams[prevNorm]).orEmpty()
            } else {
                BaseLexicon.englishBigrams[prevWord.lowercase()].orEmpty()
            }
            continuationItems.addAll(bigrams)

            if (isArabic) {
                DialectSynonymCatalog.findConcepts(prevWord).forEach { c ->
                    c.msa.forEach { relatedItems.add(Triple(it, TranslationSuggestionKind.SYNONYM, c.english)) }
                    c.similar.forEach { relatedItems.add(Triple(it, TranslationSuggestionKind.SYNONYM, c.english)) }
                    c.dialects.forEach { relatedItems.add(Triple(it, TranslationSuggestionKind.DIALECT, c.english)) }
                }
            } else {
                DialectSynonymCatalog.findEnglishConcepts(prevWord.lowercase()).forEach { c ->
                    c.englishSimilar.forEach { relatedItems.add(Triple(it, TranslationSuggestionKind.SYNONYM, c.msa.firstOrNull().orEmpty())) }
                }
            }

            var contAdded = 0
            for (text in continuationItems) {
                if (contAdded >= 4) break
                if (addItem(text, TranslationSuggestionKind.COMPLETION)) contAdded++
            }
            var relAdded = 0
            for ((text, kind, hint) in relatedItems) {
                if (relAdded >= 4) break
                if (addItem(text, kind, hint)) relAdded++
            }
        }

        continuationItems.forEach { addItem(it, TranslationSuggestionKind.COMPLETION) }
        relatedItems.forEach { (text, kind, hint) -> addItem(text, kind, hint) }

        val starters = if (isArabic) {
            listOf("مرحباً", "كيف حالك", "شكراً", "أريد", "أقول لك", "الآن", "اليوم", "غداً")
        } else {
            listOf("Hello", "How are you", "Thank you", "Please", "Today", "Tomorrow", "Good")
        }
        starters.forEach { addItem(it, TranslationSuggestionKind.COMPLETION) }

        return results
    }

    private fun computeMeaningHint(text: String, direction: TranslationDirection): String {
        val translated = OfflineBilingualDictionary.translate(text, direction).trim()
        return if (translated.isNotEmpty() && !translated.equals(text.trim(), ignoreCase = true)) {
            translated
        } else {
            ""
        }
    }

    private fun extractCleanMsaFromMeaning(meaning: String): List<String> {
        if (meaning.isBlank()) return emptyList()
        return meaning.split('/', '،')
            .asSequence()
            .map { part ->
                part.replace(parenRegex, "").trim()
            }
            .filter { clean ->
                clean.isNotEmpty() && clean.split(whitespaceRegex).size <= 3
            }
            .take(2)
            .toList()
    }

    private fun normalizeKey(input: String): String {
        return ArabicNormalizer.normalize(input.replace(diacriticsRegex, ""))
    }

    private fun damerauLevenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j

        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, dp[i - 2][j - 2] + cost)
                }
                dp[i][j] = best
            }
        }
        return dp[m][n]
    }
}
