package com.example.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lumatext_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val BUBBLE_ENABLED = booleanPreferencesKey("bubble_enabled")
        val BUBBLE_AFTER_RESTART = booleanPreferencesKey("bubble_after_restart")
        val BUBBLE_SIZE_DP = intPreferencesKey("bubble_size_dp")
        val BUBBLE_OPACITY = floatPreferencesKey("bubble_opacity")
        val AUTO_COPY = booleanPreferencesKey("auto_copy")
        val SHOW_FLOATING_RESULT = booleanPreferencesKey("show_floating_result")
        val OCR_LANGUAGE = stringPreferencesKey("ocr_language")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            bubbleEnabled = prefs[Keys.BUBBLE_ENABLED] ?: false,
            bubbleEnabledAfterRestart = prefs[Keys.BUBBLE_AFTER_RESTART] ?: false,
            bubbleSizeDp = (prefs[Keys.BUBBLE_SIZE_DP] ?: 56).coerceIn(44, 76),
            bubbleOpacity = (prefs[Keys.BUBBLE_OPACITY] ?: 0.92f).coerceIn(0.35f, 1.0f),
            autoCopy = prefs[Keys.AUTO_COPY] ?: true,
            showFloatingResult = prefs[Keys.SHOW_FLOATING_RESULT] ?: false,
            ocrLanguage = OcrLanguage.fromName(prefs[Keys.OCR_LANGUAGE]),
            saveHistory = prefs[Keys.SAVE_HISTORY] ?: true,
            onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false
        )
    }

    suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

    suspend fun setBubbleEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BUBBLE_ENABLED] = enabled }
    }

    suspend fun setBubbleAfterRestart(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BUBBLE_AFTER_RESTART] = enabled }
    }

    suspend fun setBubbleSizeDp(sizeDp: Int) {
        context.settingsDataStore.edit { it[Keys.BUBBLE_SIZE_DP] = sizeDp.coerceIn(44, 76) }
    }

    suspend fun setBubbleOpacity(opacity: Float) {
        context.settingsDataStore.edit { it[Keys.BUBBLE_OPACITY] = opacity.coerceIn(0.35f, 1.0f) }
    }

    suspend fun setAutoCopy(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_COPY] = enabled }
    }

    suspend fun setShowFloatingResult(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_FLOATING_RESULT] = enabled }
    }

    suspend fun setOcrLanguage(language: OcrLanguage) {
        context.settingsDataStore.edit { it[Keys.OCR_LANGUAGE] = language.name }
    }

    suspend fun setSaveHistory(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        context.settingsDataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }
}
