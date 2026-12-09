package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.ui.PelangganMapApp
import com.example.ui.theme.PelangganMapTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private var launchIntentSeq by mutableStateOf(0)
    private var requestedOpenTab by mutableStateOf<String?>(null)
    private var requestedOpenUpdateDialog by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureLightweightCoilLoader()
        consumeIntentExtras(intent)
        setContent {
            PelangganMapTheme {
                PelangganMapApp(
                    launchIntentSeq = launchIntentSeq,
                    requestedOpenTab = requestedOpenTab,
                    requestedOpenUpdateDialog = requestedOpenUpdateDialog,
                    onConsumeLaunchIntent = {
                        requestedOpenTab = null
                        requestedOpenUpdateDialog = false
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntentExtras(intent)
    }

    private fun consumeIntentExtras(incoming: Intent?) {
        if (incoming == null) return
        val tab = incoming.getStringExtra("open_tab")?.takeIf { it.isNotBlank() }
        val openUpdate = incoming.getBooleanExtra("open_update_dialog", false)
        if (tab != null || openUpdate) {
            requestedOpenTab = tab
            requestedOpenUpdateDialog = openUpdate
            launchIntentSeq++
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
