package com.shreecast.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.TranscodeState
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.domain.model.CastSession
import com.shreecast.app.domain.model.PlaybackState
import com.shreecast.app.domain.usecase.StopCastingUseCase
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class CastingViewModel(
    private val castManager: CastManager,
    private val stopCastingUseCase: StopCastingUseCase
) : ViewModel() {

    val activeSession: StateFlow<CastSession?> = castManager.activeSession
    val playbackState: StateFlow<PlaybackState> = castManager.playbackState
    val castError: StateFlow<CastError?> = castManager.castError
    val transcodeState: StateFlow<TranscodeState> = castManager.transcodeState

    fun togglePlayPause() {
        viewModelScope.launch {
            castManager.togglePlayPause()
        }
    }

    fun seekTo(positionMs: Long) {
        viewModelScope.launch {
            castManager.seekTo(positionMs)
        }
    }

    fun setVolume(volumePercent: Int) {
        viewModelScope.launch {
            castManager.setVolume(volumePercent)
        }
    }

    fun toggleMute() {
        viewModelScope.launch {
            castManager.toggleMute()
        }
    }

    fun nextMedia() {
        val current = activeSession.value ?: return
        if (current.mediaItems.isEmpty()) return
        val next = if (current.isSlideshowActive) {
            (current.currentIndex + 1) % current.mediaItems.size
        } else {
            (current.currentIndex + 1).coerceAtMost(current.mediaItems.lastIndex)
        }
        if (next != current.currentIndex) {
            viewModelScope.launch {
                castManager.selectPlaylistIndex(next)
            }
        }
    }

    fun previousMedia() {
        val current = activeSession.value ?: return
        if (current.mediaItems.isEmpty()) return
        val prev = if (current.isSlideshowActive) {
            (current.currentIndex - 1 + current.mediaItems.size) % current.mediaItems.size
        } else {
            (current.currentIndex - 1).coerceAtLeast(0)
        }
        if (prev != current.currentIndex) {
            viewModelScope.launch {
                castManager.selectPlaylistIndex(prev)
            }
        }
    }

    fun stopCasting(onStopped: () -> Unit) {
        viewModelScope.launch {
            stopCastingUseCase()
            onStopped()
        }
    }

    fun clearError() {
        castManager.clearError()
    }

    class Factory(
        private val castManager: CastManager,
        private val stopCastingUseCase: StopCastingUseCase
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CastingViewModel(castManager, stopCastingUseCase) as T
        }
    }
}
