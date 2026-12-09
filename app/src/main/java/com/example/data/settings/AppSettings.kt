package com.example.data.settings

enum class OcrLanguage(
    val displayName: String,
    val tessCode: String,
    val engineLabel: String
) {
    ENGLISH(displayName = "English", tessCode = "eng", engineLabel = "ML Kit v2"),
    BENGALI(displayName = "Bengali", tessCode = "ben", engineLabel = "Tesseract OCR");

    companion object {
        fun fromName(name: String?): OcrLanguage {
            return entries.firstOrNull {
                it.name.equals(name, ignoreCase = true) ||
                    it.displayName.equals(name, ignoreCase = true)
            } ?: ENGLISH
        }
    }
}

data class AppSettings(
    val bubbleEnabled: Boolean = false,
    val bubbleEnabledAfterRestart: Boolean = false,
    val bubbleSizeDp: Int = 56,
    val bubbleOpacity: Float = 0.92f,
    val autoCopy: Boolean = true,
    val showFloatingResult: Boolean = false,
    val ocrLanguage: OcrLanguage = OcrLanguage.ENGLISH,
    val saveHistory: Boolean = true,
    val onboardingDismissed: Boolean = false
)
