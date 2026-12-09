package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.data.db.AppDatabase
import com.example.data.db.HistoryRepository
import com.example.data.settings.SettingsRepository
import com.example.ocr.OcrManager

class LumaTextApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var historyRepository: HistoryRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var ocrManager: OcrManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        database = AppDatabase.getInstance(this)
        historyRepository = HistoryRepository(database.extractionDao())
        settingsRepository = SettingsRepository(this)
        ocrManager = OcrManager(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val bubbleChannel = NotificationChannel(
            CHANNEL_BUBBLE,
            getString(R.string.notif_channel_bubble_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_bubble_desc)
            setShowBadge(false)
        }

        val captureChannel = NotificationChannel(
            CHANNEL_CAPTURE,
            getString(R.string.notif_channel_capture_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_capture_desc)
            setShowBadge(false)
        }

        manager.createNotificationChannel(bubbleChannel)
        manager.createNotificationChannel(captureChannel)
    }

    companion object {
        const val CHANNEL_BUBBLE = "lumatext_floating_bubble"
        const val CHANNEL_CAPTURE = "lumatext_screen_capture"

        lateinit var instance: LumaTextApp
            private set
    }
}
