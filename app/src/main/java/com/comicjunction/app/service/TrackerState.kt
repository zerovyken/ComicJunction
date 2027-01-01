package com.comicjunction.app.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object TrackerState {
    private val _activeManhwaId = MutableStateFlow<Long?>(null)
    val activeManhwaId: StateFlow<Long?> = _activeManhwaId.asStateFlow()

    private val _activeIsPrivate = MutableStateFlow(false)
    val activeIsPrivate: StateFlow<Boolean> = _activeIsPrivate.asStateFlow()

    fun setActive(manhwaId: Long?, isPrivate: Boolean = false) {
        _activeManhwaId.value = manhwaId
        _activeIsPrivate.value = if (manhwaId == null) false else isPrivate
    }
}
