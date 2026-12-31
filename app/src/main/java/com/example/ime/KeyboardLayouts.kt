package com.example.ime

import androidx.compose.runtime.Immutable
import com.example.data.preferences.AiButtonPosition
import com.example.data.preferences.KeyboardLanguage

enum class KeyType {
    CHAR,
    SHIFT,
    DELETE,
    SYMBOLS,
    SETTINGS,
    COMMA,
    SPACE,
    ENTER,
    ALT_SYMBOLS,
    HANDWRITING,
    CLIPBOARD,
    EMOJI,
    AI_PROOFREAD,
    TOOLS
}

enum class KeyboardLayer {
    LETTERS,
    NUMBERS,
    SYMBOLS_1,
    SYMBOLS_2
}

enum class ShiftState {
    OFF,
    ONCE,
    CAPS_LOCK
}

@Immutable
data class KeySpec(
    val label: String,
    val output: String = label,
    val hint: String = "",
    val altChars: List<String> = emptyList(),
    val weight: Float = 1f,
    val type: KeyType = KeyType.CHAR
)

object KeyboardLayouts {

    private val aiProofreadNumberRowKey = KeySpec(
        label = "Ai",
        output = "",
        weight = 1.28f,
        type = KeyType.AI_PROOFREAD
    )

    private val aiProofreadBottomRowKey = KeySpec(
        label = "Ai",
        output = "",
        weight = 1.08f,
        type = KeyType.AI_PROOFREAD
    )

    private val toolsNumberRowKey = KeySpec(
        label = "MR",
        output = "",
        weight = 1.18f,
        type = KeyType.TOOLS
    )

    private fun bottomRow(
        symbolsLabel: String,
        spaceLabel: String,
        commaChar: String,
        replaceSettingsWithAi: Boolean = false
    ): List<KeySpec> = listOf(
        // Bottom row matching screenshot & user spec:
        // ?123 | Settings (or Ai) | Comma | Space (العربية/English) | Clipboard | Emoji | Enter
        KeySpec(symbolsLabel, weight = 1.35f, type = KeyType.SYMBOLS),
        if (replaceSettingsWithAi) {
            aiProofreadBottomRowKey
        } else {
            KeySpec("إعدادات", weight = 1.0f, type = KeyType.SETTINGS)
        },
        KeySpec(
            label = commaChar,
            output = commaChar,
            hint = "...",
            altChars = listOf(".", "؟", "!", "؛", ":", "\""),
            weight = 0.95f,
            type = KeyType.COMMA
        ),
        KeySpec(spaceLabel, output = " ", weight = 3.65f, type = KeyType.SPACE),
        KeySpec("حافظة", weight = 1.0f, type = KeyType.CLIPBOARD),
        KeySpec("إيموجي", weight = 1.0f, type = KeyType.EMOJI),
        KeySpec("↵", weight = 1.4f, type = KeyType.ENTER)
    )

    private val arabicNumberRowDigits: List<KeySpec> = listOf(
        KeySpec("1", hint = "١", altChars = listOf("١")),
        KeySpec("2", hint = "٢", altChars = listOf("٢")),
        KeySpec("3", hint = "٣", altChars = listOf("٣")),
        KeySpec("4", hint = "٤", altChars = listOf("٤")),
        KeySpec("5", hint = "٥", altChars = listOf("٥")),
        KeySpec("6", hint = "٦", altChars = listOf("٦")),
        KeySpec("7", hint = "٧", altChars = listOf("٧")),
        KeySpec("8", hint = "٨", altChars = listOf("٨")),
        KeySpec("9", hint = "٩", altChars = listOf("٩")),
        KeySpec("0", hint = "٠", altChars = listOf("٠"))
    )

    private val arabicNumberRow: List<KeySpec> =
        listOf(toolsNumberRowKey) + arabicNumberRowDigits

    private val arabicNumberRowWithAi: List<KeySpec> =
        listOf(toolsNumberRowKey) + arabicNumberRowDigits.take(5) + aiProofreadNumberRowKey + arabicNumberRowDigits.drop(5)

    private val englishNumberRowDigits: List<KeySpec> = listOf(
        KeySpec("1", hint = "!", altChars = listOf("!")),
        KeySpec("2", hint = "@", altChars = listOf("@")),
        KeySpec("3", hint = "#", altChars = listOf("#")),
        KeySpec("4", hint = "$", altChars = listOf("$")),
        KeySpec("5", hint = "%", altChars = listOf("%")),
        KeySpec("6", hint = "^", altChars = listOf("^")),
        KeySpec("7", hint = "&", altChars = listOf("&")),
        KeySpec("8", hint = "*", altChars = listOf("*")),
        KeySpec("9", hint = "(", altChars = listOf("(")),
        KeySpec("0", hint = ")", altChars = listOf(")"))
    )

    private val englishNumberRow: List<KeySpec> =
        listOf(toolsNumberRowKey) + englishNumberRowDigits

    private val englishNumberRowWithAi: List<KeySpec> =
        listOf(toolsNumberRowKey) + englishNumberRowDigits.take(5) + aiProofreadNumberRowKey + englishNumberRowDigits.drop(5)

    private val arabicMiddleRowPlain: List<KeySpec> = listOf(
        KeySpec("ش"),
        KeySpec("س"),
        KeySpec("ي", hint = "ى", altChars = listOf("ى", "ئ")),
        KeySpec("ب", hint = "پ", altChars = listOf("پ")),
        KeySpec("ل", altChars = listOf("لا", "لأ", "لإ")),
        KeySpec("ا", hint = "أ", altChars = listOf("أ", "إ", "آ", "ٱ", "ء")),
        KeySpec("ت", altChars = listOf("ة")),
        KeySpec("ن"),
        KeySpec("م"),
        KeySpec("ك", hint = "گ", altChars = listOf("گ")),
        KeySpec("ط", altChars = listOf("ظ"))
    )

    private val arabicShiftedMiddleRowPlain: List<KeySpec> = listOf(
        KeySpec("أ"),
        KeySpec("إ"),
        KeySpec("آ"),
        KeySpec("ڤ"),
        KeySpec("ژ"),
        KeySpec("ٱ"),
        KeySpec("لأ"),
        KeySpec("لإ"),
        KeySpec("لآ"),
        KeySpec("«"),
        KeySpec("»")
    )

    private val englishLowerMiddleRowPlain: List<KeySpec> = listOf(
        KeySpec("a"), KeySpec("s"), KeySpec("d"), KeySpec("f"), KeySpec("g"),
        KeySpec("h"), KeySpec("j"), KeySpec("k"), KeySpec("l")
    )

    private val englishUpperMiddleRowPlain: List<KeySpec> = englishLowerMiddleRowPlain.map { key ->
        key.copy(label = key.label.uppercase(), output = key.output.uppercase())
    }

    // Exact Arabic 5-row layout matching screenshot e546aec5
    val arabicLetters: List<List<KeySpec>> = listOf(
        arabicNumberRow,
        listOf(
            KeySpec("ض", hint = "ذ", altChars = listOf("ذ")),
            KeySpec("ص"),
            KeySpec("ث"),
            KeySpec("ق"),
            KeySpec("ف", hint = "ڤ", altChars = listOf("ڤ")),
            KeySpec("غ"),
            KeySpec("ع"),
            KeySpec("ه"),
            KeySpec("خ"),
            KeySpec("ح"),
            KeySpec("ج", hint = "$", altChars = listOf("چ", "$")),
            KeySpec("د", hint = "ذ", altChars = listOf("ذ"))
        ),
        listOf(
            KeySpec("ش", weight = 1.08f),
            KeySpec("س", weight = 1.08f),
            KeySpec("ي", hint = "ى", altChars = listOf("ى", "ئ"), weight = 1.08f),
            KeySpec("ب", hint = "پ", altChars = listOf("پ"), weight = 1.08f),
            KeySpec("ل", altChars = listOf("لا", "لأ", "لإ"), weight = 1.08f),
            KeySpec("Ai", output = "", weight = 1.44f, type = KeyType.AI_PROOFREAD),
            KeySpec("ا", hint = "أ", altChars = listOf("أ", "إ", "آ", "ٱ", "ء"), weight = 0.90f),
            KeySpec("ت", altChars = listOf("ة"), weight = 0.90f),
            KeySpec("ن", weight = 0.90f),
            KeySpec("م", weight = 0.90f),
            KeySpec("ك", hint = "گ", altChars = listOf("گ"), weight = 0.90f),
            KeySpec("ط", altChars = listOf("ظ"), weight = 0.90f)
        ),
        listOf(
            KeySpec("ئ", altChars = listOf("ء")),
            KeySpec("ؤ"),
            KeySpec("ر", hint = "؟", altChars = listOf("؟", "ژ")),
            KeySpec("لا", hint = "لأ", altChars = listOf("لأ", "لإ", "لآ", "ء")),
            KeySpec("ى"),
            KeySpec("ة", hint = "َ ُ ِ", altChars = listOf("َ", "ً", "ُ", "ٌ", "ِ", "ٍ", "ْ", "ّ")),
            KeySpec("و", hint = "ؤ", altChars = listOf("ؤ")),
            KeySpec("ز", hint = "ژ", altChars = listOf("ژ")),
            KeySpec("ظ", hint = "..."),
            KeySpec("⌫", weight = 1.55f, type = KeyType.DELETE)
        ),
        bottomRow("؟123", "العربية", "،")
    )

    val arabicShiftedLetters: List<List<KeySpec>> = listOf(
        arabicNumberRow,
        listOf(
            KeySpec("َ", altChars = listOf("ً")),
            KeySpec("ً"),
            KeySpec("ُ", altChars = listOf("ٌ")),
            KeySpec("ٌ"),
            KeySpec("ِ", altChars = listOf("ٍ")),
            KeySpec("ٍ"),
            KeySpec("ْ"),
            KeySpec("ّ"),
            KeySpec("ـ"),
            KeySpec("گ"),
            KeySpec("چ"),
            KeySpec("پ")
        ),
        listOf(
            KeySpec("أ", weight = 1.08f),
            KeySpec("إ", weight = 1.08f),
            KeySpec("آ", weight = 1.08f),
            KeySpec("ڤ", weight = 1.08f),
            KeySpec("ژ", weight = 1.08f),
            KeySpec("Ai", output = "", weight = 1.44f, type = KeyType.AI_PROOFREAD),
            KeySpec("ٱ", weight = 0.90f),
            KeySpec("لأ", weight = 0.90f),
            KeySpec("لإ", weight = 0.90f),
            KeySpec("لآ", weight = 0.90f),
            KeySpec("«", weight = 0.90f),
            KeySpec("»", weight = 0.90f)
        ),
        listOf(
            KeySpec("ء"),
            KeySpec("؟"),
            KeySpec("؛"),
            KeySpec("،"),
            KeySpec("!"),
            KeySpec("."),
            KeySpec(":"),
            KeySpec("("),
            KeySpec(")"),
            KeySpec("⌫", weight = 1.55f, type = KeyType.DELETE)
        ),
        bottomRow("؟123", "العربية", "،")
    )

    val arabicSymbols1: List<List<KeySpec>> = listOf(
        arabicNumberRow,
        listOf(
            KeySpec("@"), KeySpec("#"), KeySpec("$"), KeySpec("%"),
            KeySpec("&"), KeySpec("-"), KeySpec("+"), KeySpec("("),
            KeySpec(")"), KeySpec("/")
        ),
        listOf(
            KeySpec("١"), KeySpec("٢"), KeySpec("٣"), KeySpec("٤"), KeySpec("٥"),
            KeySpec("٦"), KeySpec("٧"), KeySpec("٨"), KeySpec("٩"), KeySpec("٠")
        ),
        listOf(
            KeySpec("=\\<", weight = 1.4f, type = KeyType.ALT_SYMBOLS),
            KeySpec("*"), KeySpec("\""), KeySpec("'"), KeySpec(":"),
            KeySpec("؛"), KeySpec("،"), KeySpec("؟"), KeySpec("!"),
            KeySpec("⌫", weight = 1.45f, type = KeyType.DELETE)
        ),
        bottomRow("ب ت ث", "العربية", ".")
    )

    val englishLower: List<List<KeySpec>> = listOf(
        englishNumberRow,
        listOf(
            KeySpec("q"), KeySpec("w"), KeySpec("e"), KeySpec("r"), KeySpec("t"),
            KeySpec("y"), KeySpec("u"), KeySpec("i"), KeySpec("o"), KeySpec("p")
        ),
        listOf(
            KeySpec("a", weight = 0.864f),
            KeySpec("s", weight = 0.864f),
            KeySpec("d", weight = 0.864f),
            KeySpec("f", weight = 0.864f),
            KeySpec("g", weight = 0.864f),
            KeySpec("Ai", output = "", weight = 1.36f, type = KeyType.AI_PROOFREAD),
            KeySpec("h", weight = 1.08f),
            KeySpec("j", weight = 1.08f),
            KeySpec("k", weight = 1.08f),
            KeySpec("l", weight = 1.08f)
        ),
        listOf(
            KeySpec("⇧", weight = 1.45f, type = KeyType.SHIFT),
            KeySpec("z"), KeySpec("x"), KeySpec("c"), KeySpec("v"),
            KeySpec("b"), KeySpec("n"), KeySpec("m"),
            KeySpec("⌫", weight = 1.45f, type = KeyType.DELETE)
        ),
        bottomRow("?123", "English", ",")
    )

    val englishSymbols1: List<List<KeySpec>> = listOf(
        englishNumberRow,
        listOf(
            KeySpec("@"), KeySpec("#"), KeySpec("$"), KeySpec("_"), KeySpec("&"),
            KeySpec("-"), KeySpec("+"), KeySpec("("), KeySpec(")"), KeySpec("/")
        ),
        listOf(
            KeySpec("~"), KeySpec("`"), KeySpec("|"), KeySpec("•"), KeySpec("√"),
            KeySpec("€"), KeySpec("£"), KeySpec("¥"), KeySpec("^"), KeySpec("°")
        ),
        listOf(
            KeySpec("=\\<", weight = 1.4f, type = KeyType.ALT_SYMBOLS),
            KeySpec("*"), KeySpec("\""), KeySpec("'"), KeySpec(":"),
            KeySpec(";"), KeySpec("!"), KeySpec("?"),
            KeySpec("⌫", weight = 1.4f, type = KeyType.DELETE)
        ),
        bottomRow("ABC", "English", ".")
    )

    val commonSymbols2: List<List<KeySpec>> = listOf(
        listOf(
            KeySpec(")", altChars = listOf("»", "›", "〕", "】")),
            KeySpec("(", altChars = listOf("«", "‹", "〔", "【")),
            KeySpec("+", altChars = listOf("±", "∓", "⊕")),
            KeySpec("-", altChars = listOf("—", "–", "−", "_")),
            KeySpec("&", altChars = listOf("§", "¶", "№")),
            KeySpec("%", altChars = listOf("‰", "‱", "٪")),
            KeySpec("$", altChars = listOf("₪", "﷼", "₹", "₽", "₩")),
            KeySpec("@", altChars = listOf("#", "*", "※")),
            KeySpec("/", altChars = listOf("⁄", "÷", "¦")),
            KeySpec("•", altChars = listOf("◦", "▪", "▫", "◆", "◇", "★", "☆"))
        ),
        listOf(
            KeySpec("|", altChars = listOf("‖", "¦", "┃")),
            KeySpec("~", altChars = listOf("≈", "≃", "≅", "˜")),
            KeySpec("`", altChars = listOf("´", "‘", "’", "“", "”", "„")),
            KeySpec("÷", altChars = listOf("½", "¼", "¾", "⅓", "⅔")),
            KeySpec("×", altChars = listOf("✕", "✖", "✗", "✘")),
            KeySpec("π", altChars = listOf("∞", "µ", "Ω", "Σ", "∆", "α", "β")),
            KeySpec("√", altChars = listOf("∛", "∜", "∫", "∑")),
            KeySpec("=", altChars = listOf("≠", "≈", "≡", "≤", "≥")),
            KeySpec("°", altChars = listOf("℃", "℉", "′", "″")),
            KeySpec("^", altChars = listOf("²", "³", "¹", "⁰", "↑", "↓"))
        ),
        listOf(
            KeySpec("}", altChars = listOf("»", "》", "】")),
            KeySpec("{", altChars = listOf("«", "《", "【")),
            KeySpec("\\", altChars = listOf("/", "|", "—")),
            KeySpec("£", altChars = listOf("₤", "₺", "د.ع")),
            KeySpec("¢", altChars = listOf("₵", "₡")),
            KeySpec("€", altChars = listOf("£", "¥", "$", "﷼")),
            KeySpec("¥", altChars = listOf("₩", "₹", "₽")),
            KeySpec("ء", altChars = listOf("أ", "إ", "آ", "ؤ", "ئ", "َ", "ً", "ُ", "ٌ", "ِ", "ٍ", "ْ", "ّ")),
            KeySpec("™", altChars = listOf("℠", "℗")),
            KeySpec("®", altChars = listOf("©", "™"))
        ),
        listOf(
            KeySpec("123", weight = 1.35f, type = KeyType.ALT_SYMBOLS),
            KeySpec("©", altChars = listOf("®", "™", "§")),
            KeySpec("[", altChars = listOf("【", "〔", "«")),
            KeySpec("]", altChars = listOf("】", "〕", "»")),
            KeySpec("<", altChars = listOf("≤", "«", "‹", "←")),
            KeySpec(">", altChars = listOf("≥", "»", "›", "→")),
            KeySpec("ـ", altChars = listOf("َ", "ً", "ُ", "ٌ", "ِ", "ٍ", "ْ", "ّ")),
            KeySpec("✓", altChars = listOf("✔", "✗", "★", "♥", "♦", "♣", "♠")),
            KeySpec("⌫", weight = 1.35f, type = KeyType.DELETE)
        ),
        bottomRow("ABC", "English", ".")
    )

    val englishUpper: List<List<KeySpec>> = englishLower.mapIndexed { rowIdx, row ->
        if (rowIdx == 0 || rowIdx == 4) row else row.map { key ->
            if (key.type == KeyType.CHAR) {
                key.copy(label = key.label.uppercase(), output = key.output.uppercase())
            } else key
        }
    }

    private val symbols2Arabic: List<List<KeySpec>> = commonSymbols2.toMutableList().apply {
        this[4] = bottomRow(symbolsLabel = "ب ت ث", spaceLabel = "العربية", commaChar = ".")
    }

    private val symbols2English: List<List<KeySpec>> = commonSymbols2.toMutableList().apply {
        this[4] = bottomRow(symbolsLabel = "ABC", spaceLabel = "English", commaChar = ".")
    }

    private val dialpadArabic: List<List<KeySpec>> = buildDialpadNumbers(KeyboardLanguage.ARABIC, replaceSettingsWithAi = false)
    private val dialpadEnglish: List<List<KeySpec>> = buildDialpadNumbers(KeyboardLanguage.ENGLISH, replaceSettingsWithAi = false)
    private val dialpadArabicBottomAi: List<List<KeySpec>> = buildDialpadNumbers(KeyboardLanguage.ARABIC, replaceSettingsWithAi = true)
    private val dialpadEnglishBottomAi: List<List<KeySpec>> = buildDialpadNumbers(KeyboardLanguage.ENGLISH, replaceSettingsWithAi = true)

    private fun buildDialpadNumbers(
        language: KeyboardLanguage,
        replaceSettingsWithAi: Boolean
    ): List<List<KeySpec>> {
        val isArabic = language == KeyboardLanguage.ARABIC
        val commaChar = if (isArabic) "،" else ","
        val returnLabel = if (isArabic) "ب ت ث" else "ABC"
        val spaceLabel = if (isArabic) "العربية" else "English"
        return listOf(
            listOf(
                KeySpec("-", weight = 0.85f),
                KeySpec("1", hint = if (isArabic) "١" else "", altChars = listOf("١"), weight = 1.25f),
                KeySpec("2", hint = if (isArabic) "٢" else "ABC", altChars = listOf("٢"), weight = 1.25f),
                KeySpec("3", hint = if (isArabic) "٣" else "DEF", altChars = listOf("٣"), weight = 1.25f),
                KeySpec("+", weight = 0.85f)
            ),
            listOf(
                KeySpec("/", weight = 0.85f),
                KeySpec("4", hint = if (isArabic) "٤" else "GHI", altChars = listOf("٤"), weight = 1.25f),
                KeySpec("5", hint = if (isArabic) "٥" else "JKL", altChars = listOf("٥"), weight = 1.25f),
                KeySpec("6", hint = if (isArabic) "٦" else "MNO", altChars = listOf("٦"), weight = 1.25f),
                KeySpec(":", weight = 0.85f)
            ),
            listOf(
                KeySpec("!@#", weight = 0.85f, type = KeyType.ALT_SYMBOLS),
                KeySpec("7", hint = if (isArabic) "٧" else "PQRS", altChars = listOf("٧"), weight = 1.25f),
                KeySpec("8", hint = if (isArabic) "٨" else "TUV", altChars = listOf("٨"), weight = 1.25f),
                KeySpec("9", hint = if (isArabic) "٩" else "WXYZ", altChars = listOf("٩"), weight = 1.25f),
                KeySpec("⌫", weight = 0.85f, type = KeyType.DELETE)
            ),
            listOf(
                KeySpec(commaChar, weight = 0.85f),
                KeySpec("*", weight = 1.25f),
                KeySpec("0", hint = if (isArabic) "٠" else "+", altChars = listOf("٠", "+"), weight = 1.25f),
                KeySpec("#", weight = 1.25f),
                KeySpec(".", weight = 0.85f)
            ),
            bottomRow(returnLabel, spaceLabel, commaChar, replaceSettingsWithAi = replaceSettingsWithAi)
        )
    }

    private data class LayoutCacheKey(
        val language: KeyboardLanguage,
        val layer: KeyboardLayer,
        val shifted: Boolean,
        val showNumberRow: Boolean,
        val aiButtonPosition: AiButtonPosition
    )

    private fun replaceBottomSettingsWithAi(rows: List<List<KeySpec>>): List<List<KeySpec>> {
        if (rows.isEmpty()) return rows
        val lastRow = rows.last()
        val settingsIdx = lastRow.indexOfFirst { it.type == KeyType.SETTINGS }
        if (settingsIdx < 0) return rows
        val updatedLast = lastRow.toMutableList().apply {
            this[settingsIdx] = aiProofreadBottomRowKey
        }
        return rows.dropLast(1) + listOf(updatedLast)
    }

    private fun buildRowsFor(key: LayoutCacheKey): List<List<KeySpec>> {
        val isArabic = key.language == KeyboardLanguage.ARABIC
        val replaceBottomSettings = key.aiButtonPosition == AiButtonPosition.BOTTOM_SETTINGS_SLOT
        if (key.layer == KeyboardLayer.NUMBERS) {
            return if (replaceBottomSettings) {
                if (isArabic) dialpadArabicBottomAi else dialpadEnglishBottomAi
            } else {
                dialpadNumbers(key.language)
            }
        }

        val baseRows = when (key.layer) {
            KeyboardLayer.NUMBERS -> dialpadNumbers(key.language)
            KeyboardLayer.SYMBOLS_2 -> {
                val base = if (isArabic) symbols2Arabic else symbols2English
                if (replaceBottomSettings) replaceBottomSettingsWithAi(base) else base
            }
            KeyboardLayer.SYMBOLS_1 -> {
                var base = if (isArabic) arabicSymbols1 else englishSymbols1
                if (key.aiButtonPosition == AiButtonPosition.NUMBER_ROW && base.size >= 5) {
                    val numberRow = if (isArabic) arabicNumberRowWithAi else englishNumberRowWithAi
                    base = listOf(numberRow) + base.drop(1)
                }
                if (replaceBottomSettings) replaceBottomSettingsWithAi(base) else base
            }
            KeyboardLayer.LETTERS -> {
                var base = if (isArabic) {
                    if (key.shifted) arabicShiftedLetters else arabicLetters
                } else {
                    if (key.shifted) englishUpper else englishLower
                }
                if (key.aiButtonPosition != AiButtonPosition.CENTER_LETTERS && base.size >= 5) {
                    val numberRow = if (key.aiButtonPosition == AiButtonPosition.NUMBER_ROW) {
                        if (isArabic) arabicNumberRowWithAi else englishNumberRowWithAi
                    } else {
                        base[0]
                    }
                    val middleRow = if (isArabic) {
                        if (key.shifted) arabicShiftedMiddleRowPlain else arabicMiddleRowPlain
                    } else {
                        if (key.shifted) englishUpperMiddleRowPlain else englishLowerMiddleRowPlain
                    }
                    base = listOf(numberRow, base[1], middleRow, base[3], base[4])
                }
                if (replaceBottomSettings) replaceBottomSettingsWithAi(base) else base
            }
        }

        return if (!key.showNumberRow && key.layer == KeyboardLayer.LETTERS && baseRows.size >= 5) {
            baseRows.drop(1)
        } else {
            baseRows
        }
    }

    private val cachedLayouts: Map<LayoutCacheKey, List<List<KeySpec>>> = buildMap {
        for (lang in KeyboardLanguage.entries) {
            for (layer in KeyboardLayer.entries) {
                for (shifted in listOf(false, true)) {
                    for (showNum in listOf(true, false)) {
                        for (pos in AiButtonPosition.entries) {
                            val cacheKey = LayoutCacheKey(lang, layer, shifted, showNum, pos)
                            put(cacheKey, buildRowsFor(cacheKey))
                        }
                    }
                }
            }
        }
    }

    fun dialpadNumbers(language: KeyboardLanguage): List<List<KeySpec>> {
        return if (language == KeyboardLanguage.ARABIC) dialpadArabic else dialpadEnglish
    }

    fun warmUp() {
        // Trigger static initialization off-thread before IME first draw
        arabicLetters.size + englishLower.size + englishUpper.size + dialpadArabic.size + cachedLayouts.size
    }

    fun rowsFor(
        language: KeyboardLanguage,
        layer: KeyboardLayer,
        shiftState: ShiftState,
        showNumberRow: Boolean = true,
        aiButtonPosition: AiButtonPosition = AiButtonPosition.BOTTOM_SETTINGS_SLOT
    ): List<List<KeySpec>> {
        val key = LayoutCacheKey(
            language = language,
            layer = layer,
            shifted = shiftState != ShiftState.OFF,
            showNumberRow = showNumberRow,
            aiButtonPosition = aiButtonPosition
        )
        return cachedLayouts[key] ?: buildRowsFor(key)
    }
}
