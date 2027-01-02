package com.example.ime

import com.example.data.repository.ClipboardOrdering
import com.example.ui.theme.AppIcons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import com.example.data.local.ClipboardEntity
import com.example.data.preferences.KeyboardLanguage
import com.example.engine.CalculatorEvaluator
import com.example.engine.EmojiCatalog
import com.example.engine.EmojiCategory
import com.example.engine.EmojiSkinToneHelper
import com.example.engine.IosEmojiAtlas
import com.example.engine.IosEmojiIcon
import com.example.engine.TranslationDirection
import com.example.ui.theme.CairoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EmojiImePanel(
    recentEmojis: List<String>,
    emojiSkinTones: Map<String, String> = emptyMap(),
    language: KeyboardLanguage,
    bottomRowHeightDp: Float,
    initialCategory: EmojiCategory = EmojiCategory.SMILEYS,
    onCategoryChanged: (EmojiCategory) -> Unit = {},
    onSelectEmoji: (String) -> Unit,
    onSelectEmojiSkinTone: (baseEmoji: String, chosenVariant: String) -> Unit = { _, _ -> },
    onBackspace: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSymbols: () -> Unit,
    onBackToLetters: () -> Unit
) {
    val context = LocalContext.current
    val activeBlue = Color(0xFF1A73E8)
    val inactiveGray = Color(0xFF6B7280)
    val dividerColor = Color(0xFFE5E7EB)
    val categories = EmojiCategory.entries
    // Snapshot recents when opening the emoji panel so tapped emojis only update RECENT on next entry
    val frozenRecentEmojis = remember { recentEmojis }
    val initialPageIndex = remember {
        categories.indexOf(initialCategory).let { idx ->
            if (idx >= 0) idx else categories.indexOf(EmojiCategory.SMILEYS).coerceAtLeast(0)
        }
    }
    val pagerState = rememberPagerState(
        initialPage = initialPageIndex,
        pageCount = { categories.size }
    )
    val selectedCategory = categories[pagerState.currentPage]
    var atlasVersion by remember { mutableIntStateOf(IosEmojiAtlas.version) }

    LaunchedEffect(Unit) {
        atlasVersion = IosEmojiAtlas.ensureLoaded(context)
    }

    LaunchedEffect(selectedCategory) {
        onCategoryChanged(selectedCategory)
    }

    val scope = rememberCoroutineScope()
    var deletePressed by remember { mutableStateOf(false) }
    var skinTonePickerBaseEmoji by remember { mutableStateOf<String?>(null) }
    var localSkinToneOverrides by remember(emojiSkinTones) { mutableStateOf(emojiSkinTones) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .testTag("emoji_white_panel")
    ) {
        // Top Category Bar: 9 category icons + gray X Backspace pill on the far right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            categories.forEachIndexed { catIndex, cat ->
                val isSelected = selectedCategory == cat
                val tint = if (isSelected) activeBlue else inactiveGray
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(catIndex) }
                        }
                        .testTag("emoji_cat_${cat.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    when (cat) {
                        EmojiCategory.RECENT -> Icon(
                            imageVector = AppIcons.Outlined.AccessTime,
                            contentDescription = cat.labelAr,
                            tint = tint,
                            modifier = Modifier.size(21.dp)
                        )
                        EmojiCategory.SMILEYS -> Icon(
                            imageVector = AppIcons.Outlined.SentimentSatisfied,
                            contentDescription = cat.labelAr,
                            tint = tint,
                            modifier = Modifier.size(21.dp)
                        )
                        EmojiCategory.NATURE -> BearCategoryOutlineIcon(
                            tint = tint,
                            modifier = Modifier.size(21.dp)
                        )
                        EmojiCategory.FOOD -> Icon(
                            imageVector = AppIcons.Outlined.LocalCafe,
                            contentDescription = cat.labelAr,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                        EmojiCategory.SPORTS -> Icon(
                            imageVector = AppIcons.Outlined.SportsSoccer,
                            contentDescription = cat.labelAr,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                        EmojiCategory.TRAVEL -> Icon(
                            imageVector = AppIcons.Outlined.DirectionsCar,
                            contentDescription = cat.labelAr,
                            tint = tint,
                            modifier = Modifier.size(21.dp)
                        )
                        EmojiCategory.OBJECTS -> Icon(
                            imageVector = AppIcons.Outlined.Lightbulb,
                            contentDescription = cat.labelAr,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                        EmojiCategory.SYMBOLS -> Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(tint)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "!?#",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        EmojiCategory.FLAGS -> Icon(
                            imageVector = AppIcons.Outlined.OutlinedFlag,
                            contentDescription = cat.labelAr,
                            tint = tint,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // Filled gray Backspace X button at far right (single sound + continuous delete)
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(32.dp)
                    .padding(horizontal = 2.dp)
                    .testTag("emoji_backspace_btn")
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                deletePressed = true
                                onBackspace(true) // Play sound ONCE on press down
                                val job = scope.launch {
                                    delay(380)
                                    while (deletePressed) {
                                        onBackspace(false) // Repeat without sound
                                        delay(65)
                                    }
                                }
                                tryAwaitRelease()
                                deletePressed = false
                                job.cancel()
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                FilledBackspaceXIcon(
                    bgColor = Color(0xFF7B7F86),
                    xColor = Color.White,
                    modifier = Modifier.size(width = 30.dp, height = 22.dp)
                )
            }
        }

        // Swipeable Category Pages with larger 7-Column Emoji Grid + Floating Skin-Tone Picker Overlay
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 0,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("emoji_pager")
            ) { pageIndex ->
                val cat = categories[pageIndex]
                val pageEmojis = remember(cat, frozenRecentEmojis, atlasVersion) {
                    if (cat == EmojiCategory.RECENT) {
                        frozenRecentEmojis
                    } else {
                        EmojiCatalog.entriesForCategory(cat, context).map { it.symbol }
                    }
                }

                if (cat == EmojiCategory.RECENT && pageEmojis.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("emoji_grid_${cat.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "لا توجد إيموجيات مستخدمة مؤخراً بعد",
                            color = inactiveGray,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            fontFamily = CairoFontFamily
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(7),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("emoji_grid_${cat.id}")
                    ) {
                        itemsIndexed(
                            items = pageEmojis,
                            key = { idx, emoji -> "${cat.id}_${idx}_$emoji" },
                            contentType = { _, _ -> "emoji" }
                        ) { _, rawEmoji ->
                            val baseEmoji = remember(rawEmoji) { EmojiSkinToneHelper.baseEmojiFor(rawEmoji) }
                            val hasSkinTones = remember(baseEmoji) { EmojiSkinToneHelper.supportsSkinTone(baseEmoji) }
                            val displayedEmoji = if (hasSkinTones) {
                                EmojiSkinToneHelper.resolvePreferredEmoji(baseEmoji, localSkinToneOverrides)
                            } else {
                                rawEmoji
                            }
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .combinedClickable(
                                        onClick = { onSelectEmoji(displayedEmoji) },
                                        onLongClick = if (hasSkinTones) {
                                            { skinTonePickerBaseEmoji = baseEmoji }
                                        } else null
                                    )
                                    .semantics { contentDescription = displayedEmoji },
                                contentAlignment = Alignment.Center
                            ) {
                                IosEmojiIcon(
                                    emoji = displayedEmoji,
                                    sizeDp = 38.dp,
                                    fallbackFontSizeSp = 31.sp,
                                    atlasVersion = atlasVersion
                                )
                                // Subtle corner triangle cue indicating long-press skin-tone selection
                                if (hasSkinTones) {
                                    Canvas(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(end = 3.dp, bottom = 3.dp)
                                            .size(5.dp)
                                    ) {
                                        val tri = Path().apply {
                                            moveTo(size.width, 0f)
                                            lineTo(size.width, size.height)
                                            lineTo(0f, size.height)
                                            close()
                                        }
                                        drawPath(path = tri, color = Color(0xFF9CA3AF).copy(alpha = 0.72f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating Emoji Skin-Tone Picker Popup (remembers user choice permanently!)
            skinTonePickerBaseEmoji?.let { baseEmoji ->
                val variants = remember(baseEmoji) { EmojiSkinToneHelper.variantsFor(baseEmoji) }
                val currentSaved = EmojiSkinToneHelper.resolvePreferredEmoji(baseEmoji, localSkinToneOverrides)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.24f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { skinTonePickerBaseEmoji = null },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .border(1.4.dp, activeBlue.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("emoji_skin_tone_popup"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "اختر لون الإيموجي (سيُحفظ اختيارك دائماً)",
                            color = Color(0xFF374151),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            variants.forEachIndexed { idx, variant ->
                                val isChosen = variant == currentSaved
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (isChosen) activeBlue.copy(alpha = 0.14f) else Color(0xFFF3F4F6))
                                        .border(
                                            width = if (isChosen) 1.8.dp else 0.7.dp,
                                            color = if (isChosen) activeBlue else Color(0xFFD1D5DB),
                                            shape = RoundedCornerShape(11.dp)
                                        )
                                        .clickable {
                                            localSkinToneOverrides = localSkinToneOverrides + (baseEmoji to variant)
                                            onSelectEmojiSkinTone(baseEmoji, variant)
                                            onSelectEmoji(variant)
                                            skinTonePickerBaseEmoji = null
                                        }
                                        .semantics { contentDescription = variant }
                                        .testTag("emoji_skin_tone_option_$idx"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    IosEmojiIcon(
                                        emoji = variant,
                                        sizeDp = 36.dp,
                                        fallbackFontSizeSp = 30.sp,
                                        atlasVersion = atlasVersion
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Bar divided into 3 clean sections: Settings | ?123 | ب ت ث (or ABC)
        HorizontalDivider(thickness = 0.7.dp, color = dividerColor)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(bottomRowHeightDp.dp.coerceIn(40.dp, 58.dp))
                .background(Color.White),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight()
                    .clickable(onClick = onOpenSettings)
                    .testTag("emoji_bottom_settings"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "إعدادات Mr. Keyboard",
                    tint = Color(0xFF4B5563),
                    modifier = Modifier.size(22.dp)
                )
            }

            Box(
                modifier = Modifier
                    .width(0.7.dp)
                    .fillMaxHeight(0.65f)
                    .background(dividerColor)
            )

            Box(
                modifier = Modifier
                    .weight(2.2f)
                    .fillMaxHeight()
                    .clickable(onClick = onOpenSymbols)
                    .testTag("emoji_bottom_123"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (language == KeyboardLanguage.ARABIC) "؟123" else "?123",
                    color = Color(0xFF1F2937),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = CairoFontFamily
                )
            }

            Box(
                modifier = Modifier
                    .width(0.7.dp)
                    .fillMaxHeight(0.65f)
                    .background(dividerColor)
            )

            Box(
                modifier = Modifier
                    .weight(2.4f)
                    .fillMaxHeight()
                    .clickable(onClick = onBackToLetters)
                    .testTag("emoji_bottom_letters"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (language == KeyboardLanguage.ARABIC) "ب ت ث" else "ABC",
                    color = Color(0xFF1F2937),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = CairoFontFamily
                )
            }
        }
    }
}

@Composable
private fun BearCategoryOutlineIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Left & right ears
        drawCircle(color = tint, radius = w * 0.14f, center = Offset(w * 0.24f, h * 0.28f), style = stroke)
        drawCircle(color = tint, radius = w * 0.14f, center = Offset(w * 0.76f, h * 0.28f), style = stroke)
        // Head
        drawCircle(color = tint, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.56f), style = stroke)
        // Eyes
        drawCircle(color = tint, radius = w * 0.04f, center = Offset(w * 0.38f, h * 0.50f))
        drawCircle(color = tint, radius = w * 0.04f, center = Offset(w * 0.62f, h * 0.50f))
        // Nose/snout
        drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.5f, h * 0.61f))
    }
}

@Composable
private fun FilledBackspaceXIcon(bgColor: Color, xColor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.26f, 0f)
            lineTo(w * 0.94f, 0f)
            quadraticTo(w, 0f, w, h * 0.15f)
            lineTo(w, h * 0.85f)
            quadraticTo(w, h, w * 0.94f, h)
            lineTo(w * 0.26f, h)
            lineTo(0f, h * 0.5f)
            close()
        }
        drawPath(path = path, color = bgColor)
        val cx = w * 0.58f
        val cy = h * 0.5f
        val r = h * 0.20f
        val stroke = 1.8.dp.toPx()
        drawLine(color = xColor, start = Offset(cx - r, cy - r), end = Offset(cx + r, cy + r), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = xColor, start = Offset(cx + r, cy - r), end = Offset(cx - r, cy + r), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

private sealed interface PendingClipConfirm {
    data class Delete(val item: ClipboardEntity) : PendingClipConfirm
    data class Pin(val item: ClipboardEntity) : PendingClipConfirm
    data class Unpin(val item: ClipboardEntity) : PendingClipConfirm
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClipboardImePanel(
    items: List<ClipboardEntity>,
    palette: KeyboardThemePalette,
    onInsert: (String) -> Unit,
    onCopyExistingText: () -> Boolean = { false },
    onCutExistingText: () -> Boolean = { false },
    onTogglePin: (ClipboardEntity) -> Unit,
    onDelete: (Long) -> Unit,
    @Suppress("UNUSED_PARAMETER") onClearUnpinned: () -> Unit = {},
    onBackToKeys: () -> Unit
) {
    val orderedItems = remember(items) { ClipboardOrdering.sortForDisplay(items) }
    var inspectedClip by remember { mutableStateOf<ClipboardEntity?>(null) }
    var pendingConfirm by remember { mutableStateOf<PendingClipConfirm?>(null) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(actionFeedback) {
        if (actionFeedback != null) {
            delay(1800)
            actionFeedback = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.panelSurfaceColor)
            .padding(8.dp)
            .testTag("clipboard_ime_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header with Title on top-left and Copy, Cut, and Hide Clipboard on top-right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        AppIcons.ContentPaste,
                        contentDescription = null,
                        tint = palette.accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "الحافظة (${items.size})",
                        color = palette.keyTextColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        fontFamily = CairoFontFamily
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Copy existing/selected text into clipboard
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.normalKeyColor)
                            .clickable {
                                val ok = onCopyExistingText()
                                actionFeedback = if (ok) "تم النسخ إلى الحافظة" else "لا يوجد نص لنسخه"
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("clipboard_copy_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            AppIcons.ContentCopy,
                            contentDescription = "نسخ",
                            tint = palette.accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text("نسخ", color = palette.keyTextColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = CairoFontFamily)
                    }

                    // Cut existing/selected text into clipboard
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.normalKeyColor)
                            .clickable {
                                val ok = onCutExistingText()
                                actionFeedback = if (ok) "تم القص إلى الحافظة" else "لا يوجد نص لقصه"
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("clipboard_cut_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            AppIcons.ContentCut,
                            contentDescription = "قص",
                            tint = palette.accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text("قص", color = palette.keyTextColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = CairoFontFamily)
                    }

                    // Top-right Hide Clipboard button replacing Clear All
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.specialKeyColor)
                            .clickable(onClick = onBackToKeys)
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("clipboard_hide_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "إخفاء الحافظة",
                            tint = palette.accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "إخفاء",
                            color = palette.keyTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = CairoFontFamily
                        )
                    }
                }
            }

            if (actionFeedback != null) {
                Text(
                    text = actionFeedback.orEmpty(),
                    color = palette.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = CairoFontFamily,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "لا توجد نصوص محفوظة في الحافظة بعد.\nاستخدم زر نسخ أو قص أو انسخ أي نص.",
                        color = palette.hintTextColor,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        fontFamily = CairoFontFamily
                    )
                }
            } else {
                // Grid mode (2 columns) for clipboard entries
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("clipboard_grid")
                ) {
                    items(
                        items = orderedItems,
                        key = { it.id },
                        contentType = { "clip_item" }
                    ) { clip ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.normalKeyColor)
                                .border(
                                    width = if (clip.isPinned) 1.4.dp else 0.7.dp,
                                    color = if (clip.isPinned) palette.accentColor else palette.keyBorderColor,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .combinedClickable(
                                    onClick = { onInsert(clip.text) },
                                    onLongClick = { inspectedClip = clip }
                                )
                                .padding(horizontal = 11.dp, vertical = 10.dp)
                                .testTag("clipboard_grid_item_${clip.id}")
                        ) {
                            Text(
                                text = clip.text,
                                color = palette.keyTextColor,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                fontFamily = CairoFontFamily,
                                maxLines = 7,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(end = if (clip.isPinned) 16.dp else 0.dp)
                            )
                            if (clip.isPinned) {
                                Icon(
                                    imageVector = AppIcons.PushPin,
                                    contentDescription = "مثبت",
                                    tint = palette.accentColor,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Long-press Full Text Scrollable Viewer + Pin / Delete / Paste Options Overlay
        inspectedClip?.let { clip ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        inspectedClip = null
                    }
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.backgroundColor)
                    .border(1.2.dp, palette.accentColor.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
                    .testTag("clipboard_longpress_overlay"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (clip.isPinned) "نص مثبت (مرر للقراءة)" else "معاينة النص الكامل (مرر للقراءة)",
                        color = palette.hintTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = CairoFontFamily
                    )
                    IconButton(
                        onClick = { inspectedClip = null },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = palette.hintTextColor, modifier = Modifier.size(17.dp))
                    }
                }

                // Scrollable full text box (scroll up/down to read full text)
                val scrollState = rememberScrollState()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.normalKeyColor)
                        .padding(10.dp)
                        .verticalScroll(scrollState)
                        .testTag("clipboard_full_text_scroll")
                ) {
                    Text(
                        text = clip.text,
                        color = palette.keyTextColor,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        fontFamily = CairoFontFamily
                    )
                }

                // 3 requested options: Pin/Unpin, Delete, Paste
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Pin / Unpin (opens confirmation prompt)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.specialKeyColor)
                            .clickable {
                                pendingConfirm = if (clip.isPinned) {
                                    PendingClipConfirm.Unpin(clip)
                                } else {
                                    PendingClipConfirm.Pin(clip)
                                }
                            }
                            .padding(vertical = 8.dp)
                            .testTag("clip_option_pin"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (clip.isPinned) AppIcons.PushPin else AppIcons.Outlined.PushPin,
                            contentDescription = if (clip.isPinned) "إلغاء التثبيت" else "تثبيت",
                            tint = palette.accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (clip.isPinned) "إلغاء التثبيت" else "تثبيت",
                            color = palette.keyTextColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily,
                            maxLines = 1
                        )
                    }

                    // Delete (opens confirmation prompt)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x2AEF4444))
                            .clickable {
                                pendingConfirm = PendingClipConfirm.Delete(clip)
                            }
                            .padding(vertical = 8.dp)
                            .testTag("clip_option_delete"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "حذف",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "حذف",
                            color = Color(0xFFEF4444),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily
                        )
                    }

                    // Paste into editor
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.accentColor)
                            .clickable {
                                onInsert(clip.text)
                                inspectedClip = null
                            }
                            .padding(vertical = 8.dp)
                            .testTag("clip_option_paste"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.ContentPaste,
                            contentDescription = "لصق",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "لصق",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = CairoFontFamily
                        )
                    }
                }
            }
        }

        // Confirmation message before Delete, Pin, or Unpin
        pendingConfirm?.let { action ->
            val (title, body, isDanger) = when (action) {
                is PendingClipConfirm.Delete -> Triple(
                    "تأكيد الحذف",
                    "هل أنت متأكد من حذف هذا النص من الحافظة؟",
                    true
                )
                is PendingClipConfirm.Pin -> Triple(
                    "تأكيد التثبيت",
                    "هل تريد تثبيت هذا النص في الحافظة؟",
                    false
                )
                is PendingClipConfirm.Unpin -> Triple(
                    "تأكيد إلغاء التثبيت",
                    "هل تريد إلغاء تثبيت هذا النص من الحافظة؟",
                    false
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        pendingConfirm = null
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.panelSurfaceColor)
                        .border(1.2.dp, if (isDanger) Color(0xFFEF4444) else palette.accentColor, RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .padding(14.dp)
                        .testTag("clip_confirm_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = title,
                        color = palette.keyTextColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = CairoFontFamily
                    )
                    Text(
                        text = body,
                        color = palette.hintTextColor,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        fontFamily = CairoFontFamily
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.normalKeyColor)
                                .clickable { pendingConfirm = null }
                                .padding(vertical = 8.dp)
                                .testTag("clip_confirm_no"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "إلغاء",
                                color = palette.keyTextColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = CairoFontFamily
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isDanger) Color(0xFFEF4444) else palette.accentColor)
                                .clickable {
                                    when (action) {
                                        is PendingClipConfirm.Delete -> {
                                            onDelete(action.item.id)
                                            inspectedClip = null
                                        }
                                        is PendingClipConfirm.Pin -> {
                                            onTogglePin(action.item)
                                            inspectedClip = action.item.copy(isPinned = true)
                                        }
                                        is PendingClipConfirm.Unpin -> {
                                            onTogglePin(action.item)
                                            inspectedClip = action.item.copy(isPinned = false)
                                        }
                                    }
                                    pendingConfirm = null
                                }
                                .padding(vertical = 8.dp)
                                .testTag("clip_confirm_yes"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "تأكيد",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = CairoFontFamily
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TranslatorImePanel(
    language: KeyboardLanguage,
    palette: KeyboardThemePalette,
    isModelReady: Boolean,
    isDownloading: Boolean,
    callbacks: ImeActionCallbacks,
    onBackToKeys: () -> Unit
) {
    var direction by remember {
        mutableStateOf(
            if (language == KeyboardLanguage.ARABIC) TranslationDirection.AR_TO_EN
            else TranslationDirection.EN_TO_AR
        )
    }
    var sourceText by remember { mutableStateOf("") }
    var lastReadLength by remember { mutableStateOf(0) }
    var translatedText by remember { mutableStateOf("") }
    var statusNote by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(sourceText, direction) {
        if (sourceText.isBlank()) {
            translatedText = ""
            statusNote = ""
        } else {
            val res = callbacks.onTranslateText(sourceText, direction)
            translatedText = res.translatedText
            statusNote = res.note
        }
    }

    val quickSamples = if (direction == TranslationDirection.AR_TO_EN) {
        listOf("السلام عليكم", "شلونك", "صباح الخير", "شكراً", "مع السلامة")
    } else {
        listOf("Hello", "How are you", "Good morning", "Thank you", "Goodbye")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.panelSurfaceColor)
            .padding(8.dp)
            .testTag("translator_ime_panel"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        sourceText = ""
                        translatedText = ""
                        onBackToKeys()
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(AppIcons.Keyboard, contentDescription = "عودة للكيبورد", tint = palette.accentColor)
                }
                Text(
                    text = "الترجمة الفورية",
                    color = palette.keyTextColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    fontFamily = CairoFontFamily
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.specialKeyColor)
                    .clickable {
                        direction = if (direction == TranslationDirection.AR_TO_EN) {
                            TranslationDirection.EN_TO_AR
                        } else {
                            TranslationDirection.AR_TO_EN
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(AppIcons.SwapHoriz, contentDescription = "تبديل الاتجاه", tint = palette.accentColor, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = direction.labelAr,
                    color = palette.keyTextColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = CairoFontFamily
                )
            }
        }

        // Source text card — horizontally scrollable left & right to view full text
        val panelSourceScroll = rememberScrollState()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(palette.backgroundColor)
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(panelSourceScroll)
                ) {
                    Text(
                        text = if (sourceText.isBlank()) "اختر عبارة بالأسفل أو اضغط قراءة النص" else sourceText,
                        color = if (sourceText.isBlank()) palette.hintTextColor else palette.keyTextColor,
                        fontSize = 12.sp,
                        fontFamily = CairoFontFamily,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Text(
                    text = "قراءة النص",
                    color = palette.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            val read = callbacks.onGetBeforeCursorText().takeLast(300).trim()
                            sourceText = read
                            lastReadLength = read.length
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }

        // Quick phrases strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            quickSamples.forEach { sample ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(palette.normalKeyColor)
                        .clickable { sourceText = sample }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = sample,
                        color = palette.keyTextColor,
                        fontSize = 10.sp,
                        fontFamily = CairoFontFamily
                    )
                }
            }
        }

        // Result box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.normalKeyColor)
                .border(1.dp, palette.accentColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .padding(10.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (translatedText.isBlank()) "الترجمة ستظهر هنا..." else translatedText,
                    color = if (translatedText.isBlank()) palette.hintTextColor else palette.keyTextColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isModelReady) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.accentColor.copy(alpha = 0.16f))
                                .clickable { callbacks.onDownloadTranslatePack() }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(AppIcons.Download, contentDescription = null, tint = palette.accentColor, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (isDownloading) "جارٍ التنزيل..." else "تنزيل حزمة الترجمة الكاملة",
                                color = palette.accentColor,
                                fontSize = 10.sp,
                                fontFamily = CairoFontFamily
                            )
                        }
                    } else {
                        Text(
                            text = statusNote.ifBlank { "الترجمة بدون إنترنت جاهزة ✓" },
                            color = palette.hintTextColor,
                            fontSize = 10.sp,
                            fontFamily = CairoFontFamily
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (translatedText.isNotBlank() && lastReadLength > 0 && sourceText.length == lastReadLength) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(palette.specialKeyColor)
                                    .clickable {
                                        val output = translatedText
                                        val replaceLen = lastReadLength
                                        sourceText = ""
                                        translatedText = ""
                                        lastReadLength = 0
                                        callbacks.onReplaceBeforeCursorText(replaceLen, output)
                                        onBackToKeys()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("استبدال", color = palette.keyTextColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = CairoFontFamily)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(palette.accentColor)
                                .clickable(enabled = translatedText.isNotBlank()) {
                                    val output = translatedText
                                    sourceText = ""
                                    translatedText = ""
                                    lastReadLength = 0
                                    scope.launch {
                                        callbacks.onKeyText(output)
                                        onBackToKeys()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text("إدراج", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = CairoFontFamily)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CalculatorImePanel(
    palette: KeyboardThemePalette,
    onInsertResult: (String) -> Unit,
    onBackToKeys: () -> Unit
) {
    var expr by remember { mutableStateOf("") }
    val previewResult = remember(expr) { CalculatorEvaluator.evaluate(expr) }

    val buttons = listOf(
        listOf("C", "(", ")", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "⌫", "=")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.panelSurfaceColor)
            .padding(6.dp)
            .testTag("calculator_ime_panel"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Display header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.backgroundColor)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onBackToKeys, modifier = Modifier.size(30.dp)) {
                Icon(AppIcons.Keyboard, contentDescription = "عودة للكيبورد", tint = palette.accentColor, modifier = Modifier.size(18.dp))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = if (expr.isEmpty()) "0" else expr,
                    color = palette.keyTextColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (previewResult != null && expr.any { it in "+-×÷%" }) {
                    Text(
                        text = "= $previewResult",
                        color = palette.accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            val insertVal = previewResult ?: expr
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (insertVal.isNotEmpty()) palette.accentColor else palette.specialKeyColor)
                    .clickable(enabled = insertVal.isNotEmpty()) {
                        onInsertResult(insertVal)
                        onBackToKeys()
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "إدراج",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = CairoFontFamily
                )
            }
        }

        // Keypad
        buttons.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                row.forEach { label ->
                    val isOp = label in listOf("÷", "×", "-", "+", "=", "C")
                    val bg = when (label) {
                        "=" -> palette.accentColor
                        "C", "⌫", "(", ")", "÷", "×", "-", "+" -> palette.specialKeyColor
                        else -> palette.normalKeyColor
                    }
                    val fg = if (label == "=") Color.White else if (isOp) palette.accentColor else palette.keyTextColor
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(7.dp))
                            .background(bg)
                            .clickable {
                                when (label) {
                                    "C" -> expr = ""
                                    "⌫" -> if (expr.isNotEmpty()) expr = expr.dropLast(1)
                                    "=" -> previewResult?.let { expr = it }
                                    else -> expr += label
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = fg,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FormatImePanel(
    palette: KeyboardThemePalette,
    currentHeightDp: Float,
    callbacks: ImeActionCallbacks,
    onBackToKeys: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.panelSurfaceColor)
            .padding(8.dp)
            .testTag("format_ime_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBackToKeys, modifier = Modifier.size(32.dp)) {
                    Icon(AppIcons.Keyboard, contentDescription = "عودة للكيبورد", tint = palette.accentColor)
                }
                Text(
                    text = "التنسيق والتحكم بالنص",
                    color = palette.keyTextColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    fontFamily = CairoFontFamily
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("الارتفاع:", color = palette.hintTextColor, fontSize = 11.sp, fontFamily = CairoFontFamily)
                FormatMiniChip("−", palette) { callbacks.onAdjustKeyboardHeight(-12f) }
                Text("${currentHeightDp.toInt()}", color = palette.keyTextColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                FormatMiniChip("+", palette) { callbacks.onAdjustKeyboardHeight(12f) }
            }
        }

        // Cursor navigation & selection
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Arrow D-Pad
            Column(
                modifier = Modifier
                    .weight(1.2f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.normalKeyColor)
                        .clickable { callbacks.onMoveCursor(0, -1) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "أعلى", tint = palette.keyTextColor)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.normalKeyColor)
                            .clickable { callbacks.onMoveCursor(1, 0) }
                            .testTag("format_panel_cursor_left"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "يسار", tint = palette.keyTextColor)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.normalKeyColor)
                            .clickable { callbacks.onMoveCursor(-1, 0) }
                            .testTag("format_panel_cursor_right"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "يمين", tint = palette.keyTextColor)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.normalKeyColor)
                        .clickable { callbacks.onMoveCursor(0, 1) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "أسفل", tint = palette.keyTextColor)
                }
            }

            // Clipboard / Edit Actions
            Column(
                modifier = Modifier
                    .weight(1.4f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FormatActionTile("تحديد الكل", AppIcons.SelectAll, palette, Modifier.weight(1f)) {
                        callbacks.onSelectAll()
                    }
                    FormatActionTile("نسخ", AppIcons.ContentCopy, palette, Modifier.weight(1f)) {
                        callbacks.onCopySelection()
                    }
                }
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FormatActionTile("قص", AppIcons.ContentCut, palette, Modifier.weight(1f)) {
                        callbacks.onCut()
                    }
                    FormatActionTile("لصق", AppIcons.ContentPaste, palette, Modifier.weight(1f)) {
                        callbacks.onPasteFromSystem()
                    }
                }
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FormatTextTile("« »", palette, Modifier.weight(1f)) { callbacks.onKeyText("«»") }
                    FormatTextTile("( )", palette, Modifier.weight(1f)) { callbacks.onKeyText("()") }
                    FormatTextTile("\" \"", palette, Modifier.weight(1f)) { callbacks.onKeyText("\"\"") }
                    FormatTextTile("—", palette, Modifier.weight(1f)) { callbacks.onKeyText("—") }
                }
            }
        }

        // Quick Date & Time Insert Chips (Gregorian, Hijri, Current Time)
        val dateTimeChips = remember { com.example.engine.DateTimeQuickInserter.buildQuickChips() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("format_date_time_row"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            dateTimeChips.forEach { chip ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.normalKeyColor)
                        .clickable { callbacks.onInsertQuickText(chip.value) }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                        .testTag("quick_date_chip_${chip.id}")
                ) {
                    Text(
                        text = "${chip.label}: ${chip.value}",
                        color = palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = CairoFontFamily,
                        maxLines = 1
                    )
                }
            }
        }

        // Same-spot bottom Spacebar inside Format panel: swipe up/down again to return to keyboard
        val density = LocalDensity.current
        val maxPullPx = with(density) { 44.dp.toPx() }
        val triggerThresholdPx = with(density) { 24.dp.toPx() }
        var spaceReturnDragPx by remember { mutableFloatStateOf(0f) }
        var spaceReturnPressed by remember { mutableStateOf(false) }
        val returnThresholdReached = abs(spaceReturnDragPx) >= triggerThresholdPx
        val currentOnBackToKeys by androidx.compose.runtime.rememberUpdatedState(onBackToKeys)
        val currentOnSpace by androidx.compose.runtime.rememberUpdatedState(callbacks.onSpace)

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .zIndex(if (spaceReturnDragPx != 0f) 4f else 0f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(modifier = Modifier.weight(3.95f))
                Box(
                    modifier = Modifier
                        .weight(3.8f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationY = spaceReturnDragPx
                            val progress = (abs(spaceReturnDragPx) / maxPullPx).coerceIn(0f, 1f)
                            scaleX = 1f + progress * 0.04f
                            scaleY = 1f + progress * 0.04f
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                returnThresholdReached -> palette.accentColor.copy(alpha = 0.24f)
                                spaceReturnPressed -> palette.specialKeyColor
                                else -> palette.normalKeyColor
                            }
                        )
                        .border(
                            width = if (returnThresholdReached) 1.5.dp else 0.6.dp,
                            color = if (returnThresholdReached) {
                                palette.accentColor
                            } else {
                                palette.keyBorderColor
                            },
                            shape = RoundedCornerShape(8.dp)
                        )
                        .pointerInput(Unit) {
                            val touchSlopPx = viewConfiguration.touchSlop.coerceAtLeast(8f)
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                spaceReturnPressed = true
                                val downPos = down.position
                                var totalDy = 0f
                                var isPulling = false
                                var completedCleanly = false
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pointer = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (pointer == null || !pointer.pressed) break
                                        totalDy = pointer.position.y - downPos.y
                                        if (!isPulling && abs(totalDy) > touchSlopPx) {
                                            isPulling = true
                                        }
                                        if (isPulling) {
                                            pointer.consume()
                                            spaceReturnDragPx = totalDy.coerceIn(-maxPullPx, maxPullPx * 0.45f)
                                        }
                                    }
                                    completedCleanly = true
                                    if (isPulling && abs(totalDy) >= triggerThresholdPx) {
                                        currentOnBackToKeys()
                                    } else {
                                        currentOnSpace()
                                    }
                                } finally {
                                    spaceReturnPressed = false
                                    spaceReturnDragPx = 0f
                                    if (!completedCleanly) {
                                        // Gesture cancelled by system/parent — do not insert accidental space
                                    }
                                }
                            }
                        }
                        .testTag("format_spacebar_return"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "اسحب للعودة للكيبورد",
                                tint = if (returnThresholdReached) palette.accentColor else palette.keyTextColor.copy(alpha = 0.78f),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "مسافة • اسحب للعودة",
                                color = if (returnThresholdReached) palette.accentColor else palette.keyTextColor.copy(alpha = 0.90f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = CairoFontFamily,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(2.4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (returnThresholdReached) palette.accentColor else palette.keyTextColor.copy(alpha = 0.65f)
                                )
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(3.25f))
            }
        }
    }
}

@Composable
private fun FormatMiniChip(label: String, palette: KeyboardThemePalette, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(palette.normalKeyColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = palette.keyTextColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun FormatActionTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    palette: KeyboardThemePalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.specialKeyColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = palette.accentColor, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, color = palette.keyTextColor, fontSize = 11.sp, fontFamily = CairoFontFamily, maxLines = 1)
    }
}

@Composable
private fun FormatTextTile(
    label: String,
    palette: KeyboardThemePalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.normalKeyColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = palette.keyTextColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
