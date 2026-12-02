package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.dropUnlessResumed

@Composable
public actual fun resumedClick(block: () -> Unit): () -> Unit = dropUnlessResumed(block)
