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
import java.io.File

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
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(MediaThumbnailKeyer())
                add(MediaThumbnailFetcher.Factory(applicationContext))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15) // Cap image cache to 15% of app heap to prevent thumbnail OOMs
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(40L * 1024L * 1024L) // 40 MB disk cache ceiling
                    .build()
            }
            .allowRgb565(true)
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
