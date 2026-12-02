package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner

// 화면 전환 중(Activity 가 RESUMED 가 아닐 때) 들어온 재클릭을 버린다.
@Composable
public actual fun resumedClick(block: () -> Unit): () -> Unit {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) block()
    }
}
