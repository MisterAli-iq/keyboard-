package com.example.engine

import androidx.compose.runtime.Immutable
import java.util.UUID

/**
 * User-configurable text shortcut mapping a short trigger (single-word or multi-word, e.g. "يا الله" or "هاذه")
 * to its full expanded replacement text (e.g. "يااللّة" or "هَذه").
 */
@Immutable
data class TextShortcut(
    val id: String = UUID.randomUUID().toString(),
    val trigger: String,
    val expansion: String
)

data class ShortcutMatch(
    val shortcut: TextShortcut,
    val matchedLength: Int
)

object TextShortcutDefaults {
    val defaultShortcuts: List<TextShortcut> = listOf(
        TextShortcut(id = "def_ya_allah", trigger = "يا الله", expansion = "يااللّة"),
        TextShortcut(id = "def_hathihi", trigger = "هاذه", expansion = "هَذه"),
        TextShortcut(id = "def_anti", trigger = "انتي", expansion = "انتِ"),
        TextShortcut(id = "def_anta", trigger = "انته", expansion = "انتَ"),
        TextShortcut(id = "def_shukran", trigger = "شكرا", expansion = "شكراً"),
        TextShortcut(id = "def_allah", trigger = "الله", expansion = "اللّة"),
        TextShortcut(id = "def_alhamd", trigger = "الحمد", expansion = "الحمدُللّة"),
        TextShortcut(id = "def_inshallah", trigger = "ان", expansion = "إن شاء اللّة"),
        TextShortcut(id = "def_tasharrafna", trigger = "تشرفنا", expansion = "تشرِفَّنُا")
    )
}

object TextShortcutEngine {

    private fun isWordChar(ch: Char): Boolean {
        if (ch.isLetterOrDigit()) return true
        val code = ch.code
        return code in 0x064B..0x065F || code == 0x0670 || code == 0x0640
    }

    /**
     * Finds the longest shortcut whose trigger matches the suffix of [textBeforeCursor]
     * at a clean word boundary (start of text or preceded by whitespace/punctuation).
     *
     * Examples:
     * - "يا الله" matches "يا الله" -> "يااللّة" (preferred over shorter "الله")
     * - "سلام الله" matches "الله" -> "اللّة"
     * - "كان" does NOT match "ان" (no word boundary before "ان")
     */
    fun findExactMatch(
        textBeforeCursor: String,
        shortcuts: List<TextShortcut>
    ): ShortcutMatch? {
        if (textBeforeCursor.isEmpty() || shortcuts.isEmpty()) return null

        var bestMatch: ShortcutMatch? = null
        for (item in shortcuts) {
            val trigger = item.trigger.trim()
            val expansion = item.expansion
            if (trigger.isEmpty() || expansion.isEmpty()) continue
            if (trigger.length > textBeforeCursor.length) continue

            val startIdx = textBeforeCursor.length - trigger.length
            if (startIdx > 0 && isWordChar(textBeforeCursor[startIdx - 1])) {
                continue
            }

            val suffix = textBeforeCursor.substring(startIdx)
            if (suffix.equals(trigger, ignoreCase = true)) {
                if (bestMatch == null || trigger.length > bestMatch.matchedLength) {
                    bestMatch = ShortcutMatch(
                        shortcut = item,
                        matchedLength = trigger.length
                    )
                }
            }
        }
        return bestMatch
    }

    /**
     * Builds a top-priority suggestion chip for the active shortcut match so users can either
     * tap the chip directly or let Space/Enter auto-expand it.
     */
    fun findLiveSuggestion(
        textBeforeCursor: String,
        composingWord: String,
        shortcuts: List<TextShortcut>
    ): SuggestionItem? {
        val match = findExactMatch(textBeforeCursor, shortcuts) ?: return null
        val extraBeforeComposing = (match.matchedLength - composingWord.length).coerceAtLeast(0)
        return SuggestionItem(
            text = match.shortcut.expansion,
            source = SuggestionSource.SHORTCUT,
            isCorrection = false,
            badgeLabel = "اختصار",
            replaceBeforeComposingChars = extraBeforeComposing
        )
    }

    private fun escapeField(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '"' -> sb.append("\\\"")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun encodeShortcuts(shortcuts: List<TextShortcut>): String {
        val valid = shortcuts.mapNotNull { item ->
            val t = item.trigger.trim()
            val e = item.expansion.trim()
            if (t.isEmpty() || e.isEmpty()) null
            else item.copy(id = item.id.ifBlank { UUID.randomUUID().toString() }, trigger = t, expansion = e)
        }
        if (valid.isEmpty()) return "[]"
        return buildString {
            append('[')
            valid.forEachIndexed { idx, item ->
                if (idx > 0) append(',')
                append("{\"id\":\"")
                append(escapeField(item.id))
                append("\",\"t\":\"")
                append(escapeField(item.trigger))
                append("\",\"e\":\"")
                append(escapeField(item.expansion))
                append("\"}")
            }
            append(']')
        }
    }

    fun decodeShortcuts(raw: String?): List<TextShortcut> {
        if (raw == null) return TextShortcutDefaults.defaultShortcuts
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return TextShortcutDefaults.defaultShortcuts
        if (trimmed == "[]") return emptyList()
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            return TextShortcutDefaults.defaultShortcuts
        }
        return try {
            val result = ArrayList<TextShortcut>()
            var i = 1
            val n = trimmed.length
            fun skipWs() {
                while (i < n && (trimmed[i].isWhitespace() || trimmed[i] == ',')) i++
            }
            fun readJsonString(): String? {
                if (i >= n || trimmed[i] != '"') return null
                i++
                val sb = StringBuilder()
                while (i < n) {
                    val c = trimmed[i++]
                    if (c == '"') return sb.toString()
                    if (c == '\\' && i < n) {
                        when (val esc = trimmed[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 <= n) {
                                    val code = trimmed.substring(i, i + 4).toIntOrNull(16)
                                    if (code != null) {
                                        sb.append(code.toChar())
                                        i += 4
                                    }
                                }
                            }
                            else -> sb.append(esc)
                        }
                    } else {
                        sb.append(c)
                    }
                }
                return null
            }
            var objIndex = 0
            while (i < n) {
                skipWs()
                if (i >= n || trimmed[i] == ']') break
                if (trimmed[i] != '{') {
                    i++
                    continue
                }
                i++
                var id = ""
                var trigger = ""
                var expansion = ""
                while (i < n) {
                    skipWs()
                    if (i >= n || trimmed[i] == '}') {
                        i++
                        break
                    }
                    val key = readJsonString() ?: break
                    while (i < n && (trimmed[i].isWhitespace() || trimmed[i] == ':')) i++
                    val value = readJsonString() ?: break
                    when (key) {
                        "id" -> id = value
                        "t" -> trigger = value.trim()
                        "e" -> expansion = value.trim()
                    }
                }
                if (trigger.isNotEmpty() && expansion.isNotEmpty()) {
                    result.add(
                        TextShortcut(
                            id = id.ifBlank { "sc_$objIndex" },
                            trigger = trigger,
                            expansion = expansion
                        )
                    )
                    objIndex++
                }
            }
            result
        } catch (_: Throwable) {
            TextShortcutDefaults.defaultShortcuts
        }
    }
}
