package com.example

import com.example.data.local.IraqiWordEntity
import com.example.data.local.PersonalWordEntity
import com.example.data.preferences.DefaultKeyboardSizes
import com.example.data.preferences.KeyboardLanguage
import com.example.data.preferences.SoundProfile
import com.example.data.repository.ArabicNormalizer
import com.example.data.repository.PredictionDictionarySnapshot
import com.example.engine.EmojiCatalog
import com.example.engine.InkPoint
import com.example.engine.LocalStrokeClassifier
import com.example.engine.PredictionEngine
import com.example.engine.SuggestionItem
import com.example.engine.SuggestionSource
import com.example.ime.KeyType
import com.example.ime.KeyboardLayer
import com.example.ime.KeyboardLayouts
import com.example.ime.ShiftState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MrKeyboardEngineTest {

    private fun createEngine(): PredictionEngine {
        return PredictionEngine().apply {
            updateSnapshot(
                PredictionDictionarySnapshot(
                    iraqiWords = listOf(
                        IraqiWordEntity(word = "شلون", normalizedWord = ArabicNormalizer.normalize("شلون"), frequency = 980),
                        IraqiWordEntity(word = "شلونك", normalizedWord = ArabicNormalizer.normalize("شلونك"), frequency = 970),
                        IraqiWordEntity(word = "هسه", normalizedWord = ArabicNormalizer.normalize("هسه"), frequency = 965),
                        IraqiWordEntity(word = "ماكو", normalizedWord = ArabicNormalizer.normalize("ماكو"), frequency = 955),
                        IraqiWordEntity(word = "فدوة", normalizedWord = ArabicNormalizer.normalize("فدوة"), frequency = 875)
                    ),
                    personalWords = listOf(
                        PersonalWordEntity(
                            word = "علي العريقي",
                            normalizedWord = ArabicNormalizer.normalize("علي العريقي"),
                            shortcut = "علي"
                        ),
                        PersonalWordEntity(
                            word = "On my way!",
                            normalizedWord = "on my way!",
                            shortcut = "omw"
                        )
                    ),
                    learnedWords = emptyList()
                )
            )
        }
    }

    @Test
    fun `iraqi dialect words are suggested and never altered by autocorrect`() {
        val engine = createEngine()

        val suggestions = engine.getSuggestions(
            currentWord = "شل",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(suggestions.any { it.text == "شلون" || it.text == "شلونك" })

        val correction = engine.resolveAutoCorrect(
            typedWord = "هسه",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            autoCorrectEnabled = true
        )
        assertNull(correction)
    }

    @Test
    fun `typos are auto-corrected in Arabic and English`() {
        val engine = createEngine()

        val arabicTypoFix = engine.resolveAutoCorrect(
            typedWord = "شلنك",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            autoCorrectEnabled = true
        )
        assertEquals("شلونك", arabicTypoFix)

        val englishTypoFix = engine.resolveAutoCorrect(
            typedWord = "helo",
            language = KeyboardLanguage.ENGLISH,
            iraqiDialectEnabled = false,
            autoCorrectEnabled = true
        )
        assertEquals("hello", englishTypoFix)

        val shortcutFix = engine.resolveAutoCorrect(
            typedWord = "omw",
            language = KeyboardLanguage.ENGLISH,
            iraqiDialectEnabled = false,
            autoCorrectEnabled = true
        )
        assertEquals("On my way!", shortcutFix)
    }

    @Test
    fun `emoji search supports Arabic and English keywords and 9 categories`() {
        assertEquals(9, com.example.engine.EmojiCategory.entries.size)
        assertTrue(EmojiCatalog.search("قلب").any { it.symbol == "❤️" || it.symbol == "🩷" })
        assertTrue(EmojiCatalog.search("iraq").any { it.symbol == "🇮🇶" })
        assertTrue(EmojiCatalog.search("phoenix").any { it.symbol == "🐦‍🔥" })
    }

    @Test
    fun `keyboard layouts match 5-row screenshot structure and 7-item bottom row`() {
        val arRows = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.LETTERS, ShiftState.OFF)
        val enRows = KeyboardLayouts.rowsFor(KeyboardLanguage.ENGLISH, KeyboardLayer.LETTERS, ShiftState.OFF)

        assertEquals(5, arRows.size)
        assertEquals(5, enRows.size)

        // Row 0 is MR (TOOLS) before digits 1..0
        assertEquals(listOf("MR", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), arRows[0].map { it.label })
        assertEquals(KeyType.TOOLS, arRows[0][0].type)
        assertEquals("١", arRows[0][1].hint)
        assertEquals("ض", arRows[1][0].label)
        assertEquals("q", enRows[1][0].label)

        val arBottom = arRows[4]
        val enBottom = enRows[4]

        val expectedDefaultBottomTypes = listOf(
            KeyType.SYMBOLS,
            KeyType.AI_PROOFREAD,
            KeyType.COMMA,
            KeyType.SPACE,
            KeyType.CLIPBOARD,
            KeyType.EMOJI,
            KeyType.ENTER
        )
        assertEquals(expectedDefaultBottomTypes, arBottom.map { it.type })
        assertEquals(expectedDefaultBottomTypes, enBottom.map { it.type })

        val arCenterModeBottom = KeyboardLayouts.rowsFor(
            KeyboardLanguage.ARABIC,
            KeyboardLayer.LETTERS,
            ShiftState.OFF,
            aiButtonPosition = com.example.data.preferences.AiButtonPosition.CENTER_LETTERS
        )[4]
        assertEquals(KeyType.SETTINGS, arCenterModeBottom[1].type)

        val arSpace = arBottom.first { it.type == KeyType.SPACE }
        val enSpace = enBottom.first { it.type == KeyType.SPACE }
        assertEquals("العربية", arSpace.label)
        assertEquals("English", enSpace.label)
    }

    @Test
    fun `calculator evaluator and offline bilingual translator work accurately`() {
        assertEquals("14", com.example.engine.CalculatorEvaluator.evaluate("2+3×4"))
        assertEquals("5", com.example.engine.CalculatorEvaluator.evaluate("(10+5)÷3"))
        assertNull(com.example.engine.CalculatorEvaluator.evaluate("10÷0"))

        assertEquals(
            "How are you?",
            com.example.engine.OfflineBilingualDictionary.translate("شلونك", com.example.engine.TranslationDirection.AR_TO_EN)
        )
        assertEquals(
            "مرحباً",
            com.example.engine.OfflineBilingualDictionary.translate("Hello", com.example.engine.TranslationDirection.EN_TO_AR)
        )
    }

    @Test
    fun `default sizes and sound profiles are valid`() {
        assertEquals(335f, DefaultKeyboardSizes.HEIGHT_DP)
        assertEquals(190f, DefaultKeyboardSizes.MIN_HEIGHT_DP)
        assertEquals(440f, DefaultKeyboardSizes.MAX_HEIGHT_DP)
        assertEquals(1.0f, DefaultKeyboardSizes.KEY_SIZE_SCALE)
        assertEquals(1.22f, DefaultKeyboardSizes.KEY_TEXT_SCALE)
        assertEquals(46f, DefaultKeyboardSizes.BOTTOM_BAR_HEIGHT_DP)
        assertEquals(com.example.data.preferences.KeyboardThemeId.PEARL_LIGHT, com.example.data.preferences.KeyboardSettings().keyboardThemeId)
        assertEquals(5, SoundProfile.entries.size)
    }

    @Test
    fun `numbers layer renders phone dialpad layout cleanly`() {
        val arNumbers = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.NUMBERS, ShiftState.OFF)
        assertEquals(5, arNumbers.size)
        assertEquals(listOf("-", "1", "2", "3", "+"), arNumbers[0].map { it.label })
        assertEquals(listOf("/", "4", "5", "6", ":"), arNumbers[1].map { it.label })
        assertEquals(listOf("!@#", "7", "8", "9", "⌫"), arNumbers[2].map { it.label })
        assertEquals(listOf("،", "*", "0", "#", "."), arNumbers[3].map { it.label })
        assertEquals("ب ت ث", arNumbers[4].first { it.type == KeyType.SYMBOLS }.label)

        val enNumbers = KeyboardLayouts.rowsFor(KeyboardLanguage.ENGLISH, KeyboardLayer.NUMBERS, ShiftState.OFF)
        assertEquals("ABC", enNumbers[4].first { it.type == KeyType.SYMBOLS }.label)
    }

    @Test
    fun `cloud models roundtrip settings and generate deterministic clipboard doc ids`() {
        val local = com.example.data.preferences.KeyboardSettings(
            activeLanguage = KeyboardLanguage.ENGLISH,
            keyTextScale = 1.22f,
            soundEnabled = true
        )
        val cloud = com.example.data.cloud.CloudKeyboardSettings(
            id = "settings",
            userId = "user123",
            activeLanguage = local.activeLanguage.code,
            keyTextScale = local.keyTextScale.toDouble(),
            soundEnabled = local.soundEnabled
        )
        val roundTrip = cloud.toLocalSettings("")
        assertEquals(KeyboardLanguage.ENGLISH, roundTrip.activeLanguage)
        assertEquals(1.22f, roundTrip.keyTextScale, 0.01f)
        assertTrue(roundTrip.soundEnabled)

        val id1 = com.example.data.cloud.CloudClipboardItem.stableDocId("  مرحباً بك  ")
        val id2 = com.example.data.cloud.CloudClipboardItem.stableDocId("مرحباً بك")
        assertEquals(id1, id2)
        assertTrue(id1.startsWith("clip_"))
    }

    @Test
    fun `offline stroke classifier recognizes vertical line`() {
        val verticalStroke = listOf(
            listOf(InkPoint(50f, 10f, 0L), InkPoint(50f, 110f, 100L))
        )
        val enCandidates = LocalStrokeClassifier.classify(verticalStroke, KeyboardLanguage.ENGLISH)
        assertTrue(enCandidates.contains("l") || enCandidates.contains("I") || enCandidates.contains("1"))

        val arCandidates = LocalStrokeClassifier.classify(verticalStroke, KeyboardLanguage.ARABIC)
        assertTrue(arCandidates.contains("ا"))
    }

    @Test
    fun `translation helper extracts composing and committed written words accurately`() {
        val fromComposing = com.example.engine.TranslationTextHelper.extractWrittenWord(
            composing = "شلونك",
            beforeCursor = "هلو شلونك"
        )
        assertNotNullCompat(fromComposing)
        assertEquals("شلونك", fromComposing!!.word)
        assertEquals(5, fromComposing.deleteLengthBeforeCursor)
        assertEquals("", fromComposing.trailingSpace)
        assertTrue(fromComposing.fromComposing)

        val fromCommittedWithSpace = com.example.engine.TranslationTextHelper.extractWrittenWord(
            composing = "",
            beforeCursor = "مرحبا صديقي "
        )
        assertNotNullCompat(fromCommittedWithSpace)
        assertEquals("صديقي", fromCommittedWithSpace!!.word)
        assertEquals(6, fromCommittedWithSpace.deleteLengthBeforeCursor)
        assertEquals(" ", fromCommittedWithSpace.trailingSpace)

        val fromNewLinePunct = com.example.engine.TranslationTextHelper.extractWrittenWord(
            composing = "",
            beforeCursor = "Hello\n\"world"
        )
        assertNotNullCompat(fromNewLinePunct)
        assertEquals("world", fromNewLinePunct!!.word)
        assertEquals(5, fromNewLinePunct.deleteLengthBeforeCursor)

        assertNull(com.example.engine.TranslationTextHelper.extractWrittenWord("", "   \n  "))
        assertTrue(
            com.example.engine.OfflineBilingualDictionary.isKnownPhraseOrWord(
                "ماء",
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )
        assertEquals(
            "كتاب",
            com.example.engine.OfflineBilingualDictionary.translate(
                "book",
                com.example.engine.TranslationDirection.EN_TO_AR
            )
        )
    }

    @Test
    fun `offline bilingual dictionary translates sentences prefixes and english phrases without internet`() {
        assertEquals(
            "صباح الخير",
            com.example.engine.OfflineBilingualDictionary.translate(
                "good morning",
                com.example.engine.TranslationDirection.EN_TO_AR
            )
        )
        assertEquals(
            "Good morning",
            com.example.engine.OfflineBilingualDictionary.translate(
                "صباح الخير",
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )
        assertEquals(
            "the book",
            com.example.engine.OfflineBilingualDictionary.translate(
                "الكتاب",
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )
        assertEquals(
            "Good morning my friend",
            com.example.engine.OfflineBilingualDictionary.translate(
                "صباح الخير صديقي",
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )
    }

    @Test
    fun `translation suggestion engine suggests MSA words and spelling fixes with English meanings`() {
        val engine = createEngine()

        // 1. Colloquial Iraqi -> MSA (الفصحى) with accurate English meaning hint
        val shlonakHits = engine.getTranslationSuggestions(
            sourceText = "شلونك",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertTrue(shlonakHits.isNotEmpty())
        assertEquals("كيف حالك", shlonakHits.first().text)
        assertEquals(com.example.engine.TranslationSuggestionKind.MSA, shlonakHits.first().kind)
        assertEquals("How are you?", shlonakHits.first().englishHint)

        val hassaHits = engine.getTranslationSuggestions(
            sourceText = "اليوم هسه",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertEquals("الآن", hassaHits.first().text)
        val replacedSentence = com.example.engine.TranslationSuggestionEngine.applySuggestion(
            sourceText = "اليوم هسه",
            suggestion = hassaHits.first()
        )
        assertEquals("اليوم الآن", replacedSentence)
        assertEquals(
            "today now",
            com.example.engine.OfflineBilingualDictionary.translate(
                replacedSentence,
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )

        // 2. Multi-word colloquial phrase -> MSA
        val phraseHits = engine.getTranslationSuggestions(
            sourceText = "مرحبا شكو ماكو",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertEquals("ما الأخبار", phraseHits.first().text)
        assertEquals(
            "مرحبا ما الأخبار",
            com.example.engine.TranslationSuggestionEngine.applySuggestion("مرحبا شكو ماكو", phraseHits.first())
        )

        // 3. Spelling correction for Arabic typo
        val arTypoHits = engine.getTranslationSuggestions(
            sourceText = "مرجبا",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertTrue(arTypoHits.any {
            it.kind == com.example.engine.TranslationSuggestionKind.CORRECTION &&
                (it.text == "مرحبا" || it.text == "مرحباً") &&
                it.englishHint == "Hello"
        })

        // 4. Spelling correction for English typo
        val enTypoHits = engine.getTranslationSuggestions(
            sourceText = "helo",
            direction = com.example.engine.TranslationDirection.EN_TO_AR
        )
        assertTrue(enTypoHits.any {
            it.kind == com.example.engine.TranslationSuggestionKind.CORRECTION &&
                it.text == "hello" &&
                it.englishHint == "مرحباً"
        })
    }

    @Test
    fun `iraqi dialects, other arabic dialects, western terms and similar words appear across keyboard and translation`() {
        val engine = createEngine()

        // Keyboard predictions for "اكلك" -> includes اكلك + أقول لك + أخبرك + other dialects
        val akullakPreds = engine.getSuggestions(
            currentWord = "اكلك",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        ).map { it.text }
        assertTrue(akullakPreds.contains("أقول لك"))
        assertTrue(akullakPreds.contains("أخبرك"))

        // Keyboard predictions for "احجي" -> includes تكلم / أتحدث / احكي
        val ahjiPreds = engine.getSuggestions(
            currentWord = "احجي",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        ).map { it.text }
        assertTrue(ahjiPreds.contains("تكلم") || ahjiPreds.contains("أتكلم"))
        assertTrue(ahjiPreds.contains("احكي"))

        // Two-word phrase "ما " + "اريد" in keyboard -> suggests "لا أريد" replacing "ما "
        val maAreedPreds = engine.getSuggestions(
            currentWord = "اريد",
            previousWord = "ما",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        val laUreed = maAreedPreds.firstOrNull { it.text == "لا أريد" }
        assertNotNullCompat(laUreed)
        assertEquals(3, laUreed!!.replaceBeforeComposingChars)

        // Translation suggestions for every requested dialect example
        val cases = listOf(
            "اكلك" to "أقول لك",
            "احجي" to "تكلم",
            "اريد" to "أريد",
            "ما اريد" to "لا أريد",
            "صبلي" to "اسكب لي",
            "انجب" to "اصمت",
            "نخابرك" to "نتصل بك",
            "اخابر" to "أتصل"
        )
        cases.forEach { (input, expected) ->
            val hits = engine.getTranslationSuggestions(
                sourceText = input,
                direction = com.example.engine.TranslationDirection.AR_TO_EN
            )
            assertTrue("Expected '$expected' for '$input' in ${hits.map { it.text }}", hits.any { it.text == expected })
        }

        // Cross-dialect + Western lookup & offline translation
        assertTrue(
            engine.getTranslationSuggestions("صبلي", com.example.engine.TranslationDirection.AR_TO_EN)
                .any { it.text == "املأ لي" || it.text == "اسكبلي" }
        )
        assertTrue(
            engine.getTranslationSuggestions("اريد", com.example.engine.TranslationDirection.AR_TO_EN)
                .any { it.text == "أطلب" }
        )
        assertEquals(
            "I tell you",
            com.example.engine.OfflineBilingualDictionary.translate("اكلك", com.example.engine.TranslationDirection.AR_TO_EN)
        )
        assertEquals(
            "be quiet",
            com.example.engine.OfflineBilingualDictionary.translate("انجب", com.example.engine.TranslationDirection.AR_TO_EN)
        )
        assertEquals(
            "we will call you",
            com.example.engine.OfflineBilingualDictionary.translate("نخابرك", com.example.engine.TranslationDirection.AR_TO_EN)
        )
        assertEquals(
            "very",
            com.example.engine.OfflineBilingualDictionary.translate("بزاف", com.example.engine.TranslationDirection.AR_TO_EN)
        )
        assertEquals(
            "phone",
            com.example.engine.OfflineBilingualDictionary.translate("موبايل", com.example.engine.TranslationDirection.AR_TO_EN)
        )
    }

    @Test
    fun `user typed words are prioritized and hidden deleted suggestions stay removed`() {
        val engine = PredictionEngine()
        engine.updateSnapshot(
            PredictionDictionarySnapshot(
                iraqiWords = listOf(
                    IraqiWordEntity(word = "شلونك", normalizedWord = ArabicNormalizer.normalize("شلونك"), frequency = 970)
                ),
                personalWords = emptyList(),
                learnedWords = listOf(
                    com.example.data.local.LearnedWordEntity(
                        word = "بغداديات",
                        normalizedWord = ArabicNormalizer.normalize("بغداديات"),
                        language = KeyboardLanguage.ARABIC.code,
                        frequency = 4
                    )
                ),
                hiddenNormalized = setOf(ArabicNormalizer.normalize("شلونك")),
                userBigrams = mapOf(ArabicNormalizer.normalize("مرحبا") to listOf("بغداديات"))
            )
        )

        val emptyPreds = engine.getSuggestions(
            currentWord = "",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(emptyPreds.none { it.badgeLabel == "كلماتك" || it.text == "بغداديات" })

        val unrelatedPreds = engine.getSuggestions(
            currentWord = "سلام",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(unrelatedPreds.none { it.text == "بغداديات" })

        val prefixPreds = engine.getSuggestions(
            currentWord = "بغد",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(prefixPreds.any { it.text == "بغداديات" && it.source == com.example.engine.SuggestionSource.LEARNED && it.badgeLabel == "كلماتك" })

        val fuzzyPreds = engine.getSuggestions(
            currentWord = "بغدايات",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(fuzzyPreds.any { it.text == "بغداديات" && it.source == com.example.engine.SuggestionSource.LEARNED && it.badgeLabel == "كلماتك" })

        val substringPreds = engine.getSuggestions(
            currentWord = "دادي",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(substringPreds.any { it.text == "بغداديات" && it.source == com.example.engine.SuggestionSource.LEARNED })

        val nextPreds = engine.getSuggestions(
            currentWord = "",
            previousWord = "مرحبا",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(nextPreds.any { it.text == "بغداديات" })
        assertTrue(nextPreds.none { it.badgeLabel == "كلماتك" })

        val hiddenPreds = engine.getSuggestions(
            currentWord = "شل",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(hiddenPreds.none { it.text == "شلونك" })

        val emptyTranslateHits = engine.getTranslationSuggestions(
            sourceText = "",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertTrue(emptyTranslateHits.none { it.kind == com.example.engine.TranslationSuggestionKind.USER_WORD })

        val translateHits = engine.getTranslationSuggestions(
            sourceText = "بغد",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertTrue(translateHits.any { it.text == "بغداديات" && it.kind == com.example.engine.TranslationSuggestionKind.USER_WORD })

        val translateFuzzyHits = engine.getTranslationSuggestions(
            sourceText = "بغدايات",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertTrue(translateFuzzyHits.any { it.text == "بغداديات" && it.kind == com.example.engine.TranslationSuggestionKind.USER_WORD })
    }

    @Test
    fun `tapping suggestion proposes continuations and related words while learned words wait for matching input`() {
        val engine = createEngine().apply {
            updateSnapshot(
                PredictionDictionarySnapshot(
                    iraqiWords = listOf(
                        IraqiWordEntity(word = "اكلك", normalizedWord = ArabicNormalizer.normalize("اكلك"), category = "أفعال وتواصل", frequency = 980),
                        IraqiWordEntity(word = "باوع", normalizedWord = ArabicNormalizer.normalize("باوع"), category = "أفعال وتواصل", frequency = 940)
                    ),
                    personalWords = emptyList(),
                    learnedWords = listOf(
                        com.example.data.local.LearnedWordEntity(
                            word = "مشروعنا",
                            normalizedWord = ArabicNormalizer.normalize("مشروعنا"),
                            language = KeyboardLanguage.ARABIC.code,
                            frequency = 5
                        )
                    )
                )
            )
        }

        // After tapping "اكلك" (empty currentWord, previousWord = "اكلك")
        val afterAkullak = engine.getSuggestions(
            currentWord = "",
            previousWord = "اكلك",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        ).map { it.text }

        // Should never repeat "اكلك", should suggest continuations & related words, but NOT unrelated "مشروعنا"
        assertTrue(afterAkullak.none { it == "اكلك" })
        assertTrue(afterAkullak.contains("شغلة")) // continuation
        assertTrue(afterAkullak.contains("أقول لك") || afterAkullak.contains("أخبرك")) // related/close
        assertTrue(afterAkullak.none { it == "مشروعنا" })

        // Once user starts typing something matching or close to "مشروعنا", it appears immediately
        val typingProject = engine.getSuggestions(
            currentWord = "مشر",
            previousWord = "اكلك",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(typingProject.any { it.text == "مشروعنا" && it.badgeLabel == "كلماتك" })

        // After tapping "اريد " in Live Translation -> continues with next/related suggestions, NOT unrelated user words
        val liveFollowUps = engine.getTranslationSuggestions(
            sourceText = "اريد ",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertTrue(liveFollowUps.isNotEmpty())
        assertTrue(liveFollowUps.any { it.text == "شاي" })
        assertTrue(liveFollowUps.none { it.kind == com.example.engine.TranslationSuggestionKind.USER_WORD })
    }

    @Test
    fun `missing space run-on sentences are segmented cleanly across arabic, iraqi, english and live translation`() {
        val engine = createEngine()

        val hospitalPreds = engine.getSuggestions(
            currentWord = "هسهاروحللمستشفى",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertTrue(hospitalPreds.isNotEmpty())
        assertEquals("هسه اروح للمستشفى", hospitalPreds.first().text)
        assertEquals("مسافات", hospitalPreds.first().badgeLabel)
        assertEquals(
            "هسه اروح للمستشفى",
            engine.resolveAutoCorrect("هسهاروحللمستشفى", KeyboardLanguage.ARABIC, true, true)
        )

        // Partial tail completion while still typing
        val partialPreds = engine.getSuggestions(
            currentWord = "هسهاروحللمستش",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true
        )
        assertEquals("هسه اروح للمستشفى", partialPreds.first().text)

        val arabicCases = mapOf(
            "السلامعليكم" to "السلام عليكم",
            "صباحالخير" to "صباح الخير",
            "اريداشوفكاليوم" to "اريد اشوفك اليوم",
            "مااريداروحللشغل" to "ما اريد اروح للشغل",
            "اكلكشغلة" to "اكلك شغلة",
            "صبليجاي" to "صبلي جاي",
            "هلووينك" to "هلو وينك",
            "دزليالموقعهسه" to "دزلي الموقع هسه"
        )
        arabicCases.forEach { (glued, expected) ->
            val top = engine.getSuggestions(
                currentWord = glued,
                previousWord = "",
                language = KeyboardLanguage.ARABIC,
                iraqiDialectEnabled = true,
                predictionsEnabled = true,
                autoCorrectEnabled = true
            ).firstOrNull()?.text
            assertEquals("Expected spaced sentence for '$glued'", expected, top)
        }

        // Valid single Arabic words (including prepositional ال/لل forms) must never be split
        assertTrue(
            com.example.engine.RunOnSentenceSegmenter.segment("للمستشفى", isArabic = true).isEmpty()
        )
        assertTrue(
            com.example.engine.RunOnSentenceSegmenter.segment("شلونك", isArabic = true).isEmpty()
        )

        // English run-on sentences
        assertEquals(
            "how are you today",
            engine.getSuggestions(
                currentWord = "howareyoutoday",
                previousWord = "",
                language = KeyboardLanguage.ENGLISH,
                iraqiDialectEnabled = false,
                predictionsEnabled = true,
                autoCorrectEnabled = true
            ).firstOrNull()?.text
        )
        assertEquals(
            "good morning my friend",
            engine.getSuggestions(
                currentWord = "goodmorningmyfriend",
                previousWord = "",
                language = KeyboardLanguage.ENGLISH,
                iraqiDialectEnabled = false,
                predictionsEnabled = true,
                autoCorrectEnabled = true
            ).firstOrNull()?.text
        )

        // Live translation suggestions propose spaced sentence + English meaning + MSA phrasing
        val translateHits = engine.getTranslationSuggestions(
            sourceText = "هسهاروحللمستشفى",
            direction = com.example.engine.TranslationDirection.AR_TO_EN
        )
        assertTrue(
            translateHits.any {
                it.text == "هسه اروح للمستشفى" &&
                    it.kind == com.example.engine.TranslationSuggestionKind.SPACING &&
                    it.englishHint.contains("hospital", ignoreCase = true)
            }
        )
        assertEquals(
            "هسه اروح للمستشفى",
            com.example.engine.TranslationSuggestionEngine.applySuggestion(
                "هسهاروحللمستشفى",
                translateHits.first { it.kind == com.example.engine.TranslationSuggestionKind.SPACING }
            )
        )
    }

    @Test
    fun `grapheme deletion deletes whole emojis without leaving broken surrogates`() {
        val drop = com.example.ime.TextDeletionHelper::dropLastGrapheme
        assertEquals("هلو", drop("هلو😀"))
        assertEquals("أحبك", drop("أحبك❤️"))
        assertEquals("تمام", drop("تمام👍🏽"))
        assertEquals("🇮🇶", drop("🇮🇶🇺🇸"))
        assertEquals("", drop("🇮🇶"))
        assertEquals("", drop("👨‍👩‍👧‍👦"))
        assertEquals("", drop("🐦‍🔥"))
        assertEquals("", drop("1️⃣"))
        assertEquals("", drop("🏴󠁧󠁢󠁳󠁣󠁴󠁿"))
        assertEquals("سلا", drop("سلام"))
        assertEquals("", drop("a"))
        assertEquals("", drop(""))

        // Verify no unpaired surrogates exist after deleting from a sequence of emojis
        var text = "هلو😊❤️‍🔥🇮🇶👨‍👩‍👧‍👦"
        repeat(4) {
            text = drop(text)
            assertTrue(text.none { Character.isSurrogate(it) && (it.code !in 0xD800..0xDFFF || text.indexOf(it) == text.length - 1 && Character.isHighSurrogate(it)) })
        }
        assertEquals("هلو", text)
    }

    @Test
    fun `keyboard layouts warmUp caches row lists across languages, layers, and shift states`() {
        KeyboardLayouts.warmUp()
        val ar1 = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.LETTERS, ShiftState.OFF)
        val ar2 = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.LETTERS, ShiftState.OFF)
        val arShifted1 = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.LETTERS, ShiftState.ONCE)
        val arShifted2 = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.LETTERS, ShiftState.CAPS_LOCK)
        assertTrue(ar1 === ar2)
        assertTrue(arShifted1 === arShifted2)

        val enOff1 = KeyboardLayouts.rowsFor(KeyboardLanguage.ENGLISH, KeyboardLayer.LETTERS, ShiftState.OFF)
        val enOff2 = KeyboardLayouts.rowsFor(KeyboardLanguage.ENGLISH, KeyboardLayer.LETTERS, ShiftState.OFF)
        val enOnce = KeyboardLayouts.rowsFor(KeyboardLanguage.ENGLISH, KeyboardLayer.LETTERS, ShiftState.ONCE)
        val enCaps = KeyboardLayouts.rowsFor(KeyboardLanguage.ENGLISH, KeyboardLayer.LETTERS, ShiftState.CAPS_LOCK)
        assertTrue(enOff1 === enOff2)
        assertTrue(enOnce === enCaps)
        assertEquals("Q", enOnce[1][0].label)

        val num1 = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.NUMBERS, ShiftState.OFF)
        val num2 = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.NUMBERS, ShiftState.OFF)
        assertTrue(num1 === num2)
    }

    @Test
    fun `prediction engine warmUp preloads indices and fuzzy corrections remain fast and accurate`() {
        PredictionEngine.warmUp()
        val engine = createEngine()

        val transpositionFix = engine.resolveAutoCorrect(
            typedWord = "helo",
            language = KeyboardLanguage.ENGLISH,
            iraqiDialectEnabled = false,
            autoCorrectEnabled = true
        )
        assertEquals("hello", transpositionFix)

        val arabicTypoFix = engine.resolveAutoCorrect(
            typedWord = "شلنك",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            autoCorrectEnabled = true
        )
        assertEquals("شلونك", arabicTypoFix)
    }

    @Test
    fun `dialect MSA bridge, glued sentences, contractions and possessive suffixes translate accurately`() {
        // Dialect-to-MSA bridge converts Iraqi colloquial to clean MSA before neural translation
        assertEquals(
            "الآن أذهب إلى المستشفى",
            com.example.engine.DialectMsaBridge.toStandardArabic("هسه اروح للمستشفى")
        )
        assertEquals(
            "لا أريد أن أذهب إلى العمل",
            com.example.engine.DialectMsaBridge.toStandardArabic("ما اريد اروح للشغل")
        )
        assertEquals(
            "سوف أتصل بك غداً",
            com.example.engine.DialectMsaBridge.toStandardArabic("راح اخابرك باجر")
        )
        assertEquals(
            "اسكب لي شاي",
            com.example.engine.DialectMsaBridge.toStandardArabic("صبلي جاي")
        )

        // Glued Iraqi sentence translates accurately even without spaces
        assertEquals(
            "Now I am going to the hospital",
            com.example.engine.OfflineBilingualDictionary.translate(
                "هسهاروحللمستشفى",
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )

        // English contractions & conversational phrases
        assertEquals(
            "لا أعرف",
            com.example.engine.OfflineBilingualDictionary.translate(
                "I don't know",
                com.example.engine.TranslationDirection.EN_TO_AR
            )
        )
        assertEquals(
            "أنا في طريقي",
            com.example.engine.OfflineBilingualDictionary.translate(
                "I'm on my way",
                com.example.engine.TranslationDirection.EN_TO_AR
            )
        )
        assertEquals(
            "لا أستطيع الانتظار",
            com.example.engine.OfflineBilingualDictionary.translate(
                "can't wait",
                com.example.engine.TranslationDirection.EN_TO_AR
            )
        )

        // Arabic possessive suffix morphology (e.g. سيارتي -> my car, كتابه -> his book)
        assertEquals(
            "my car",
            com.example.engine.OfflineBilingualDictionary.translate(
                "سيارتي",
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )
        assertEquals(
            "his book",
            com.example.engine.OfflineBilingualDictionary.translate(
                "كتابه",
                com.example.engine.TranslationDirection.AR_TO_EN
            )
        )
    }

    @Test
    fun `advanced gestures and keyboard modes default to expected states in KeyboardSettings`() {
        val defaults = com.example.data.preferences.KeyboardSettings()
        assertEquals(com.example.data.preferences.AiButtonPosition.BOTTOM_SETTINGS_SLOT, defaults.aiButtonPosition)
        assertTrue(defaults.spacebarCursorSwipeEnabled)
        assertTrue(defaults.backspaceSwipeDeleteEnabled)
        assertFalse(defaults.oneHandedModeEnabled)
        assertFalse(defaults.floatingKeyboardEnabled)
        assertEquals(com.example.data.preferences.OneHandedSide.RIGHT, defaults.oneHandedSide)
    }

    @Test
    fun `word deletion helper deletes whole Arabic, English, spaced, punctuated, and emoji tokens cleanly`() {
        assertEquals("مرحبا ", com.example.ime.TextDeletionHelper.dropLastWord("مرحبا بالعالم"))
        assertEquals("مرحبا ", com.example.ime.TextDeletionHelper.dropLastWord("مرحبا بالعالم   "))
        assertEquals("hello ", com.example.ime.TextDeletionHelper.dropLastWord("hello world"))
        assertEquals("", com.example.ime.TextDeletionHelper.dropLastWord("hello   "))
        assertEquals("شلونك", com.example.ime.TextDeletionHelper.dropLastWord("شلونك؟"))
        assertEquals("مرحبا ", com.example.ime.TextDeletionHelper.dropLastWord("مرحبا 🇮🇶"))
        assertEquals("line1", com.example.ime.TextDeletionHelper.dropLastWord("line1\n"))
        assertEquals("", com.example.ime.TextDeletionHelper.dropLastWord(""))
    }

    @Test
    fun `fancy font transformer decorates Arabic and Latin text cleanly and leaves OFF unchanged`() {
        assertEquals(
            "مرحبا Hello",
            com.example.engine.FancyFontTransformer.transformText(
                "مرحبا Hello",
                com.example.engine.FancyFontStyle.OFF
            )
        )

        val kashida = com.example.engine.FancyFontTransformer.transformText(
            "مرحبا",
            com.example.engine.FancyFontStyle.ARABIC_KASHIDA
        )
        assertTrue("Expected kashida tatweel in '$kashida'", kashida.contains('ـ'))
        // Non-joining letter 'ر' must never have tatweel immediately after it
        assertFalse("Must not insert tatweel after ر in '$kashida'", kashida.contains("رـ"))

        val ornate = com.example.engine.FancyFontTransformer.transformText(
            "سلام",
            com.example.engine.FancyFontStyle.ARABIC_ORNATE
        )
        assertTrue(ornate.length > "سلام".length)

        val bold = com.example.engine.FancyFontTransformer.transformText(
            "Hello",
            com.example.engine.FancyFontStyle.LATIN_BOLD_SERIF
        )
        assertEquals("𝐇𝐞𝐥𝐥𝐨", bold)

        val bubble = com.example.engine.FancyFontTransformer.transformText(
            "abc",
            com.example.engine.FancyFontStyle.LATIN_BUBBLE
        )
        assertEquals("ⓐⓑⓒ", bubble)
    }

    @Test
    fun `date time quick inserter and toolbar serialization plus new setting defaults work cleanly`() {
        val chips = com.example.engine.DateTimeQuickInserter.buildQuickChips()
        assertEquals(4, chips.size)
        assertTrue(chips.all { it.value.isNotBlank() && it.label.isNotBlank() })
        assertTrue(chips.any { it.id == "hijri" && it.value.contains("هـ") })

        val customOrder = listOf(
            com.example.data.preferences.ToolbarToolId.TRANSLATE,
            com.example.data.preferences.ToolbarToolId.HANDWRITING,
            com.example.data.preferences.ToolbarToolId.DATE_TIME
        )
        val encodedOrder = com.example.data.preferences.ToolbarToolId.encodeOrder(customOrder)
        val decodedOrder = com.example.data.preferences.ToolbarToolId.decodeOrder(encodedOrder)
        assertEquals(com.example.data.preferences.ToolbarToolId.TRANSLATE, decodedOrder[0])
        assertEquals(com.example.data.preferences.ToolbarToolId.HANDWRITING, decodedOrder[1])
        assertEquals(com.example.data.preferences.ToolbarToolId.DATE_TIME, decodedOrder[2])
        assertEquals(com.example.data.preferences.ToolbarToolId.entries.size, decodedOrder.size)

        val encodedVis = com.example.data.preferences.ToolbarToolId.encodeVisible(
            setOf(com.example.data.preferences.ToolbarToolId.DATE_TIME, com.example.data.preferences.ToolbarToolId.INCOGNITO)
        )
        val decodedVis = com.example.data.preferences.ToolbarToolId.decodeVisible(encodedVis)
        assertEquals(
            setOf(com.example.data.preferences.ToolbarToolId.DATE_TIME, com.example.data.preferences.ToolbarToolId.INCOGNITO),
            decodedVis
        )

        val defaults = com.example.data.preferences.KeyboardSettings()
        assertEquals(com.example.engine.FancyFontStyle.OFF, defaults.fancyFontStyle)
        assertFalse(defaults.incognitoModeEnabled)
        assertFalse(defaults.dynamicColorEnabled)
        assertTrue(defaults.toolbarVisibleTools.contains(com.example.data.preferences.ToolbarToolId.HANDWRITING))
        assertTrue(defaults.toolbarVisibleTools.contains(com.example.data.preferences.ToolbarToolId.INCOGNITO))
        assertTrue(defaults.toolbarVisibleTools.contains(com.example.data.preferences.ToolbarToolId.FANCY_FONT))
    }

    @Test
    fun `cloud keyboard settings round-trips all new feature toggles and legacy cloud doc never reverts local toggles`() {
        val localWithAllEnabled = com.example.data.preferences.KeyboardSettings(
            keyTextScale = 1.55f,
            spacebarCursorSwipeEnabled = true,
            backspaceSwipeDeleteEnabled = true,
            oneHandedModeEnabled = true,
            oneHandedSide = com.example.data.preferences.OneHandedSide.LEFT,
            floatingKeyboardEnabled = false,
            floatingOffsetXFraction = 0.25f,
            floatingOffsetYDp = 42f,
            fancyFontStyle = com.example.engine.FancyFontStyle.ARABIC_ORNATE,
            incognitoModeEnabled = true,
            dynamicColorEnabled = true,
            toolbarOrder = listOf(
                com.example.data.preferences.ToolbarToolId.DATE_TIME,
                com.example.data.preferences.ToolbarToolId.TRANSLATE,
                com.example.data.preferences.ToolbarToolId.HANDWRITING
            ),
            toolbarVisibleTools = setOf(
                com.example.data.preferences.ToolbarToolId.DATE_TIME,
                com.example.data.preferences.ToolbarToolId.INCOGNITO
            )
        )

        // 1. Outgoing payload includes every new field
        val updateMap = com.example.data.cloud.CloudKeyboardSettings.buildUpdateFields(localWithAllEnabled)
        assertEquals(true, updateMap["spacebarCursorSwipeEnabled"])
        assertEquals(true, updateMap["backspaceSwipeDeleteEnabled"])
        assertEquals(true, updateMap["oneHandedModeEnabled"])
        assertEquals("left", updateMap["oneHandedSide"])
        assertEquals(false, updateMap["floatingKeyboardEnabled"])
        assertEquals("ornate", updateMap["fancyFontStyle"])
        assertEquals(true, updateMap["incognitoModeEnabled"])
        assertEquals(true, updateMap["dynamicColorEnabled"])
        assertTrue((updateMap["toolbarOrder"] as String).startsWith("date_time,translate"))
        assertTrue((updateMap["toolbarVisibleTools"] as String).contains("date_time"))

        // 2. Legacy cloud document (where new fields are absent/null) MUST NOT overwrite local enabled toggles
        val legacyCloudDoc = com.example.data.cloud.CloudKeyboardSettings(
            userId = "u1",
            keyTextScale = 1.55
            // All 13 new fields intentionally null (simulating pre-update Firestore doc)
        )
        val mergedFromLegacy = legacyCloudDoc.toLocalSettings(localWithAllEnabled)
        assertTrue(mergedFromLegacy.spacebarCursorSwipeEnabled)
        assertTrue(mergedFromLegacy.backspaceSwipeDeleteEnabled)
        assertTrue(mergedFromLegacy.oneHandedModeEnabled)
        assertEquals(com.example.data.preferences.OneHandedSide.LEFT, mergedFromLegacy.oneHandedSide)
        assertEquals(com.example.engine.FancyFontStyle.ARABIC_ORNATE, mergedFromLegacy.fancyFontStyle)
        assertTrue(mergedFromLegacy.incognitoModeEnabled)
        assertTrue(mergedFromLegacy.dynamicColorEnabled)
        assertTrue(com.example.data.preferences.ToolbarToolId.DATE_TIME in mergedFromLegacy.toolbarVisibleTools)

        // 3. Modern cloud document with explicit values applies ON/OFF changes faithfully
        val modernCloudDoc = com.example.data.cloud.CloudKeyboardSettings(
            userId = "u1",
            incognitoModeEnabled = false,
            dynamicColorEnabled = true,
            fancyFontStyle = "bold_serif",
            spacebarCursorSwipeEnabled = true,
            backspaceSwipeDeleteEnabled = false,
            oneHandedModeEnabled = false,
            oneHandedSide = "right",
            floatingKeyboardEnabled = true,
            floatingOffsetXFraction = 0.8,
            floatingOffsetYDp = 16.0,
            toolbarOrder = "translate,handwriting",
            toolbarVisibleTools = "translate,date_time"
        )
        val mergedFromModern = modernCloudDoc.toLocalSettings(localWithAllEnabled)
        assertFalse(mergedFromModern.incognitoModeEnabled)
        assertTrue(mergedFromModern.dynamicColorEnabled)
        assertEquals(com.example.engine.FancyFontStyle.LATIN_BOLD_SERIF, mergedFromModern.fancyFontStyle)
        assertTrue(mergedFromModern.spacebarCursorSwipeEnabled)
        assertFalse(mergedFromModern.backspaceSwipeDeleteEnabled)
        assertFalse(mergedFromModern.oneHandedModeEnabled)
        assertTrue(mergedFromModern.floatingKeyboardEnabled)
        assertEquals(com.example.data.preferences.ToolbarToolId.TRANSLATE, mergedFromModern.toolbarOrder.first())
        assertEquals(
            setOf(com.example.data.preferences.ToolbarToolId.TRANSLATE, com.example.data.preferences.ToolbarToolId.DATE_TIME),
            mergedFromModern.toolbarVisibleTools
        )
    }

    @Test
    fun `smart deleted words stack restores words in exact reading order and reconstructs full text character-for-character`() {
        val stack = com.example.ime.SmartDeletedWordsStack()
        assertTrue(stack.isEmpty)

        // 1. Delete two words one by one (last word first)
        stack.recordDeletedWord("العراق")
        stack.recordDeletedWord("أهل ")
        assertEquals(2, stack.size)

        // Restoring pops in exact reading order: "أهل " then "العراق"
        assertEquals("أهل ", stack.popWord())
        assertEquals("العراق", stack.popWord())
        assertTrue(stack.isEmpty)

        // 2. Full delete splits text cleanly so slow reverse restore restores word-by-word
        val original = "مرحبا بكم في لوحة مفاتيح السيد 🇮🇶"
        val wordCount = stack.recordDeletedAll(original)
        assertTrue("Expected multiple chunks, got $wordCount", wordCount >= 6)

        val restoredFirstWord = stack.popWord()
        assertNotNullCompat(restoredFirstWord)
        assertTrue("First restored chunk should start original sentence: '$restoredFirstWord'", original.startsWith(restoredFirstWord!!))

        // Fast popAll reconstructs the exact remainder so combined string equals original character-for-character
        val (restoredRest, remainingCount) = stack.popAll()
        assertEquals(wordCount - 1, remainingCount)
        assertEquals(original, restoredFirstWord + restoredRest)
        assertTrue(stack.isEmpty)
    }

    @Test
    fun `smart deleted words stack coalesces tapped backspace chars into reading-order word chunks for universal restore`() {
        val stack = com.example.ime.SmartDeletedWordsStack()
        // Simulate tapping Backspace character-by-character from the end of "أهل العراق"
        val source = "أهل العراق"
        for (i in source.lastIndex downTo 0) {
            stack.recordDeletedChar(source[i].toString())
        }
        assertEquals(2, stack.size)
        // Gradual restore returns word-by-word in exact reading order!
        assertEquals("أهل ", stack.popWord())
        assertEquals("العراق", stack.popWord())
        assertTrue(stack.isEmpty)
    }

    @Test
    fun `smart swipe delete tracker runs calmly, supports gradual restore, fast flicks, and multi-swipe DeleteAll and RestoreAll`() {
        val tracker = com.example.ime.SmartSwipeDeleteTracker(densityPxPerDp = 1f)

        // 1. Slow precision left drag: 24dp activation -> DeleteWord, then requires 64dp + 240ms calm cadence
        tracker.start(downXPx = 300f, timeMs = 0L)
        assertEquals(null, tracker.onMove(xPx = 282f, timeMs = 90L, canRestore = false))
        assertEquals(
            com.example.ime.SmartDeleteAction.DeleteWord,
            tracker.onMove(xPx = 274f, timeMs = 180L, canRestore = false)
        )
        assertEquals(com.example.ime.SwipeSpeedTier.SLOW, tracker.lastSpeedTier)

        // Moving 48dp (< 64dp slow step) must NOT fire early (calm smooth precision!)
        assertEquals(null, tracker.onMove(xPx = 226f, timeMs = 460L, canRestore = true))
        // Moving >= 64dp from anchor (274 -> 206 = -68dp) after >= 240ms fires second word delete cleanly
        assertEquals(
            com.example.ime.SmartDeleteAction.DeleteWord,
            tracker.onMove(xPx = 206f, timeMs = 540L, canRestore = true)
        )

        // 2. Mid-gesture reversal to RIGHT (>= 28dp guard) restores deleted word cleanly
        assertEquals(null, tracker.onMove(xPx = 226f, timeMs = 660L, canRestore = true))
        assertEquals(
            com.example.ime.SmartDeleteAction.RestoreWord,
            tracker.onMove(xPx = 238f, timeMs = 760L, canRestore = true)
        )

        // 3. Fast flick LEFT (>= 1450 dp/s & >= 72dp) automatically triggers DeleteAll
        val fastDeleteTracker = com.example.ime.SmartSwipeDeleteTracker(densityPxPerDp = 1f)
        fastDeleteTracker.start(downXPx = 300f, timeMs = 0L, downYPx = 200f)
        val fastDeleteAction = fastDeleteTracker.onMove(xPx = 220f, timeMs = 35L, canRestore = false, yPx = 200f)
        assertEquals(com.example.ime.SmartDeleteAction.DeleteAll, fastDeleteAction)
        assertEquals(com.example.ime.SwipeSpeedTier.FAST, fastDeleteTracker.lastSpeedTier)

        // 4. Gradual interactive swipe UP restores deleted words smoothly word-by-word (44dp / 220ms)
        val upRestoreTracker = com.example.ime.SmartSwipeDeleteTracker(densityPxPerDp = 1f)
        upRestoreTracker.start(downXPx = 300f, timeMs = 0L, downYPx = 220f)
        assertEquals(null, upRestoreTracker.onMove(xPx = 300f, timeMs = 80L, canRestore = true, yPx = 206f))
        assertEquals(
            com.example.ime.SmartDeleteAction.RestoreWord,
            upRestoreTracker.onMove(xPx = 300f, timeMs = 170L, canRestore = true, yPx = 196f)
        )
        assertEquals(com.example.ime.SmartDeleteAxis.VERTICAL, upRestoreTracker.currentAxis)
        // Continuing gently upward by >= 44dp after >= 220ms restores second word interactively
        assertEquals(
            com.example.ime.SmartDeleteAction.RestoreWord,
            upRestoreTracker.onMove(xPx = 300f, timeMs = 420L, canRestore = true, yPx = 148f)
        )
        // Sliding back down by >= 26dp smoothly re-deletes one word
        assertEquals(
            com.example.ime.SmartDeleteAction.DeleteWord,
            upRestoreTracker.onMove(xPx = 300f, timeMs = 660L, canRestore = true, yPx = 178f)
        )

        // 5. Fast upward flick (>= 1380 dp/s & >= 68dp) restores all remaining deleted words at once
        val fastUpRestoreTracker = com.example.ime.SmartSwipeDeleteTracker(densityPxPerDp = 1f)
        fastUpRestoreTracker.start(downXPx = 300f, timeMs = 0L, downYPx = 220f)
        val fastUpAction = fastUpRestoreTracker.onMove(xPx = 300f, timeMs = 35L, canRestore = true, yPx = 145f)
        assertEquals(com.example.ime.SmartDeleteAction.RestoreAll, fastUpAction)

        // 6. Multi-swipe LEFT escalates to DeleteAll, then switching to UP keeps 1st restore gradual and 2nd UP escalates to RestoreAll!
        val multiTracker = com.example.ime.SmartSwipeDeleteTracker(densityPxPerDp = 1f)
        // 1st gentle left swipe -> DeleteWord
        multiTracker.start(downXPx = 300f, timeMs = 1000L, downYPx = 200f)
        assertEquals(
            com.example.ime.SmartDeleteAction.DeleteWord,
            multiTracker.onMove(xPx = 270f, timeMs = 1180L, canRestore = false, yPx = 200f)
        )
        multiTracker.finish(timeMs = 1220L)
        // 2nd gentle left swipe within 1.6s -> immediately escalates to DeleteAll
        multiTracker.start(downXPx = 300f, timeMs = 1500L, downYPx = 200f)
        assertEquals(
            com.example.ime.SmartDeleteAction.DeleteAll,
            multiTracker.onMove(xPx = 270f, timeMs = 1680L, canRestore = true, yPx = 200f)
        )
        multiTracker.finish(timeMs = 1720L)

        // 1st gentle upward swipe after DeleteAll -> gradual RestoreWord (NOT RestoreAll yet!)
        multiTracker.start(downXPx = 300f, timeMs = 2000L, downYPx = 220f)
        assertEquals(
            com.example.ime.SmartDeleteAction.RestoreWord,
            multiTracker.onMove(xPx = 300f, timeMs = 2180L, canRestore = true, yPx = 195f)
        )
        multiTracker.finish(timeMs = 2220L)
        // 2nd gentle upward swipe within 1.6s -> immediately escalates to RestoreAll!
        multiTracker.start(downXPx = 300f, timeMs = 2500L, downYPx = 220f)
        assertEquals(
            com.example.ime.SmartDeleteAction.RestoreAll,
            multiTracker.onMove(xPx = 300f, timeMs = 2680L, canRestore = true, yPx = 195f)
        )
    }

    @Test
    fun `emoji skin tone helper generates valid 6-tone variants including heart hands and persists preferences cleanly`() {
        assertTrue(com.example.engine.EmojiSkinToneHelper.supportsSkinTone("🫶"))
        assertTrue(com.example.engine.EmojiSkinToneHelper.supportsSkinTone("👍"))
        assertTrue(com.example.engine.EmojiSkinToneHelper.supportsSkinTone("✌️"))
        assertFalse(com.example.engine.EmojiSkinToneHelper.supportsSkinTone("😀"))
        assertFalse(com.example.engine.EmojiSkinToneHelper.supportsSkinTone("🔥"))

        val heartHandsVariants = com.example.engine.EmojiSkinToneHelper.variantsFor("🫶")
        assertEquals(6, heartHandsVariants.size)
        assertEquals("🫶", heartHandsVariants[0])
        assertEquals("🫶🏻", heartHandsVariants[1])
        assertEquals("🫶🏽", heartHandsVariants[3])
        assertEquals("🫶🏿", heartHandsVariants[5])

        // UTS #51: VS16 stripped before Fitzpatrick modifier on ✌️ -> ✌🏽, and baseEmojiFor maps back to ✌️
        val peaceVariants = com.example.engine.EmojiSkinToneHelper.variantsFor("✌️")
        assertEquals("\u270C\uD83C\uDFFD", peaceVariants[3])
        assertEquals("✌️", com.example.engine.EmojiSkinToneHelper.baseEmojiFor(peaceVariants[3]))

        val prefs = mapOf("🫶" to "🫶🏽", "👍" to "👍🏻")
        val encoded = com.example.engine.EmojiSkinToneHelper.encodePreferences(prefs)
        val decoded = com.example.engine.EmojiSkinToneHelper.decodePreferences(encoded)
        assertEquals(prefs, decoded)
        assertEquals("🫶🏽", com.example.engine.EmojiSkinToneHelper.resolvePreferredEmoji("🫶", decoded))
        assertEquals("🙏", com.example.engine.EmojiSkinToneHelper.resolvePreferredEmoji("🙏", decoded))
    }

    @Test
    fun `smart swipe delete tracker emits SelectAll once on downward swipe even when word swipe is disabled`() {
        val tracker = com.example.ime.SmartSwipeDeleteTracker(densityPxPerDp = 1f)
        tracker.start(downXPx = 300f, timeMs = 0L, downYPx = 100f)
        // Below threshold -> null
        assertEquals(null, tracker.onMove(xPx = 300f, timeMs = 30L, canRestore = true, yPx = 115f, allowWordDeleteRestore = false))
        // Past 22dp downward -> SelectAll once!
        assertEquals(
            com.example.ime.SmartDeleteAction.SelectAll,
            tracker.onMove(xPx = 300f, timeMs = 60L, canRestore = true, yPx = 128f, allowWordDeleteRestore = false)
        )
        assertEquals(com.example.ime.SmartDeleteAxis.SELECT_ALL, tracker.currentAxis)
        assertEquals(2, tracker.currentDirection)
        // Further downward/horizontal movement in the same gesture must NOT repeat SelectAll or trigger delete
        assertEquals(null, tracker.onMove(xPx = 220f, timeMs = 110L, canRestore = true, yPx = 175f, allowWordDeleteRestore = true))

        // When allowWordDeleteRestore == false, left swipe must NOT trigger DeleteWord
        val disabledTracker = com.example.ime.SmartSwipeDeleteTracker(densityPxPerDp = 1f)
        disabledTracker.start(downXPx = 300f, timeMs = 0L, downYPx = 100f)
        assertEquals(null, disabledTracker.onMove(xPx = 220f, timeMs = 80L, canRestore = true, yPx = 100f, allowWordDeleteRestore = false))
    }

    @Test
    fun `clipboard quick popup metrics order RTL actions as Copy first, Select All middle, Paste last, and Cancel above Select All`() {
        // LTR mainRowActions order: index 0 (Left / last in RTL) = PASTE, index 1 (Middle) = SELECT_ALL, index 2 (Right / first in RTL) = COPY
        assertEquals(
            listOf(
                com.example.ime.ClipboardQuickAction.PASTE,
                com.example.ime.ClipboardQuickAction.SELECT_ALL,
                com.example.ime.ClipboardQuickAction.COPY
            ),
            com.example.ime.ClipboardQuickAction.mainRowActions
        )
        assertTrue(com.example.ime.ClipboardQuickAction.entries.contains(com.example.ime.ClipboardQuickAction.CANCEL))
        val containerW = 390
        val anchor = androidx.compose.ui.geometry.Rect(left = 260f, top = 210f, right = 300f, bottom = 256f)
        val leftIdx = com.example.ime.ClipboardQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = anchor,
            containerWidthPx = containerW,
            totalDxPx = -120f,
            density = 1f
        )
        val midIdx = com.example.ime.ClipboardQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = anchor,
            containerWidthPx = containerW,
            totalDxPx = -20f,
            density = 1f
        )
        val rightIdx = com.example.ime.ClipboardQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = anchor,
            containerWidthPx = containerW,
            totalDxPx = 90f,
            density = 1f
        )
        assertEquals(com.example.ime.ClipboardQuickAction.PASTE.ordinal, leftIdx)
        assertEquals(com.example.ime.ClipboardQuickAction.SELECT_ALL.ordinal, midIdx)
        assertEquals(com.example.ime.ClipboardQuickAction.COPY.ordinal, rightIdx)

        // Dragging UP selects CANCEL (positioned directly above Select All)
        val cancelAction = com.example.ime.ClipboardQuickPopupMetrics.resolveSelectedAction(
            anchorBounds = anchor,
            containerWidthPx = containerW,
            totalDxPx = 0f,
            totalDyPx = -48f,
            density = 1f
        )
        assertEquals(com.example.ime.ClipboardQuickAction.CANCEL, cancelAction)

        // Dragging UP-RIGHT (above Copy, next to Cancel) selects CUT
        val cutAction = com.example.ime.ClipboardQuickPopupMetrics.resolveSelectedAction(
            anchorBounds = anchor,
            containerWidthPx = containerW,
            totalDxPx = 60f,
            totalDyPx = -48f,
            density = 1f
        )
        assertEquals(com.example.ime.ClipboardQuickAction.CUT, cutAction)
    }

    @Test
    fun `emoji quick popup metrics build last 7 recent emojis with saved skin tones and map horizontal drags accurately`() {
        val recent = listOf("🔥", "🫶", "🌹", "🇮🇶", "😂", "❤️", "😊", "👍", "✨")
        val display = com.example.ime.EmojiQuickPopupMetrics.buildDisplayEmojis(
            recentEmojis = recent,
            skinTonePreferences = mapOf("🫶" to "🫶🏽")
        )
        assertEquals(7, display.size)
        // Rightmost (index 6) = newest recent emoji; index 0 = 7th recent emoji; saved skin tone applied!
        assertEquals("🔥", display.last())
        assertEquals("🫶🏽", display[5])
        assertEquals("😊", display.first())

        val anchor = androidx.compose.ui.geometry.Rect(left = 290f, top = 210f, right = 330f, bottom = 256f)
        val rightIdx = com.example.ime.EmojiQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = anchor,
            containerWidthPx = 390,
            totalDxPx = 50f,
            density = 1f,
            count = display.size
        )
        val farLeftIdx = com.example.ime.EmojiQuickPopupMetrics.resolveSelectedIndex(
            anchorBounds = anchor,
            containerWidthPx = 390,
            totalDxPx = -280f,
            density = 1f,
            count = display.size
        )
        assertEquals(6, rightIdx)
        assertEquals(0, farLeftIdx)
    }

    @Test
    fun `deleted words stack supports char-by-char restore and export-import persistence across restarts`() {
        val stack = com.example.ime.SmartDeletedWordsStack()
        stack.recordDeletedWord("العراق")
        stack.recordDeletedWord(" ")
        stack.recordDeletedWord("مرحبا")

        val exported = stack.exportChunks()
        assertEquals(3, exported.size)

        val restoredStack = com.example.ime.SmartDeletedWordsStack()
        restoredStack.importChunks(exported)
        assertEquals(3, restoredStack.size)

        // Character-by-character restore pulls leading graphemes cleanly in original order!
        val reconstructed = StringBuilder()
        while (!restoredStack.isEmpty) {
            reconstructed.append(restoredStack.popChar().orEmpty())
        }
        assertEquals("مرحبا العراق", reconstructed.toString())
        assertEquals(0, restoredStack.size)
    }

    @Test
    fun `smart swipe delete tracker supports character mode cadence and swipe-delete mode popup resolves both options`() {
        val tracker = com.example.ime.SmartSwipeDeleteTracker(densityPxPerDp = 1f)
        tracker.start(downXPx = 300f, timeMs = 0L, downYPx = 100f)
        val firstDelete = tracker.onMove(xPx = 270f, timeMs = 50L, canRestore = false, yPx = 100f, charMode = true)
        assertEquals(com.example.ime.SmartDeleteAction.DeleteWord, firstDelete)
        // Second char step arrives faster in charMode (30dp & 110ms vs 64dp & 240ms in word mode)
        val secondDelete = tracker.onMove(xPx = 235f, timeMs = 180L, canRestore = false, yPx = 100f, charMode = true)
        assertEquals(com.example.ime.SmartDeleteAction.DeleteWord, secondDelete)

        // Mode popup has CHARACTERS (left, index 0) and WORDS (right, index 1)
        assertEquals(
            listOf(
                com.example.data.preferences.SwipeDeleteMode.CHARACTERS,
                com.example.data.preferences.SwipeDeleteMode.WORDS
            ),
            com.example.ime.SwipeDeleteModePopupMetrics.orderedModes
        )
        val anchor = androidx.compose.ui.geometry.Rect(left = 200f, top = 160f, right = 236f, bottom = 206f)
        val leftModeIdx = com.example.ime.SwipeDeleteModePopupMetrics.resolveSelectedIndex(
            anchorBounds = anchor,
            containerWidthPx = 390,
            totalDxPx = -70f,
            density = 1f
        )
        val rightModeIdx = com.example.ime.SwipeDeleteModePopupMetrics.resolveSelectedIndex(
            anchorBounds = anchor,
            containerWidthPx = 390,
            totalDxPx = 70f,
            density = 1f
        )
        assertEquals(com.example.data.preferences.SwipeDeleteMode.CHARACTERS, com.example.ime.SwipeDeleteModePopupMetrics.orderedModes[leftModeIdx])
        assertEquals(com.example.data.preferences.SwipeDeleteMode.WORDS, com.example.ime.SwipeDeleteModePopupMetrics.orderedModes[rightModeIdx])
    }

    @Test
    fun `symbols quick popup metrics expose 3 actions (Cancel, Picker, Settings) and map slide positions accurately`() {
        assertEquals(
            listOf(
                com.example.ime.SymbolsQuickAction.CANCEL,
                com.example.ime.SymbolsQuickAction.KEYBOARD_PICKER,
                com.example.ime.SymbolsQuickAction.SETTINGS
            ),
            com.example.ime.SymbolsQuickPopupMetrics.orderedActions
        )
        val anchor = androidx.compose.ui.geometry.Rect(left = 4f, top = 210f, right = 60f, bottom = 256f)
        val idx0 = com.example.ime.SymbolsQuickPopupMetrics.resolveSelectedIndex(anchor, 390, 0f, 1f)
        val idx1 = com.example.ime.SymbolsQuickPopupMetrics.resolveSelectedIndex(anchor, 390, 95f, 1f)
        val idx2 = com.example.ime.SymbolsQuickPopupMetrics.resolveSelectedIndex(anchor, 390, 190f, 1f)
        assertEquals(0, idx0)
        assertEquals(1, idx1)
        assertEquals(2, idx2)
    }

    @Test
    fun `emoji atlas skin tone index helper and catalog include heart hands with skin tones and people hugging`() {
        assertEquals(0, com.example.engine.IosEmojiAtlas.skinToneIndexFor("🫶"))
        assertEquals(1, com.example.engine.IosEmojiAtlas.skinToneIndexFor("🫶🏻"))
        assertEquals(5, com.example.engine.IosEmojiAtlas.skinToneIndexFor("🫶🏿"))
        val emojis = com.example.engine.EmojiCatalog.entriesForCategory(com.example.engine.EmojiCategory.SMILEYS)
            .map { it.symbol }
            .toSet()
        assertTrue("Expected 🫂 in catalog", emojis.contains("🫂"))
        assertTrue("Expected 🫶 in catalog", emojis.contains("🫶"))
        assertTrue("Expected 🫶🏻 in catalog", emojis.contains("🫶🏻"))
    }

    @Test
    fun `text shortcut engine ships all 9 default Arabic shortcuts and handles multi-word and word-boundary matching`() {
        val defaults = com.example.engine.TextShortcutDefaults.defaultShortcuts
        assertEquals(9, defaults.size)
        val map = defaults.associate { it.trigger to it.expansion }
        assertEquals("يااللّة", map["يا الله"])
        assertEquals("هَذه", map["هاذه"])
        assertEquals("انتِ", map["انتي"])
        assertEquals("انتَ", map["انته"])
        assertEquals("شكراً", map["شكرا"])
        assertEquals("اللّة", map["الله"])
        assertEquals("الحمدُللّة", map["الحمد"])
        assertEquals("إن شاء اللّة", map["ان"])
        assertEquals("تشرِفَّنُا", map["تشرفنا"])

        // Multi-word "يا الله" beats shorter single-word "الله"
        val multiMatch = com.example.engine.TextShortcutEngine.findExactMatch("قول يا الله", defaults)
        assertNotNullCompat(multiMatch)
        assertEquals("يااللّة", multiMatch!!.shortcut.expansion)
        assertEquals("يا الله".length, multiMatch.matchedLength)

        // Standalone "الله" still matches "اللّة"
        val singleMatch = com.example.engine.TextShortcutEngine.findExactMatch("سبحان الله", defaults)
        assertNotNullCompat(singleMatch)
        assertEquals("اللّة", singleMatch!!.shortcut.expansion)

        // Word-boundary safety: "كان" must NOT trigger "ان" -> "إن شاء اللّة"
        assertEquals(null, com.example.engine.TextShortcutEngine.findExactMatch("كان", defaults))
        assertEquals(
            "إن شاء اللّة",
            com.example.engine.TextShortcutEngine.findExactMatch("قلت ان", defaults)?.shortcut?.expansion
        )

        // Live suggestion computes exact replaceBeforeComposingChars for multi-word shortcut
        val liveChip = com.example.engine.TextShortcutEngine.findLiveSuggestion(
            textBeforeCursor = "يا الله",
            composingWord = "الله",
            shortcuts = defaults
        )
        assertNotNullCompat(liveChip)
        assertEquals("يااللّة", liveChip!!.text)
        assertEquals(com.example.engine.SuggestionSource.SHORTCUT, liveChip.source)
        assertEquals(3, liveChip.replaceBeforeComposingChars)

        // JSON round-trip preserves custom shortcuts and explicit empty list
        val encoded = com.example.engine.TextShortcutEngine.encodeShortcuts(defaults)
        val decoded = com.example.engine.TextShortcutEngine.decodeShortcuts(encoded)
        assertEquals(9, decoded.size)
        assertEquals(0, com.example.engine.TextShortcutEngine.decodeShortcuts("[]").size)
    }

    @Test
    fun `composing sync finishes mid-text composing span when cursor moves to end or silent desync occurs`() {
        // Normal typing at end of active composing span stays active
        assertEquals(
            com.example.ime.ComposingSyncHelper.SelectionComposingAction.KEEP,
            com.example.ime.ComposingSyncHelper.evaluateSelectionUpdate(
                hasLocalComposing = true,
                newSelStart = 10,
                newSelEnd = 10,
                candidatesStart = 9,
                candidatesEnd = 10,
                textBeforeCursor = "كيفا",
                expectedDisplayComposing = "ا"
            )
        )

        // User edited in middle [9, 10] then tapped at end (pos 15) -> MUST finish composing!
        assertEquals(
            com.example.ime.ComposingSyncHelper.SelectionComposingAction.FINISH_AND_CLEAR,
            com.example.ime.ComposingSyncHelper.evaluateSelectionUpdate(
                hasLocalComposing = true,
                newSelStart = 15,
                newSelEnd = 15,
                candidatesStart = 9,
                candidatesEnd = 10,
                textBeforeCursor = "حالك",
                expectedDisplayComposing = "ا"
            )
        )

        // Even if local composing was already empty, an orphaned span in the editor is finished
        assertEquals(
            com.example.ime.ComposingSyncHelper.SelectionComposingAction.FINISH_AND_CLEAR,
            com.example.ime.ComposingSyncHelper.evaluateSelectionUpdate(
                hasLocalComposing = false,
                newSelStart = 15,
                newSelEnd = 15,
                candidatesStart = 9,
                candidatesEnd = 10,
                textBeforeCursor = null,
                expectedDisplayComposing = ""
            )
        )

        // Selection range always ends composing
        assertEquals(
            com.example.ime.ComposingSyncHelper.SelectionComposingAction.FINISH_AND_CLEAR,
            com.example.ime.ComposingSyncHelper.evaluateSelectionUpdate(
                hasLocalComposing = true,
                newSelStart = 4,
                newSelEnd = 9,
                candidatesStart = 9,
                candidatesEnd = 10,
                textBeforeCursor = "مرحبا",
                expectedDisplayComposing = "ا"
            )
        )

        // Pre-edit defensive desync check catches silent cursor jumps when host omits onUpdateSelection
        assertTrue(com.example.ime.ComposingSyncHelper.isComposingDesyncedBeforeEdit("ا", "ك"))
        assertFalse(com.example.ime.ComposingSyncHelper.isComposingDesyncedBeforeEdit("ا", "ا"))
        assertFalse(com.example.ime.ComposingSyncHelper.isComposingDesyncedBeforeEdit("ا", null))

        // Mid-word edit detection prevents auto-correct from corrupting partial word insertions
        assertTrue(com.example.ime.ComposingSyncHelper.isMidWordEdit("حالك"))
        assertFalse(com.example.ime.ComposingSyncHelper.isMidWordEdit(" حالك"))
        assertFalse(com.example.ime.ComposingSyncHelper.isMidWordEdit(""))
    }

    @Test
    fun `clipboard ordering places last two copied texts first ahead of pinned items`() {
        val pinnedOld = com.example.data.local.ClipboardEntity(id = 1L, text = "مثبت 1", isPinned = true, timestamp = 100L)
        val pinnedNew = com.example.data.local.ClipboardEntity(id = 2L, text = "مثبت 2", isPinned = true, timestamp = 200L)
        val olderCopy = com.example.data.local.ClipboardEntity(id = 3L, text = "نسخ قديم", isPinned = false, timestamp = 300L)
        val secondLastCopy = com.example.data.local.ClipboardEntity(id = 4L, text = "قبل الأخير", isPinned = false, timestamp = 400L)
        val lastCopy = com.example.data.local.ClipboardEntity(id = 5L, text = "الأخير", isPinned = false, timestamp = 500L)

        // Last 2 copied texts sit at positions 0 and 1, then pinned (newest first), then older unpinned
        val sorted = com.example.data.repository.ClipboardOrdering.sortForDisplay(
            listOf(pinnedNew, pinnedOld, olderCopy, secondLastCopy, lastCopy)
        )
        assertEquals(
            listOf("الأخير", "قبل الأخير", "مثبت 2", "مثبت 1", "نسخ قديم"),
            sorted.map { it.text }
        )

        // Copying a newer text pushes the 3rd-newest unpinned text below pinned items
        val brandNew = com.example.data.local.ClipboardEntity(id = 6L, text = "جديد جداً", isPinned = false, timestamp = 600L)
        val afterNewCopy = com.example.data.repository.ClipboardOrdering.sortForDisplay(sorted + brandNew)
        assertEquals(
            listOf("جديد جداً", "الأخير", "مثبت 2", "مثبت 1", "قبل الأخير", "نسخ قديم"),
            afterNewCopy.map { it.text }
        )

        // Re-copying an existing pinned item updates its timestamp and places it at position 0
        val recopiedPinned = pinnedOld.copy(timestamp = 700L)
        val afterRecopyPinned = com.example.data.repository.ClipboardOrdering.sortForDisplay(
            listOf(recopiedPinned, pinnedNew, olderCopy, secondLastCopy, lastCopy, brandNew)
        )
        assertEquals(
            listOf("مثبت 1", "جديد جداً", "مثبت 2", "الأخير", "قبل الأخير", "نسخ قديم"),
            afterRecopyPinned.map { it.text }
        )
    }

    @Test
    fun `cloud learned words models produce valid deterministic doc ids and preserve hidden suggestions and bigrams`() {
        val id1 = com.example.data.cloud.CloudLearnedWord.stableDocId("شلونك", "ar")
        val id2 = com.example.data.cloud.CloudLearnedWord.stableDocId("شلونك", "ar")
        val idEn = com.example.data.cloud.CloudLearnedWord.stableDocId("hello", "en")
        assertEquals(id1, id2)
        assertTrue(id1 != idEn)
        assertTrue(Regex("^[a-zA-Z0-9_\\-]+$").matches(id1))
        assertTrue(id1.startsWith("lw_"))

        val entity = com.example.data.local.LearnedWordEntity(
            word = "بغداديات",
            normalizedWord = ArabicNormalizer.normalize("بغداديات"),
            language = KeyboardLanguage.ARABIC.code,
            frequency = 12,
            lastUsed = 1_700_000_000_000L
        )
        val createPayload = com.example.data.cloud.CloudLearnedWord.buildCreatePayload("uid_1", entity)
        assertEquals("uid_1", createPayload["userId"])
        assertEquals("بغداديات", createPayload["word"])
        assertEquals(entity.normalizedWord, createPayload["normalizedWord"])
        assertEquals("ar", createPayload["language"])
        assertEquals(12, createPayload["frequency"])
        assertEquals(1_700_000_000_000L, createPayload["lastUsedMs"])
        assertFalse(createPayload.containsKey("id"))

        val cloudWord = com.example.data.cloud.CloudLearnedWord(
            id = id1,
            userId = "uid_1",
            word = "بغداديات",
            normalizedWord = entity.normalizedWord,
            language = "ar",
            frequency = 12,
            lastUsedMs = 1_700_000_000_000L
        )
        val localBack = cloudWord.toLocalEntity()
        assertNotNullCompat(localBack)
        assertEquals("بغداديات", localBack!!.word)
        assertEquals(12, localBack.frequency)
        assertEquals("ar", localBack.language)

        // Hidden suggestions and learned bigrams round-trip through CloudKeyboardSettings
        val settingsWithLearning = com.example.data.preferences.KeyboardSettings(
            hiddenSuggestions = setOf("كلمة", "badword"),
            userBigrams = mapOf("شلونك" to listOf("زين", "حبيبي"))
        )
        val updateFields = com.example.data.cloud.CloudKeyboardSettings.buildUpdateFields(settingsWithLearning)
        val hiddenOut = updateFields["hiddenSuggestions"] as List<*>
        assertTrue(hiddenOut.contains("كلمة"))
        assertTrue(hiddenOut.contains("badword"))
        val bigramsEncoded = updateFields["userBigramsEncoded"] as String
        assertTrue(bigramsEncoded.contains("شلونك"))

        val cloudSettings = com.example.data.cloud.CloudKeyboardSettings(
            userId = "uid_1",
            hiddenSuggestions = listOf("كلمة", "badword"),
            userBigramsEncoded = bigramsEncoded
        )
        val restored = cloudSettings.toLocalSettings(com.example.data.preferences.KeyboardSettings())
        assertEquals(setOf("كلمة", "badword"), restored.hiddenSuggestions)
        assertEquals(listOf("زين", "حبيبي"), restored.userBigrams["شلونك"])
    }

    @Test
    fun `suggestion replacement always replaces the active typed word instead of appending onto it`() {
        // 1. Standard active composing word
        val plan1 = com.example.ime.ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = "هلو شلو",
            textAfterCursor = "",
            composingWord = "شلو",
            lastDisplayedComposing = "شلو",
            replaceBeforeComposingChars = 0
        )
        assertEquals(3, plan1.deleteBefore)
        assertEquals(0, plan1.deleteAfter)

        // 2. Host dropped composing span (composingWord is empty) while cursor sits at end of typed word
        val plan2 = com.example.ime.ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = "هلو شلو",
            textAfterCursor = "",
            composingWord = "",
            lastDisplayedComposing = "",
            replaceBeforeComposingChars = 0
        )
        assertEquals(3, plan2.deleteBefore)
        assertEquals(0, plan2.deleteAfter)

        // 3. Committed prefix + new composing suffix ("مر" committed + "حب" composing -> whole word "مرحب" replaced!)
        val plan3 = com.example.ime.ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = "السلام مرحب",
            textAfterCursor = "",
            composingWord = "حب",
            lastDisplayedComposing = "حب",
            replaceBeforeComposingChars = 0
        )
        assertEquals(4, plan3.deleteBefore)
        assertEquals(0, plan3.deleteAfter)

        // 4. Cursor in middle of a word ("مر|حبا") -> replaces full word before + after cursor
        val plan4 = com.example.ime.ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = "اهلا مر",
            textAfterCursor = "حبا بكم",
            composingWord = "",
            lastDisplayedComposing = "",
            replaceBeforeComposingChars = 0
        )
        assertEquals(2, plan4.deleteBefore)
        assertEquals(3, plan4.deleteAfter)

        // 5. Next-word suggestion after trailing space -> inserts cleanly without deleting previous word
        val plan5 = com.example.ime.ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = "شلونك ",
            textAfterCursor = "",
            composingWord = "",
            lastDisplayedComposing = "",
            replaceBeforeComposingChars = 0
        )
        assertEquals(0, plan5.deleteBefore)
        assertEquals(0, plan5.deleteAfter)

        // 6. Multi-word phrase/shortcut ("يا الله" -> "يااللّة" with replaceBeforeComposingChars = 3)
        val plan6 = com.example.ime.ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = "يا الله",
            textAfterCursor = "",
            composingWord = "الله",
            lastDisplayedComposing = "الله",
            replaceBeforeComposingChars = 3
        )
        assertEquals(7, plan6.deleteBefore)
        assertEquals(0, plan6.deleteAfter)

        // Cursor word context extracts active word even after backspacing into committed text
        val ctxAfterBackspace = com.example.ime.ComposingSyncHelper.extractCursorWordContext(
            textBeforeCursor = "هلو شلو",
            composingWord = "",
            lastDisplayedComposing = ""
        )
        assertEquals("شلو", ctxAfterBackspace.currentWord)
        assertEquals("هلو", ctxAfterBackspace.previousWord)

        val ctxAfterSpace = com.example.ime.ComposingSyncHelper.extractCursorWordContext(
            textBeforeCursor = "شلونك ",
            composingWord = "",
            lastDisplayedComposing = ""
        )
        assertEquals("", ctxAfterSpace.currentWord)
        assertEquals("شلونك", ctxAfterSpace.previousWord)
    }

    @Test
    fun `shortcut backspace helper deletes entire expanded shortcut in a single press`() {
        // Space-expanded multi-word shortcut: "ان" -> "إن شاء اللّة "
        val fullDeleteSpace = com.example.ime.ComposingSyncHelper.computeShortcutBackspaceDeleteLength(
            textBeforeCursor = "قلت إن شاء اللّة ",
            lastInsertedText = "إن شاء اللّة ",
            lastExpansionCore = "إن شاء اللّة"
        )
        assertEquals("إن شاء اللّة ".length, fullDeleteSpace)

        // Newline-expanded shortcut: "ان" + Enter -> "إن شاء اللّة\n"
        val fullDeleteNewline = com.example.ime.ComposingSyncHelper.computeShortcutBackspaceDeleteLength(
            textBeforeCursor = "قلت إن شاء اللّة\n",
            lastInsertedText = "إن شاء اللّة\n",
            lastExpansionCore = "إن شاء اللّة"
        )
        assertEquals("إن شاء اللّة\n".length, fullDeleteNewline)

        // Core-only match (e.g., host trimmed trailing space) still deletes entire expanded shortcut
        val coreOnlyDelete = com.example.ime.ComposingSyncHelper.computeShortcutBackspaceDeleteLength(
            textBeforeCursor = "قلت إن شاء اللّة",
            lastInsertedText = "إن شاء اللّة ",
            lastExpansionCore = "إن شاء اللّة"
        )
        assertEquals("إن شاء اللّة".length, coreOnlyDelete)

        // Cursor moved away or extra text typed after expansion -> returns 0 (normal single-char backspace)
        val afterExtraTyping = com.example.ime.ComposingSyncHelper.computeShortcutBackspaceDeleteLength(
            textBeforeCursor = "قلت إن شاء اللّة خير",
            lastInsertedText = "إن شاء اللّة ",
            lastExpansionCore = "إن شاء اللّة"
        )
        assertEquals(0, afterExtraTyping)
    }

    @Test
    fun `ai suggestion engine builds contextual prompt, filters hidden words, merges cleanly with shortcuts, and round-trips cloud settings`() {
        val prompt = com.example.engine.AiSuggestionEngine.buildContextualPrompt(
            textBeforeCursor = "شلونك حبيبي اليوم الجو ",
            currentWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true
        )
        assertTrue(prompt.contains("Iraqi colloquial dialect"))
        assertTrue(prompt.contains("شلونك حبيبي اليوم الجو"))

        val aiItems = listOf(
            com.example.engine.SuggestionItem(
                text = "كلش حلو",
                source = com.example.engine.SuggestionSource.AI,
                badgeLabel = "ذكاء"
            ),
            com.example.engine.SuggestionItem(
                text = "حار اليوم",
                source = com.example.engine.SuggestionSource.AI,
                badgeLabel = "ذكاء"
            ),
            com.example.engine.SuggestionItem(
                text = "مطر",
                source = com.example.engine.SuggestionSource.AI,
                badgeLabel = "ذكاء"
            ),
            com.example.engine.SuggestionItem(
                text = "بارد شوية",
                source = com.example.engine.SuggestionSource.AI,
                badgeLabel = "ذكاء"
            )
        )
        val filtered = com.example.engine.AiSuggestionEngine.filterHiddenSuggestions(
            items = aiItems,
            hiddenNormalized = setOf(ArabicNormalizer.normalize("مطر"))
        )
        assertEquals(listOf("كلش حلو", "حار اليوم", "بارد شوية"), filtered.map { it.text })

        val local = listOf(
            com.example.engine.SuggestionItem(
                text = "إن شاء الله",
                source = com.example.engine.SuggestionSource.SHORTCUT
            ),
            com.example.engine.SuggestionItem(
                text = "حار اليوم",
                source = com.example.engine.SuggestionSource.IRAQI
            ),
            com.example.engine.SuggestionItem(
                text = "شلونك",
                source = com.example.engine.SuggestionSource.LEARNED
            )
        )
        val merged = com.example.engine.AiSuggestionEngine.mergeAiWithLocalSuggestions(
            localSuggestions = local,
            aiSuggestions = filtered
        )
        // Shortcut stays first, AI suggestions immediately next, local deduplicated after
        assertEquals(
            listOf("إن شاء الله", "كلش حلو", "حار اليوم", "بارد شوية", "شلونك"),
            merged.map { it.text }
        )
        assertEquals(com.example.engine.SuggestionSource.SHORTCUT, merged[0].source)
        assertEquals(com.example.engine.SuggestionSource.AI, merged[1].source)

        // Cloud settings round-trip preserves aiSuggestionsEnabled (including backward-compatible default = true)
        val cloudDisabled = com.example.data.cloud.CloudKeyboardSettings(
            id = "settings",
            userId = "u1",
            aiSuggestionsEnabled = false
        )
        assertFalse(cloudDisabled.toLocalSettings("").aiSuggestionsEnabled)

        val cloudLegacyNull = com.example.data.cloud.CloudKeyboardSettings(
            id = "settings",
            userId = "u1",
            aiSuggestionsEnabled = null
        )
        assertTrue(cloudLegacyNull.toLocalSettings("").aiSuggestionsEnabled)
    }

    @Test
    fun `ai proofread key defaults to settings slot and supports center of arabic and english letter rows`() {
        // Default layout places Ai in bottom settings slot next to ?123
        val defaultArRows = KeyboardLayouts.rowsFor(KeyboardLanguage.ARABIC, KeyboardLayer.LETTERS, ShiftState.OFF)
        assertEquals(KeyType.AI_PROOFREAD, defaultArRows[4][1].type)
        assertEquals("Ai", defaultArRows[4][1].label)

        // CENTER_LETTERS mode places Ai in the center of Arabic & English letter rows
        val arRows = KeyboardLayouts.rowsFor(
            KeyboardLanguage.ARABIC,
            KeyboardLayer.LETTERS,
            ShiftState.OFF,
            aiButtonPosition = com.example.data.preferences.AiButtonPosition.CENTER_LETTERS
        )
        val arMiddleRow = arRows[2]
        assertEquals(12, arMiddleRow.size)
        assertEquals(KeyType.AI_PROOFREAD, arMiddleRow[5].type)
        assertEquals("Ai", arMiddleRow[5].label)

        val enRows = KeyboardLayouts.rowsFor(
            KeyboardLanguage.ENGLISH,
            KeyboardLayer.LETTERS,
            ShiftState.OFF,
            aiButtonPosition = com.example.data.preferences.AiButtonPosition.CENTER_LETTERS
        )
        val enMiddleRow = enRows[2]
        assertEquals(10, enMiddleRow.size)
        assertEquals(KeyType.AI_PROOFREAD, enMiddleRow[5].type)
        assertEquals("Ai", enMiddleRow[5].label)

        val enUpperMiddle = KeyboardLayouts.rowsFor(
            KeyboardLanguage.ENGLISH,
            KeyboardLayer.LETTERS,
            ShiftState.ONCE,
            aiButtonPosition = com.example.data.preferences.AiButtonPosition.CENTER_LETTERS
        )[2]
        assertEquals(KeyType.AI_PROOFREAD, enUpperMiddle[5].type)
        assertEquals("Ai", enUpperMiddle[5].label)

        val proofreadPrompt = com.example.engine.AiProofreadEngine.buildProofreadPrompt(
            originalText = "السلام علكم كيف حاكم اليوم",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true
        )
        assertTrue(proofreadPrompt.contains("السلام علكم كيف حاكم اليوم"))

        val altPrompt = com.example.engine.AiProofreadEngine.buildAlternativesPrompt(
            originalText = "السلام علكم كيف حاكم اليوم",
            currentCorrection = "السلام عليكم، كيف حالكم اليوم؟",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true
        )
        assertTrue(altPrompt.contains("السلام عليكم، كيف حالكم اليوم؟"))
        assertTrue(altPrompt.contains("2 to 6 distinct"))
    }

    @Test
    fun `smart autocorrect handles arabic phonetic typos, repeated keys, prefixes, english capitalization, and protects valid words`() {
        val engine = createEngine()

        // Common Arabic spelling & phonetic confusions
        assertEquals("نظام", engine.resolveAutoCorrect("نضام", KeyboardLanguage.ARABIC, true, true))
        assertEquals("انتظار", engine.resolveAutoCorrect("انتضار", KeyboardLanguage.ARABIC, true, true))
        assertEquals("لكن", engine.resolveAutoCorrect("لاكن", KeyboardLanguage.ARABIC, true, true))
        assertEquals("سؤال", engine.resolveAutoCorrect("سوال", KeyboardLanguage.ARABIC, true, true))
        assertEquals("مسؤول", engine.resolveAutoCorrect("مسؤل", KeyboardLanguage.ARABIC, true, true))
        assertEquals("إن شاء الله", engine.resolveAutoCorrect("انشاءالله", KeyboardLanguage.ARABIC, true, true))

        // Prefixed Arabic stem correction & valid Arabic clitic protection
        assertEquals("بالنظام", engine.resolveAutoCorrect("بالنضام", KeyboardLanguage.ARABIC, true, true))
        assertNull(engine.resolveAutoCorrect("والشلون", KeyboardLanguage.ARABIC, true, true))

        // Accidental repeated key collapse
        assertEquals("شلونك", engine.resolveAutoCorrect("شلوونك", KeyboardLanguage.ARABIC, true, true))
        assertEquals("hello", engine.resolveAutoCorrect("helllo", KeyboardLanguage.ENGLISH, false, true))

        // English contractions, proximity, and capitalization preservation
        assertEquals("don't", engine.resolveAutoCorrect("dont", KeyboardLanguage.ENGLISH, false, true))
        assertEquals("Hello", engine.resolveAutoCorrect("Helo", KeyboardLanguage.ENGLISH, false, true))
        assertEquals("World", engine.resolveAutoCorrect("Wprld", KeyboardLanguage.ENGLISH, false, true))

        // Unsafe tokens, acronyms, numbers, emails must never be altered
        assertNull(engine.resolveAutoCorrect("USA", KeyboardLanguage.ENGLISH, false, true))
        assertNull(engine.resolveAutoCorrect("user123", KeyboardLanguage.ENGLISH, false, true))
        assertNull(engine.resolveAutoCorrect("test@mail.com", KeyboardLanguage.ENGLISH, false, true))
    }

    @Test
    fun `autocorrect backspace undo helper and AI suggestion preserve-current-word plan work accurately`() {
        // 1. Backspace immediately after space-committed autocorrection deletes "شلونك "
        val undoSpace = com.example.ime.ComposingSyncHelper.computeAutoCorrectUndoDeleteLength(
            textBeforeCursor = "هلو شلونك ",
            correctedDisplay = "شلونك",
            separator = " "
        )
        assertEquals("شلونك ".length, undoSpace)

        // 2. Backspace immediately after punctuation-committed autocorrection deletes "شلونك."
        val undoPunct = com.example.ime.ComposingSyncHelper.computeAutoCorrectUndoDeleteLength(
            textBeforeCursor = "هلو شلونك.",
            correctedDisplay = "شلونك",
            separator = "."
        )
        assertEquals("شلونك.".length, undoPunct)

        // 3. Cursor moved away or extra text typed -> returns 0 (normal backspace)
        val undoMoved = com.example.ime.ComposingSyncHelper.computeAutoCorrectUndoDeleteLength(
            textBeforeCursor = "هلو شلونك حبيبي",
            correctedDisplay = "شلونك",
            separator = " "
        )
        assertEquals(0, undoMoved)

        // 4. Tapping an AI suggestion keeps current word untouched and prepends a space when needed
        val aiPlanNoSpace = com.example.ime.ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = "مرحبا",
            textAfterCursor = "",
            composingWord = "مرحبا",
            lastDisplayedComposing = "مرحبا",
            replaceBeforeComposingChars = 0,
            preserveCurrentWord = true
        )
        assertEquals(0, aiPlanNoSpace.deleteBefore)
        assertEquals(0, aiPlanNoSpace.deleteAfter)
        assertTrue(aiPlanNoSpace.prependLeadingSpace)
        assertTrue(aiPlanNoSpace.appendTrailingSpace)

        // 5. Tapping an AI suggestion after an existing trailing space does NOT double-space
        val aiPlanWithSpace = com.example.ime.ComposingSyncHelper.computeSuggestionReplacement(
            textBeforeCursor = "مرحبا ",
            textAfterCursor = "",
            composingWord = "",
            lastDisplayedComposing = "",
            replaceBeforeComposingChars = 0,
            preserveCurrentWord = true
        )
        assertEquals(0, aiPlanWithSpace.deleteBefore)
        assertEquals(0, aiPlanWithSpace.deleteAfter)
        assertFalse(aiPlanWithSpace.prependLeadingSpace)
        assertTrue(aiPlanWithSpace.appendTrailingSpace)
    }

    @Test
    fun `ai button position layouts place Ai in center, number row between 5 and 6, bottom settings slot, or hidden`() {
        // 1. CENTER_LETTERS
        val arCenter = KeyboardLayouts.rowsFor(
            KeyboardLanguage.ARABIC,
            KeyboardLayer.LETTERS,
            ShiftState.OFF,
            showNumberRow = true,
            aiButtonPosition = com.example.data.preferences.AiButtonPosition.CENTER_LETTERS
        )
        assertEquals(11, arCenter[0].size)
        assertEquals(KeyType.TOOLS, arCenter[0][0].type)
        assertEquals("1", arCenter[0][1].label)
        assertEquals("5", arCenter[0][5].label)
        assertEquals("6", arCenter[0][6].label)
        assertEquals(KeyType.AI_PROOFREAD, arCenter[2][5].type)
        assertEquals(KeyType.SETTINGS, arCenter[4][1].type)

        // 2. NUMBER_ROW -> Tools (MR) before 1, Ai strictly between 5 and 6, middle letter row restored to clean 11 Arabic / 9 English
        val arNumRow = KeyboardLayouts.rowsFor(
            KeyboardLanguage.ARABIC,
            KeyboardLayer.LETTERS,
            ShiftState.OFF,
            showNumberRow = true,
            aiButtonPosition = com.example.data.preferences.AiButtonPosition.NUMBER_ROW
        )
        assertEquals(12, arNumRow[0].size)
        assertEquals(KeyType.TOOLS, arNumRow[0][0].type)
        assertEquals("1", arNumRow[0][1].label)
        assertEquals("5", arNumRow[0][5].label)
        assertEquals(KeyType.AI_PROOFREAD, arNumRow[0][6].type)
        assertEquals("6", arNumRow[0][7].label)
        assertEquals(11, arNumRow[2].size)
        assertTrue(arNumRow[2].none { it.type == KeyType.AI_PROOFREAD })
        assertTrue(arNumRow[2].all { it.weight == 1f })
        assertEquals(KeyType.SETTINGS, arNumRow[4][1].type)

        val enNumRow = KeyboardLayouts.rowsFor(
            KeyboardLanguage.ENGLISH,
            KeyboardLayer.LETTERS,
            ShiftState.OFF,
            showNumberRow = true,
            aiButtonPosition = com.example.data.preferences.AiButtonPosition.NUMBER_ROW
        )
        assertEquals(KeyType.TOOLS, enNumRow[0][0].type)
        assertEquals("1", enNumRow[0][1].label)
        assertEquals("5", enNumRow[0][5].label)
        assertEquals(KeyType.AI_PROOFREAD, enNumRow[0][6].type)
        assertEquals("6", enNumRow[0][7].label)
        assertEquals(9, enNumRow[2].size)
        assertTrue(enNumRow[2].none { it.type == KeyType.AI_PROOFREAD })

        // 3. BOTTOM_SETTINGS_SLOT -> replaces SETTINGS right next to ?123 across layers
        for (layer in KeyboardLayer.entries) {
            val rows = KeyboardLayouts.rowsFor(
                KeyboardLanguage.ARABIC,
                layer,
                ShiftState.OFF,
                showNumberRow = true,
                aiButtonPosition = com.example.data.preferences.AiButtonPosition.BOTTOM_SETTINGS_SLOT
            )
            val bottom = rows.last()
            assertEquals(KeyType.SYMBOLS, bottom[0].type)
            assertEquals(KeyType.AI_PROOFREAD, bottom[1].type)
            assertTrue(bottom.none { it.type == KeyType.SETTINGS })
            if (layer == KeyboardLayer.LETTERS) {
                assertEquals(11, rows[2].size)
                assertTrue(rows[2].none { it.type == KeyType.AI_PROOFREAD })
            }
        }

        // 4. HIDDEN -> no AI_PROOFREAD anywhere, SETTINGS remains in bottom row, clean middle rows
        for (lang in KeyboardLanguage.entries) {
            for (layer in KeyboardLayer.entries) {
                val rows = KeyboardLayouts.rowsFor(
                    lang,
                    layer,
                    ShiftState.OFF,
                    showNumberRow = true,
                    aiButtonPosition = com.example.data.preferences.AiButtonPosition.HIDDEN
                )
                assertTrue(rows.flatten().none { it.type == KeyType.AI_PROOFREAD })
                assertEquals(KeyType.SETTINGS, rows.last()[1].type)
            }
        }

        // 5. Cloud settings payload and restore round-trip
        val local = com.example.data.preferences.KeyboardSettings(
            aiButtonPosition = com.example.data.preferences.AiButtonPosition.BOTTOM_SETTINGS_SLOT
        )
        val payload = com.example.data.cloud.CloudKeyboardSettings.buildUpdateFields(local)
        assertEquals("bottom_settings", payload["aiButtonPosition"])

        val restored = com.example.data.cloud.CloudKeyboardSettings(
            aiButtonPosition = "number_row"
        ).toLocalSettings(local)
        assertEquals(com.example.data.preferences.AiButtonPosition.NUMBER_ROW, restored.aiButtonPosition)
    }

    @Test
    fun `smart emoji suggestions pair typed Arabic, Iraqi, and English words with 2 fitting usage-ranked emojis at front`() {
        // 1. Arabic morning word -> top 2 matching pairs
        val morning = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "صباح"
        )
        assertEquals(2, morning.size)
        assertTrue(morning.all { it.source == SuggestionSource.EMOJI_WORD && it.baseWord == "صباح" })
        assertTrue(morning[0].text.startsWith("صباح "))
        assertTrue(morning.any { it.associatedEmoji == "☀️" })

        // 2. Iraqi dialect mood ("ضايج") -> sad/bored emojis
        val boredIraqi = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "ضايج"
        )
        assertEquals(2, boredIraqi.size)
        assertTrue(boredIraqi.all { it.baseWord == "ضايج" })
        assertTrue(boredIraqi.any { it.associatedEmoji in setOf("😔", "😢", "😒", "😮‍💨") })

        // 3. Arabic morphological suffix ("قهوتي" -> "قهوة") -> coffee emoji
        val myCoffee = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "قهوتي"
        )
        assertEquals(2, myCoffee.size)
        assertEquals("قهوتي", myCoffee[0].baseWord)
        assertTrue(myCoffee.any { it.associatedEmoji == "☕" })

        // 4. English word ("congrats") -> celebration emojis
        val congrats = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "congrats"
        )
        assertEquals(2, congrats.size)
        assertTrue(congrats.any { it.associatedEmoji in setOf("🎉", "🥳") })

        // 5. Personal per-word learned emoji history jumps to position #0
        val learnedLove = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "شلونك",
            wordEmojiUsage = mapOf("شلونك" to listOf("🥹")),
            recentEmojis = listOf("😊", "👋")
        )
        assertEquals(2, learnedLove.size)
        assertEquals("شلونك 🥹", learnedLove[0].text)
        assertEquals("🥹", learnedLove[0].associatedEmoji)

        // 6. Global usage frequency boosts user's preferred semantic emoji (🫶 over ❤️) and honors skin tone
        val usageRanked = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "احبك",
            recentEmojis = listOf("🫶", "🥰"),
            emojiUsageCounts = mapOf("🫶" to 25),
            emojiSkinTones = mapOf("🫶" to "🫶🏻")
        )
        assertEquals(2, usageRanked.size)
        assertEquals("🫶🏻", usageRanked[0].associatedEmoji)

        // 7. Sentence mood context transfer ("احبك يا علي" -> "علي" gets love emojis)
        val contextName = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "علي",
            previousWord = "يا",
            recentContext = "احبك يا علي"
        )
        assertEquals(2, contextName.size)
        assertEquals("علي", contextName[0].baseWord)
        assertTrue(contextName.any { it.associatedEmoji in setOf("❤️", "🥰", "🫶") })

        // 8. Neutral standalone word still gets 2 safe, usage-ranked positive emojis (never negative)
        val neutralWord = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis(
            currentWord = "ابراهيم",
            recentEmojis = listOf("😡", "🤮", "✨", "🌹"),
            emojiUsageCounts = mapOf("😡" to 50, "✨" to 10, "🌹" to 8)
        )
        assertEquals(2, neutralWord.size)
        assertTrue(neutralWord.none { it.associatedEmoji in setOf("😡", "🤮") })
        assertEquals("✨", neutralWord[0].associatedEmoji)
        assertEquals("🌹", neutralWord[1].associatedEmoji)

        // 9. Merging preserves first 2 EMOJI_WORD suggestions right at front even after AI arrives
        val local = listOf(
            SuggestionItem("مبروك", SuggestionSource.LEXICON),
            SuggestionItem("مبارك", SuggestionSource.LEXICON)
        )
        val pairs = com.example.engine.SmartEmojiSuggestionEngine.suggestWordWithEmojis("مبروك", localSuggestions = local)
        val withEmoji = com.example.engine.SmartEmojiSuggestionEngine.mergeEmojiPairsAtFront(pairs, local)
        assertEquals(SuggestionSource.EMOJI_WORD, withEmoji[0].source)
        assertEquals(SuggestionSource.EMOJI_WORD, withEmoji[1].source)
        assertEquals("مبروك", withEmoji[2].text)

        val aiMerged = com.example.engine.AiSuggestionEngine.mergeAiWithLocalSuggestions(
            localSuggestions = withEmoji,
            aiSuggestions = listOf(SuggestionItem("النجاح", SuggestionSource.AI, badgeLabel = "ذكاء"))
        )
        assertEquals(SuggestionSource.EMOJI_WORD, aiMerged[0].source)
        assertEquals(SuggestionSource.EMOJI_WORD, aiMerged[1].source)
        assertEquals(SuggestionSource.AI, aiMerged[2].source)
        assertEquals("النجاح", aiMerged[2].text)
    }

    @Test
    fun `google search style completions and strict valid word autocorrect protection`() {
        val engine = createEngine()

        // 1. Typing "رحمة" yields Google-style trending phrase completions including "رحمة رياض"
        val rahmaTyping = engine.getSuggestions(
            currentWord = "رحمة",
            previousWord = "",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true,
            recentContext = "رحمة"
        ).map { it.text }
        assertTrue("Expected 'رحمة رياض' in $rahmaTyping", rahmaTyping.contains("رحمة رياض"))
        assertTrue("Expected 'رحمة الله' in $rahmaTyping", rahmaTyping.contains("رحمة الله"))
        assertTrue("Expected 'رحمة والديك' in $rahmaTyping", rahmaTyping.contains("رحمة والديك"))

        // 2. After Space ("رحمة "), top next-word completions start with "رياض", "الله", "والديك"
        val rahmaNext = engine.getSuggestions(
            currentWord = "",
            previousWord = "رحمة",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true,
            recentContext = "رحمة "
        ).map { it.text }
        assertEquals("رياض", rahmaNext.first())
        assertTrue(rahmaNext.contains("الله"))
        assertTrue(rahmaNext.contains("والديك"))

        // 3. Popular artist & trending 2-word context completions
        val kadimNext = engine.getSuggestions(
            currentWord = "",
            previousWord = "كاظم",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true,
            recentContext = "كاظم "
        ).map { it.text }
        assertEquals("الساهر", kadimNext.first())

        val dollarContext = engine.getSuggestions(
            currentWord = "",
            previousWord = "الدولار",
            language = KeyboardLanguage.ARABIC,
            iraqiDialectEnabled = true,
            predictionsEnabled = true,
            autoCorrectEnabled = true,
            recentContext = "سعر الدولار "
        ).map { it.text }
        assertEquals("اليوم", dollarContext.first())

        // 4. English Google-style completions
        val aiTyping = engine.getSuggestions(
            currentWord = "artificial",
            previousWord = "",
            language = KeyboardLanguage.ENGLISH,
            iraqiDialectEnabled = false,
            predictionsEnabled = true,
            autoCorrectEnabled = true,
            recentContext = "artificial"
        ).map { it.text }
        assertTrue("Expected 'artificial intelligence' in $aiTyping", aiTyping.contains("artificial intelligence"))

        val howNext = engine.getSuggestions(
            currentWord = "",
            previousWord = "how",
            language = KeyboardLanguage.ENGLISH,
            iraqiDialectEnabled = false,
            predictionsEnabled = true,
            autoCorrectEnabled = true,
            recentContext = "how "
        ).map { it.text }
        assertTrue("Expected 'are you' in $howNext", howNext.contains("are you"))

        // 5. Valid Arabic proper names, adjectives, nouns, and inflected verbs MUST NEVER be autocorrected
        val validArabicWords = listOf(
            "رحمة", "رياض", "حيدر", "مرتضى", "فاطمة", "زينب", "مصطفى",
            "مفيدة", "رائجة", "متداولة", "كلمتي", "سيارتهم", "يكتبون", "كلامي", "ابراهيم"
        )
        for (word in validArabicWords) {
            assertNull(
                "Valid Arabic word '$word' must NOT be auto-corrected",
                engine.resolveAutoCorrect(word, KeyboardLanguage.ARABIC, true, true)
            )
        }

        // 6. Genuine spelling mistakes are still accurately corrected
        assertEquals("نظام", engine.resolveAutoCorrect("نضام", KeyboardLanguage.ARABIC, true, true))
        assertEquals("تدقيق", engine.resolveAutoCorrect("تديق", KeyboardLanguage.ARABIC, true, true))
        assertEquals("التدقيق", engine.resolveAutoCorrect("التديق", KeyboardLanguage.ARABIC, true, true))
        assertEquals("بالنظام", engine.resolveAutoCorrect("بالنضام", KeyboardLanguage.ARABIC, true, true))
        assertEquals("شلونك", engine.resolveAutoCorrect("شلوونك", KeyboardLanguage.ARABIC, true, true))
    }

    @Test
    fun `extra pack status and downloaded lexicon store parse frequency lists and protect valid words`() {
        val status = com.example.engine.ExtraPackStatus(
            iosEmojiReady = true,
            lexiconReady = true,
            handwritingReady = true,
            voiceReady = false,
            installedSizeBytes = 2_621_440L
        )
        assertEquals(3, status.readyCount)
        assertFalse(status.allReady)
        assertTrue(status.anyReady)
        assertEquals("2.5 MB", status.installedSizeFormatted)

        val tmpDir = java.io.File(System.getProperty("java.io.tmpdir"), "mr_kb_lexicon_test_${System.nanoTime()}").apply { mkdirs() }
        val arFile = java.io.File(tmpDir, "ar_50k.txt").apply {
            writeText("المستقبل 9000\nتكنولوجيا 8000\nبغداديات 7000\n")
        }
        val enFile = java.io.File(tmpDir, "en_50k.txt").apply {
            writeText("algorithm 9000\narchitecture 8000\n")
        }
        try {
            com.example.engine.ExtraLexiconStore.loadFromFiles(arFile, enFile)
            assertTrue(com.example.engine.ExtraLexiconStore.isLoaded())
            assertTrue(com.example.engine.ExtraLexiconStore.arabicValidNormalized.contains("بغداديات"))
            assertTrue(com.example.engine.ExtraLexiconStore.englishValidLower.contains("algorithm"))

            val engine = createEngine()
            assertNull(engine.resolveAutoCorrect("بغداديات", KeyboardLanguage.ARABIC, true, true))
            assertNull(engine.resolveAutoCorrect("algorithm", KeyboardLanguage.ENGLISH, false, true))
        } finally {
            com.example.engine.ExtraLexiconStore.clear()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `disable emoji suggestions setting and themes tool id are wired and cloud-mappable`() {
        val defaults = com.example.data.preferences.KeyboardSettings()
        assertFalse(defaults.disableEmojiSuggestions)
        assertTrue(com.example.data.preferences.ToolbarToolId.entries.contains(com.example.data.preferences.ToolbarToolId.THEMES))
        assertTrue(defaults.toolbarOrder.contains(com.example.data.preferences.ToolbarToolId.THEMES))
        assertTrue(defaults.toolbarVisibleTools.contains(com.example.data.preferences.ToolbarToolId.THEMES))

        val cloud = com.example.data.cloud.CloudKeyboardSettings(disableEmojiSuggestions = true)
        val merged = cloud.toLocalSettings(defaults)
        assertTrue(merged.disableEmojiSuggestions)
        val updateFields = com.example.data.cloud.CloudKeyboardSettings.buildUpdateFields(merged)
        assertEquals(true, updateFields["disableEmojiSuggestions"])

        // Both Arabic and English default number rows place KeyType.TOOLS (MR) directly before digit 1
        for (lang in listOf(KeyboardLanguage.ARABIC, KeyboardLanguage.ENGLISH)) {
            val row0 = KeyboardLayouts.rowsFor(lang, KeyboardLayer.LETTERS, ShiftState.OFF)[0]
            val idxTools = row0.indexOfFirst { it.type == KeyType.TOOLS }
            val idx1 = row0.indexOfFirst { it.label == "1" }
            assertEquals(0, idxTools)
            assertEquals("MR", row0[0].label)
            assertEquals(1, idx1)
        }
    }

    @Test
    fun `extra pack status counts 6 packs including translations and ai proofread pack and cloud settings sync aiProofreadDialect`() {
        val fullStatus = com.example.engine.ExtraPackStatus(
            iosEmojiReady = true,
            lexiconReady = true,
            handwritingReady = true,
            voiceReady = true,
            aiProofreadReady = true,
            downloadedTranslationCount = com.example.engine.TranslationLanguagePack.entries.size
        )
        assertEquals(6, fullStatus.totalCount)
        assertEquals(6, fullStatus.readyCount)
        assertTrue(fullStatus.allReady)

        assertEquals(5, com.example.data.preferences.AiProofreadDialect.entries.size)
        assertEquals(
            com.example.data.preferences.AiProofreadDialect.IRAQI,
            com.example.data.preferences.AiProofreadDialect.fromCode("iraqi")
        )
        assertEquals(
            com.example.data.preferences.AiProofreadDialect.EGYPTIAN,
            com.example.data.preferences.AiProofreadDialect.fromCode("egyptian")
        )
        assertEquals(
            com.example.data.preferences.AiProofreadDialect.GULF,
            com.example.data.preferences.AiProofreadDialect.fromCode("gulf")
        )
        assertEquals(
            com.example.data.preferences.AiProofreadDialect.SYRIAN,
            com.example.data.preferences.AiProofreadDialect.fromCode("syrian")
        )
        assertEquals(
            com.example.data.preferences.AiProofreadDialect.MSA,
            com.example.data.preferences.AiProofreadDialect.fromCode("unknown")
        )

        val cloud = com.example.data.cloud.CloudKeyboardSettings(
            aiProofreadDialect = com.example.data.preferences.AiProofreadDialect.GULF.code
        )
        val merged = cloud.toLocalSettings(com.example.data.preferences.KeyboardSettings())
        assertEquals(com.example.data.preferences.AiProofreadDialect.GULF, merged.aiProofreadDialect)
        val fields = com.example.data.cloud.CloudKeyboardSettings.buildUpdateFields(merged)
        assertEquals("gulf", fields["aiProofreadDialect"])
    }

    @Test
    fun `MrGestureMath distinguishes fast short downward swipe from slow drag, tap, and classifies pin vs capture vs cancel release zones`() {
        val defaults = com.example.data.preferences.MrGestureSettings()
        assertTrue(defaults.swipeDownToolsEnabled)
        assertTrue(defaults.longPressDragCaptureEnabled)
        assertTrue(defaults.captureHapticsEnabled)
        assertTrue(defaults.keepFloatingAfterKeyboardClose)
        assertTrue(defaults.showFirstUseHint)
        assertFalse(defaults.notificationShortcutEnabled)

        assertTrue(
            com.example.data.preferences.MrGestureMath.isFastSwipeDownToOpenTools(
                deltaXDp = 4f,
                deltaYDp = 42f,
                durationMs = 55L,
                settings = defaults
            )
        )
        assertFalse(
            com.example.data.preferences.MrGestureMath.isFastSwipeDownToOpenTools(
                deltaXDp = 2f,
                deltaYDp = 42f,
                durationMs = 520L,
                settings = defaults
            )
        )
        assertFalse(
            com.example.data.preferences.MrGestureMath.isFastSwipeDownToOpenTools(
                deltaXDp = 1f,
                deltaYDp = 6f,
                durationMs = 40L,
                settings = defaults
            )
        )
        assertFalse(
            com.example.data.preferences.MrGestureMath.isFastSwipeDownToOpenTools(
                deltaXDp = 50f,
                deltaYDp = 30f,
                durationMs = 50L,
                settings = defaults
            )
        )
        assertFalse(
            com.example.data.preferences.MrGestureMath.isFastSwipeDownToOpenTools(
                deltaXDp = 0f,
                deltaYDp = -45f,
                durationMs = 50L,
                settings = defaults
            )
        )
        assertFalse(
            com.example.data.preferences.MrGestureMath.isFastSwipeDownToOpenTools(
                deltaXDp = 0f,
                deltaYDp = 50f,
                durationMs = 40L,
                settings = defaults.copy(swipeDownToolsEnabled = false)
            )
        )

        assertEquals(0f, com.example.data.preferences.MrGestureMath.elasticDownwardOffsetDp(-10f), 0.01f)
        assertEquals(18f, com.example.data.preferences.MrGestureMath.elasticDownwardOffsetDp(120f), 0.01f)

        assertEquals(
            com.example.data.preferences.MrGestureMath.ReleaseZone.PIN_BUTTON,
            com.example.data.preferences.MrGestureMath.classifyDragRelease(
                fingerScreenX = 62f,
                fingerScreenY = 1220f,
                keyboardTopScreenY = 1180f,
                pinCenterX = 60f,
                pinCenterY = 1225f,
                pinHitRadiusPx = 45f
            )
        )
        assertEquals(
            com.example.data.preferences.MrGestureMath.ReleaseZone.CAPTURE_OVER_SCREEN,
            com.example.data.preferences.MrGestureMath.classifyDragRelease(
                fingerScreenX = 400f,
                fingerScreenY = 500f,
                keyboardTopScreenY = 1180f,
                pinCenterX = 60f,
                pinCenterY = 1225f,
                pinHitRadiusPx = 45f
            )
        )
        assertEquals(
            com.example.data.preferences.MrGestureMath.ReleaseZone.CANCEL_INSIDE_KEYBOARD,
            com.example.data.preferences.MrGestureMath.classifyDragRelease(
                fingerScreenX = 480f,
                fingerScreenY = 1350f,
                keyboardTopScreenY = 1180f,
                pinCenterX = 60f,
                pinCenterY = 1225f,
                pinHitRadiusPx = 45f
            )
        )
    }

    private fun assertNotNullCompat(value: Any?) {
        assertTrue(value != null)
    }
}



