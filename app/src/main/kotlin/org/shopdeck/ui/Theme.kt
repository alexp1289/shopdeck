/*
 * Copyright 2026 The ShopDeck Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.shopdeck.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String) { SYSTEM("Follow device"), LIGHT("Light"), DARK("Dark") }

/** Teal on cool slate-tinted white, for daylight and glare. */
private val LightTealScheme = lightColorScheme(
    primary = Color(0xFF006A6A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9CF1F0),
    onPrimaryContainer = Color(0xFF002020),
    inversePrimary = Color(0xFF4FD8D8),
    secondary = Color(0xFF006874),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFA2EEFF),
    onSecondaryContainer = Color(0xFF001F25),
    tertiary = Color(0xFF45607A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCDE5FF),
    onTertiaryContainer = Color(0xFF001D32),
    background = Color(0xFFF5FAFA),
    onBackground = Color(0xFF0B1213),
    surface = Color(0xFFF5FAFA),
    onSurface = Color(0xFF0B1213),
    surfaceVariant = Color(0xFFDAE4E5),
    onSurfaceVariant = Color(0xFF263033),
    surfaceTint = Color(0xFF006A6A),
    inverseSurface = Color(0xFF2B3133),
    inverseOnSurface = Color(0xFFECF2F2),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF566164),
    outlineVariant = Color(0xFFBEC8CA),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF5FAFA),
    surfaceDim = Color(0xFFD5DBDC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF4F5),
    surfaceContainer = Color(0xFFE9EFEF),
    surfaceContainerHigh = Color(0xFFE3E9EA),
    surfaceContainerHighest = Color(0xFFDEE3E4),
)

/** Teal on deep slate, for a dim garage. */
private val DarkTealScheme = darkColorScheme(
    primary = Color(0xFF4FD8D8),
    onPrimary = Color(0xFF003737),
    primaryContainer = Color(0xFF004F4F),
    onPrimaryContainer = Color(0xFF9CF1F0),
    inversePrimary = Color(0xFF006A6A),
    secondary = Color(0xFF4FD8EB),
    onSecondary = Color(0xFF00363D),
    secondaryContainer = Color(0xFF004F58),
    onSecondaryContainer = Color(0xFFA2EEFF),
    tertiary = Color(0xFFADC9E8),
    onTertiary = Color(0xFF15324A),
    tertiaryContainer = Color(0xFF2D4961),
    onTertiaryContainer = Color(0xFFCDE5FF),
    background = Color(0xFF0E1415),
    onBackground = Color(0xFFEEF5F5),
    surface = Color(0xFF0E1415),
    onSurface = Color(0xFFEEF5F5),
    surfaceVariant = Color(0xFF3F484A),
    onSurfaceVariant = Color(0xFFD3DEE0),
    surfaceTint = Color(0xFF4FD8D8),
    inverseSurface = Color(0xFFDEE3E4),
    inverseOnSurface = Color(0xFF1A2122),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF99A6A9),
    outlineVariant = Color(0xFF3F484A),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF343A3B),
    surfaceDim = Color(0xFF0E1415),
    surfaceContainerLowest = Color(0xFF090F10),
    surfaceContainerLow = Color(0xFF161D1E),
    surfaceContainer = Color(0xFF1A2122),
    surfaceContainerHigh = Color(0xFF252B2C),
    surfaceContainerHighest = Color(0xFF303637),
)

private val ShopDeckShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp), // buttons
    large = RoundedCornerShape(16.dp), // pinned folder cards
)

private val ShopDeckType = Typography(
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
        if (dark) DarkTealScheme else LightTealScheme
    }
    MaterialTheme(
        colorScheme = colors,
        typography = ShopDeckType,
        shapes = ShopDeckShapes,
        content = content,
    )
}
