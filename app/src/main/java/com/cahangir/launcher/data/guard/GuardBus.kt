package com.cahangir.launcher.data.guard

import com.cahangir.launcher.core.guard.GuardRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The block the launcher shows now: an app that may not open (locked Focus, or its daily limit is reached). */
object GuardBus {
    data class Block(
        val pkg: String,
        val verdict: GuardRules.Verdict,
        /** Opened outside the launcher (the guard sent the phone home): after an emergency exit it opens again. */
        val fromOutside: Boolean,
        val at: Long = System.currentTimeMillis(),
    )

    private val _block = MutableStateFlow<Block?>(null)
    val block: StateFlow<Block?> = _block.asStateFlow()

    fun show(b: Block) { _block.value = b }
    fun clear() { _block.value = null }
}
