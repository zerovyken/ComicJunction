package com.comicjunction.app.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

enum class VolumeKeyCommand {
    SCROLL_UP,
    SCROLL_DOWN,
    NEXT_CHAPTER,
    PREV_CHAPTER
}

/**
 * Lightweight in-process event bus connecting Activity hardware key events
 * (Volume Up/Down single & double press) to the active Reader / Offline Reader.
 */
object ReaderEventBus {
    private val _volumeCommands = MutableSharedFlow<VolumeKeyCommand>(extraBufferCapacity = 16)
    val volumeCommands: SharedFlow<VolumeKeyCommand> = _volumeCommands.asSharedFlow()

    private val _isAutoScrollActive = MutableStateFlow(false)
    val isAutoScrollActive: StateFlow<Boolean> = _isAutoScrollActive.asStateFlow()

    private val _readTimerRemainingSec = MutableStateFlow<Int?>(null)
    val readTimerRemainingSec: StateFlow<Int?> = _readTimerRemainingSec.asStateFlow()

    fun emitVolumeCommand(command: VolumeKeyCommand) {
        _volumeCommands.tryEmit(command)
    }

    fun setAutoScrollActive(active: Boolean) {
        _isAutoScrollActive.value = active
    }

    fun toggleAutoScroll() {
        _isAutoScrollActive.value = !_isAutoScrollActive.value
    }

    fun setReadTimerRemainingSec(sec: Int?) {
        _readTimerRemainingSec.value = sec
    }
}
