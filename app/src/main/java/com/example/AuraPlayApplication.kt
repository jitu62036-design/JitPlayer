package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.AuraDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.MediaScannerRepository
import com.example.data.repository.VaultRepository
import com.example.player.PlaybackController
import com.example.updater.GitHubReleaseUpdater
import com.example.updater.UpdateCheckWorker
import com.example.updater.UpdateNotificationManager
import com.example.util.ArtworkPaletteExtractor
import com.example.util.CrashDiagnostics
import com.example.util.MediaThumbnailFetcher
import com.example.util.MediaThumbnailKeyer
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AuraPlayApplication : Application(), ImageLoaderFactory {

    lateinit var database: AuraDatabase
        private set
    lateinit var preferences: UserPreferencesRepository
        private set
    lateinit var mediaScanner: MediaScannerRepository
        private set
    lateinit var vaultRepository: VaultRepository
        private set
    lateinit var playbackController: PlaybackController
        private set
    lateinit var releaseUpdater: GitHubReleaseUpdater
        private set

    override fun onCreate() {
        super.onCreate()
        CrashDiagnostics.install(this)

        database = AuraDatabase.getInstance(this)
        preferences = UserPreferencesRepository(this)
        mediaScanner = MediaScannerRepository(this)
        vaultRepository = VaultRepository(this, database.auraDao(), preferences, mediaScanner)
        playbackController = PlaybackController(this, database.auraDao(), preferences)
        releaseUpdater = GitHubReleaseUpdater(this)

        runCatching {
            UpdateNotificationManager.ensureChannel(this)
            UpdateCheckWorker.scheduleEverySixHours(this)
        }.onFailure { err ->
            CrashDiagnostics.recordNonFatal(this, "AuraPlayApplication.updaterInit", err)
        }

        // Purge previously cached low-resolution v1 thumbnails once in the background
        Thread {
            MediaThumbnailFetcher.purgeLegacyCachesIfNeeded(applicationContext)
        }.apply {
            isDaemon = true
            name = "jitplay-cache-migrate"
            start()
        }
    }

    override fun newImageLoader(): ImageLoader {
        val am = getSystemService(ACTIVITY_SERVICE) as? android.app.ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val memFraction = if (isLowRam) 0.12 else 0.20
        val diskBytes = if (isLowRam) 32L * 1024L * 1024L else 64L * 1024L * 1024L

        return ImageLoader.Builder(this)
            .okHttpClient {
                OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .addInterceptor { chain ->
                        val request = chain.request().newBuilder()
                            .header("User-Agent", "JitPlay-Android/${BuildConfig.VERSION_NAME}")
                            .build()
                        chain.proceed(request)
                    }
                    .build()
            }
            .components {
                add(MediaThumbnailKeyer())
                add(MediaThumbnailFetcher.Factory(applicationContext))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memFraction)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache_v2"))
                    .maxSizeBytes(diskBytes)
                    .build()
            }
            .bitmapFactoryMaxParallelism(if (isLowRam) 2 else 4)
            .allowRgb565(false) // ARGB_8888 prevents gradient banding and keeps artwork/thumbnails crisp
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            runCatching { Coil.imageLoader(this).memoryCache?.clear() }
            ArtworkPaletteExtractor.clearCache()
        }
        if (::playbackController.isInitialized) {
            playbackController.onTrimMemory(level)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { Coil.imageLoader(this).memoryCache?.clear() }
        ArtworkPaletteExtractor.clearCache()
        if (::playbackController.isInitialized) {
            playbackController.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        }
    }
}
