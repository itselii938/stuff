package com.yilai.stuff.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process wide count of "something is covering the shell right now".
 *
 * The per app lock draws its shield and its biometric host in this process, so the shell can
 * read one value here instead of trying to guess from activity classes what is on screen. While
 * the count is above zero the shell composes none of its chrome: no SuperHub handle, no SuperHub
 * panel, no shade, no island, no banner.
 *
 * It counts rather than flags, because a locked window can outlive the first thing that covered
 * it and the first one letting go must not bring the chrome back. Every [show] call needs exactly
 * one [hide], so callers remember whether they showed it and release in onDestroy.
 */
object StuffChromeSuppression {

    private val state = MutableStateFlow(false)
    private var holders = 0
    private val lock = Any()

    /** True while any holder has asked for the chrome to stay off. */
    val suppressed: StateFlow<Boolean> = state.asStateFlow()

    fun show() {
        synchronized(lock) {
            holders += 1
            state.value = true
        }
    }

    fun hide() {
        synchronized(lock) {
            if (holders > 0) holders -= 1
            state.value = holders > 0
        }
    }

    /** Test hook. Only the unit tests call this. */
    internal fun resetForTest() {
        synchronized(lock) {
            holders = 0
            state.value = false
        }
    }
}