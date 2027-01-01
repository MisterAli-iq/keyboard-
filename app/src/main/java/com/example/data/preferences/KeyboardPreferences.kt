package com.example.data.preferences

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.FancyFontStyle
import com.example.engine.TextShortcut
import com.example.engine.TextShortcutDefaults
import com.example.engine.TextShortcutEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.keyboardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mr_keyboard_settings"
)

enum class KeyboardLanguage(val code: String, val labelAr: String, val labelEn: String, val flag: String) {
    ARABIC("ar", "العربية", "Arabic", "🇮🇶"),
    ENGLISH("en", "English", "English", "🇬🇧");

    companion object {
        fun fromCode(code: String?): KeyboardLanguage =
            entries.firstOrNull { it.code == code } ?: ARABIC
    }
}

enum class AppThemeMode(val code: String, val labelAr: String) {
    SYSTEM("system", "تلقائي (النظام)"),
    DARK("dark", "الوضع الليلي"),
    LIGHT("light", "الوضع النهاري");

    companion object {
        fun fromCode(code: String?): AppThemeMode =
            entries.firstOrNull { it.code == code } ?: DARK
    }
}

enum class BackgroundPreset(val code: String, val labelAr: String) {
    DEFAULT("default", "الافتراضي"),
    OBSIDIAN("preset_obsidian", "رخام أوبسيديان"),
    OASIS("preset_oasis", "غسق الصحراء"),
    CUSTOM("custom_file", "صورة من المعرض");

    companion object {
        fun fromCode(code: String?): BackgroundPreset =
            entries.firstOrNull { it.code == code } ?: DEFAULT
    }
}

enum class HandwritingMode(val code: String, val labelAr: String) {
    PAD("pad", "مساحة كتابة مستقلة"),
    OVERLAY("overlay", "الكتابة فوق الكيبورد");

    companion object {
        fun fromCode(code: String?): HandwritingMode =
            entries.firstOrNull { it.code == code } ?: PAD
    }
}

enum class OneHandedSide(val code: String, val labelAr: String) {
    RIGHT("right", "يمين"),
    LEFT("left", "يسار");

    companion object {
        fun fromCode(code: String?): OneHandedSide =
            entries.firstOrNull { it.code == code } ?: RIGHT
    }
}

enum class ToolbarToolId(
    val code: String,
    val labelAr: String,
    val defaultVisible: Boolean
) {
    HANDWRITING("handwriting", "الكتابة باليد", true),
    TRANSLATE("translate", "الترجمة الفورية", true),
    THEMES("themes", "الثيمات", true),
    CALCULATOR("calculator", "الحاسبة", true),
    FORMAT("format", "التنسيق", false),
    VOICE("voice", "البحث الصوتي", true),
    RESIZE("resize", "تغيير الحجم", true),
    INCOGNITO("incognito", "وضع الخصوصية", true),
    FANCY_FONT("fancy_font", "الزخرفة الفورية", true),
    DATE_TIME("date_time", "التاريخ والوقت", false),
    CLIPBOARD("clipboard", "الحافظة السريعة", false),
    ONE_HANDED("one_handed", "وضع اليد الواحدة", false),
    MR_NOTIFICATION("mr_notification", "مركز التحكم", true);

    companion object {
        val defaultOrder: List<ToolbarToolId> = entries.toList()
        val defaultVisibleSet: Set<ToolbarToolId> = entries.filter { it.defaultVisible }.toSet()

        fun fromCode(code: String?): ToolbarToolId? =
            entries.firstOrNull { it.code == code }

        fun decodeOrder(raw: String?): List<ToolbarToolId> {
            if (raw.isNullOrBlank()) return defaultOrder
            val parsed = raw.split(",").mapNotNull { fromCode(it.trim()) }.distinct()
            val missing = entries.filter { it !in parsed }
            return parsed + missing
        }

        fun encodeOrder(order: List<ToolbarToolId>): String =
            order.distinct().joinToString(",") { it.code }

        fun decodeVisible(raw: String?): Set<ToolbarToolId> {
            if (raw == null) return defaultVisibleSet
            val parsed = raw.split(",").mapNotNull { fromCode(it.trim()) }.toSet()
            return parsed.ifEmpty { setOf(HANDWRITING, TRANSLATE) }
        }

        fun encodeVisible(visible: Set<ToolbarToolId>): String =
            visible.joinToString(",") { it.code }
    }
}

enum class MrRowDisplayOption(
    val code: String,
    val labelAr: String
) {
    NUMBERS("numbers", "صف الأرقام"),
    SUGGESTIONS("suggestions", "الاقتراحات"),
    FORMAT("format", "شريط التنسيق"),
    HANDWRITING("handwriting", "الكتابة باليد"),
    TRANSLATE("translate", "الترجمة الفورية"),
    THEMES("themes", "الثيمات"),
    CALCULATOR("calculator", "الحاسبة"),
    VOICE("voice", "البحث الصوتي"),
    INCOGNITO("incognito", "وضع الخصوصية"),
    FANCY_FONT("fancy_font", "الزخرفة الفورية"),
    DATE_TIME("date_time", "التاريخ والوقت"),
    CLIPBOARD("clipboard", "الحافظة السريعة"),
    ONE_HANDED("one_handed", "وضع اليد الواحدة"),
    MR_NOTIFICATION("mr_notification", "مركز التحكم");

    fun toToolbarToolOrNull(): ToolbarToolId? = when (this) {
        NUMBERS, SUGGESTIONS, FORMAT -> null
        HANDWRITING -> ToolbarToolId.HANDWRITING
        TRANSLATE -> ToolbarToolId.TRANSLATE
        THEMES -> ToolbarToolId.THEMES
        CALCULATOR -> ToolbarToolId.CALCULATOR
        VOICE -> ToolbarToolId.VOICE
        INCOGNITO -> ToolbarToolId.INCOGNITO
        FANCY_FONT -> ToolbarToolId.FANCY_FONT
        DATE_TIME -> ToolbarToolId.DATE_TIME
        CLIPBOARD -> ToolbarToolId.CLIPBOARD
        ONE_HANDED -> ToolbarToolId.ONE_HANDED
        MR_NOTIFICATION -> ToolbarToolId.MR_NOTIFICATION
    }

    companion object {
        const val MAX_SELECTED = 4
        val defaultSelection: List<MrRowDisplayOption> = listOf(NUMBERS, SUGGESTIONS, FORMAT)

        fun fromCode(code: String?): MrRowDisplayOption? =
            entries.firstOrNull { it.code == code }

        fun decode(raw: String?): List<MrRowDisplayOption> {
            if (raw.isNullOrBlank()) return defaultSelection
            val parsed = raw.split(",")
                .mapNotNull { fromCode(it.trim()) }
                .distinct()
                .take(MAX_SELECTED)
            return parsed.ifEmpty { defaultSelection }
        }

        fun encode(options: List<MrRowDisplayOption>): String =
            options.distinct().take(MAX_SELECTED).joinToString(",") { it.code }
    }
}

enum class SoundProfile(val code: String, val labelAr: String, val descriptionAr: String) {
    SOFT_CLICK("soft_click", "نقرة ناعمة", "صوت ناعم وحديث ومريح للكتابة الطويلة"),
    MECHANICAL("mechanical", "ميكانيكي", "صوت لوحة مفاتيح ميكانيكية احترافية"),
    CRYSTAL("crystal", "كريستالي", "نغمة زجاجية نقية وخفيفة"),
    WOODEN("wooden", "خشبي دافئ", "إحساس نقر خشبي كلاسيكي"),
    BUBBLE("bubble", "فقاعة لطيفة", "صوت نقر حيوي ومرن");

    companion object {
        fun fromCode(code: String?): SoundProfile =
            entries.firstOrNull { it.code == code } ?: SOFT_CLICK
    }
}

enum class KeyboardThemeId(
    val code: String,
    val labelAr: String,
    val subtitleAr: String,
    val categoryAr: String,
    val isLightTheme: Boolean
) {
    PEARL_LIGHT(
        code = "pearl_light",
        labelAr = "أبيض لؤلؤي سماوي (الافتراضي)",
        subtitleAr = "أبيض لؤلؤي نقي بلمسات سماوية ناعمة ومريحة للعين",
        categoryAr = "فاتحة",
        isLightTheme = true
    ),
    CHARCOAL_CLASSIC(
        code = "charcoal_classic",
        labelAr = "رمادي كلاسيكي",
        subtitleAr = "تصميم رصاصي غامق بأزرار رصاصي فاتح مدورة",
        categoryAr = "داكنة",
        isLightTheme = false
    ),
    AMOLED_PITCH(
        code = "amoled_pitch",
        labelAr = "أسود AMOLED فاخر",
        subtitleAr = "خلفية سوداء عميقة لتوفير البطارية",
        categoryAr = "داكنة",
        isLightTheme = false
    ),
    MIDNIGHT_GOLD(
        code = "midnight_gold",
        labelAr = "أوبسيديان ذهبي",
        subtitleAr = "لمسة فاخرة بلون الذهب مع خلفية ليلية",
        categoryAr = "داكنة",
        isLightTheme = false
    ),
    SAND_OASIS(
        code = "sand_oasis",
        labelAr = "واحة الرمال الفاتح",
        subtitleAr = "ألوان دافئة مريحة للعين بإحساس كلاسيكي",
        categoryAr = "فاتحة",
        isLightTheme = true
    ),
    OCEAN_SLATE(
        code = "ocean_slate",
        labelAr = "أزرق المحيط",
        subtitleAr = "درجات الأزرق العميق مع زر إدخال سماوي",
        categoryAr = "ملونة",
        isLightTheme = false
    ),
    EMERALD_NIGHT(
        code = "emerald_night",
        labelAr = "زمردي ليلي",
        subtitleAr = "أخضر زمردي هادئ بتباين واضح للأحرف",
        categoryAr = "ملونة",
        isLightTheme = false
    ),
    CRIMSON_VELVET(
        code = "crimson_velvet",
        labelAr = "مخملي عنابي",
        subtitleAr = "تصميم أنيق بدرجات العنابي والوردي الذهبي",
        categoryAr = "ملونة",
        isLightTheme = false
    );

    companion object {
        fun fromCode(code: String?): KeyboardThemeId =
            entries.firstOrNull { it.code == code } ?: PEARL_LIGHT
    }
}

enum class SwipeDeleteMode(
    val code: String,
    val labelAr: String,
    val shortLabelAr: String
) {
    WORDS("words", "حذف كلمات", "كلمات"),
    CHARACTERS("characters", "حذف أحرف", "أحرف");

    companion object {
        fun fromCode(code: String?): SwipeDeleteMode =
            entries.firstOrNull { it.code == code } ?: WORDS
    }
}

enum class AiButtonPosition(val code: String, val labelAr: String) {
    BOTTOM_SETTINGS_SLOT("bottom_settings", "بدل زر الإعدادات (الافتراضي)"),
    CENTER_LETTERS("center_letters", "بالمنتصف (بين الحروف)"),
    NUMBER_ROW("number_row", "شريط الأرقام (بين 5 و 6)"),
    HIDDEN("hidden", "إخفاء");

    companion object {
        fun fromCode(code: String?): AiButtonPosition =
            entries.firstOrNull { it.code == code } ?: BOTTOM_SETTINGS_SLOT
    }
}

enum class AiExecutionMode(
    val code: String,
    val labelAr: String,
    val shortDescAr: String
) {
    LOCAL_ONLY(
        code = "local_only",
        labelAr = "محلي فقط",
        shortDescAr = "مجاني 100% • بدون نت • خصوصية كاملة"
    ),
    AUTO_LOCAL_FIRST(
        code = "auto_local",
        labelAr = "تلقائي (محلي أولاً)",
        shortDescAr = "يبدأ بالملف المحلي ويتحول للسحابة عند الحاجة"
    ),
    CLOUD_FIRST(
        code = "cloud_first",
        labelAr = "سحابي أولاً",
        shortDescAr = "يتصل بالسحابة أولاً عند توفر الإنترنت"
    );

    companion object {
        fun fromCode(code: String?): AiExecutionMode =
            entries.firstOrNull { it.code == code } ?: AUTO_LOCAL_FIRST
    }
}

enum class AiProofreadDialect(
    val code: String,
    val labelAr: String,
    val shortLabelAr: String,
    val englishPromptName: String
) {
    IRAQI("iraqi", "لهجة عراقية", "عراقية", "Iraqi Arabic dialect (اللهجة العراقية)"),
    MSA("msa", "لهجة فصحى", "فصحى", "Modern Standard Arabic (العربية الفصحى)"),
    GULF("gulf", "لهجة خليجية", "خليجية", "Gulf Arabic dialect (اللهجة الخليجية)"),
    EGYPTIAN("egyptian", "لهجة مصرية", "مصرية", "Egyptian Arabic dialect (اللهجة المصرية)"),
    SYRIAN("syrian", "لهجة سورية", "سورية", "Syrian Levantine Arabic dialect (اللهجة السورية الشامية)");

    companion object {
        fun fromCode(code: String?): AiProofreadDialect =
            entries.firstOrNull { it.code == code } ?: MSA
    }
}

enum class PerformanceMode(
    val code: String,
    val labelAr: String,
    val subtitleAr: String
) {
    AUTO(
        code = "auto",
        labelAr = "تلقائي (موصى به)",
        subtitleAr = "يكتشف قدرة الجهاز تلقائياً ويفعّل التسريع القصوى على الأجهزة الضعيفة"
    ),
    ULTRA_FAST(
        code = "ultra_fast",
        labelAr = "تسريع فائق",
        subtitleAr = "أقصى استجابة وأقل استهلاك للذاكرة والبطارية بدون حذف أي ميزة"
    ),
    STANDARD(
        code = "standard",
        labelAr = "قياسي",
        subtitleAr = "تأثيرات كاملة وتحميل مسبق للمحركات على الأجهزة القوية"
    );

    companion object {
        fun fromCode(code: String?): PerformanceMode =
            entries.firstOrNull { it.code == code } ?: AUTO
    }
}

object DefaultKeyboardSizes {
    const val MIN_HEIGHT_DP = 190f
    const val MAX_HEIGHT_DP = 440f
    const val HEIGHT_DP = 335f
    const val KEY_SIZE_SCALE = 1.0f
    const val KEY_TEXT_SCALE = 1.22f
    const val BOTTOM_BAR_HEIGHT_DP = 46f
}

@Immutable
data class KeyboardSettings(
    val activeLanguage: KeyboardLanguage = KeyboardLanguage.ARABIC,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val keyboardThemeId: KeyboardThemeId = KeyboardThemeId.PEARL_LIGHT,
    val backgroundPreset: BackgroundPreset = BackgroundPreset.DEFAULT,
    val customBackgroundPath: String = "",
    val backgroundBlur: Float = 0f,
    val backgroundDarkness: Float = 0.35f,
    val keyOpacity: Float = 0.88f,
    val keyboardHeightDp: Float = DefaultKeyboardSizes.HEIGHT_DP,
    val keySizeScale: Float = DefaultKeyboardSizes.KEY_SIZE_SCALE,
    val keyTextScale: Float = DefaultKeyboardSizes.KEY_TEXT_SCALE,
    val bottomBarHeightDp: Float = DefaultKeyboardSizes.BOTTOM_BAR_HEIGHT_DP,
    val vibrationEnabled: Boolean = true,
    val soundEnabled: Boolean = false,
    val soundProfile: SoundProfile = SoundProfile.SOFT_CLICK,
    val soundVolume: Float = 0.65f,
    val distinctSpaceDeleteSound: Boolean = true,
    val autoCorrectEnabled: Boolean = true,
    val predictionsEnabled: Boolean = true,
    val disableEmojiSuggestions: Boolean = false,
    val aiSuggestionsEnabled: Boolean = true,
    val aiButtonPosition: AiButtonPosition = AiButtonPosition.BOTTOM_SETTINGS_SLOT,
    val aiExecutionMode: AiExecutionMode = AiExecutionMode.AUTO_LOCAL_FIRST,
    val aiProofreadDialect: AiProofreadDialect = AiProofreadDialect.MSA,
    val iraqiDialectEnabled: Boolean = true,
    val handwritingMode: HandwritingMode = HandwritingMode.PAD,
    val recentEmojis: List<String> = listOf("😊", "❤️", "😂", "🥹", "🫶", "🫂", "🇮🇶", "🔥", "🌹", "🤲", "✨", "🥰", "👍"),
    val emojiUsageCounts: Map<String, Int> = emptyMap(),
    val wordEmojiUsage: Map<String, List<String>> = emptyMap(),
    val emojiSkinTones: Map<String, String> = emptyMap(),
    val lastEmojiCategoryId: String = "smileys",
    val voiceListeningLevelPercent: Int = 75,
    val hiddenSuggestions: Set<String> = emptySet(),
    val userBigrams: Map<String, List<String>> = emptyMap(),
    val spacebarCursorSwipeEnabled: Boolean = true,
    val backspaceSwipeDeleteEnabled: Boolean = true,
    val swipeDeleteMode: SwipeDeleteMode = SwipeDeleteMode.WORDS,
    val showNumberRow: Boolean = true,
    val showTopBar: Boolean = true,
    val oneHandedModeEnabled: Boolean = false,
    val oneHandedSide: OneHandedSide = OneHandedSide.RIGHT,
    val floatingKeyboardEnabled: Boolean = false,
    val floatingOffsetXFraction: Float = 0.5f,
    val floatingOffsetYDp: Float = 0f,
    val fancyFontStyle: FancyFontStyle = FancyFontStyle.OFF,
    val incognitoModeEnabled: Boolean = false,
    val dynamicColorEnabled: Boolean = false,
    val toolbarOrder: List<ToolbarToolId> = ToolbarToolId.defaultOrder,
    val toolbarVisibleTools: Set<ToolbarToolId> = ToolbarToolId.defaultVisibleSet,
    val shortcutsEnabled: Boolean = true,
    val shortcutsAutoExpandOnSpaceOrEnter: Boolean = true,
    val textShortcuts: List<TextShortcut> = TextShortcutDefaults.defaultShortcuts,
    val mrGestureSettings: MrGestureSettings = MrGestureSettings(),
    val mrRowDisplayOptions: List<MrRowDisplayOption> = MrRowDisplayOption.defaultSelection,
    val performanceMode: PerformanceMode = PerformanceMode.AUTO
)

class KeyboardPreferences(private val context: Context) {

    companion object {
        const val MAX_RECENT_EMOJIS = 100

        fun decodeUserBigrams(raw: String?): Map<String, List<String>> {
            if (raw.isNullOrBlank()) return emptyMap()
            val result = LinkedHashMap<String, List<String>>()
            raw.split('\n').forEach { line ->
                val sep = line.indexOf("=>")
                if (sep > 0) {
                    val key = line.substring(0, sep).trim()
                    val vals = line.substring(sep + 2).split('\t').map { it.trim() }.filter { it.isNotEmpty() }
                    if (key.isNotEmpty() && vals.isNotEmpty()) {
                        result[key] = vals
                    }
                }
            }
            return result
        }

        fun encodeUserBigrams(map: Map<String, List<String>>): String {
            if (map.isEmpty()) return ""
            return map.entries.joinToString("\n") { (k, vals) ->
                val safeKey = k.replace("\n", " ").replace("=>", " ")
                val safeVals = vals.joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }
                "$safeKey=>$safeVals"
            }
        }

        fun decodeEmojiUsageCounts(raw: String?): Map<String, Int> {
            if (raw.isNullOrBlank()) return emptyMap()
            val result = LinkedHashMap<String, Int>()
            raw.split('|').forEach { entry ->
                val sep = entry.lastIndexOf('=')
                if (sep > 0 && sep < entry.lastIndex) {
                    val emoji = entry.substring(0, sep).trim()
                    val count = entry.substring(sep + 1).trim().toIntOrNull() ?: 0
                    if (emoji.isNotEmpty() && count > 0) {
                        result[emoji] = count
                    }
                }
            }
            return result
        }

        fun encodeEmojiUsageCounts(map: Map<String, Int>): String {
            if (map.isEmpty()) return ""
            return map.entries
                .filter { it.key.isNotBlank() && it.value > 0 }
                .sortedByDescending { it.value }
                .take(160)
                .joinToString("|") { (k, v) ->
                    val safeKey = k.replace("|", "").replace("=", "")
                    "$safeKey=$v"
                }
        }
    }

    private object Keys {
        val ACTIVE_LANGUAGE = stringPreferencesKey("active_language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val KEYBOARD_THEME_ID = stringPreferencesKey("keyboard_theme_id")
        val BG_PRESET = stringPreferencesKey("bg_preset")
        val CUSTOM_BG_PATH = stringPreferencesKey("custom_bg_path")
        val BG_BLUR = floatPreferencesKey("bg_blur")
        val BG_DARKNESS = floatPreferencesKey("bg_darkness")
        val KEY_OPACITY = floatPreferencesKey("key_opacity")
        val KEYBOARD_HEIGHT = floatPreferencesKey("keyboard_height_dp")
        val KEY_SIZE_SCALE = floatPreferencesKey("key_size_scale")
        val KEY_TEXT_SCALE = floatPreferencesKey("key_text_scale")
        val BOTTOM_BAR_HEIGHT = floatPreferencesKey("bottom_bar_height_dp")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val SOUND_PROFILE = stringPreferencesKey("sound_profile")
        val SOUND_VOLUME = floatPreferencesKey("sound_volume")
        val DISTINCT_SPACE_DELETE_SOUND = booleanPreferencesKey("distinct_space_delete_sound")
        val AUTOCORRECT_ENABLED = booleanPreferencesKey("autocorrect_enabled")
        val PREDICTIONS_ENABLED = booleanPreferencesKey("predictions_enabled")
        val DISABLE_EMOJI_SUGGESTIONS = booleanPreferencesKey("disable_emoji_suggestions")
        val AI_SUGGESTIONS_ENABLED = booleanPreferencesKey("ai_suggestions_enabled")
        val AI_BUTTON_POSITION = stringPreferencesKey("ai_button_position")
        val AI_EXECUTION_MODE = stringPreferencesKey("ai_execution_mode")
        val AI_PROOFREAD_DIALECT = stringPreferencesKey("ai_proofread_dialect")
        val IRAQI_DIALECT_ENABLED = booleanPreferencesKey("iraqi_dialect_enabled")
        val HANDWRITING_MODE = stringPreferencesKey("handwriting_mode")
        val RECENT_EMOJIS = stringPreferencesKey("recent_emojis")
        val EMOJI_USAGE_COUNTS = stringPreferencesKey("emoji_usage_counts")
        val WORD_EMOJI_USAGE = stringPreferencesKey("word_emoji_usage")
        val EMOJI_SKIN_TONES = stringPreferencesKey("emoji_skin_tones")
        val LAST_EMOJI_CATEGORY = stringPreferencesKey("last_emoji_category")
        val VOICE_LISTENING_LEVEL = intPreferencesKey("voice_listening_level_percent")
        val HIDDEN_SUGGESTIONS = stringSetPreferencesKey("hidden_suggestions")
        val USER_BIGRAMS = stringPreferencesKey("user_bigrams")
        val SPACEBAR_CURSOR_SWIPE_ENABLED = booleanPreferencesKey("spacebar_cursor_swipe_enabled")
        val BACKSPACE_SWIPE_DELETE_ENABLED = booleanPreferencesKey("backspace_swipe_delete_enabled")
        val SWIPE_DELETE_MODE = stringPreferencesKey("swipe_delete_mode")
        val SHOW_NUMBER_ROW = booleanPreferencesKey("show_number_row")
        val SHOW_TOP_BAR = booleanPreferencesKey("show_top_bar")
        val SAVED_DELETED_UNDO_CHUNKS = stringPreferencesKey("saved_deleted_undo_chunks")
        val ONE_HANDED_MODE_ENABLED = booleanPreferencesKey("one_handed_mode_enabled")
        val ONE_HANDED_SIDE = stringPreferencesKey("one_handed_side")
        val FLOATING_KEYBOARD_ENABLED = booleanPreferencesKey("floating_keyboard_enabled")
        val FLOATING_OFFSET_X_FRACTION = floatPreferencesKey("floating_offset_x_fraction")
        val FLOATING_OFFSET_Y_DP = floatPreferencesKey("floating_offset_y_dp")
        val FANCY_FONT_STYLE = stringPreferencesKey("fancy_font_style")
        val INCOGNITO_MODE_ENABLED = booleanPreferencesKey("incognito_mode_enabled")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val TOOLBAR_ORDER = stringPreferencesKey("toolbar_order")
        val TOOLBAR_VISIBLE_TOOLS = stringPreferencesKey("toolbar_visible_tools")
        val SHORTCUTS_ENABLED = booleanPreferencesKey("shortcuts_enabled")
        val SHORTCUTS_AUTO_EXPAND = booleanPreferencesKey("shortcuts_auto_expand_space_enter")
        val TEXT_SHORTCUTS_JSON = stringPreferencesKey("text_shortcuts_json")
        val MR_SWIPE_DOWN_ENABLED = booleanPreferencesKey("mr_swipe_down_enabled")
        val MR_SWIPE_DOWN_SENSITIVITY = stringPreferencesKey("mr_swipe_down_sensitivity")
        val MR_SWIPE_DOWN_MIN_VELOCITY = floatPreferencesKey("mr_swipe_down_min_velocity")
        val MR_SWIPE_DOWN_MIN_DISTANCE = floatPreferencesKey("mr_swipe_down_min_distance")
        val MR_LONG_PRESS_DRAG_ENABLED = booleanPreferencesKey("mr_long_press_drag_enabled")
        val MR_LONG_PRESS_DURATION_MS = longPreferencesKey("mr_long_press_duration_ms")
        val MR_CAPTURE_BOX_SIZE_DP = floatPreferencesKey("mr_capture_box_size_dp")
        val MR_CAPTURE_BOX_HEIGHT_DP = floatPreferencesKey("mr_capture_box_height_dp")
        val MR_POST_CAPTURE_ACTION = stringPreferencesKey("mr_post_capture_action")
        val MR_CAPTURE_SOURCE_LANG = stringPreferencesKey("mr_capture_source_lang")
        val MR_CAPTURE_TARGET_LANG = stringPreferencesKey("mr_capture_target_lang")
        val MR_CAPTURE_HAPTICS_ENABLED = booleanPreferencesKey("mr_capture_haptics_enabled")
        val MR_FLOATING_BTN_SIZE_DP = floatPreferencesKey("mr_floating_btn_size_dp")
        val MR_FLOATING_BTN_ALPHA = floatPreferencesKey("mr_floating_btn_alpha")
        val MR_KEEP_FLOATING_AFTER_CLOSE = booleanPreferencesKey("mr_keep_floating_after_close")
        val MR_SHOW_FIRST_USE_HINT = booleanPreferencesKey("mr_show_first_use_hint")
        val MR_FIRST_USE_HINT_DISMISSED = booleanPreferencesKey("mr_first_use_hint_dismissed")
        val MR_NOTIFICATION_SHORTCUT_ENABLED = booleanPreferencesKey("mr_notification_shortcut_enabled")
        val MR_ROW_DISPLAY_OPTIONS = stringPreferencesKey("mr_row_display_options")
        val PERFORMANCE_MODE = stringPreferencesKey("performance_mode")
    }

    val settingsFlow: Flow<KeyboardSettings> = context.keyboardDataStore.data.map { prefs ->
        val recentRaw = prefs[Keys.RECENT_EMOJIS]
        val recentList = if (recentRaw.isNullOrBlank()) {
            KeyboardSettings().recentEmojis
        } else {
            recentRaw.split("|").filter { it.isNotBlank() }.take(MAX_RECENT_EMOJIS)
        }
        KeyboardSettings(
            activeLanguage = KeyboardLanguage.fromCode(prefs[Keys.ACTIVE_LANGUAGE]),
            themeMode = AppThemeMode.fromCode(prefs[Keys.THEME_MODE]),
            keyboardThemeId = KeyboardThemeId.fromCode(prefs[Keys.KEYBOARD_THEME_ID]),
            backgroundPreset = BackgroundPreset.fromCode(prefs[Keys.BG_PRESET]),
            customBackgroundPath = prefs[Keys.CUSTOM_BG_PATH] ?: "",
            backgroundBlur = (prefs[Keys.BG_BLUR] ?: 0f).coerceIn(0f, 25f),
            backgroundDarkness = (prefs[Keys.BG_DARKNESS] ?: 0.35f).coerceIn(0f, 0.85f),
            keyOpacity = (prefs[Keys.KEY_OPACITY] ?: 0.88f).coerceIn(0.25f, 1.0f),
            keyboardHeightDp = (prefs[Keys.KEYBOARD_HEIGHT] ?: DefaultKeyboardSizes.HEIGHT_DP)
                .coerceIn(DefaultKeyboardSizes.MIN_HEIGHT_DP, DefaultKeyboardSizes.MAX_HEIGHT_DP),
            keySizeScale = (prefs[Keys.KEY_SIZE_SCALE] ?: DefaultKeyboardSizes.KEY_SIZE_SCALE).coerceIn(0.75f, 1.15f),
            keyTextScale = (prefs[Keys.KEY_TEXT_SCALE] ?: DefaultKeyboardSizes.KEY_TEXT_SCALE).coerceIn(0.80f, 1.60f),
            bottomBarHeightDp = (prefs[Keys.BOTTOM_BAR_HEIGHT] ?: DefaultKeyboardSizes.BOTTOM_BAR_HEIGHT_DP).coerceIn(36f, 62f),
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: false,
            soundProfile = SoundProfile.fromCode(prefs[Keys.SOUND_PROFILE]),
            soundVolume = (prefs[Keys.SOUND_VOLUME] ?: 0.65f).coerceIn(0.1f, 1.0f),
            distinctSpaceDeleteSound = prefs[Keys.DISTINCT_SPACE_DELETE_SOUND] ?: true,
            autoCorrectEnabled = prefs[Keys.AUTOCORRECT_ENABLED] ?: true,
            predictionsEnabled = prefs[Keys.PREDICTIONS_ENABLED] ?: true,
            disableEmojiSuggestions = prefs[Keys.DISABLE_EMOJI_SUGGESTIONS] ?: false,
            aiSuggestionsEnabled = prefs[Keys.AI_SUGGESTIONS_ENABLED] ?: true,
            aiButtonPosition = AiButtonPosition.fromCode(prefs[Keys.AI_BUTTON_POSITION]),
            aiExecutionMode = AiExecutionMode.fromCode(prefs[Keys.AI_EXECUTION_MODE]),
            aiProofreadDialect = AiProofreadDialect.fromCode(prefs[Keys.AI_PROOFREAD_DIALECT]),
            iraqiDialectEnabled = prefs[Keys.IRAQI_DIALECT_ENABLED] ?: true,
            handwritingMode = HandwritingMode.fromCode(prefs[Keys.HANDWRITING_MODE]),
            recentEmojis = recentList,
            emojiUsageCounts = decodeEmojiUsageCounts(prefs[Keys.EMOJI_USAGE_COUNTS]),
            wordEmojiUsage = decodeUserBigrams(prefs[Keys.WORD_EMOJI_USAGE]),
            emojiSkinTones = com.example.engine.EmojiSkinToneHelper.decodePreferences(prefs[Keys.EMOJI_SKIN_TONES]),
            lastEmojiCategoryId = prefs[Keys.LAST_EMOJI_CATEGORY] ?: "smileys",
            voiceListeningLevelPercent = (prefs[Keys.VOICE_LISTENING_LEVEL] ?: 75).coerceIn(10, 100),
            hiddenSuggestions = prefs[Keys.HIDDEN_SUGGESTIONS] ?: emptySet(),
            userBigrams = decodeUserBigrams(prefs[Keys.USER_BIGRAMS]),
            spacebarCursorSwipeEnabled = prefs[Keys.SPACEBAR_CURSOR_SWIPE_ENABLED] ?: true,
            backspaceSwipeDeleteEnabled = prefs[Keys.BACKSPACE_SWIPE_DELETE_ENABLED] ?: true,
            swipeDeleteMode = SwipeDeleteMode.fromCode(prefs[Keys.SWIPE_DELETE_MODE]),
            showNumberRow = prefs[Keys.SHOW_NUMBER_ROW] ?: true,
            showTopBar = prefs[Keys.SHOW_TOP_BAR] ?: true,
            oneHandedModeEnabled = prefs[Keys.ONE_HANDED_MODE_ENABLED] ?: false,
            oneHandedSide = OneHandedSide.fromCode(prefs[Keys.ONE_HANDED_SIDE]),
            floatingKeyboardEnabled = prefs[Keys.FLOATING_KEYBOARD_ENABLED] ?: false,
            floatingOffsetXFraction = (prefs[Keys.FLOATING_OFFSET_X_FRACTION] ?: 0.5f).coerceIn(0f, 1f),
            floatingOffsetYDp = (prefs[Keys.FLOATING_OFFSET_Y_DP] ?: 0f).coerceIn(0f, 120f),
            fancyFontStyle = FancyFontStyle.fromCode(prefs[Keys.FANCY_FONT_STYLE]),
            incognitoModeEnabled = prefs[Keys.INCOGNITO_MODE_ENABLED] ?: false,
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR_ENABLED] ?: false,
            toolbarOrder = ToolbarToolId.decodeOrder(prefs[Keys.TOOLBAR_ORDER]),
            toolbarVisibleTools = ToolbarToolId.decodeVisible(prefs[Keys.TOOLBAR_VISIBLE_TOOLS]),
            shortcutsEnabled = prefs[Keys.SHORTCUTS_ENABLED] ?: true,
            shortcutsAutoExpandOnSpaceOrEnter = prefs[Keys.SHORTCUTS_AUTO_EXPAND] ?: true,
            textShortcuts = TextShortcutEngine.decodeShortcuts(prefs[Keys.TEXT_SHORTCUTS_JSON]),
            mrGestureSettings = readMrGestureSettings(prefs),
            mrRowDisplayOptions = MrRowDisplayOption.decode(prefs[Keys.MR_ROW_DISPLAY_OPTIONS]),
            performanceMode = PerformanceMode.fromCode(prefs[Keys.PERFORMANCE_MODE])
        )
    }

    private fun readMrGestureSettings(prefs: Preferences): MrGestureSettings = MrGestureSettings(
        swipeDownToolsEnabled = prefs[Keys.MR_SWIPE_DOWN_ENABLED] ?: true,
        swipeDownSensitivity = MrSwipeSensitivity.fromCode(prefs[Keys.MR_SWIPE_DOWN_SENSITIVITY]),
        swipeDownMinVelocityDpPerSec = (prefs[Keys.MR_SWIPE_DOWN_MIN_VELOCITY] ?: 135f).coerceIn(80f, 1200f),
        swipeDownMinDistanceDp = (prefs[Keys.MR_SWIPE_DOWN_MIN_DISTANCE] ?: 16f).coerceIn(10f, 60f),
        longPressDragCaptureEnabled = prefs[Keys.MR_LONG_PRESS_DRAG_ENABLED] ?: true,
        longPressDurationMs = (prefs[Keys.MR_LONG_PRESS_DURATION_MS] ?: 360L).coerceIn(200L, 800L),
        captureBoxSizeDp = (prefs[Keys.MR_CAPTURE_BOX_SIZE_DP] ?: 200f).coerceIn(120f, 560f),
        captureBoxHeightDp = (prefs[Keys.MR_CAPTURE_BOX_HEIGHT_DP] ?: 0f).let { h ->
            if (h <= 0f) 0f else h.coerceIn(72f, 640f)
        },
        defaultPostCaptureAction = MrPostCaptureAction.fromCode(prefs[Keys.MR_POST_CAPTURE_ACTION]),
        captureSourceLanguage = MrCaptureSourceLanguage.fromCode(prefs[Keys.MR_CAPTURE_SOURCE_LANG]),
        captureTargetLanguage = MrCaptureTargetLanguage.fromCode(prefs[Keys.MR_CAPTURE_TARGET_LANG]),
        captureHapticsEnabled = prefs[Keys.MR_CAPTURE_HAPTICS_ENABLED] ?: true,
        floatingButtonSizeDp = (prefs[Keys.MR_FLOATING_BTN_SIZE_DP] ?: 52f).coerceIn(44f, 72f),
        floatingButtonAlpha = (prefs[Keys.MR_FLOATING_BTN_ALPHA] ?: 0.90f).coerceIn(0.45f, 1.0f),
        keepFloatingAfterKeyboardClose = prefs[Keys.MR_KEEP_FLOATING_AFTER_CLOSE] ?: true,
        showFirstUseHint = prefs[Keys.MR_SHOW_FIRST_USE_HINT] ?: true,
        firstUseHintDismissed = prefs[Keys.MR_FIRST_USE_HINT_DISMISSED] ?: false,
        notificationShortcutEnabled = prefs[Keys.MR_NOTIFICATION_SHORTCUT_ENABLED] ?: false
    )

    suspend fun setLanguage(language: KeyboardLanguage) {
        context.keyboardDataStore.edit { it[Keys.ACTIVE_LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.keyboardDataStore.edit { it[Keys.THEME_MODE] = mode.code }
    }

    suspend fun setKeyboardThemeId(themeId: KeyboardThemeId) {
        context.keyboardDataStore.edit { it[Keys.KEYBOARD_THEME_ID] = themeId.code }
    }

    suspend fun saveBackgroundSettings(
        preset: BackgroundPreset,
        customPath: String,
        blur: Float,
        darkness: Float,
        keyOpacity: Float
    ) {
        context.keyboardDataStore.edit {
            it[Keys.BG_PRESET] = preset.code
            it[Keys.CUSTOM_BG_PATH] = customPath
            it[Keys.BG_BLUR] = blur.coerceIn(0f, 25f)
            it[Keys.BG_DARKNESS] = darkness.coerceIn(0f, 0.85f)
            it[Keys.KEY_OPACITY] = keyOpacity.coerceIn(0.25f, 1.0f)
        }
    }

    suspend fun resetBackgroundToDefault() {
        context.keyboardDataStore.edit {
            it[Keys.BG_PRESET] = BackgroundPreset.DEFAULT.code
            it[Keys.CUSTOM_BG_PATH] = ""
            it[Keys.BG_BLUR] = 0f
            it[Keys.BG_DARKNESS] = 0.35f
            it[Keys.KEY_OPACITY] = 0.88f
        }
    }

    suspend fun saveSizeSettings(
        keyboardHeightDp: Float,
        keySizeScale: Float,
        keyTextScale: Float,
        bottomBarHeightDp: Float
    ) {
        context.keyboardDataStore.edit {
            it[Keys.KEYBOARD_HEIGHT] = keyboardHeightDp.coerceIn(
                DefaultKeyboardSizes.MIN_HEIGHT_DP,
                DefaultKeyboardSizes.MAX_HEIGHT_DP
            )
            it[Keys.KEY_SIZE_SCALE] = keySizeScale.coerceIn(0.75f, 1.15f)
            it[Keys.KEY_TEXT_SCALE] = keyTextScale.coerceIn(0.80f, 1.60f)
            it[Keys.BOTTOM_BAR_HEIGHT] = bottomBarHeightDp.coerceIn(36f, 62f)
        }
    }

    suspend fun resetSizeToDefault() {
        saveSizeSettings(
            keyboardHeightDp = DefaultKeyboardSizes.HEIGHT_DP,
            keySizeScale = DefaultKeyboardSizes.KEY_SIZE_SCALE,
            keyTextScale = DefaultKeyboardSizes.KEY_TEXT_SCALE,
            bottomBarHeightDp = DefaultKeyboardSizes.BOTTOM_BAR_HEIGHT_DP
        )
    }

    suspend fun setKeyboardHeight(heightDp: Float) {
        context.keyboardDataStore.edit {
            it[Keys.KEYBOARD_HEIGHT] = heightDp.coerceIn(
                DefaultKeyboardSizes.MIN_HEIGHT_DP,
                DefaultKeyboardSizes.MAX_HEIGHT_DP
            )
        }
    }

    suspend fun setKeyTextScale(scale: Float) {
        context.keyboardDataStore.edit { it[Keys.KEY_TEXT_SCALE] = scale.coerceIn(0.80f, 1.60f) }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setSoundProfile(profile: SoundProfile) {
        context.keyboardDataStore.edit { it[Keys.SOUND_PROFILE] = profile.code }
    }

    suspend fun setSoundVolume(volume: Float) {
        context.keyboardDataStore.edit { it[Keys.SOUND_VOLUME] = volume.coerceIn(0.1f, 1.0f) }
    }

    suspend fun setDistinctSpaceDeleteSound(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.DISTINCT_SPACE_DELETE_SOUND] = enabled }
    }

    suspend fun setAutoCorrectEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.AUTOCORRECT_ENABLED] = enabled }
    }

    suspend fun setPredictionsEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.PREDICTIONS_ENABLED] = enabled }
    }

    suspend fun setDisableEmojiSuggestions(disabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.DISABLE_EMOJI_SUGGESTIONS] = disabled }
    }

    suspend fun setAiSuggestionsEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.AI_SUGGESTIONS_ENABLED] = enabled }
    }

    suspend fun setAiButtonPosition(position: AiButtonPosition) {
        context.keyboardDataStore.edit {
            it[Keys.AI_BUTTON_POSITION] = position.code
            if (position == AiButtonPosition.NUMBER_ROW) {
                it[Keys.SHOW_NUMBER_ROW] = true
            }
        }
    }

    suspend fun setAiExecutionMode(mode: AiExecutionMode) {
        context.keyboardDataStore.edit { it[Keys.AI_EXECUTION_MODE] = mode.code }
    }

    suspend fun setAiProofreadDialect(dialect: AiProofreadDialect) {
        context.keyboardDataStore.edit { it[Keys.AI_PROOFREAD_DIALECT] = dialect.code }
    }

    suspend fun setIraqiDialectEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.IRAQI_DIALECT_ENABLED] = enabled }
    }

    suspend fun setHandwritingMode(mode: HandwritingMode) {
        context.keyboardDataStore.edit { it[Keys.HANDWRITING_MODE] = mode.code }
    }

    suspend fun setSpacebarCursorSwipeEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.SPACEBAR_CURSOR_SWIPE_ENABLED] = enabled }
    }

    suspend fun setBackspaceSwipeDeleteEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.BACKSPACE_SWIPE_DELETE_ENABLED] = enabled }
    }

    suspend fun setSwipeDeleteMode(mode: SwipeDeleteMode) {
        context.keyboardDataStore.edit { it[Keys.SWIPE_DELETE_MODE] = mode.code }
    }

    suspend fun setShowNumberRow(visible: Boolean) {
        context.keyboardDataStore.edit { it[Keys.SHOW_NUMBER_ROW] = visible }
    }

    suspend fun setShowTopBar(visible: Boolean) {
        context.keyboardDataStore.edit { it[Keys.SHOW_TOP_BAR] = visible }
    }

    suspend fun setSavedDeletedUndoChunks(chunks: List<String>) {
        context.keyboardDataStore.edit { prefs ->
            if (chunks.isEmpty()) {
                prefs.remove(Keys.SAVED_DELETED_UNDO_CHUNKS)
            } else {
                val arr = org.json.JSONArray()
                chunks.takeLast(200).forEach { arr.put(it) }
                prefs[Keys.SAVED_DELETED_UNDO_CHUNKS] = arr.toString()
            }
        }
    }

    suspend fun getSavedDeletedUndoChunks(): List<String> {
        val raw = context.keyboardDataStore.data.first()[Keys.SAVED_DELETED_UNDO_CHUNKS]
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "")
                    if (item.isNotEmpty()) add(item)
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun setOneHandedModeEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit {
            it[Keys.ONE_HANDED_MODE_ENABLED] = enabled
            if (enabled) {
                it[Keys.FLOATING_KEYBOARD_ENABLED] = false
            }
        }
    }

    suspend fun setOneHandedSide(side: OneHandedSide) {
        context.keyboardDataStore.edit { it[Keys.ONE_HANDED_SIDE] = side.code }
    }

    suspend fun setFloatingKeyboardEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit {
            it[Keys.FLOATING_KEYBOARD_ENABLED] = enabled
            if (enabled) {
                it[Keys.ONE_HANDED_MODE_ENABLED] = false
            }
        }
    }

    suspend fun setFloatingKeyboardOffset(offsetXFraction: Float, offsetYDp: Float) {
        context.keyboardDataStore.edit {
            it[Keys.FLOATING_OFFSET_X_FRACTION] = offsetXFraction.coerceIn(0f, 1f)
            it[Keys.FLOATING_OFFSET_Y_DP] = offsetYDp.coerceIn(0f, 120f)
        }
    }

    suspend fun setFancyFontStyle(style: FancyFontStyle) {
        context.keyboardDataStore.edit { it[Keys.FANCY_FONT_STYLE] = style.code }
    }

    suspend fun setIncognitoModeEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.INCOGNITO_MODE_ENABLED] = enabled }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.DYNAMIC_COLOR_ENABLED] = enabled }
    }

    suspend fun setPerformanceMode(mode: PerformanceMode) {
        context.keyboardDataStore.edit { it[Keys.PERFORMANCE_MODE] = mode.code }
    }

    suspend fun setToolbarToolVisible(tool: ToolbarToolId, visible: Boolean) {
        context.keyboardDataStore.edit { prefs ->
            val current = ToolbarToolId.decodeVisible(prefs[Keys.TOOLBAR_VISIBLE_TOOLS]).toMutableSet()
            if (visible) {
                current.add(tool)
            } else if (current.size > 1) {
                current.remove(tool)
            }
            prefs[Keys.TOOLBAR_VISIBLE_TOOLS] = ToolbarToolId.encodeVisible(current)
        }
    }

    suspend fun moveToolbarTool(tool: ToolbarToolId, delta: Int) {
        context.keyboardDataStore.edit { prefs ->
            val list = ToolbarToolId.decodeOrder(prefs[Keys.TOOLBAR_ORDER]).toMutableList()
            val idx = list.indexOf(tool)
            if (idx >= 0) {
                val target = (idx + delta).coerceIn(0, list.lastIndex)
                if (target != idx) {
                    val moved = list.removeAt(idx)
                    list.add(target, moved)
                    prefs[Keys.TOOLBAR_ORDER] = ToolbarToolId.encodeOrder(list)
                }
            }
        }
    }

    suspend fun resetToolbarToDefault() {
        context.keyboardDataStore.edit { prefs ->
            prefs[Keys.TOOLBAR_ORDER] = ToolbarToolId.encodeOrder(ToolbarToolId.defaultOrder)
            prefs[Keys.TOOLBAR_VISIBLE_TOOLS] = ToolbarToolId.encodeVisible(ToolbarToolId.defaultVisibleSet)
        }
    }

    suspend fun recordRecentEmoji(emoji: String) {
        if (emoji.isBlank()) return
        context.keyboardDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_EMOJIS]
                ?.split("|")
                ?.filter { it.isNotBlank() }
                ?: KeyboardSettings().recentEmojis
            val updated = (listOf(emoji) + current.filter { it != emoji }).take(MAX_RECENT_EMOJIS)
            prefs[Keys.RECENT_EMOJIS] = updated.joinToString("|")

            val base = com.example.engine.EmojiSkinToneHelper.baseEmojiFor(emoji)
            if (base.isNotBlank()) {
                val counts = decodeEmojiUsageCounts(prefs[Keys.EMOJI_USAGE_COUNTS]).toMutableMap()
                counts[base] = ((counts[base] ?: 0) + 1).coerceAtMost(10_000)
                prefs[Keys.EMOJI_USAGE_COUNTS] = encodeEmojiUsageCounts(counts)
            }
        }
    }

    suspend fun recordWordEmojiUsage(word: String, emoji: String) {
        val normWord = normalizeWordKey(word)
        if (normWord.length < 2 || emoji.isBlank()) return
        context.keyboardDataStore.edit { prefs ->
            // 1. Update recent emojis
            val currentRecent = prefs[Keys.RECENT_EMOJIS]
                ?.split("|")
                ?.filter { it.isNotBlank() }
                ?: KeyboardSettings().recentEmojis
            prefs[Keys.RECENT_EMOJIS] = (listOf(emoji) + currentRecent.filter { it != emoji })
                .take(MAX_RECENT_EMOJIS)
                .joinToString("|")

            // 2. Increment global usage count for this emoji
            val baseEmoji = com.example.engine.EmojiSkinToneHelper.baseEmojiFor(emoji)
            if (baseEmoji.isNotBlank()) {
                val counts = decodeEmojiUsageCounts(prefs[Keys.EMOJI_USAGE_COUNTS]).toMutableMap()
                counts[baseEmoji] = ((counts[baseEmoji] ?: 0) + 1).coerceAtMost(10_000)
                prefs[Keys.EMOJI_USAGE_COUNTS] = encodeEmojiUsageCounts(counts)
            }

            // 3. Record per-word emoji preference (most recently chosen first, deduplicated by base emoji)
            val wordMap = decodeUserBigrams(prefs[Keys.WORD_EMOJI_USAGE]).toMutableMap()
            val existing = wordMap[normWord].orEmpty()
            val updated = (listOf(emoji) + existing.filterNot {
                com.example.engine.EmojiSkinToneHelper.baseEmojiFor(it) == baseEmoji
            }).take(4)
            wordMap[normWord] = updated
            val trimmed = if (wordMap.size > 240) {
                wordMap.entries.toList().takeLast(240).associate { it.key to it.value }
            } else {
                wordMap
            }
            prefs[Keys.WORD_EMOJI_USAGE] = encodeUserBigrams(trimmed)
        }
    }

    suspend fun setLastEmojiCategory(categoryId: String) {
        if (categoryId.isBlank()) return
        context.keyboardDataStore.edit { it[Keys.LAST_EMOJI_CATEGORY] = categoryId }
    }

    suspend fun setEmojiSkinTone(baseEmoji: String, chosenVariant: String) {
        val canonicalBase = com.example.engine.EmojiSkinToneHelper.baseEmojiFor(baseEmoji)
        if (canonicalBase.isBlank() || chosenVariant.isBlank()) return
        context.keyboardDataStore.edit { prefs ->
            val current = com.example.engine.EmojiSkinToneHelper
                .decodePreferences(prefs[Keys.EMOJI_SKIN_TONES])
                .toMutableMap()
            if (chosenVariant == canonicalBase) {
                current.remove(canonicalBase)
            } else {
                current[canonicalBase] = chosenVariant
            }
            prefs[Keys.EMOJI_SKIN_TONES] = com.example.engine.EmojiSkinToneHelper.encodePreferences(current)
        }
    }

    suspend fun setVoiceListeningLevelPercent(percent: Int) {
        context.keyboardDataStore.edit { it[Keys.VOICE_LISTENING_LEVEL] = percent.coerceIn(10, 100) }
    }

    suspend fun hideSuggestion(normalizedWord: String) {
        if (normalizedWord.isBlank()) return
        context.keyboardDataStore.edit { prefs ->
            val current = prefs[Keys.HIDDEN_SUGGESTIONS] ?: emptySet()
            prefs[Keys.HIDDEN_SUGGESTIONS] = current + normalizedWord
            // Also purge from recorded user bigrams so it isn't suggested as a next word
            val bigrams = decodeUserBigrams(prefs[Keys.USER_BIGRAMS]).toMutableMap()
            bigrams.remove(normalizedWord)
            val cleaned = bigrams.mapValues { (_, list) ->
                list.filterNot { candidate -> normalizeWordKey(candidate) == normalizedWord }
            }.filterValues { it.isNotEmpty() }
            prefs[Keys.USER_BIGRAMS] = encodeUserBigrams(cleaned)
        }
    }

    suspend fun unhideSuggestion(normalizedWord: String) {
        if (normalizedWord.isBlank()) return
        context.keyboardDataStore.edit { prefs ->
            val current = prefs[Keys.HIDDEN_SUGGESTIONS] ?: emptySet()
            if (current.contains(normalizedWord)) {
                prefs[Keys.HIDDEN_SUGGESTIONS] = current - normalizedWord
            }
        }
    }

    suspend fun recordUserBigram(prevNormalized: String, nextWord: String) {
        if (prevNormalized.isBlank() || nextWord.isBlank()) return
        context.keyboardDataStore.edit { prefs ->
            val currentMap = decodeUserBigrams(prefs[Keys.USER_BIGRAMS]).toMutableMap()
            val existingList = currentMap[prevNormalized].orEmpty()
            val updatedList = (listOf(nextWord) + existingList.filterNot { it == nextWord }).take(6)
            currentMap[prevNormalized] = updatedList
            // Keep most recent 240 trigger words
            val trimmedMap = if (currentMap.size > 240) {
                currentMap.entries.toList().takeLast(240).associate { it.key to it.value }
            } else {
                currentMap
            }
            prefs[Keys.USER_BIGRAMS] = encodeUserBigrams(trimmedMap)
        }
    }

    suspend fun clearLearnedExtras() {
        context.keyboardDataStore.edit { prefs ->
            prefs.remove(Keys.HIDDEN_SUGGESTIONS)
            prefs.remove(Keys.USER_BIGRAMS)
            prefs.remove(Keys.WORD_EMOJI_USAGE)
        }
    }

    suspend fun snapshotExtras(): Pair<Set<String>, Map<String, List<String>>> {
        val prefs = context.keyboardDataStore.data.first()
        return (prefs[Keys.HIDDEN_SUGGESTIONS] ?: emptySet()) to decodeUserBigrams(prefs[Keys.USER_BIGRAMS])
    }

    private fun normalizeWordKey(input: String): String {
        return input.trim()
            .replace(Regex("[\u064B-\u065F\u0670\u0640]"), "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .lowercase()
    }

    suspend fun applyCloudSettings(cloud: KeyboardSettings) {
        context.keyboardDataStore.edit {
            it[Keys.ACTIVE_LANGUAGE] = cloud.activeLanguage.code
            it[Keys.THEME_MODE] = cloud.themeMode.code
            it[Keys.KEYBOARD_THEME_ID] = cloud.keyboardThemeId.code
            it[Keys.BG_PRESET] = cloud.backgroundPreset.code
            it[Keys.CUSTOM_BG_PATH] = cloud.customBackgroundPath
            it[Keys.BG_BLUR] = cloud.backgroundBlur.coerceIn(0f, 25f)
            it[Keys.BG_DARKNESS] = cloud.backgroundDarkness.coerceIn(0f, 0.85f)
            it[Keys.KEY_OPACITY] = cloud.keyOpacity.coerceIn(0.25f, 1.0f)
            it[Keys.KEYBOARD_HEIGHT] = cloud.keyboardHeightDp.coerceIn(
                DefaultKeyboardSizes.MIN_HEIGHT_DP,
                DefaultKeyboardSizes.MAX_HEIGHT_DP
            )
            it[Keys.KEY_SIZE_SCALE] = cloud.keySizeScale.coerceIn(0.75f, 1.15f)
            it[Keys.KEY_TEXT_SCALE] = cloud.keyTextScale.coerceIn(0.80f, 1.60f)
            it[Keys.BOTTOM_BAR_HEIGHT] = cloud.bottomBarHeightDp.coerceIn(36f, 62f)
            it[Keys.VIBRATION_ENABLED] = cloud.vibrationEnabled
            it[Keys.SOUND_ENABLED] = cloud.soundEnabled
            it[Keys.SOUND_PROFILE] = cloud.soundProfile.code
            it[Keys.SOUND_VOLUME] = cloud.soundVolume.coerceIn(0.1f, 1.0f)
            it[Keys.DISTINCT_SPACE_DELETE_SOUND] = cloud.distinctSpaceDeleteSound
            it[Keys.AUTOCORRECT_ENABLED] = cloud.autoCorrectEnabled
            it[Keys.PREDICTIONS_ENABLED] = cloud.predictionsEnabled
            it[Keys.DISABLE_EMOJI_SUGGESTIONS] = cloud.disableEmojiSuggestions
            it[Keys.AI_SUGGESTIONS_ENABLED] = cloud.aiSuggestionsEnabled
            it[Keys.AI_BUTTON_POSITION] = cloud.aiButtonPosition.code
            it[Keys.AI_PROOFREAD_DIALECT] = cloud.aiProofreadDialect.code
            it[Keys.IRAQI_DIALECT_ENABLED] = cloud.iraqiDialectEnabled
            it[Keys.HANDWRITING_MODE] = cloud.handwritingMode.code
            it[Keys.RECENT_EMOJIS] = cloud.recentEmojis.filter { e -> e.isNotBlank() }.take(MAX_RECENT_EMOJIS).joinToString("|")
            it[Keys.SPACEBAR_CURSOR_SWIPE_ENABLED] = cloud.spacebarCursorSwipeEnabled
            it[Keys.BACKSPACE_SWIPE_DELETE_ENABLED] = cloud.backspaceSwipeDeleteEnabled
            it[Keys.SWIPE_DELETE_MODE] = cloud.swipeDeleteMode.code
            it[Keys.SHOW_NUMBER_ROW] = cloud.showNumberRow
            it[Keys.SHOW_TOP_BAR] = cloud.showTopBar
            it[Keys.ONE_HANDED_MODE_ENABLED] = cloud.oneHandedModeEnabled
            it[Keys.ONE_HANDED_SIDE] = cloud.oneHandedSide.code
            it[Keys.FLOATING_KEYBOARD_ENABLED] = cloud.floatingKeyboardEnabled
            it[Keys.FLOATING_OFFSET_X_FRACTION] = cloud.floatingOffsetXFraction.coerceIn(0f, 1f)
            it[Keys.FLOATING_OFFSET_Y_DP] = cloud.floatingOffsetYDp.coerceIn(0f, 120f)
            it[Keys.FANCY_FONT_STYLE] = cloud.fancyFontStyle.code
            it[Keys.INCOGNITO_MODE_ENABLED] = cloud.incognitoModeEnabled
            it[Keys.DYNAMIC_COLOR_ENABLED] = cloud.dynamicColorEnabled
            it[Keys.TOOLBAR_ORDER] = ToolbarToolId.encodeOrder(cloud.toolbarOrder)
            it[Keys.TOOLBAR_VISIBLE_TOOLS] = ToolbarToolId.encodeVisible(cloud.toolbarVisibleTools)
            it[Keys.SHORTCUTS_ENABLED] = cloud.shortcutsEnabled
            it[Keys.SHORTCUTS_AUTO_EXPAND] = cloud.shortcutsAutoExpandOnSpaceOrEnter
            it[Keys.TEXT_SHORTCUTS_JSON] = TextShortcutEngine.encodeShortcuts(cloud.textShortcuts)
            it[Keys.HIDDEN_SUGGESTIONS] = cloud.hiddenSuggestions.filter { w -> w.isNotBlank() }.take(500).toSet()
            it[Keys.USER_BIGRAMS] = encodeUserBigrams(cloud.userBigrams).take(30000)
            it[Keys.MR_ROW_DISPLAY_OPTIONS] = MrRowDisplayOption.encode(cloud.mrRowDisplayOptions)
            it[Keys.PERFORMANCE_MODE] = cloud.performanceMode.code
            writeMrGestureSettings(it, cloud.mrGestureSettings)
        }
    }

    private fun writeMrGestureSettings(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        mr: MrGestureSettings
    ) {
        prefs[Keys.MR_SWIPE_DOWN_ENABLED] = mr.swipeDownToolsEnabled
        prefs[Keys.MR_SWIPE_DOWN_SENSITIVITY] = mr.swipeDownSensitivity.code
        prefs[Keys.MR_SWIPE_DOWN_MIN_VELOCITY] = mr.swipeDownMinVelocityDpPerSec.coerceIn(80f, 1200f)
        prefs[Keys.MR_SWIPE_DOWN_MIN_DISTANCE] = mr.swipeDownMinDistanceDp.coerceIn(10f, 60f)
        prefs[Keys.MR_LONG_PRESS_DRAG_ENABLED] = mr.longPressDragCaptureEnabled
        prefs[Keys.MR_LONG_PRESS_DURATION_MS] = mr.longPressDurationMs.coerceIn(200L, 800L)
        prefs[Keys.MR_CAPTURE_BOX_SIZE_DP] = mr.captureBoxSizeDp.coerceIn(120f, 560f)
        prefs[Keys.MR_CAPTURE_BOX_HEIGHT_DP] = if (mr.captureBoxHeightDp <= 0f) 0f else mr.captureBoxHeightDp.coerceIn(72f, 640f)
        prefs[Keys.MR_POST_CAPTURE_ACTION] = mr.defaultPostCaptureAction.code
        prefs[Keys.MR_CAPTURE_SOURCE_LANG] = mr.captureSourceLanguage.code
        prefs[Keys.MR_CAPTURE_TARGET_LANG] = mr.captureTargetLanguage.code
        prefs[Keys.MR_CAPTURE_HAPTICS_ENABLED] = mr.captureHapticsEnabled
        prefs[Keys.MR_FLOATING_BTN_SIZE_DP] = mr.floatingButtonSizeDp.coerceIn(44f, 72f)
        prefs[Keys.MR_FLOATING_BTN_ALPHA] = mr.floatingButtonAlpha.coerceIn(0.45f, 1.0f)
        prefs[Keys.MR_KEEP_FLOATING_AFTER_CLOSE] = mr.keepFloatingAfterKeyboardClose
        prefs[Keys.MR_SHOW_FIRST_USE_HINT] = mr.showFirstUseHint
        prefs[Keys.MR_FIRST_USE_HINT_DISMISSED] = mr.firstUseHintDismissed
        prefs[Keys.MR_NOTIFICATION_SHORTCUT_ENABLED] = mr.notificationShortcutEnabled
    }

    suspend fun updateMrGestureSettings(transform: (MrGestureSettings) -> MrGestureSettings) {
        context.keyboardDataStore.edit { prefs ->
            val updated = transform(readMrGestureSettings(prefs))
            writeMrGestureSettings(prefs, updated)
        }
    }

    suspend fun setMrCaptureTargetLanguage(language: MrCaptureTargetLanguage) {
        context.keyboardDataStore.edit { it[Keys.MR_CAPTURE_TARGET_LANG] = language.code }
    }

    suspend fun setMrCaptureLanguagePair(
        source: MrCaptureSourceLanguage,
        target: MrCaptureTargetLanguage
    ) {
        context.keyboardDataStore.edit {
            it[Keys.MR_CAPTURE_SOURCE_LANG] = source.code
            it[Keys.MR_CAPTURE_TARGET_LANG] = target.code
        }
    }

    suspend fun setMrCaptureBoxDimensions(widthDp: Float, heightDp: Float) {
        context.keyboardDataStore.edit {
            it[Keys.MR_CAPTURE_BOX_SIZE_DP] = widthDp.coerceIn(120f, 560f)
            it[Keys.MR_CAPTURE_BOX_HEIGHT_DP] = heightDp.coerceIn(72f, 640f)
        }
    }

    suspend fun setMrPostCaptureAction(action: MrPostCaptureAction) {
        context.keyboardDataStore.edit { it[Keys.MR_POST_CAPTURE_ACTION] = action.code }
    }

    suspend fun setMrNotificationShortcutEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.MR_NOTIFICATION_SHORTCUT_ENABLED] = enabled }
    }

    suspend fun setMrRowDisplayOptions(options: List<MrRowDisplayOption>) {
        val sanitized = options.distinct().take(MrRowDisplayOption.MAX_SELECTED)
            .ifEmpty { MrRowDisplayOption.defaultSelection }
        context.keyboardDataStore.edit {
            it[Keys.MR_ROW_DISPLAY_OPTIONS] = MrRowDisplayOption.encode(sanitized)
        }
    }

    suspend fun dismissMrFirstUseHint() {
        context.keyboardDataStore.edit { it[Keys.MR_FIRST_USE_HINT_DISMISSED] = true }
    }

    suspend fun setMrShowFirstUseHint(show: Boolean) {
        context.keyboardDataStore.edit {
            it[Keys.MR_SHOW_FIRST_USE_HINT] = show
            if (show) {
                it[Keys.MR_FIRST_USE_HINT_DISMISSED] = false
            }
        }
    }

    suspend fun getMrGestureSettingsSnapshot(): MrGestureSettings =
        readMrGestureSettings(context.keyboardDataStore.data.first())

    suspend fun setShortcutsEnabled(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.SHORTCUTS_ENABLED] = enabled }
    }

    suspend fun setShortcutsAutoExpandOnSpaceOrEnter(enabled: Boolean) {
        context.keyboardDataStore.edit { it[Keys.SHORTCUTS_AUTO_EXPAND] = enabled }
    }

    suspend fun addOrUpdateShortcut(trigger: String, expansion: String, existingId: String? = null) {
        val cleanTrigger = trigger.trim()
        val cleanExpansion = expansion.trim()
        if (cleanTrigger.isEmpty() || cleanExpansion.isEmpty()) return
        context.keyboardDataStore.edit { prefs ->
            val current = TextShortcutEngine.decodeShortcuts(prefs[Keys.TEXT_SHORTCUTS_JSON]).toMutableList()
            val editIdx = if (!existingId.isNullOrBlank()) {
                current.indexOfFirst { it.id == existingId }
            } else {
                current.indexOfFirst { it.trigger.trim().equals(cleanTrigger, ignoreCase = true) }
            }
            if (editIdx >= 0) {
                val old = current[editIdx]
                current[editIdx] = old.copy(trigger = cleanTrigger, expansion = cleanExpansion)
            } else {
                current.add(0, TextShortcut(trigger = cleanTrigger, expansion = cleanExpansion))
            }
            prefs[Keys.TEXT_SHORTCUTS_JSON] = TextShortcutEngine.encodeShortcuts(current)
        }
    }

    suspend fun deleteShortcut(id: String) {
        context.keyboardDataStore.edit { prefs ->
            val current = TextShortcutEngine.decodeShortcuts(prefs[Keys.TEXT_SHORTCUTS_JSON])
            val updated = current.filterNot { it.id == id }
            prefs[Keys.TEXT_SHORTCUTS_JSON] = TextShortcutEngine.encodeShortcuts(updated)
        }
    }

    suspend fun clearAllShortcuts() {
        context.keyboardDataStore.edit { prefs ->
            prefs[Keys.TEXT_SHORTCUTS_JSON] = "[]"
        }
    }

    suspend fun resetShortcutsToDefault() {
        context.keyboardDataStore.edit { prefs ->
            prefs[Keys.TEXT_SHORTCUTS_JSON] = TextShortcutEngine.encodeShortcuts(TextShortcutDefaults.defaultShortcuts)
        }
    }
}
