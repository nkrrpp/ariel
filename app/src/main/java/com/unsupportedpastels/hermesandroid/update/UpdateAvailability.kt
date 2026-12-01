package com.unsupportedpastels.hermesandroid.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The build the dist repo offers, as found by the launch check.
 *
 * [ForkUpdater] used to be consulted only when the user opened Settings → Connection and pressed
 * "check for update", so a phone could sit on an old build for weeks without a hint. The launch
 * check publishes here and the UI shows a badge instead of interrupting anyone.
 */
object UpdateAvailability {
    private val mutableUpdate = MutableStateFlow<ForkUpdate?>(null)

    /** Null until a check finds a newer build; cleared when one is installed. */
    val update: StateFlow<ForkUpdate?> = mutableUpdate.asStateFlow()

    fun publish(update: ForkUpdate?) {
        mutableUpdate.value = update
    }
}
