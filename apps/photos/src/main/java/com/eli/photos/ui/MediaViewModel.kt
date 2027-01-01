package com.eli.photos.ui

import android.app.PendingIntent
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eli.photos.data.MediaItem
import com.eli.photos.data.MediaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MediaViewModel(private val repository: MediaRepository) : ViewModel() {

    private val _mediaItems = MutableStateFlow<List<MediaItem>>(emptyList())
    val mediaItems: StateFlow<List<MediaItem>> = _mediaItems.asStateFlow()

    private val _hasPermission = MutableStateFlow(false)
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()
    private var hasImagesPermission = false
    private var hasVideosPermission = false

    private val _pendingIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingIntent: StateFlow<PendingIntent?> = _pendingIntent.asStateFlow()

    // What the pending consent intent is for, so the launcher knows what to finish on RESULT_OK.
    enum class PendingAction { FAVORITE, TRASH, RESTORE, DELETE }
    private val _pendingAction = MutableStateFlow(PendingAction.TRASH)
    val pendingAction: StateFlow<PendingAction> = _pendingAction.asStateFlow()
    private val _pendingItem = MutableStateFlow<MediaItem?>(null)

    private val _trashedItems = MutableStateFlow<List<MediaItem>>(emptyList())
    val trashedItems: StateFlow<List<MediaItem>> = _trashedItems.asStateFlow()

    fun loadTrashed() {
        viewModelScope.launch {
            _trashedItems.value = repository.getTrashedItems()
        }
    }

    private val _metadata = MutableStateFlow<Map<String, String>?>(null)
    val metadata: StateFlow<Map<String, String>?> = _metadata.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _selectionMode = MutableStateFlow(false)
    val selectionMode: StateFlow<Boolean> = _selectionMode.asStateFlow()

    fun enterSelectionMode(initialId: Long? = null) {
        _selectionMode.value = true
        if (initialId != null) {
            _selectedIds.value = _selectedIds.value + initialId
        }
    }

    fun toggleSelection(id: Long) {
        _selectionMode.value = true
        _selectedIds.value = if (id in _selectedIds.value) {
            _selectedIds.value - id
        } else {
            _selectedIds.value + id
        }
    }

    fun clearSelection() {
        _selectionMode.value = false
        _selectedIds.value = emptySet()
    }

    fun selectedItems(): List<MediaItem> {
        val ids = _selectedIds.value
        return _mediaItems.value.filter { it.id in ids }
    }

    fun onPermissionResult(isGranted: Boolean) {
        onPermissionsResult(includeImages = isGranted, includeVideos = isGranted)
    }

    fun onPermissionsResult(includeImages: Boolean, includeVideos: Boolean) {
        hasImagesPermission = includeImages
        hasVideosPermission = includeVideos
        val anyGranted = includeImages || includeVideos
        _hasPermission.value = anyGranted
        if (anyGranted) {
            loadMedia()
        }
    }

    fun loadMedia() {
        viewModelScope.launch {
            _mediaItems.value = repository.getMediaItems(
                includeImages = hasImagesPermission || !_hasPermission.value,
                includeVideos = hasVideosPermission || !_hasPermission.value
            )
        }
    }

    fun injectExternalUri(uri: android.net.Uri, mimeType: String) {
        val existing = _mediaItems.value
        if (existing.any { it.uri == uri }) return
        val externalItem = MediaItem(
            id = -System.currentTimeMillis(),
            uri = uri,
            displayName = uri.lastPathSegment ?: "Media",
            mimeType = mimeType,
            dateAdded = System.currentTimeMillis() / 1000L,
            durationMs = 0L,
            isFavorite = false
        )
        _mediaItems.value = listOf(externalItem) + existing
    }

    fun onFavoriteClicked(item: MediaItem) {
        viewModelScope.launch {
            _pendingItem.value = item
            _pendingAction.value = PendingAction.FAVORITE
            _pendingIntent.value = repository.toggleFavorite(item)
        }
    }

    fun onDeleteClicked(item: MediaItem) {
        viewModelScope.launch {
            _pendingItem.value = item
            _pendingAction.value = PendingAction.TRASH
            _pendingIntent.value = repository.trashMedia(item)
            if (_pendingIntent.value == null) {
                // Device refused the trash request. Reload so the caller can show a message
                // instead of crashing on a null intent the way the old delete did.
                loadMedia()
            }
        }
    }

    fun onRestoreClicked(item: MediaItem) {
        viewModelScope.launch {
            _pendingItem.value = item
            _pendingAction.value = PendingAction.RESTORE
            _pendingIntent.value = repository.restoreMedia(item)
            if (_pendingIntent.value == null) loadTrashed()
        }
    }

    fun onPermanentDeleteClicked(item: MediaItem) {
        viewModelScope.launch {
            _pendingItem.value = item
            _pendingAction.value = PendingAction.DELETE
            _pendingIntent.value = repository.permanentlyDelete(item)
            if (_pendingIntent.value == null) loadTrashed()
        }
    }

    // Called after a consent intent returns OK. The trash/delete request itself did the work once
    // granted, so we only refresh both lists here.
    fun finishPendingAction() {
        _pendingItem.value = null
        loadMedia()
        loadTrashed()
    }

    fun onShareClicked(item: MediaItem) {
        // Handled by UI via intent
    }

    fun onInfoClicked(item: MediaItem) {
        viewModelScope.launch {
            _metadata.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                repository.getMetadata(item)
            }
        }
    }

    fun saveEditedImage(
        item: MediaItem,
        bitmap: Bitmap,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            try {
                repository.saveEditedImage(item, bitmap)
                loadMedia() // Refresh the list
                onSuccess()
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Failed to save copy")
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }

    fun consumePendingIntent() {
        _pendingIntent.value = null
    }

    fun clearMetadata() {
        _metadata.value = null
    }

    class Factory(private val repository: MediaRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MediaViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return MediaViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
