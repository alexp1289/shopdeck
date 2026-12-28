/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The building blocks of the flat layout: square corners, no borders or cards, and full-width
// rows separated by one-pixel rules.

/** One physical pixel. */
val hairline: Dp
    @Composable get() = with(LocalDensity.current) { 1f.toDp() }

/** The divider between rows and along the edges of the bars. */
@Composable
fun Rule() = HorizontalDivider(thickness = hairline)

/** The tinted full-width bar that starts a section, with an optional action at its right. */
@Composable
fun SectionHeader(title: String, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .heightIn(min = 48.dp)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        action()
    }
}

/** A text-only action, for section headers and editing rows. */
@Composable
fun TextAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .widthIn(min = 56.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** An icon button whose touch highlight is square. */
@Composable
fun FlatIconButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier.size(56.dp),
    iconSize: Dp = 24.dp,
    onClick: () -> Unit,
) {
    Box(modifier.clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, Modifier.size(iconSize))
    }
}

/** The picture of a switch. The row around it takes the touches. */
@Composable
fun SquareSwitch(checked: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(width = 56.dp, height = 32.dp)
            .background(if (checked) colors.primary else colors.surfaceVariant)
            .padding(4.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(24.dp).background(if (checked) colors.onPrimary else colors.outline))
    }
}

@Composable
fun SquareCheckbox(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier.size(56.dp)) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(24.dp).then(
                if (checked) Modifier.background(colors.primary) else Modifier.border(2.dp, colors.onSurfaceVariant),
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = colors.onPrimary)
        }
    }
}

/** A row of joined segments, one of which is selected. */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(hairline)) {
        options.forEach { option ->
            val on = option == selected
            Box(
                Modifier.weight(1f)
                    .background(if (on) colors.primary else colors.surfaceContainerHighest)
                    .selectable(on, role = Role.RadioButton) { onSelect(option) }
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) colors.onPrimary else colors.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** A scrub bar with a square track and thumb. [value] runs from 0 to 1. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SquareSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val fill = if (enabled) colors.primary else colors.outline
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        thumb = { Box(Modifier.size(width = 16.dp, height = 32.dp).background(fill)) },
        track = { state ->
            Box(Modifier.fillMaxWidth().height(6.dp).background(colors.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(state.value.coerceIn(0f, 1f)).fillMaxHeight().background(fill))
            }
        },
    )
}
