package com.eli.translate

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.nl.translate.TranslateLanguage
import com.ibm.icu.text.Transliterator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class UiState(
    val sourceText: String = "",
    val translatedText: String = "",
    val romanization: String? = null,
    val sourceLang: String = TranslateLanguage.ENGLISH,
    val targetLang: String = TranslateLanguage.SPANISH,
    val showProgressPopup: Boolean = false,
    val progressPercent: Int = 0,
    val showDownloadRequiredPopup: Boolean = false,
    val languagePendingDownload: String? = null,
    val pinnedLanguages: List<String> = emptyList(),
    val isTranslating: Boolean = false
)

class MainViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val translationManager: TranslationManager = TranslationManager()
    private val settingsManager: SettingsManager = SettingsManager(application)
    private val transliterator = Transliterator.getInstance("Any-Latin")

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val downloadManager = application.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private var progressJob: Job? = null
    private var translateJob: Job? = null
    private var downloadOffset: Long = -1

    init {
        loadSettings()
        startBackgroundEnglishDownload()
    }

    private fun loadSettings() {
        viewModelScope.launch {
            settingsManager.sourceLang.collectLatest { source ->
                _uiState.value = _uiState.value.copy(sourceLang = source)
            }
        }
        viewModelScope.launch {
            settingsManager.targetLang.collectLatest { target ->
                _uiState.value = _uiState.value.copy(targetLang = target)
            }
        }
        viewModelScope.launch {
            settingsManager.pinnedLanguages.collectLatest { pinned ->
                _uiState.value = _uiState.value.copy(pinnedLanguages = pinned)
            }
        }
    }

    private fun startBackgroundEnglishDownload() {
        viewModelScope.launch {
            if (!translationManager.isModelDownloaded(TranslateLanguage.ENGLISH)) {
                translationManager.downloadModel(TranslateLanguage.ENGLISH)
            }
        }
    }

    fun onSourceTextChange(text: String) {
        _uiState.value = _uiState.value.copy(sourceText = text)
        if (text.isBlank()) {
            translateJob?.cancel()
            _uiState.value = _uiState.value.copy(translatedText = "", romanization = null, isTranslating = false)
            return
        }
        translateJob?.cancel()
        translateJob = viewModelScope.launch {
            delay(150)
            val isSourceDownloaded = translationManager.isModelDownloaded(_uiState.value.sourceLang)
            val isTargetDownloaded = translationManager.isModelDownloaded(_uiState.value.targetLang)

            if (isSourceDownloaded && isTargetDownloaded) {
                translate()
            } else {
                if (!isSourceDownloaded) {
                    showDownloadProgress(_uiState.value.sourceLang)
                } else {
                    showDownloadProgress(_uiState.value.targetLang)
                }
            }
        }
    }

    private fun showDownloadProgress(lang: String) {
        _uiState.value = _uiState.value.copy(showProgressPopup = true, progressPercent = 0)
        downloadOffset = -1
        
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            translationManager.downloadModel(lang)
            
            while (isActive) {
                val progress = queryDownloadProgress(lang)
                if (progress == 100) {
                    _uiState.value = _uiState.value.copy(showProgressPopup = false)
                    translate()
                    break
                }
                _uiState.value = _uiState.value.copy(progressPercent = progress)
                delay(500)
            }
        }
    }

    private suspend fun queryDownloadProgress(lang: String): Int = withContext(Dispatchers.IO) {
        val query = DownloadManager.Query()
        var percent = 0

        downloadManager.query(query)?.use { cursor ->
            val uriCol = cursor.getColumnIndex(DownloadManager.COLUMN_URI)
            val downloadedCol = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalCol = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            if (uriCol < 0 || downloadedCol < 0 || totalCol < 0 || statusCol < 0) return@withContext 0

            if (cursor.moveToFirst()) {
                do {
                    val uri = cursor.getString(uriCol) ?: ""
                    if (uri.contains(lang)) {
                        val downloaded = cursor.getLong(downloadedCol)
                        val total = cursor.getLong(totalCol)
                        val status = cursor.getInt(statusCol)

                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            percent = 100
                            break
                        }

                        if (total > 0) {
                            if (downloadOffset == -1L) {
                                downloadOffset = downloaded
                            }

                            val relativeTotal = total - downloadOffset
                            val relativeDownloaded = downloaded - downloadOffset

                            percent = if (relativeTotal > 0) {
                                ((relativeDownloaded.toDouble() / relativeTotal.toDouble()) * 100).toInt()
                            } else {
                                100
                            }
                        }
                        break
                    }
                } while (cursor.moveToNext())
            }
        }
        percent.coerceIn(0, 100)
    }

    fun onLanguageSelected(lang: String, isSource: Boolean) {
        android.util.Log.d("MainViewModel", "onLanguageSelected: $lang, isSource: $isSource")
        viewModelScope.launch {
            val isDownloaded = translationManager.isModelDownloaded(lang)
            if (isDownloaded) {
                updateLanguage(lang, isSource)
            } else {
                _uiState.value = _uiState.value.copy(
                    showDownloadRequiredPopup = true,
                    languagePendingDownload = lang
                )
                _pendingIsSource = isSource
            }
        }
    }

    private var _pendingIsSource: Boolean = false

    fun onConfirmDownload() {
        val lang = _uiState.value.languagePendingDownload ?: return
        _uiState.value = _uiState.value.copy(showDownloadRequiredPopup = false)
        showDownloadProgress(lang)
        viewModelScope.launch {
            progressJob?.join()
            updateLanguage(lang, _pendingIsSource)
        }
    }

    fun onCancelDownload() {
        _uiState.value = _uiState.value.copy(
            showDownloadRequiredPopup = false,
            languagePendingDownload = null
        )
    }

    fun togglePin(langCode: String) {
        val currentPinned = _uiState.value.pinnedLanguages.toMutableList()
        if (currentPinned.contains(langCode)) {
            currentPinned.remove(langCode)
        } else {
            currentPinned.add(langCode)
        }
        
        viewModelScope.launch {
            settingsManager.savePinnedLanguages(currentPinned)
        }
    }

    fun reorderPinnedLanguages(fromIndex: Int, toIndex: Int) {
        val currentPinned = _uiState.value.pinnedLanguages.toMutableList()
        if (fromIndex in currentPinned.indices && toIndex in currentPinned.indices) {
            val item = currentPinned.removeAt(fromIndex)
            currentPinned.add(toIndex, item)
            
            viewModelScope.launch {
                settingsManager.savePinnedLanguages(currentPinned)
            }
        }
    }

    fun swapLanguages() {
        val currentSource = _uiState.value.sourceLang
        val currentTarget = _uiState.value.targetLang
        val newSource = currentTarget
        val newTarget = currentSource
        val carriedSourceText = _uiState.value.translatedText.takeIf { it.isNotBlank() } ?: _uiState.value.sourceText
        _uiState.value = _uiState.value.copy(
            sourceLang = newSource,
            targetLang = newTarget,
            sourceText = carriedSourceText
        )
        viewModelScope.launch {
            settingsManager.saveLanguages(newSource, newTarget)
        }
        translate()
    }

    private fun updateLanguage(lang: String, isSource: Boolean) {
        android.util.Log.d("MainViewModel", "updateLanguage: $lang, isSource: $isSource")
        if (isSource) {
            _uiState.value = _uiState.value.copy(sourceLang = lang)
        } else {
            _uiState.value = _uiState.value.copy(targetLang = lang)
        }

        viewModelScope.launch {
            android.util.Log.d("MainViewModel", "Triggering save for source: ${_uiState.value.sourceLang}, target: ${_uiState.value.targetLang}")
            settingsManager.saveLanguages(
                _uiState.value.sourceLang,
                _uiState.value.targetLang
            )
        }
        
        translate()
    }

    private fun translate() {
        val text = _uiState.value.sourceText
        val src = _uiState.value.sourceLang
        val dst = _uiState.value.targetLang
        if (text.isBlank()) {
            _uiState.value = _uiState.value.copy(translatedText = "", romanization = null, isTranslating = false)
            return
        }

        viewModelScope.launch {
            if (translationManager.isModelDownloaded(src) &&
                translationManager.isModelDownloaded(dst)
            ) {
                val translator = translationManager.getTranslator(src, dst)
                _uiState.value = _uiState.value.copy(isTranslating = true)
                translator.translate(text)
                    .addOnSuccessListener { translatedText ->
                        if (_uiState.value.sourceText != text ||
                            _uiState.value.sourceLang != src ||
                            _uiState.value.targetLang != dst
                        ) {
                            return@addOnSuccessListener
                        }
                        val romanized = transliterator.transliterate(translatedText)
                        val displayRomanization = if (romanized != translatedText) romanized else null
                        com.yilai.stuff.core.telemetry.StuffTelemetry
                            .recordTranslatePair(getApplication(), src, dst)

                        _uiState.value = _uiState.value.copy(
                            translatedText = translatedText,
                            romanization = displayRomanization,
                            isTranslating = false
                        )
                    }
                    .addOnFailureListener {
                        _uiState.value = _uiState.value.copy(isTranslating = false)
                    }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        translationManager.close()
        progressJob?.cancel()
    }
}
