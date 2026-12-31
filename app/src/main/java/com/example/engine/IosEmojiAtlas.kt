package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class IosEmojiSprite(
    val sheet: Int,
    val gridX: Int,
    val gridY: Int
)

internal data class ResolvedEmojiTileSprite(
    val image: ImageBitmap,
    val srcX: Int,
    val srcY: Int,
    val sizePx: Int
)

object IosEmojiAtlas {
    private const val HD_CELL_PX = 64
    private const val LEGACY_CELL_PX = 32
    private val spriteMap = ConcurrentHashMap<String, IosEmojiSprite>()
    private val categoryMap = ConcurrentHashMap<EmojiCategory, List<EmojiEntry>>()

    // 2x2 GPU-safe tiles split on exact cell-pitch boundaries so no sprite ever straddles a seam
    // and every tile stays <= 2048px for sharp, glitch-free rendering on every Android GPU.
    private val tileImages = arrayOfNulls<ImageBitmap>(4)
    private val tileBitmaps = arrayOfNulls<Bitmap>(4)

    @Volatile
    private var activeCellPx: Int = HD_CELL_PX

    @Volatile
    private var activePitchPx: Int = HD_CELL_PX + 2

    @Volatile
    private var tileSplitCol: Int = 0

    @Volatile
    private var tileSplitRow: Int = 0

    private val tonedBitmapCache = ConcurrentHashMap<String, ImageBitmap>()

    @Volatile
    private var catalogLoaded = false

    @Volatile
    private var sheetsLoaded = false

    @Volatile
    var version: Int = 0
        private set

    fun isReady(): Boolean = catalogLoaded && sheetsLoaded

    suspend fun ensureLoaded(context: Context): Int = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        loadCatalogIfNeeded(appCtx)
        loadSheetsIfNeeded(appCtx)
        version
    }

    fun reloadFromDisk(context: Context): Int {
        synchronized(this) {
            clearInternalStateLocked()
        }
        val appCtx = context.applicationContext
        loadCatalogIfNeeded(appCtx)
        loadSheetsIfNeeded(appCtx)
        return version
    }

    fun reloadCatalogOnly(context: Context): Int {
        synchronized(this) {
            clearInternalStateLocked()
        }
        loadCatalogIfNeeded(context.applicationContext)
        return version
    }

    fun clearLoadedSheets() {
        synchronized(this) {
            clearInternalStateLocked()
            version += 1
        }
    }

    /**
     * Releases decoded sprite-sheet bitmaps (up to ~64MB on HD packs) while preserving lightweight
     * catalog metadata. Sheets reload seamlessly on Dispatchers.IO the next time the Emoji panel opens.
     */
    fun trimSheetBitmaps() {
        synchronized(this) {
            if (!sheetsLoaded && tonedBitmapCache.isEmpty()) return
            sheetsLoaded = false
            tonedBitmapCache.clear()
            for (i in tileImages.indices) {
                tileImages[i] = null
                tileBitmaps[i] = null
            }
            tileSplitCol = 0
            tileSplitRow = 0
            version += 1
        }
    }

    private fun clearInternalStateLocked() {
        catalogLoaded = false
        sheetsLoaded = false
        spriteMap.clear()
        categoryMap.clear()
        tonedBitmapCache.clear()
        for (i in tileImages.indices) {
            tileImages[i] = null
            tileBitmaps[i] = null
        }
        tileSplitCol = 0
        tileSplitRow = 0
    }

    private fun emojiDir(context: Context): File =
        File(File(context.filesDir, "extra_packs"), "ios_emoji")

    fun loadCatalogIfNeeded(context: Context) {
        if (catalogLoaded) return
        synchronized(this) {
            if (catalogLoaded) return
            try {
                val jsonFile = File(emojiDir(context), ExtraPackManager.IOS_EMOJI_JSON_FILE)
                if (!jsonFile.isFile) return
                val rawJson = jsonFile.readText(Charsets.UTF_8)
                val arr = JSONArray(rawJson)
                val grouped = LinkedHashMap<EmojiCategory, MutableList<EmojiEntry>>()
                EmojiCategory.entries.forEach { cat ->
                    if (cat != EmojiCategory.RECENT) {
                        grouped[cat] = mutableListOf()
                    }
                }

                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    if (!obj.optBoolean("has_img_apple", true)) continue
                    val unified = obj.optString("unified")
                    if (unified.isBlank()) continue
                    val symbol = decodeUnifiedHex(unified)
                    if (symbol.isBlank()) continue

                    val sheetX = obj.optInt("sheet_x", -1)
                    val sheetY = obj.optInt("sheet_y", -1)
                    if (sheetX < 0 || sheetY < 0) continue

                    val sprite = IosEmojiSprite(
                        sheet = 0,
                        gridX = sheetX,
                        gridY = sheetY
                    )
                    spriteMap[symbol] = sprite
                    val nonQualifiedHex = obj.optString("non_qualified")
                    if (nonQualifiedHex.isNotBlank()) {
                        val nq = decodeUnifiedHex(nonQualifiedHex)
                        if (nq.isNotBlank()) spriteMap[nq] = sprite
                    }
                    val stripped = symbol.replace("\uFE0F", "")
                    if (stripped.isNotBlank() && !spriteMap.containsKey(stripped)) {
                        spriteMap[stripped] = sprite
                    }

                    // Register authentic Apple skin-tone sprites when present
                    val skinVars = obj.optJSONObject("skin_variations")
                    if (skinVars != null) {
                        val toneKeys = skinVars.keys()
                        while (toneKeys.hasNext()) {
                            val key = toneKeys.next()
                            val skinObj = skinVars.optJSONObject(key) ?: continue
                            if (!skinObj.optBoolean("has_img_apple", true)) continue
                            val skinUnified = skinObj.optString("unified")
                            val sx = skinObj.optInt("sheet_x", -1)
                            val sy = skinObj.optInt("sheet_y", -1)
                            if (skinUnified.isNotBlank() && sx >= 0 && sy >= 0) {
                                val skinSymbol = decodeUnifiedHex(skinUnified)
                                if (skinSymbol.isNotBlank()) {
                                    val skinSprite = IosEmojiSprite(
                                        sheet = 0,
                                        gridX = sx,
                                        gridY = sy
                                    )
                                    spriteMap[skinSymbol] = skinSprite
                                    val skinStripped = skinSymbol.replace("\uFE0F", "")
                                    if (skinStripped.isNotBlank()) {
                                        spriteMap[skinStripped] = skinSprite
                                    }
                                }
                            }
                        }
                    }

                    val catName = obj.optString("category", "")
                    val category = mapDatasourceCategory(catName)
                    val shortName = obj.optString("short_name").replace('_', ' ')
                    val fullName = obj.optString("name").lowercase()
                    val keywords = "$shortName $fullName".trim()

                    grouped.getOrPut(category) { mutableListOf() }
                        .add(EmojiEntry(symbol = symbol, keywords = keywords))
                }

                // Merge curated popular entries + Arabic keywords first, then full iOS catalog
                EmojiCategory.entries.forEach { cat ->
                    if (cat != EmojiCategory.RECENT) {
                        val curated = EmojiCatalog.byCategory[cat].orEmpty()
                        val iosRest = grouped[cat].orEmpty()
                        val merged = LinkedHashMap<String, EmojiEntry>()
                        curated.forEach { entry ->
                            merged[entry.symbol] = entry
                        }
                        iosRest.forEach { entry ->
                            val existing = merged[entry.symbol]
                            if (existing != null) {
                                merged[entry.symbol] = existing.copy(
                                    keywords = "${existing.keywords} ${entry.keywords}".trim()
                                )
                            } else {
                                merged[entry.symbol] = entry
                            }
                        }
                        categoryMap[cat] = merged.values.toList()
                    }
                }
                catalogLoaded = true
                version += 1
            } catch (_: Throwable) {
                // Keep curated EmojiCatalog fallback seamlessly if pack is not yet downloaded
            }
        }
    }

    private fun loadSheetsIfNeeded(context: Context) {
        if (sheetsLoaded) return
        synchronized(this) {
            if (sheetsLoaded) return
            try {
                val dir = emojiDir(context)
                val hdFile = File(dir, ExtraPackManager.IOS_EMOJI_SHEET_FILE)
                val legacyFile = File(dir, ExtraPackManager.IOS_EMOJI_SHEET_LEGACY_FILE)
                val (sheetFile, expectedCellPx) = when {
                    hdFile.isFile -> hdFile to HD_CELL_PX
                    legacyFile.isFile -> legacyFile to LEGACY_CELL_PX
                    else -> return
                }
                val options = BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val fullBitmap = try {
                    BitmapFactory.decodeFile(sheetFile.absolutePath, options)
                } catch (_: OutOfMemoryError) {
                    // Low-RAM safety fallback
                    val fallbackOpts = BitmapFactory.Options().apply {
                        inScaled = false
                        inSampleSize = 2
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    BitmapFactory.decodeFile(sheetFile.absolutePath, fallbackOpts)
                } ?: return

                val detectedCellPx = if (fullBitmap.width >= 3000) {
                    HD_CELL_PX
                } else if (expectedCellPx == HD_CELL_PX && fullBitmap.width < 2500) {
                    LEGACY_CELL_PX
                } else {
                    expectedCellPx
                }
                val pitchPx = detectedCellPx + 2
                activeCellPx = detectedCellPx
                activePitchPx = pitchPx

                if (fullBitmap.width > 2048 || fullBitmap.height > 2048) {
                    val totalCols = (fullBitmap.width / pitchPx).coerceAtLeast(2)
                    val totalRows = (fullBitmap.height / pitchPx).coerceAtLeast(2)
                    val splitCol = totalCols / 2
                    val splitRow = totalRows / 2
                    val splitX = (splitCol * pitchPx).coerceIn(1, fullBitmap.width - 1)
                    val splitY = (splitRow * pitchPx).coerceIn(1, fullBitmap.height - 1)

                    val tl = Bitmap.createBitmap(fullBitmap, 0, 0, splitX, splitY)
                    val tr = Bitmap.createBitmap(fullBitmap, splitX, 0, fullBitmap.width - splitX, splitY)
                    val bl = Bitmap.createBitmap(fullBitmap, 0, splitY, splitX, fullBitmap.height - splitY)
                    val br = Bitmap.createBitmap(fullBitmap, splitX, splitY, fullBitmap.width - splitX, fullBitmap.height - splitY)
                    fullBitmap.recycle()

                    tileSplitCol = splitCol
                    tileSplitRow = splitRow
                    tileBitmaps[0] = tl
                    tileBitmaps[1] = tr
                    tileBitmaps[2] = bl
                    tileBitmaps[3] = br
                    tileImages[0] = tl.asImageBitmap()
                    tileImages[1] = tr.asImageBitmap()
                    tileImages[2] = bl.asImageBitmap()
                    tileImages[3] = br.asImageBitmap()
                } else {
                    tileSplitCol = 0
                    tileSplitRow = 0
                    tileBitmaps[0] = fullBitmap
                    tileImages[0] = fullBitmap.asImageBitmap()
                    for (i in 1..3) {
                        tileBitmaps[i] = null
                        tileImages[i] = null
                    }
                }
                sheetsLoaded = true
                version += 1
            } catch (_: Throwable) {
                // Safe fallback to Unicode Text rendering under Robolectric or before download
            }
        }
    }

    private fun decodeUnifiedHex(unified: String): String {
        val sb = StringBuilder(8)
        for (part in unified.split('-')) {
            val cp = part.toIntOrNull(16) ?: continue
            sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    private fun mapDatasourceCategory(category: String): EmojiCategory {
        return when (category) {
            "Smileys & Emotion", "People & Body" -> EmojiCategory.SMILEYS
            "Animals & Nature" -> EmojiCategory.NATURE
            "Food & Drink" -> EmojiCategory.FOOD
            "Activities" -> EmojiCategory.SPORTS
            "Travel & Places" -> EmojiCategory.TRAVEL
            "Objects" -> EmojiCategory.OBJECTS
            "Symbols" -> EmojiCategory.SYMBOLS
            "Flags" -> EmojiCategory.FLAGS
            else -> EmojiCategory.SMILEYS
        }
    }

    fun spriteFor(emoji: String): IosEmojiSprite? {
        return spriteMap[emoji]
            ?: spriteMap[emoji.replace("\uFE0F", "")]
            ?: run {
                val base = EmojiSkinToneHelper.baseEmojiFor(emoji)
                if (base != emoji) {
                    spriteMap[base] ?: spriteMap[base.replace("\uFE0F", "")]
                } else {
                    null
                }
            }
    }

    internal fun resolveTileSprite(sprite: IosEmojiSprite): ResolvedEmojiTileSprite? {
        if (!sheetsLoaded) return null
        val cell = activeCellPx
        val pitch = activePitchPx
        val splitC = tileSplitCol
        val splitR = tileSplitRow
        val tileIdx: Int
        val localCol: Int
        val localRow: Int
        if (splitC > 0 && splitR > 0) {
            val isRight = sprite.gridX >= splitC
            val isBottom = sprite.gridY >= splitR
            tileIdx = (if (isBottom) 2 else 0) + (if (isRight) 1 else 0)
            localCol = if (isRight) sprite.gridX - splitC else sprite.gridX
            localRow = if (isBottom) sprite.gridY - splitR else sprite.gridY
        } else {
            tileIdx = 0
            localCol = sprite.gridX
            localRow = sprite.gridY
        }
        val image = tileImages.getOrNull(tileIdx) ?: return null
        val srcX = localCol * pitch + 1
        val srcY = localRow * pitch + 1
        if (srcX < 0 || srcY < 0 || srcX + cell > image.width || srcY + cell > image.height) {
            return null
        }
        return ResolvedEmojiTileSprite(
            image = image,
            srcX = srcX,
            srcY = srcY,
            sizePx = cell
        )
    }

    /**
     * Extracts the Fitzpatrick skin-tone index (1..5) if present, or 0 for default yellow.
     */
    fun skinToneIndexFor(emoji: String): Int {
        for (i in 1 until EmojiSkinToneHelper.SKIN_TONE_MODIFIERS.size) {
            if (emoji.contains(EmojiSkinToneHelper.SKIN_TONE_MODIFIERS[i])) return i
        }
        return 0
    }

    /**
     * Synthesizes a skin-toned sprite only if the downloaded sheet doesn't already contain
     * a native Apple skin-variation sprite for this emoji.
     */
    fun tonedBitmapFor(emoji: String): ImageBitmap? {
        val toneIdx = skinToneIndexFor(emoji)
        if (toneIdx == 0) return null
        // If native Apple skin-tone sprite exists directly in spriteMap, let spriteFor handle it!
        if (spriteMap.containsKey(emoji) || spriteMap.containsKey(emoji.replace("\uFE0F", ""))) {
            return null
        }
        tonedBitmapCache[emoji]?.let { return it }

        val base = EmojiSkinToneHelper.baseEmojiFor(emoji)
        val sprite = spriteMap[base] ?: spriteMap[base.replace("\uFE0F", "")] ?: return null
        if (!sheetsLoaded) return null
        val cell = activeCellPx
        val pitch = activePitchPx
        val splitC = tileSplitCol
        val splitR = tileSplitRow
        val tileIdx: Int
        val localCol: Int
        val localRow: Int
        if (splitC > 0 && splitR > 0) {
            val isRight = sprite.gridX >= splitC
            val isBottom = sprite.gridY >= splitR
            tileIdx = (if (isBottom) 2 else 0) + (if (isRight) 1 else 0)
            localCol = if (isRight) sprite.gridX - splitC else sprite.gridX
            localRow = if (isBottom) sprite.gridY - splitR else sprite.gridY
        } else {
            tileIdx = 0
            localCol = sprite.gridX
            localRow = sprite.gridY
        }
        val rawSheet = tileBitmaps.getOrNull(tileIdx) ?: return null
        val srcX = localCol * pitch + 1
        val srcY = localRow * pitch + 1
        if (srcX < 0 || srcY < 0 || srcX + cell > rawSheet.width || srcY + cell > rawSheet.height) {
            return null
        }

        val pixels = IntArray(cell * cell)
        rawSheet.getPixels(pixels, 0, cell, srcX, srcY, cell, cell)

        val targetHue: Float
        val satScale: Float
        val satFloor: Float
        val valScale: Float
        val valLift: Float
        when (toneIdx) {
            1 -> { targetHue = 22f; satScale = 0.30f; satFloor = 0.08f; valScale = 0.88f; valLift = 0.14f }
            2 -> { targetHue = 27f; satScale = 0.44f; satFloor = 0.14f; valScale = 0.86f; valLift = 0.08f }
            3 -> { targetHue = 26f; satScale = 0.56f; satFloor = 0.22f; valScale = 0.78f; valLift = 0.02f }
            4 -> { targetHue = 22f; satScale = 0.64f; satFloor = 0.26f; valScale = 0.56f; valLift = 0.0f }
            else -> { targetHue = 18f; satScale = 0.56f; satFloor = 0.22f; valScale = 0.34f; valLift = 0.0f }
        }

        val hsv = FloatArray(3)
        for (i in pixels.indices) {
            val argb = pixels[i]
            val alpha = (argb ushr 24) and 0xFF
            if (alpha < 8) continue
            android.graphics.Color.colorToHSV(argb, hsv)
            val hue = hsv[0]
            val sat = hsv[1]
            val value = hsv[2]
            if (hue in 14f..64f && sat >= 0.20f) {
                val blend = when {
                    hue < 20f -> (hue - 14f) / 6f
                    hue > 56f -> (64f - hue) / 8f
                    else -> 1f
                }.coerceIn(0f, 1f) * ((sat - 0.20f) / 0.16f).coerceIn(0f, 1f)
                hsv[0] = hue + (targetHue - hue) * blend
                hsv[1] = sat + ((sat * satScale).coerceAtLeast(satFloor * sat).coerceIn(0f, 1f) - sat) * blend
                hsv[2] = value + ((value * valScale + valLift).coerceIn(0.06f, 1f) - value) * blend
                pixels[i] = android.graphics.Color.HSVToColor(alpha, hsv)
            }
        }

        val outBitmap = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, cell, 0, 0, cell, cell)
        val imageBitmap = outBitmap.asImageBitmap()
        val maxToned = com.example.ime.DevicePerformanceProfile.maxTonedEmojiCacheEntries()
        if (tonedBitmapCache.size < maxToned) {
            tonedBitmapCache[emoji] = imageBitmap
        }
        return imageBitmap
    }

    fun entriesForCategory(category: EmojiCategory): List<EmojiEntry>? {
        return categoryMap[category]
    }

    fun allEntries(): List<EmojiEntry>? {
        if (!catalogLoaded) return null
        return EmojiCategory.entries
            .filter { it != EmojiCategory.RECENT }
            .flatMap { categoryMap[it].orEmpty() }
            .distinctBy { it.symbol }
    }
}

@Composable
fun IosEmojiIcon(
    emoji: String,
    sizeDp: Dp,
    fallbackFontSizeSp: TextUnit,
    atlasVersion: Int = 0,
    modifier: Modifier = Modifier
) {
    val tonedBitmap = remember(emoji, atlasVersion) { IosEmojiAtlas.tonedBitmapFor(emoji) }
    val resolvedTile = remember(emoji, atlasVersion, tonedBitmap) {
        if (tonedBitmap != null) null
        else IosEmojiAtlas.spriteFor(emoji)?.let { IosEmojiAtlas.resolveTileSprite(it) }
    }

    if (atlasVersion >= 0 && tonedBitmap != null) {
        Canvas(modifier = modifier.size(sizeDp)) {
            drawImage(
                image = tonedBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(tonedBitmap.width, tonedBitmap.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(
                    size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1)
                ),
                filterQuality = FilterQuality.High
            )
        }
    } else if (atlasVersion >= 0 && resolvedTile != null) {
        Canvas(modifier = modifier.size(sizeDp)) {
            drawImage(
                image = resolvedTile.image,
                srcOffset = IntOffset(resolvedTile.srcX, resolvedTile.srcY),
                srcSize = IntSize(resolvedTile.sizePx, resolvedTile.sizePx),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(
                    size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1)
                ),
                filterQuality = FilterQuality.High
            )
        }
    } else {
        Box(modifier = modifier.size(sizeDp), contentAlignment = Alignment.Center) {
            Text(
                text = emoji,
                fontSize = fallbackFontSizeSp,
                textAlign = TextAlign.Center,
                fontFamily = FontFamily.Default,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                )
            )
        }
    }
}
