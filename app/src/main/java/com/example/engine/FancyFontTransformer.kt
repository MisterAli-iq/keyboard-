package com.example.engine

enum class FancyFontStyle(
    val code: String,
    val labelAr: String,
    val previewSample: String
) {
    OFF("off", "عادي", "أبجد Abc"),
    ARABIC_KASHIDA("kashida", "ممدود أنيق", "مـرحـبـا"),
    ARABIC_ORNATE("ornate", "مزخرف ملكي", "مـٰـرحـٰـبـا"),
    LATIN_BOLD_SERIF("bold_serif", "عريض فاخر", "𝐌𝐫. 𝐊𝐞𝐲"),
    LATIN_SCRIPT("script", "خط يد أنيق", "𝓜𝓻. 𝓚𝓮𝔂"),
    LATIN_BUBBLE("bubble", "دائري مميز", "Ⓜⓡ Ⓚⓔⓨ"),
    LATIN_MONOSPACE("monospace", "تقني عصري", "𝙼𝚛. 𝙺𝚎𝚢");

    companion object {
        fun fromCode(code: String?): FancyFontStyle =
            entries.firstOrNull { it.code == code } ?: OFF
    }
}

/**
 * Transforms Arabic and Latin text in real time into clean, Unicode-compliant decorative styles.
 * Respects Arabic dual-joining vs right-joining letter rules so kashida/ornaments never break script cursive flow.
 */
object FancyFontTransformer {

    // Arabic letters that connect to the following letter (dual-joining)
    private val arabicLeftConnecting = setOf(
        'ب', 'ت', 'ث', 'ج', 'ح', 'خ', 'س', 'ش', 'ص', 'ض', 'ط', 'ظ',
        'ع', 'غ', 'ف', 'ق', 'ك', 'ل', 'م', 'ن', 'ه', 'ي', 'ئ', 'پ', 'چ', 'گ', 'ڤ'
    )

    private val arabicLetters = setOf(
        'ا', 'أ', 'إ', 'آ', 'ب', 'ت', 'ث', 'ج', 'ح', 'خ', 'د', 'ذ', 'ر', 'ز',
        'س', 'ش', 'ص', 'ض', 'ط', 'ظ', 'ع', 'غ', 'ف', 'ق', 'ك', 'ل', 'م', 'ن',
        'ه', 'و', 'ي', 'ى', 'ة', 'ئ', 'ؤ', 'پ', 'چ', 'گ', 'ڤ'
    )

    fun transformText(input: String, style: FancyFontStyle): String {
        if (style == FancyFontStyle.OFF || input.isEmpty()) return input
        return when (style) {
            FancyFontStyle.OFF -> input
            FancyFontStyle.ARABIC_KASHIDA -> transformKashida(input, ornateMark = false)
            FancyFontStyle.ARABIC_ORNATE -> transformKashida(input, ornateMark = true)
            FancyFontStyle.LATIN_BOLD_SERIF -> transformMixed(input, latinMode = LatinStyle.BOLD_SERIF, arabicMode = ArabicStyle.KASHIDA)
            FancyFontStyle.LATIN_SCRIPT -> transformMixed(input, latinMode = LatinStyle.BOLD_SCRIPT, arabicMode = ArabicStyle.ORNATE)
            FancyFontStyle.LATIN_BUBBLE -> transformBubble(input)
            FancyFontStyle.LATIN_MONOSPACE -> transformMixed(input, latinMode = LatinStyle.MONOSPACE, arabicMode = ArabicStyle.NONE)
        }
    }

    /**
     * Transforms a single character live as the user types (when not composing a multi-char Arabic word).
     */
    fun transformSingleKey(charText: String, style: FancyFontStyle): String {
        if (style == FancyFontStyle.OFF || charText.isEmpty()) return charText
        if (charText.length == 1 && charText[0] in '\u0600'..'\u06FF') {
            return when (style) {
                FancyFontStyle.ARABIC_KASHIDA -> {
                    val ch = charText[0]
                    if (ch in arabicLeftConnecting) "${ch}ـ" else charText
                }
                FancyFontStyle.ARABIC_ORNATE -> {
                    val ch = charText[0]
                    if (ch in arabicLeftConnecting) "${ch}ـٰـ" else charText
                }
                else -> charText
            }
        }
        return transformText(charText, style)
    }

    private enum class LatinStyle { BOLD_SERIF, BOLD_SCRIPT, MONOSPACE }
    private enum class ArabicStyle { NONE, KASHIDA, ORNATE }

    private fun transformKashida(input: String, ornateMark: Boolean): String {
        val sb = StringBuilder(input.length * 2)
        for (i in input.indices) {
            val ch = input[i]
            val next = input.getOrNull(i + 1)
            when {
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' -> {
                    val style = if (ornateMark) LatinStyle.BOLD_SCRIPT else LatinStyle.BOLD_SERIF
                    sb.append(mapLatinChar(ch, style))
                }
                ch in arabicLeftConnecting && next != null && next in arabicLetters -> {
                    sb.append(ch)
                    if (ornateMark) {
                        sb.append("ـٰـ")
                    } else {
                        sb.append('ـ')
                    }
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun transformMixed(input: String, latinMode: LatinStyle, arabicMode: ArabicStyle): String {
        val sb = StringBuilder(input.length * 2)
        for (i in input.indices) {
            val ch = input[i]
            val next = input.getOrNull(i + 1)
            when {
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' -> {
                    sb.append(mapLatinChar(ch, latinMode))
                }
                arabicMode != ArabicStyle.NONE && ch in arabicLeftConnecting && next != null && next in arabicLetters -> {
                    sb.append(ch)
                    sb.append(if (arabicMode == ArabicStyle.ORNATE) "ـٰـ" else "ـ")
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun transformBubble(input: String): String {
        val sb = StringBuilder(input.length * 2)
        val hasArabicWord = input.any { it in arabicLetters }
        val isSingleWord = input.isNotBlank() && !input.contains(' ')
        if (hasArabicWord && isSingleWord && input.length >= 2) {
            return "『$input』"
        }
        for (ch in input) {
            when (ch) {
                in 'A'..'Z' -> sb.append((0x24B6 + (ch - 'A')).toChar())
                in 'a'..'z' -> sb.append((0x24D0 + (ch - 'a')).toChar())
                '0' -> sb.append('\u24EA')
                in '1'..'9' -> sb.append((0x2460 + (ch - '1')).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun mapLatinChar(ch: Char, style: LatinStyle): String {
        val codePoint = when (style) {
            LatinStyle.BOLD_SERIF -> when (ch) {
                in 'A'..'Z' -> 0x1D400 + (ch - 'A')
                in 'a'..'z' -> 0x1D41A + (ch - 'a')
                in '0'..'9' -> 0x1D7CE + (ch - '0')
                else -> ch.code
            }
            LatinStyle.BOLD_SCRIPT -> when (ch) {
                in 'A'..'Z' -> 0x1D4D0 + (ch - 'A')
                in 'a'..'z' -> 0x1D4EA + (ch - 'a')
                in '0'..'9' -> 0x1D7CE + (ch - '0')
                else -> ch.code
            }
            LatinStyle.MONOSPACE -> when (ch) {
                in 'A'..'Z' -> 0x1D670 + (ch - 'A')
                in 'a'..'z' -> 0x1D68A + (ch - 'a')
                in '0'..'9' -> 0x1D7F6 + (ch - '0')
                else -> ch.code
            }
        }
        return String(Character.toChars(codePoint))
    }
}
