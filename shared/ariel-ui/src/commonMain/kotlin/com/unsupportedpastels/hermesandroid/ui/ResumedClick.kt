package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.runtime.Composable

// 안드로이드는 화면 전환 중 재클릭을 막고(lifecycle-runtime-compose dropUnlessResumed),
// 데스크톱에는 그 개념이 없어 그대로 실행한다.
@Composable
public expect fun resumedClick(block: () -> Unit): () -> Unit
