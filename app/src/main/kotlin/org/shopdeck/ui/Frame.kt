/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The gap around and between section cards, the same on every screen. */
val ScreenPadding = 12.dp

/** The shared hairline: card borders and the edges of the top and bottom bars. */
val Hairline = 1.dp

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
    /** Extra buttons in the top bar. */
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, model, onBack, actions)
        HorizontalDivider(thickness = Hairline)
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
        if (bottomBar != null) {
            HorizontalDivider(thickness = Hairline)
            bottomBar()
        }
    }
}

/** Where a list or grid sits: on the page itself, with no box around it. */
@Composable
fun ShopDeckListArea(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.widthIn(max = 840.dp).fillMaxWidth(), content = content)
}

/** A slightly raised, thinly bordered container for a group of controls. */
@Composable
fun ShopDeckSectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.widthIn(max = 840.dp).fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(Hairline, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
    ) {
        Column(content = content)
    }
}

/** The heading inside a section card, with a hairline under it. */
@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    HorizontalDivider(thickness = Hairline)
}
