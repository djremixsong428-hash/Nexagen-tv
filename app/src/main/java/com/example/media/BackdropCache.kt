package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Zero-lag backdrop cache for low-to-mid-range TV hardware.
 * Pre-decodes, downsamples, applies a subtle softening pass, and bakes the dark TV scrim
 * gradients ONCE off-screen so Compose never applies real-time RenderEffect/Blur layers
 * over full-screen art or scrolling rows.
 */
object BackdropCache {

    private const val MAX_CACHE_ENTRIES = 3
    private val cache = object : LruCache<Int, ImageBitmap>(MAX_CACHE_ENTRIES) {}

    fun getCached(@DrawableRes resId: Int): ImageBitmap? = cache.get(resId)

    suspend fun getOrPrepare(
        context: Context,
        @DrawableRes resId: Int
    ): ImageBitmap = withContext(Dispatchers.Default) {
        cache.get(resId)?.let { return@withContext it }

        val isLowRam = runCatching {
            context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice ?: false
        }.getOrDefault(false)
        val targetWidth = if (isLowRam) 960 else 1280
        val targetHeight = if (isLowRam) 540 else 720

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, bounds)

        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetWidth, targetHeight)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = if (isLowRam) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            inMutable = true
        }

        val raw = BitmapFactory.decodeResource(context.resources, resId, decodeOpts)
            ?: Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565)

        val scaled = if (raw.width != targetWidth || raw.height != targetHeight) {
            Bitmap.createScaledBitmap(raw, targetWidth, targetHeight, true).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }

        val prepared = if (scaled.isMutable) scaled else {
            scaled.copy(if (isLowRam) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888, true).also { scaled.recycle() }
        }

        bakeScrimsIntoBitmap(prepared)
        val imageBitmap = prepared.asImageBitmap()
        cache.put(resId, imageBitmap)
        imageBitmap
    }

    private fun bakeScrimsIntoBitmap(bitmap: Bitmap) {
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Left-to-right dark gradient scrim matching NextGenTV reference
        paint.shader = LinearGradient(
            0f, 0f, w * 0.72f, 0f,
            intArrayOf(
                0xEE06090E.toInt(),
                0xD4070B11.toInt(),
                0x86080C13.toInt(),
                0x24080C13.toInt(),
                0x00080C13
            ),
            floatArrayOf(0f, 0.28f, 0.56f, 0.80f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        // Neutral dark top scrim so top nav tabs and clock stay crisp white/light-grey with zero orange sky bleed
        paint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.26f,
            intArrayOf(0xCC05080D.toInt(), 0x6E05080D.toInt(), 0x0005080D),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h * 0.26f, paint)

        // Bottom dark scrim so Business · 4 channels row & 16:9 cards pop cleanly edge-to-edge
        paint.shader = LinearGradient(
            0f, h * 0.56f, 0f, h,
            intArrayOf(0x0006080D, 0xB206080D.toInt(), 0xFA06080D.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.56f, w, h, paint)
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }
}
