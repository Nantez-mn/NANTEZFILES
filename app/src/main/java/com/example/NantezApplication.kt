package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.ui.components.trimThumbnailCaches
import java.io.File

class NantezApplication : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memClass = am?.memoryClass ?: 128
        val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val totalMb = if (memInfo.totalMem > 0L) memInfo.totalMem / (1024L * 1024L) else Long.MAX_VALUE
        val cpuCores = Runtime.getRuntime().availableProcessors()
        val isUltraLowRam = am?.isLowRamDevice == true || memClass <= 64 || totalMb <= 1300L
        val isLowRam = isUltraLowRam || memClass <= 128 || totalMb <= 2300L || cpuCores <= 4

        return ImageLoader.Builder(this)
            .allowRgb565(isLowRam)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(
                        when {
                            isUltraLowRam -> 0.03
                            isLowRam -> 0.05
                            else -> 0.08
                        }
                    )
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "thumb_cache"))
                    .maxSizeBytes(
                        when {
                            isUltraLowRam -> 6L * 1024 * 1024
                            isLowRam -> 10L * 1024 * 1024
                            else -> 16L * 1024 * 1024
                        }
                    )
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        trimThumbnailCaches(level)
        com.example.media.AudioPlaybackController.trimMemory(
            aggressive = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        )
        Coil.imageLoader(this).memoryCache?.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        trimThumbnailCaches(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        com.example.media.AudioPlaybackController.trimMemory(aggressive = true)
        Coil.imageLoader(this).memoryCache?.clear()
    }
}
