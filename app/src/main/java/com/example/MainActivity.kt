package com.example

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.model.AppLanguage
import com.example.data.model.MediaType
import com.example.ui.AuraPlayApp
import com.example.updater.UpdateNotificationManager
import com.example.util.LocaleManagerHelper
import com.example.util.RefreshRateManager
import com.example.viewmodel.AuraViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: AuraViewModel by viewModels()
    private var isInPipMode by mutableStateOf(false)
    private var externalMediaUri by mutableStateOf<Uri?>(null)
    private var triggerUpdateNow by mutableStateOf(false)
    private var refreshRateManager: RefreshRateManager? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        val savedLanguage = LocaleManagerHelper.readSavedLanguage(newBase)
        if (savedLanguage != AppLanguage.SYSTEM) {
            runCatching {
                applyOverrideConfiguration(
                    LocaleManagerHelper.buildLocaleOverrideConfiguration(savedLanguage)
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshRateManager = RefreshRateManager(this).also { it.attach() }
        handleIncomingIntent(intent)

        setContent {
            AuraPlayApp(
                viewModel = viewModel,
                isInPipMode = isInPipMode,
                incomingExternalUri = externalMediaUri,
                onExternalUriConsumed = { externalMediaUri = null },
                triggerUpdateNowFromNotification = triggerUpdateNow,
                onUpdateTriggerConsumed = { triggerUpdateNow = false }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRateManager?.applyOptimalRefreshRate()
    }

    override fun onDestroy() {
        refreshRateManager?.detach()
        refreshRateManager = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = viewModel.playbackController.uiState.value
        val shouldAutoPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
            state.isPlaying &&
            state.currentItem?.mediaType == MediaType.VIDEO &&
            !state.isBackgroundAudioMode &&
            !isInPipMode

        if (shouldAutoPip) {
            val w = state.videoWidth.takeIf { it > 0 } ?: 16
            val h = state.videoHeight.takeIf { it > 0 } ?: 9
            val clampedRatio = (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.35f)
            val rational = Rational((clampedRatio * 100).toInt(), 100)
            runCatching {
                enterPictureInPictureMode(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(rational)
                        .build()
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.playbackController.onAppBackgrounded(isInPipMode = isInPipMode)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateNotificationManager.EXTRA_TRIGGER_UPDATE_NOW, false) == true) {
            triggerUpdateNow = true
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                externalMediaUri = uri
            }
        }
    }
}
