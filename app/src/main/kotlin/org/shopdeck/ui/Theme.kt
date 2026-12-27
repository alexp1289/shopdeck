/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String) { SYSTEM("Follow device"), LIGHT("Light"), DARK("Dark") }

/** High-contrast tokens for a dim garage: white on black with safety amber. */
private val GarageDark = darkColorScheme(
    primary = Color(0xFFFFC400),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF5C4300),
    onPrimaryContainer = Color(0xFFFFE29A),
    secondary = Color(0xFFFFD866),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF4A3B00),
    onSecondaryContainer = Color(0xFFFFEDB3),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF262626),
    onSurfaceVariant = Color(0xFFE6E6E6),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF121212),
    surfaceContainer = Color(0xFF1A1A1A),
    surfaceContainerHigh = Color(0xFF222222),
    surfaceContainerHighest = Color(0xFF2C2C2C),
    outline = Color(0xFFB0B0B0),
    outlineVariant = Color(0xFF6E6E6E),
    error = Color(0xFFFF8A80),
    onError = Color.Black,
)

/** High-contrast tokens for daylight and glare: black on white with dark amber. */
private val GarageLight = lightColorScheme(
    primary = Color(0xFF6B4500),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDF91),
    onPrimaryContainer = Color(0xFF221500),
    secondary = Color(0xFF5C4400),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE7A8),
    onSecondaryContainer = Color(0xFF1F1600),
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFF1F1F1F),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF1F1F1),
    surfaceContainerHigh = Color(0xFFEAEAEA),
    surfaceContainerHighest = Color(0xFFE3E3E3),
    outline = Color(0xFF4F4F4F),
    outlineVariant = Color(0xFF8A8A8A),
    error = Color(0xFF9B0000),
    onError = Color.White,
)

private val GarageType = Typography(
    bodyLarge = TextStyle(fontSize = 19.sp),
    bodyMedium = TextStyle(fontSize = 16.sp),
    labelLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
)

@Composable
fun ShopDeckTheme(mode: ThemeMode, dynamicColor: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) GarageDark else GarageLight
    }
    MaterialTheme(colorScheme = colors, typography = GarageType, content = content)
}
