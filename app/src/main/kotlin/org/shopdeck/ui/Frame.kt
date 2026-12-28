/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Every screen except the full-screen scanner and media viewers, and onboarding: the top bar, the content and an
 * optional bottom bar, divided by hairlines.
 */
@Composable
fun ShopDeckScreenFrame(
    title: String,
    model: AppViewModel,
    onBack: () -> Unit = { model.back() },
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, model, onBack)
        Rule()
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
        if (bottomBar != null) {
            Rule()
            bottomBar()
        }
    }
}
