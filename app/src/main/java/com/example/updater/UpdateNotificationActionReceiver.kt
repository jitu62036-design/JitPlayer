package com.example.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class UpdateNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != UpdateNotificationManager.ACTION_UPDATE_LATER) return
        val tag = intent.getStringExtra(UpdateNotificationManager.EXTRA_RELEASE_TAG).orEmpty()
        UpdateNotificationManager.cancelNotification(context)

        if (tag.isNotBlank()) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    UserPreferencesRepository(context.applicationContext).setDismissedUpdateTag(tag)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
