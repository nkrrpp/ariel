package com.unsupportedpastels.hermesandroid.connection

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal object HermesWindowFocus {
    val state = MutableStateFlow(false)
}

/**
 * How long the sign-in may wait for the window to leave and re-enter the foreground.
 *
 * The focus stream is a convenience signal, never the transport: an activity that is recreated
 * while the browser owns the screen, or an OEM that never reports the loss, used to strand this
 * coroutine for the whole five-minute sign-in budget — the browser completed the login, the token
 * was exchanged, and the app still sat on "Sign in required".
 */
private const val BROWSER_LEAVE_TIMEOUT_MS = 120_000L
private const val BROWSER_RETURN_TIMEOUT_MS = 240_000L

internal suspend fun launchBrowserAndAwaitReturn(
    windowFocused: StateFlow<Boolean>,
    leaveTimeoutMs: Long = BROWSER_LEAVE_TIMEOUT_MS,
    returnTimeoutMs: Long = BROWSER_RETURN_TIMEOUT_MS,
    launchBrowser: () -> Unit,
) {
    withContext(Dispatchers.Main.immediate) { launchBrowser() }
    withTimeoutOrNull(leaveTimeoutMs) { windowFocused.first { focused -> !focused } }
    withTimeoutOrNull(returnTimeoutMs) { windowFocused.first { focused -> focused } }
}
