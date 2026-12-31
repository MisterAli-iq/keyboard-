package com.example.ime

/**
 * Deletes complete Unicode grapheme clusters (surrogate pairs, variation selectors,
 * skin tone modifiers, keycaps, regional indicator flag pairs, tag sequences, and ZWJ chains)
 * so deleting emojis never leaves unpaired surrogates (rendering as replacement character '\uFFFD').
 */
object TextDeletionHelper {

    fun dropLastGrapheme(text: String): String {
        if (text.isEmpty()) return text
        val removeLen = trailingGraphemeLength(text)
        return text.dropLast(removeLen.coerceAtMost(text.length))
    }

    fun dropLastWord(text: String): String {
        if (text.isEmpty()) return text
        val removeLen = trailingWordLength(text)
        return text.dropLast(removeLen.coerceAtMost(text.length))
    }

    /**
     * Computes the number of UTF-16 code units to remove when deleting one whole word before the cursor.
     * Skips trailing horizontal spaces, then removes either a full word (Arabic/Latin letters, digits, diacritics),
     * a punctuation run, or a single complete emoji grapheme cluster.
     */
    fun trailingWordLength(text: CharSequence): Int {
        val len = text.length
        if (len == 0) return 0

        var idx = len
        // Handle newline as its own unit
        if (text[idx - 1] == '\n') {
            return if (idx >= 2 && text[idx - 2] == '\r') 2 else 1
        }

        // Skip trailing horizontal whitespace
        while (idx > 0 && isHorizontalSpace(text[idx - 1])) {
            idx--
        }
        if (idx == 0) return len

        val lastCp = Character.codePointBefore(text, idx)
        if (isWordCodePoint(lastCp)) {
            while (idx > 0) {
                val cp = Character.codePointBefore(text, idx)
                if (isWordCodePoint(cp)) {
                    idx -= Character.charCount(cp)
                } else {
                    break
                }
            }
            return (len - idx).coerceAtLeast(1)
        }

        // If trailing token is an emoji/surrogate cluster, delete the full grapheme cleanly
        val sub = text.subSequence(0, idx)
        val graphemeLen = trailingGraphemeLength(sub)
        if (graphemeLen > 1 || lastCp > 0x2000 && !isPunctuationCodePoint(lastCp)) {
            idx -= graphemeLen
            return (len - idx).coerceAtLeast(1)
        }

        // Otherwise consume contiguous punctuation characters
        while (idx > 0) {
            val cp = Character.codePointBefore(text, idx)
            if (isPunctuationCodePoint(cp)) {
                idx -= Character.charCount(cp)
            } else {
                break
            }
        }
        return (len - idx).coerceAtLeast(1)
    }

    private fun isHorizontalSpace(ch: Char): Boolean =
        ch == ' ' || ch == '\t' || ch == '\u00A0'

    private fun isWordCodePoint(cp: Int): Boolean {
        if (Character.isLetterOrDigit(cp)) return true
        if (cp == '_'.code || cp == '\u0640'.code) return true
        val type = Character.getType(cp)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt()
    }

    private fun isPunctuationCodePoint(cp: Int): Boolean {
        val type = Character.getType(cp)
        return type == Character.CONNECTOR_PUNCTUATION.toInt() ||
            type == Character.DASH_PUNCTUATION.toInt() ||
            type == Character.START_PUNCTUATION.toInt() ||
            type == Character.END_PUNCTUATION.toInt() ||
            type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.OTHER_PUNCTUATION.toInt()
    }

    fun trailingGraphemeLength(text: CharSequence): Int {
        val len = text.length
        if (len == 0) return 0

        var idx = len
        val lastCp = Character.codePointBefore(text, idx)
        idx -= Character.charCount(lastCp)

        // Windows CRLF pair
        if (lastCp == '\n'.code && idx > 0 && text[idx - 1] == '\r') {
            return 2
        }

        // Emoji tag sequences ending in CANCEL TAG (U+E007F), e.g., subdivision flags
        if (lastCp == 0xE007F) {
            while (idx > 0) {
                val cp = Character.codePointBefore(text, idx)
                idx -= Character.charCount(cp)
                if (cp !in 0xE0020..0xE007E) {
                    break
                }
            }
            return (len - idx).coerceAtLeast(1)
        }

        // Regional Indicator flag pairs (U+1F1E6..U+1F1FF), e.g., 🇮🇶
        if (isRegionalIndicator(lastCp)) {
            var riCount = 1
            var scan = idx
            while (scan > 0) {
                val cp = Character.codePointBefore(text, scan)
                if (isRegionalIndicator(cp)) {
                    riCount++
                    scan -= Character.charCount(cp)
                } else {
                    break
                }
            }
            if (riCount >= 2 && riCount % 2 == 0) {
                val prevCp = Character.codePointBefore(text, idx)
                idx -= Character.charCount(prevCp)
            }
            return (len - idx).coerceAtLeast(1)
        }

        var currentStart = idx
        var lastConsumed = lastCp

        // Consume trailing variation selectors, keycaps, enclosing marks, and skin tone modifiers back to base
        while (currentStart > 0 && isEmojiTrailingExtend(lastConsumed)) {
            val prev = Character.codePointBefore(text, currentStart)
            currentStart -= Character.charCount(prev)
            lastConsumed = prev
        }

        // Consume ZWJ (U+200D) chains connecting multiple emoji components
        while (currentStart > 0) {
            val before = Character.codePointBefore(text, currentStart)
            if (before == 0x200D) {
                currentStart -= Character.charCount(before)
                if (currentStart > 0) {
                    var componentBase = Character.codePointBefore(text, currentStart)
                    currentStart -= Character.charCount(componentBase)
                    while (currentStart > 0 && isEmojiTrailingExtend(componentBase)) {
                        componentBase = Character.codePointBefore(text, currentStart)
                        currentStart -= Character.charCount(componentBase)
                    }
                    lastConsumed = componentBase
                    continue
                }
            }
            break
        }

        return (len - currentStart).coerceAtLeast(1)
    }

    /**
     * Computes the UTF-16 code unit length of the leading Unicode grapheme cluster in [text]
     * (preserving surrogate pairs, Fitzpatrick skin-tone modifiers, ZWJ chains, flag pairs, and variation selectors).
     */
    fun leadingGraphemeLength(text: CharSequence): Int {
        val len = text.length
        if (len == 0) return 0

        val firstCp = Character.codePointAt(text, 0)
        var idx = Character.charCount(firstCp)

        // Windows CRLF pair
        if (firstCp == '\r'.code && idx < len && text[idx] == '\n') {
            return 2
        }

        // Regional Indicator flag pairs (e.g., 🇮🇶)
        if (isRegionalIndicator(firstCp) && idx < len) {
            val nextCp = Character.codePointAt(text, idx)
            if (isRegionalIndicator(nextCp)) {
                return idx + Character.charCount(nextCp)
            }
            return idx
        }

        // Consume emoji tag sequence (subdivision flags)
        if (idx < len && Character.codePointAt(text, idx) in 0xE0020..0xE007E) {
            while (idx < len) {
                val cp = Character.codePointAt(text, idx)
                idx += Character.charCount(cp)
                if (cp == 0xE007F) break
                if (cp !in 0xE0020..0xE007E) {
                    idx -= Character.charCount(cp)
                    break
                }
            }
            return idx.coerceAtLeast(1)
        }

        // Consume trailing variation selectors, keycaps, enclosing marks, and skin tone modifiers
        while (idx < len) {
            val cp = Character.codePointAt(text, idx)
            if (isEmojiTrailingExtend(cp)) {
                idx += Character.charCount(cp)
            } else {
                break
            }
        }

        // Consume ZWJ (U+200D) chains connecting emoji components
        while (idx < len) {
            val cp = Character.codePointAt(text, idx)
            if (cp == 0x200D) {
                val afterZwj = idx + Character.charCount(cp)
                if (afterZwj < len) {
                    idx = afterZwj
                    val nextBase = Character.codePointAt(text, idx)
                    idx += Character.charCount(nextBase)
                    while (idx < len) {
                        val ext = Character.codePointAt(text, idx)
                        if (isEmojiTrailingExtend(ext)) {
                            idx += Character.charCount(ext)
                        } else {
                            break
                        }
                    }
                    continue
                }
            }
            break
        }

        return idx.coerceAtLeast(1)
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isEmojiTrailingExtend(cp: Int): Boolean {
        return cp == 0xFE0E ||
            cp == 0xFE0F ||
            cp == 0x20E3 ||
            cp in 0x1F3FB..0x1F3FF ||
            Character.getType(cp) == Character.ENCLOSING_MARK.toInt()
    }
}
