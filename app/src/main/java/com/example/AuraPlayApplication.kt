package com.example

import android.app.Application
import com.example.data.local.AuraDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.MediaScannerRepository
import com.example.data.repository.VaultRepository
import com.example.player.PlaybackController
import com.example.updater.GitHubReleaseUpdater
import com.example.updater.UpdateCheckWorker
import com.example.updater.UpdateNotificationManager

class AuraPlayApplication : Application() {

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
        database = AuraDatabase.getInstance(this)
        preferences = UserPreferencesRepository(this)
        mediaScanner = MediaScannerRepository(this)
        vaultRepository = VaultRepository(this, database.auraDao(), preferences, mediaScanner)
        playbackController = PlaybackController(this, database.auraDao(), preferences)
        releaseUpdater = GitHubReleaseUpdater(this)

        UpdateNotificationManager.ensureChannel(this)
        UpdateCheckWorker.scheduleEverySixHours(this)
    }
}
