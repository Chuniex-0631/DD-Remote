// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui.theme

import android.app.Activity
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// Light scheme: airy off-white canvas, pure white soft-elevation cards, crisp charcoal primary actions.
private val LightColorScheme = lightColorScheme(
    primary = LightInk,
    onPrimary = Neutral0,
    primaryContainer = Neutral200,
    onPrimaryContainer = Neutral900,
    secondary = Neutral600,
    onSecondary = Neutral0,
    secondaryContainer = Neutral100,
    onSecondaryContainer = Neutral700,
    tertiary = Neutral400,
    onTertiary = Neutral0,
    tertiaryContainer = Neutral200,
    onTertiaryContainer = Neutral900,
    background = LightCanvas,
    surface = LightCard,
    surfaceVariant = LightContainerHigh,
    surfaceDim = LightContainerHigh,
    surfaceBright = LightFloating,
    surfaceContainerLowest = LightFloating,
    surfaceContainerLow = LightContainerLow,
    surfaceContainer = LightContainer,
    surfaceContainerHigh = LightContainerHigh,
    surfaceContainerHighest = LightContainerHighest,
    surfaceTint = Color.Transparent,
    onBackground = LightInk,
    onSurface = LightInk,
    onSurfaceVariant = LightInkSecondary,
    outline = LightContainerHighest,
    outlineVariant = LightSeparator,
    error = StatusError,
    onError = Neutral0,
)

/** DD-Remote has one light appearance on every platform; the system's dark mode does not change it. */
@Composable
fun RemoteTheme(content: @Composable () -> Unit) {
    val colorScheme = LightColorScheme

    val view = LocalView.current
    val window = (view.context as? Activity)?.window
    if (window != null && !view.isInEditMode) {
        SideEffect {
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = true
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = true
        }
    }

    val selectionColors = TextSelectionColors(
        handleColor = colorScheme.onSurface,
        backgroundColor = colorScheme.onSurface.copy(alpha = 0.18f)
    )

    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = remember { appTypography() },
            shapes = MaterialShapes,
            content = content
        )
    }
}
