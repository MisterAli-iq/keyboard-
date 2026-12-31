package com.example.engine

/**
 * Manages Unicode Fitzpatrick skin-tone variants (🏻 🏼 🏽 🏾 🏿) for supported hand, gesture,
 * and people emojis (including 🫶, 👍, 🙏, 🤲, 👋, ✌️, etc.) and compact serialization for
 * permanent user preference storage.
 */
object EmojiSkinToneHelper {
    val SKIN_TONE_MODIFIERS: List<String> = listOf(
        "",             // Default yellow
        "\uD83C\uDFFB", // 🏻 Light
        "\uD83C\uDFFC", // 🏼 Medium-Light
        "\uD83C\uDFFD", // 🏽 Medium
        "\uD83C\uDFFE", // 🏾 Medium-Dark
        "\uD83C\uDFFF"  // 🏿 Dark
    )

    private val SUPPORTED_BASES: Set<String> = linkedSetOf(
        // Hands & Gestures (featured first, including 🫶!)
        "🫶", "👍", "👎", "👏", "🙌", "🙏", "🤲", "🤝", "👌", "🤌", "🤏",
        "✌️", "🤞", "🫰", "🤟", "🤘", "🤙", "👋", "🤚", "🖐️", "✋", "🖖",
        "🫱", "🫲", "🫳", "🫴", "🫷", "🫸", "💪", "☝️", "👆", "👇", "👈",
        "👉", "🫵", "🖕", "✊", "👊", "🤛", "🤜", "✍️", "💅", "🤳",
        // Body & People
        "👂", "🦻", "👃", "👶", "🧒", "👦", "👧", "🧑", "👨", "👩", "🧓",
        "👴", "👵", "🙋", "💁", "🙆", "🙅", "🤷", "🤦", "🙇", "💃", "🕺",
        "🏊", "🚴", "🏋️", "🏃", "🚶", "🧘", "🤸", "🧗", "🏇", "🏂", "🏄",
        "🚣", "🤽", "🤾", "⛹️", "🏌️", "👼", "🎅", "🤶", "🦸", "🦹", "🧙",
        "🧚", "🧛", "🧜", "🧝", "🫅", "🤴", "👸", "👳", "👲", "🧕", "🤵",
        "👰", "🤰", "🤱", "👮", "🕵️", "💂", "🥷", "👷", "🧑‍⚕️", "🧑‍🎓",
        "🧑‍🏫", "🧑‍⚖️", "🧑‍🌾", "🧑‍🍳", "🧑‍🔧", "🧑‍🏭", "🧑‍💼", "🧑‍🔬", "🧑‍💻",
        "🧑‍🎤", "🧑‍🎨", "🧑‍✈️", "🧑‍🚀", "🧑‍🚒", "🫂"
    )

    // Map stripped (no VS16) forms back to their canonical base symbol in SUPPORTED_BASES
    private val STRIPPED_TO_CANONICAL: Map<String, String> = buildMap {
        for (base in SUPPORTED_BASES) {
            put(base, base)
            val withoutVs16 = base.replace("\uFE0F", "")
            putIfAbsent(withoutVs16, base)
        }
    }

    /**
     * Strips any Fitzpatrick skin-tone modifier from [emoji] and returns its canonical base symbol.
     */
    fun baseEmojiFor(emoji: String): String {
        val cleaned = stripSkinToneModifiers(emoji)
        return STRIPPED_TO_CANONICAL[cleaned]
            ?: STRIPPED_TO_CANONICAL[cleaned.replace("\uFE0F", "")]
            ?: cleaned
    }

    /**
     * Returns true if [emoji] supports skin-tone selection on long-press.
     * Excludes ZWJ multi-person/hug symbols that do not accept a single Fitzpatrick modifier cleanly.
     */
    fun supportsSkinTone(emoji: String): Boolean {
        val base = baseEmojiFor(emoji)
        if (base == "🫂") return false
        return base in SUPPORTED_BASES
    }

    /**
     * Returns all 6 Unicode variants (default + 5 Fitzpatrick skin tones) for [emoji].
     * If [emoji] does not support skin tones, returns a single-element list containing [emoji].
     */
    fun variantsFor(emoji: String): List<String> {
        val base = baseEmojiFor(emoji)
        if (!supportsSkinTone(base)) return listOf(emoji)
        return SKIN_TONE_MODIFIERS.map { modifier ->
            applyModifier(base, modifier)
        }
    }

    /**
     * Returns the user's saved preferred variant for [emoji] if present, otherwise [emoji].
     */
    fun resolvePreferredEmoji(emoji: String, preferences: Map<String, String>): String {
        val base = baseEmojiFor(emoji)
        val saved = preferences[base]
        return if (!saved.isNullOrBlank()) saved else emoji
    }

    fun applyModifier(baseEmoji: String, modifier: String): String {
        if (modifier.isEmpty()) return baseEmoji
        val zwjIndex = baseEmoji.indexOf('\u200D')
        return if (zwjIndex > 0) {
            // Insert tone modifier on the leading person/base before the ZWJ sequence, stripping trailing VS16
            val prefix = baseEmoji.substring(0, zwjIndex).removeSuffix("\uFE0F")
            val suffix = baseEmoji.substring(zwjIndex)
            prefix + modifier + suffix
        } else {
            // Per UTS #51, strip trailing VS16 (\uFE0F) before appending Fitzpatrick modifier
            baseEmoji.removeSuffix("\uFE0F") + modifier
        }
    }

    fun stripSkinToneModifiers(emoji: String): String {
        var result = emoji
        for (i in 1 until SKIN_TONE_MODIFIERS.size) {
            result = result.replace(SKIN_TONE_MODIFIERS[i], "")
        }
        return result
    }

    fun encodePreferences(map: Map<String, String>): String {
        if (map.isEmpty()) return ""
        return map.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .joinToString("|") { "${it.key}=${it.value}" }
    }

    fun decodePreferences(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        raw.split("|").forEach { entry ->
            val sep = entry.indexOf('=')
            if (sep > 0 && sep < entry.lastIndex) {
                val base = entry.substring(0, sep)
                val chosen = entry.substring(sep + 1)
                if (base.isNotBlank() && chosen.isNotBlank()) {
                    result[base] = chosen
                }
            }
        }
        return result
    }
}
