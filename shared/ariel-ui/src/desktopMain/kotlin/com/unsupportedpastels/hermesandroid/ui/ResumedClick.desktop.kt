package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.runtime.Composable

@Composable
public actual fun resumedClick(block: () -> Unit): () -> Unit = block
