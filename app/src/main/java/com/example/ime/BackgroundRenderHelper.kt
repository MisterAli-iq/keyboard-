package com.example.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.R
import com.example.data.preferences.BackgroundPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object BackgroundRenderHelper {

    // Pre-blur once off-thread into LruCache instead of running an expensive per-frame GPU RenderEffect blur pass
    val supportsHardwareBlur: Boolean
        get() = false

    private val rawBitmapCache = object : LruCache<String, Bitmap>(6) {}
    private val renderedCache = object : LruCache<String, ImageBitmap>(12) {}

    fun trimMemory(aggressive: Boolean) {
        rawBitmapCache.evictAll()
        if (aggressive) {
            renderedCache.evictAll()
        } else {
            val keep = if (DevicePerformanceProfile.isUltraFastActive()) 1 else 2
            renderedCache.trimToSize(keep)
        }
    }

    internal fun cacheSnapshotSizes(): Pair<Int, Int> = rawBitmapCache.size() to renderedCache.size()

    private fun baseKey(preset: BackgroundPreset, customPath: String): String {
        return "${preset.name}|${if (preset == BackgroundPreset.CUSTOM) customPath else ""}"
    }

    private fun renderKey(preset: BackgroundPreset, customPath: String, blurRadius: Float, gpuBlur: Boolean): String {
        val radius = if (gpuBlur) 0 else blurRadius.roundToInt().coerceIn(0, 25)
        return "${baseKey(preset, customPath)}|$radius"
    }

    fun cachedBitmap(
        preset: BackgroundPreset,
        customPath: String,
        blurRadius: Float,
        gpuBlur: Boolean = supportsHardwareBlur
    ): ImageBitmap? {
        if (preset == BackgroundPreset.DEFAULT) return null
        return renderedCache.get(renderKey(preset, customPath, blurRadius, gpuBlur))
    }

    suspend fun loadBackgroundBitmapAsync(
        context: Context,
        preset: BackgroundPreset,
        customPath: String,
        blurRadius: Float,
        gpuBlur: Boolean = supportsHardwareBlur
    ): ImageBitmap? {
        if (preset == BackgroundPreset.DEFAULT) return null
        val key = renderKey(preset, customPath, blurRadius, gpuBlur)
        renderedCache.get(key)?.let { return it }
        return withContext(Dispatchers.Default) {
            loadBackgroundBitmapInternal(
                context = context.applicationContext,
                preset = preset,
                customPath = customPath,
                blurRadius = if (gpuBlur) 0f else blurRadius,
                key = key
            )
        }
    }

    fun loadBackgroundBitmap(
        context: Context,
        preset: BackgroundPreset,
        customPath: String,
        blurRadius: Float
    ): ImageBitmap? {
        if (preset == BackgroundPreset.DEFAULT) return null
        val key = renderKey(preset, customPath, blurRadius, gpuBlur = false)
        renderedCache.get(key)?.let { return it }
        return loadBackgroundBitmapInternal(
            context = context,
            preset = preset,
            customPath = customPath,
            blurRadius = blurRadius,
            key = key
        )
    }

    private fun loadBackgroundBitmapInternal(
        context: Context,
        preset: BackgroundPreset,
        customPath: String,
        blurRadius: Float,
        key: String
    ): ImageBitmap? {
        renderedCache.get(key)?.let { return it }

        val (reqW, reqH) = DevicePerformanceProfile.backgroundDecodeMaxSize()
        val bKey = "${baseKey(preset, customPath)}|${reqW}x${reqH}"
        val rawBitmap = rawBitmapCache.get(bKey) ?: run {
            val decoded = when (preset) {
                BackgroundPreset.DEFAULT -> null
                BackgroundPreset.OBSIDIAN -> decodeSampledResource(
                    context,
                    R.drawable.img_bg_preset_obsidian_1796671564288,
                    reqW,
                    reqH
                )
                BackgroundPreset.OASIS -> decodeSampledResource(
                    context,
                    R.drawable.img_bg_preset_oasis_1796671564555,
                    reqW,
                    reqH
                )
                BackgroundPreset.CUSTOM -> {
                    if (customPath.isNotBlank() && File(customPath).exists()) {
                        decodeSampledBitmapFromFile(customPath, reqW, reqH)
                    } else null
                }
            } ?: return null
            val maxRaw = DevicePerformanceProfile.maxBackgroundRawCacheEntries()
            if (rawBitmapCache.size() >= maxRaw) {
                rawBitmapCache.trimToSize((maxRaw - 1).coerceAtLeast(0))
            }
            rawBitmapCache.put(bKey, decoded)
            decoded
        }

        val radius = blurRadius.roundToInt().coerceIn(0, 25)
        val result = if (radius <= 0) {
            rawBitmap.asImageBitmap()
        } else {
            val scaledW = (rawBitmap.width / 3).coerceIn(64, if (DevicePerformanceProfile.isUltraFastActive()) 200 else 280)
            val scaledH = (rawBitmap.height / 3).coerceIn(48, if (DevicePerformanceProfile.isUltraFastActive()) 150 else 210)
            val small = Bitmap.createScaledBitmap(rawBitmap, scaledW, scaledH, true)
            val blurred = fastBoxBlur(small, (radius / 2).coerceIn(1, 12))
            if (small !== rawBitmap) small.recycle()
            blurred.asImageBitmap()
        }
        val maxRendered = DevicePerformanceProfile.maxBackgroundRenderedCacheEntries()
        if (renderedCache.size() >= maxRendered) {
            renderedCache.trimToSize((maxRendered - 1).coerceAtLeast(0))
        }
        renderedCache.put(key, result)
        return result
    }

    private fun computeInSampleSize(outWidth: Int, outHeight: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (outHeight > reqHeight || outWidth > reqWidth) {
            val halfH = outHeight / 2
            val halfW = outWidth / 2
            while (halfH / inSampleSize >= reqHeight && halfW / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun decodeSampledResource(context: Context, resId: Int, reqWidth: Int, reqHeight: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeResource(context.resources, resId, opts)
    }

    private fun decodeSampledBitmapFromFile(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        return BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(options.outWidth, options.outHeight, reqWidth, reqHeight)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
        )
    }

    private fun fastBoxBlur(source: Bitmap, radius: Int): Bitmap {
        val w = source.width
        val h = source.height
        val pix = IntArray(w * h)
        source.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)

        val div = radius * 2 + 1
        // Horizontal pass
        for (y in 0 until h) {
            val rowOffset = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -radius..radius) {
                val c = pix[rowOffset + i.coerceIn(0, w - 1)]
                rSum += (c shr 16) and 0xFF
                gSum += (c shr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (x in 0 until w) {
                tmp[rowOffset + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val removeX = max(0, x - radius)
                val addX = min(w - 1, x + radius + 1)
                val cOut = pix[rowOffset + removeX]
                val cIn = pix[rowOffset + addX]
                rSum += ((cIn shr 16) and 0xFF) - ((cOut shr 16) and 0xFF)
                gSum += ((cIn shr 8) and 0xFF) - ((cOut shr 8) and 0xFF)
                bSum += (cIn and 0xFF) - (cOut and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -radius..radius) {
                val c = tmp[i.coerceIn(0, h - 1) * w + x]
                rSum += (c shr 16) and 0xFF
                gSum += (c shr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (y in 0 until h) {
                pix[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val removeY = max(0, y - radius)
                val addY = min(h - 1, y + radius + 1)
                val cOut = tmp[removeY * w + x]
                val cIn = tmp[addY * w + x]
                rSum += ((cIn shr 16) and 0xFF) - ((cOut shr 16) and 0xFF)
                gSum += ((cIn shr 8) and 0xFF) - ((cOut shr 8) and 0xFF)
                bSum += (cIn and 0xFF) - (cOut and 0xFF)
            }
        }

        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }
}
