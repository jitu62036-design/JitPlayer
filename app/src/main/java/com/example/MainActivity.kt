package com.example

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ui.AuraPlayApp
import com.example.updater.UpdateNotificationManager
import com.example.viewmodel.AuraViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: AuraViewModel by viewModels()
    private var isInPipMode by mutableStateOf(false)
    private var externalMediaUri by mutableStateOf<Uri?>(null)
    private var triggerUpdateNow by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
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
