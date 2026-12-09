package com.example.ui.viewmodel

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LumaTextApp
import com.example.R
import com.example.capture.ExtractionPayload
import com.example.capture.ScreenCaptureHolder
import com.example.data.db.ExtractionEntity
import com.example.data.settings.AppSettings
import com.example.data.settings.OcrLanguage
import com.example.ocr.OcrOutcome
import com.example.service.FloatingBubbleService
import com.example.util.ClipboardAndShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ResultUiState(
    val historyId: Long? = null,
    val text: String = "",
    val language: OcrLanguage = OcrLanguage.ENGLISH,
    val durationMs: Long = 0L,
    val timestampMillis: Long = System.currentTimeMillis(),
    val canRetryFullImage: Boolean = false,
    val isRetrying: Boolean = false,
    val isEditing: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: LumaTextApp = application as LumaTextApp
    private val historyRepo = app.historyRepository
    private val settingsRepo = app.settingsRepository
    private val ocrManager = app.ocrManager

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings()
    )

    val recentHistory: StateFlow<List<ExtractionEntity>> = historyRepo.recentExtractions(limit = 5).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val filteredHistory: StateFlow<List<ExtractionEntity>> = _searchQuery
        .flatMapLatest { query -> historyRepo.searchExtractions(query) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val isBubbleRunning: StateFlow<Boolean> = ScreenCaptureHolder.isBubbleRunning
    val isProjectionActive: StateFlow<Boolean> = ScreenCaptureHolder.isProjectionActive
    val capturePermissionDenied: StateFlow<Boolean> = ScreenCaptureHolder.capturePermissionDenied

    private val _bengaliModelReady = MutableStateFlow(false)
    val bengaliModelReady: StateFlow<Boolean> = _bengaliModelReady.asStateFlow()

    private val _resultState = MutableStateFlow(ResultUiState())
    val resultState: StateFlow<ResultUiState> = _resultState.asStateFlow()

    init {
        refreshBengaliModelStatus()
    }

    fun refreshBengaliModelStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            _bengaliModelReady.value = ocrManager.isBengaliModelReady()
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setBubbleEnabled(enabled)
            if (enabled) {
                FloatingBubbleService.start(app)
            } else {
                FloatingBubbleService.stop(app)
            }
        }
    }

    fun setBubbleAfterRestart(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setBubbleAfterRestart(enabled) }
    }

    fun setBubbleSizeDp(sizeDp: Int) {
        viewModelScope.launch { settingsRepo.setBubbleSizeDp(sizeDp) }
    }

    fun setBubbleOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepo.setBubbleOpacity(opacity) }
    }

    fun setAutoCopy(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoCopy(enabled) }
    }

    fun setShowFloatingResult(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setShowFloatingResult(enabled) }
    }

    fun setOcrLanguage(language: OcrLanguage) {
        viewModelScope.launch { settingsRepo.setOcrLanguage(language) }
    }

    fun setSaveHistory(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setSaveHistory(enabled) }
    }

    fun dismissOnboarding() {
        viewModelScope.launch { settingsRepo.setOnboardingDismissed(true) }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { historyRepo.deleteById(id) }
    }

    fun clearAllHistory() {
        viewModelScope.launch { historyRepo.clearAll() }
    }

    fun importBengaliTrainedData(uri: Uri) {
        viewModelScope.launch {
            val result = ocrManager.importBengaliTrainedData(uri)
            if (result.isSuccess) {
                _bengaliModelReady.value = true
                Toast.makeText(app, "Bengali offline OCR model installed", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    app,
                    result.exceptionOrNull()?.localizedMessage ?: "Failed to import ben.traineddata",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun loadImageUriForSelection(uri: Uri, onReady: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val bitmap = try {
                app.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } catch (_: Exception) {
                null
            }
            withContext(Dispatchers.Main) {
                if (bitmap != null) {
                    ScreenCaptureHolder.setCapturedBitmap(bitmap)
                    onReady()
                } else {
                    Toast.makeText(app, "Could not open selected image", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun openResultFromLatest() {
        val latest = ScreenCaptureHolder.latestPayload.value
        if (latest != null) {
            _resultState.value = ResultUiState(
                historyId = latest.historyId,
                text = latest.text,
                language = latest.language,
                durationMs = latest.durationMs,
                timestampMillis = latest.timestampMillis,
                canRetryFullImage = ScreenCaptureHolder.getCapturedBitmap() != null
            )
        }
    }

    fun openResultById(historyId: Long) {
        if (historyId <= 0L) {
            openResultFromLatest()
            return
        }
        viewModelScope.launch {
            val item = historyRepo.getById(historyId)
            val latest = ScreenCaptureHolder.latestPayload.value
            if (item != null) {
                _resultState.value = ResultUiState(
                    historyId = item.id,
                    text = item.text,
                    language = OcrLanguage.fromName(item.language),
                    durationMs = item.durationMs,
                    timestampMillis = item.timestampMillis,
                    canRetryFullImage = latest?.historyId == item.id &&
                        ScreenCaptureHolder.getCapturedBitmap() != null
                )
            } else {
                openResultFromLatest()
            }
        }
    }

    fun updateResultText(newText: String) {
        _resultState.value = _resultState.value.copy(
            text = newText,
            hasUnsavedChanges = true,
            errorMessage = null
        )
    }

    fun toggleEditMode() {
        _resultState.value = _resultState.value.copy(isEditing = !_resultState.value.isEditing)
    }

    fun setEditMode(editing: Boolean) {
        _resultState.value = _resultState.value.copy(isEditing = editing)
    }

    fun saveCurrentResult() {
        val state = _resultState.value
        if (state.text.isBlank()) {
            Toast.makeText(app, "Nothing to save", Toast.LENGTH_SHORT).show()
            return
        }
        viewModelScope.launch {
            val id = if (state.historyId != null && state.historyId > 0L) {
                historyRepo.updateText(
                    id = state.historyId,
                    newText = state.text,
                    language = state.language.displayName,
                    durationMs = state.durationMs
                )
            } else {
                historyRepo.insert(
                    text = state.text,
                    language = state.language.displayName,
                    durationMs = state.durationMs
                )
            }
            _resultState.value = _resultState.value.copy(
                historyId = id,
                hasUnsavedChanges = false,
                isEditing = false
            )
            Toast.makeText(app, app.getString(R.string.toast_saved_to_history), Toast.LENGTH_SHORT).show()
        }
    }

    fun retryWithFullImage() {
        val fullBitmap = ScreenCaptureHolder.getCapturedBitmap()
        if (fullBitmap == null) {
            Toast.makeText(app, "No captured screenshot in memory to retry", Toast.LENGTH_SHORT).show()
            return
        }
        val lang = _resultState.value.language
        _resultState.value = _resultState.value.copy(isRetrying = true, errorMessage = null)

        viewModelScope.launch {
            when (val outcome = ocrManager.recognize(fullBitmap, lang)) {
                is OcrOutcome.Success -> {
                    val currentSettings = settings.value
                    val savedId = if (currentSettings.saveHistory) {
                        historyRepo.insert(
                            text = outcome.text,
                            language = outcome.language.displayName,
                            durationMs = outcome.durationMs
                        )
                    } else {
                        _resultState.value.historyId
                    }
                    if (currentSettings.autoCopy) {
                        ClipboardAndShareHelper.copyText(app, outcome.text, showToast = true)
                    }
                    ScreenCaptureHolder.setLatestPayload(
                        ExtractionPayload(
                            historyId = savedId,
                            text = outcome.text,
                            language = outcome.language,
                            durationMs = outcome.durationMs,
                            canRetryFullImage = true
                        )
                    )
                    _resultState.value = ResultUiState(
                        historyId = savedId,
                        text = outcome.text,
                        language = outcome.language,
                        durationMs = outcome.durationMs,
                        timestampMillis = System.currentTimeMillis(),
                        canRetryFullImage = true,
                        isRetrying = false,
                        hasUnsavedChanges = false
                    )
                }

                is OcrOutcome.Empty -> {
                    _resultState.value = _resultState.value.copy(
                        isRetrying = false,
                        errorMessage = "No text found on the full screenshot."
                    )
                }

                is OcrOutcome.MissingBengaliData -> {
                    _resultState.value = _resultState.value.copy(
                        isRetrying = false,
                        errorMessage = "Bengali model (ben.traineddata) not imported yet. Import it in Settings."
                    )
                }

                is OcrOutcome.Error -> {
                    _resultState.value = _resultState.value.copy(
                        isRetrying = false,
                        errorMessage = outcome.message
                    )
                }
            }
        }
    }
}
