package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.ui.PelangganMapApp
import com.example.ui.theme.PelangganMapTheme
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureLightweightCoilLoader()
        setContent {
            PelangganMapTheme {
                PelangganMapApp()
            }
        }
    }

    private fun ensureLightweightCoilLoader() {
        if (isCoilConfigured) return
        synchronized(CoilLock) {
            if (isCoilConfigured) return
            val appCtx = applicationContext
            val loader = ImageLoader.Builder(appCtx)
                .memoryCache {
                    MemoryCache.Builder(appCtx)
                        .maxSizePercent(0.15)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(appCtx.cacheDir, "image_cache"))
                        .maxSizeBytes(32L * 1024L * 1024L)
                        .build()
                }
                .allowRgb565(true)
                .respectCacheHeaders(false)
                .build()
            Coil.setImageLoader(loader)
            isCoilConfigured = true
        }
    }

    private companion object {
        val CoilLock = Any()
        @Volatile
        var isCoilConfigured = false
    }
}
