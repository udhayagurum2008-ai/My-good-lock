package com.example.ui.screenshot

import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.model.ModuleCatalog
import com.example.data.model.SavedScreenshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScreenshotUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val accessibilityReady: Boolean = false,
    val screenshots: List<SavedScreenshot> = emptyList(),
    val isLoading: Boolean = false,
    val countdownSeconds: Int? = null,
    val selectedPreview: SavedScreenshot? = null,
    val cropTarget: SavedScreenshot? = null,
    val cropBitmap: Bitmap? = null,
    val isSavingCrop: Boolean = false,
)

class ScreenshotViewModel(private val container: AppContainer) : ViewModel() {

    private val screenshots = MutableStateFlow<List<SavedScreenshot>>(emptyList())
    private val isLoading = MutableStateFlow(false)
    private val countdownSeconds = MutableStateFlow<Int?>(null)
    private val selectedPreview = MutableStateFlow<SavedScreenshot?>(null)
    private val cropTarget = MutableStateFlow<SavedScreenshot?>(null)
    private val cropBitmap = MutableStateFlow<Bitmap?>(null)
    private val isSavingCrop = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<ScreenshotUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.serviceRegistry.accessibilityConnected,
        combine(screenshots, isLoading, countdownSeconds) { s, l, c -> Triple(s, l, c) },
        combine(selectedPreview, cropTarget, cropBitmap, isSavingCrop) { p, t, b, saving ->
            Quad(p, t, b, saving)
        },
    ) { moduleStates, prefs, accessibilityConnected, listInfo, cropInfo ->
        val enabled = moduleStates.firstOrNull {
            it.moduleId == ModuleCatalog.ID_SCREENSHOT_TOOL
        }?.enabled == true
        ScreenshotUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            accessibilityReady = accessibilityConnected,
            screenshots = listInfo.first,
            isLoading = listInfo.second,
            countdownSeconds = listInfo.third,
            selectedPreview = cropInfo.first,
            cropTarget = cropInfo.second,
            cropBitmap = cropInfo.third,
            isSavingCrop = cropInfo.fourth,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ScreenshotUiState(),
    )

    init {
        refreshGallery()
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_SCREENSHOT_TOOL, enabled)
        }
    }

    fun refreshGallery() {
        viewModelScope.launch {
            isLoading.value = true
            screenshots.value = container.phase1Repository.loadScreenshots()
            isLoading.value = false
        }
    }

    fun captureNow(delaySeconds: Int = 0) {
        val service = container.serviceRegistry.currentAccessibilityService()
        if (service == null) {
            _events.tryEmit("Turn on Accessibility service in Permission Center first.")
            return
        }
        viewModelScope.launch {
            if (delaySeconds > 0) {
                for (sec in delaySeconds downTo 1) {
                    countdownSeconds.value = sec
                    delay(1_000L)
                }
                countdownSeconds.value = null
            }
            service.captureScreenshot(
                onSuccess = { name ->
                    _events.tryEmit("Saved $name to Pictures/MyGoodLock")
                    refreshGallery()
                },
                onError = { err -> _events.tryEmit(err) },
            )
        }
    }

    fun openPreview(item: SavedScreenshot) {
        selectedPreview.value = item
    }

    fun dismissPreview() {
        selectedPreview.value = null
    }

    fun buildShareIntent(uri: Uri, displayName: String? = null): Intent =
        container.screenshotHelper.buildShareIntent(uri, displayName)

    fun buildDeleteIntentSender(uri: Uri): IntentSender? =
        container.screenshotHelper.buildDeleteIntentSender(uri)

    fun deleteDirectlyFallback(uri: Uri) {
        viewModelScope.launch {
            val ok = container.screenshotHelper.deleteDirectIfOwned(uri)
            if (ok) {
                selectedPreview.value = null
                _events.tryEmit("Screenshot deleted.")
                refreshGallery()
            } else {
                _events.tryEmit("Could not delete screenshot on this device.")
            }
        }
    }

    fun onDeleteConfirmed() {
        selectedPreview.value = null
        _events.tryEmit("Screenshot deleted.")
        refreshGallery()
    }

    fun startCrop(item: SavedScreenshot) {
        selectedPreview.value = null
        viewModelScope.launch {
            val bitmap = container.screenshotHelper.loadBitmap(item.uri)
            if (bitmap == null) {
                _events.tryEmit("Could not load screenshot for cropping.")
                return@launch
            }
            cropBitmap.value?.let { old -> if (!old.isRecycled) old.recycle() }
            cropBitmap.value = bitmap
            cropTarget.value = item
        }
    }

    fun startCropByUri(uri: Uri) {
        val displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "screenshot.png"
        val stub = SavedScreenshot(
            id = System.currentTimeMillis(),
            uri = uri,
            displayName = displayName,
            dateAddedSeconds = System.currentTimeMillis() / 1000L,
            sizeBytes = 0L,
            width = 0,
            height = 0,
        )
        startCrop(stub)
    }

    fun cancelCrop() {
        val old = cropBitmap.value
        cropTarget.value = null
        cropBitmap.value = null
        if (old != null && !old.isRecycled) old.recycle()
    }

    fun saveCroppedRegion(
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float,
    ) {
        val source = cropBitmap.value ?: return
        val x = (leftFrac * source.width).toInt().coerceIn(0, source.width - 1)
        val y = (topFrac * source.height).toInt().coerceIn(0, source.height - 1)
        val w = ((rightFrac - leftFrac) * source.width).toInt().coerceIn(1, source.width - x)
        val h = ((bottomFrac - topFrac) * source.height).toInt().coerceIn(1, source.height - y)

        isSavingCrop.value = true
        viewModelScope.launch {
            val cropped = runCatching { Bitmap.createBitmap(source, x, y, w, h) }.getOrNull()
            if (cropped == null) {
                isSavingCrop.value = false
                _events.tryEmit("Could not crop image.")
                return@launch
            }
            val saved = container.screenshotHelper.saveBitmap(cropped, prefix = "MGL_CROP")
            if (cropped != source && !cropped.isRecycled) cropped.recycle()
            isSavingCrop.value = false
            cropTarget.value = null
            cropBitmap.value = null
            if (!source.isRecycled) source.recycle()
            if (saved != null) {
                _events.tryEmit("Cropped copy saved to Pictures/MyGoodLock.")
                refreshGallery()
            } else {
                _events.tryEmit("Failed to save cropped copy.")
            }
        }
    }

    override fun onCleared() {
        cropBitmap.value?.let { bmp -> if (!bmp.isRecycled) bmp.recycle() }
        cropBitmap.value = null
        super.onCleared()
    }

    suspend fun loadThumbnail(uri: Uri): Bitmap? {
        return container.screenshotHelper.loadBitmap(uri, maxDimension = 420)
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScreenshotViewModel(container) as T
        }
    }
}
