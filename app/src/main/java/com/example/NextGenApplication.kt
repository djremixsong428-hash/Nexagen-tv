package com.example

import android.app.ActivityManager
import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * Low-RAM optimized Application class tuned for Amazon Fire TV Stick Lite (~1GB RAM).
 * Zero blocking network, M3U, XMLTV, or Media3 initialization happens in onCreate().
 */
class NextGenApplication : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader {
        val isLowRam = runCatching {
            getSystemService(ActivityManager::class.java)?.isLowRamDevice ?: false
        }.getOrDefault(false)

        return ImageLoader.Builder(this)
            // Strict memory cache cap tuned for ~1GB RAM Fire TV Stick Lite hardware
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (isLowRam) 0.12 else 0.15)
                    .build()
            }
            // Compact disk cache so flash storage on Fire TV stays lean
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_img_cache"))
                    .maxSizeBytes(if (isLowRam) 20L * 1024L * 1024L else 24L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .bitmapConfig(if (isLowRam) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .respectCacheHeaders(false)
            .crossfade(false)
            .placeholder(R.color.card_placeholder)
            .error(R.color.card_placeholder)
            .build()
    }
}
