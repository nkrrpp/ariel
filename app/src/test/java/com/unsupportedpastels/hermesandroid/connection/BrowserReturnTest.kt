package com.unsupportedpastels.hermesandroid.connection

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserReturnTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun browserLaunchSuspendsUntilWindowLosesAndRegainsFocus() = runTest(dispatcher) {
        val windowFocused = MutableStateFlow(true)
        var launched = false

        val result = async {
            launchBrowserAndAwaitReturn(windowFocused) { launched = true }
        }
        runCurrent()
        assertTrue(launched)
        assertFalse(result.isCompleted)

        windowFocused.value = false
        runCurrent()
        assertFalse(result.isCompleted)

        windowFocused.value = true
        runCurrent()

        assertTrue(result.isCompleted)
    }

    @Test
    fun browserReturnCompletesWhenTheFocusSignalNeverArrives() = runTest(dispatcher) {
        // A recreated activity, or an OEM that ships no window-focus event, used to strand the
        // sign-in coroutine for the whole budget: the exchange never ran and the app fell back to
        // "Sign in required" with a token the server had already handed out.
        val windowFocused = MutableStateFlow(true)
        var launched = false

        val result = async {
            launchBrowserAndAwaitReturn(
                windowFocused = windowFocused,
                leaveTimeoutMs = 10L,
                returnTimeoutMs = 10L,
            ) { launched = true }
        }
        advanceUntilIdle()

        assertTrue(launched)
        assertTrue(result.isCompleted)
    }
}
