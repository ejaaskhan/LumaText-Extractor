package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.LumaTextApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Automatically restores the Floating Bubble after device reboot when enabled in Settings.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? LumaTextApp ?: return@launch
                val settings = app.settingsRepository.getCurrentSettings()
                if (settings.bubbleEnabledAfterRestart && Settings.canDrawOverlays(context)) {
                    FloatingBubbleService.start(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
