package com.example.ime

/**
 * Pure helper that keeps the IME's local composing buffer strictly synchronized with the
 * host editor's cursor position and composing span, preventing mid-text edits from sticking
 * or hijacking subsequent typing when the user moves the cursor to the end (or anywhere else).
 */
object ComposingSyncHelper {
    enum class SelectionComposingAction {
        KEEP,
        FINISH_AND_CLEAR
    }

    /**
     * Evaluates an Android `onUpdateSelection` event and returns whether the IME must finish
     * the host editor's composing span and clear its local composing buffer.
     */
    fun evaluateSelectionUpdate(
        hasLocalComposing: Boolean,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
        textBeforeCursor: CharSequence?,
        expectedDisplayComposing: String
    ): SelectionComposingAction {
        // User selected a range of text -> composing must end immediately
        if (newSelStart != newSelEnd) {
            return if (hasLocalComposing || candidatesStart >= 0 || candidatesEnd >= 0) {
                SelectionComposingAction.FINISH_AND_CLEAR
            } else {
                SelectionComposingAction.KEEP
            }
        }

        // Host reports an active composing span [candidatesStart, candidatesEnd].
        // During normal typing, the cursor sits exactly at candidatesEnd.
        // If the cursor moved anywhere else (e.g., user tapped the end of the text after editing the middle),
        // we MUST finish the old composing span so subsequent typing goes to the new cursor position!
        if (candidatesStart >= 0 && candidatesEnd >= 0) {
            if (newSelStart != candidatesEnd || newSelEnd != candidatesEnd) {
                return SelectionComposingAction.FINISH_AND_CLEAR
            }
            // Even if cursor is at candidatesEnd, if we have a local composing word whose length doesn't
            // match and the text immediately before the cursor no longer ends with it, clear safely.
            if (hasLocalComposing &&
                expectedDisplayComposing.isNotEmpty() &&
                textBeforeCursor != null &&
                !textBeforeCursor.toString().endsWith(expectedDisplayComposing)
            ) {
                return SelectionComposingAction.FINISH_AND_CLEAR
            }
            return SelectionComposingAction.KEEP
        }

        // No composing span reported by the host (candidatesStart == -1 && candidatesEnd == -1).
        if (hasLocalComposing && expectedDisplayComposing.isNotEmpty() && textBeforeCursor != null) {
            if (!textBeforeCursor.toString().endsWith(expectedDisplayComposing)) {
                return SelectionComposingAction.FINISH_AND_CLEAR
            }
        }

        return SelectionComposingAction.KEEP
    }

    /**
     * Defensive pre-edit check: if the host moved the cursor silently without delivering
     * `onUpdateSelection`, verify that the text immediately preceding the cursor still matches
     * the last displayed composing text before extending or deleting from the composing buffer.
     */
    fun isComposingDesyncedBeforeEdit(
        expectedDisplayComposing: String,
        textBeforeCursor: CharSequence?
    ): Boolean {
        if (expectedDisplayComposing.isEmpty()) return false
        if (textBeforeCursor == null) return false
        return textBeforeCursor.toString() != expectedDisplayComposing
    }

    /**
     * Returns true when the cursor sits directly before another word character (mid-word edit),
     * so auto-correct should not corrupt a partial word fragment.
     */
    fun isMidWordEdit(textAfterCursor: CharSequence?): Boolean {
        if (textAfterCursor.isNullOrEmpty()) return false
        return isWordChar(textAfterCursor[0])
    }

    data class SuggestionReplacementPlan(
        val deleteBefore: Int,
        val deleteAfter: Int,
        val appendTrailingSpace: Boolean,
        val prependLeadingSpace: Boolean = false
    )

    data class CursorWordContext(
        val currentWord: String,
        val previousWord: String
    )

    fun isWordChar(ch: Char): Boolean {
        if (ch.isLetter()) return true
        val code = ch.code
        return code in 0x064B..0x065F || code == 0x0670 || code == 0x0640
    }

    private fun isWordCharInContext(text: CharSequence, index: Int): Boolean {
        val ch = text[index]
        if (isWordChar(ch)) return true
        if ((ch == '\'' || ch == '’') && index > 0 && isWordChar(text[index - 1])) {
            return true
        }
        return false
    }

    /**
     * Counts how many characters immediately before the cursor belong to the active word currently
     * being typed (even if the host dropped the composing span or the user backspaced into an
     * already-committed word). Also handles fancy-font display composing prefixes.
     */
    fun trailingWordLength(
        textBeforeCursor: String,
        lastDisplayedComposing: String = ""
    ): Int {
        if (textBeforeCursor.isEmpty()) return 0

        if (lastDisplayedComposing.isNotEmpty() && textBeforeCursor.endsWith(lastDisplayedComposing)) {
            var idx = textBeforeCursor.length - lastDisplayedComposing.length
            while (idx > 0 && isWordCharInContext(textBeforeCursor, idx - 1)) {
                idx--
            }
            return textBeforeCursor.length - idx
        }

        var idx = textBeforeCursor.length
        while (idx > 0 && isWordCharInContext(textBeforeCursor, idx - 1)) {
            idx--
        }
        return textBeforeCursor.length - idx
    }

    /**
     * Counts leading word characters immediately after the cursor (used when replacing a word
     * while the cursor is placed in the middle of that word).
     */
    fun leadingWordLength(textAfterCursor: String): Int {
        if (textAfterCursor.isEmpty()) return 0
        var idx = 0
        while (idx < textAfterCursor.length && isWordChar(textAfterCursor[idx])) {
            idx++
        }
        return idx
    }

    /**
     * Extracts the active word currently attached to the cursor (if any) and the previous word
     * before it, so suggestions stay accurate both during active composing and after backspacing
     * or tapping at the end of an already-committed word.
     */
    fun extractCursorWordContext(
        textBeforeCursor: String,
        composingWord: String,
        lastDisplayedComposing: String = ""
    ): CursorWordContext {
        if (textBeforeCursor.isEmpty()) {
            return CursorWordContext(currentWord = composingWord, previousWord = "")
        }

        val trailingLen = trailingWordLength(textBeforeCursor, lastDisplayedComposing)
        if (trailingLen > 0) {
            val wordStart = textBeforeCursor.length - trailingLen
            val rawActive = textBeforeCursor.substring(wordStart)
            // When fancy font transformed composing text, keep the clean raw composingWord if it's the whole token
            val activeWord = if (
                composingWord.isNotEmpty() &&
                lastDisplayedComposing.isNotEmpty() &&
                rawActive == lastDisplayedComposing
            ) {
                composingWord
            } else {
                rawActive
            }
            val beforeWord = textBeforeCursor.substring(0, wordStart).trimEnd()
            val prevWord = beforeWord
                .substringAfterLast(' ')
                .substringAfterLast('\n')
                .substringAfterLast('\t')
                .trim()
            return CursorWordContext(currentWord = activeWord, previousWord = prevWord)
        }

        val trimmed = textBeforeCursor.trimEnd()
        val prevWord = trimmed
            .substringAfterLast(' ')
            .substringAfterLast('\n')
            .substringAfterLast('\t')
            .trim()
        return CursorWordContext(currentWord = "", previousWord = prevWord)
    }

    /**
     * Computes exact surrounding deletion counts when the user taps a suggestion chip.
     * - For local word completions/corrections (`preserveCurrentWord = false`), replaces the active
     *   typed word cleanly.
     * - For AI suggestions (`preserveCurrentWord = true`), preserves the current word untouched and
     *   appends the AI suggestion after it (inserting a leading space if needed).
     */
    fun computeSuggestionReplacement(
        textBeforeCursor: String,
        textAfterCursor: String,
        composingWord: String,
        lastDisplayedComposing: String,
        replaceBeforeComposingChars: Int,
        preserveCurrentWord: Boolean = false
    ): SuggestionReplacementPlan {
        if (preserveCurrentWord) {
            val hasNonSpaceBefore = when {
                textBeforeCursor.isNotEmpty() -> !textBeforeCursor.last().isWhitespace()
                lastDisplayedComposing.isNotEmpty() -> !lastDisplayedComposing.last().isWhitespace()
                composingWord.isNotEmpty() -> !composingWord.last().isWhitespace()
                else -> false
            }
            return SuggestionReplacementPlan(
                deleteBefore = 0,
                deleteAfter = 0,
                appendTrailingSpace = !textAfterCursor.startsWith(' '),
                prependLeadingSpace = hasNonSpaceBefore
            )
        }

        if (replaceBeforeComposingChars > 0) {
            val activeLen = when {
                lastDisplayedComposing.isNotEmpty() && textBeforeCursor.endsWith(lastDisplayedComposing) ->
                    lastDisplayedComposing.length
                textBeforeCursor.isNotEmpty() ->
                    trailingWordLength(textBeforeCursor, lastDisplayedComposing)
                else ->
                    composingWord.length
            }
            val totalBefore = activeLen + replaceBeforeComposingChars
            val safeBefore = if (textBeforeCursor.isNotEmpty()) {
                totalBefore.coerceAtMost(textBeforeCursor.length)
            } else {
                totalBefore
            }
            val appendSpace = !textAfterCursor.startsWith(' ')
            return SuggestionReplacementPlan(
                deleteBefore = safeBefore,
                deleteAfter = 0,
                appendTrailingSpace = appendSpace
            )
        }

        val trailingLen = trailingWordLength(textBeforeCursor, lastDisplayedComposing)
        if (trailingLen > 0) {
            val leadingAfterLen = leadingWordLength(textAfterCursor)
            val remainingAfter = if (leadingAfterLen > 0) {
                textAfterCursor.substring(leadingAfterLen)
            } else {
                textAfterCursor
            }
            return SuggestionReplacementPlan(
                deleteBefore = trailingLen,
                deleteAfter = leadingAfterLen,
                appendTrailingSpace = !remainingAfter.startsWith(' ')
            )
        }

        if (lastDisplayedComposing.isNotEmpty() && textBeforeCursor.isEmpty()) {
            return SuggestionReplacementPlan(
                deleteBefore = lastDisplayedComposing.length,
                deleteAfter = 0,
                appendTrailingSpace = !textAfterCursor.startsWith(' ')
            )
        }

        return SuggestionReplacementPlan(
            deleteBefore = 0,
            deleteAfter = 0,
            appendTrailingSpace = !textAfterCursor.startsWith(' ')
        )
    }

    /**
     * When Backspace is pressed immediately after a text shortcut expanded, returns the exact
     * length of the full expanded shortcut text to delete in one press (or 0 if the cursor no
     * longer sits immediately after that expansion).
     */
    fun computeShortcutBackspaceDeleteLength(
        textBeforeCursor: String,
        lastInsertedText: String,
        lastExpansionCore: String
    ): Int {
        if (textBeforeCursor.isEmpty()) return 0
        if (lastInsertedText.isNotEmpty() && textBeforeCursor.endsWith(lastInsertedText)) {
            return lastInsertedText.length
        }
        if (lastExpansionCore.isNotEmpty() && textBeforeCursor.endsWith(lastExpansionCore)) {
            return lastExpansionCore.length
        }
        return 0
    }

    /**
     * When Backspace is pressed immediately after an auto-correction committed on Space or
     * punctuation, returns the exact length of `correctedDisplay + separator` (or `correctedDisplay`
     * if the host trimmed the separator) to replace with the user's original typed word, or 0 if
     * the cursor no longer sits immediately after that correction.
     */
    fun computeAutoCorrectUndoDeleteLength(
        textBeforeCursor: String,
        correctedDisplay: String,
        separator: String
    ): Int {
        if (textBeforeCursor.isEmpty() || correctedDisplay.isEmpty()) return 0
        val combined = correctedDisplay + separator
        if (combined.isNotEmpty() && textBeforeCursor.endsWith(combined)) {
            return combined.length
        }
        if (separator.isNotEmpty() && textBeforeCursor.endsWith(correctedDisplay)) {
            return correctedDisplay.length
        }
        return 0
    }
}
