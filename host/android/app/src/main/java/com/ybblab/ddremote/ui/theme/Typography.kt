// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp

/**
 * Refined, airy type scale aligned with design/ui.css so pages breathe and never feel oversized:
 * - page, 18.5: top bar / main screen title (headlineLarge);
 * - large, 16: card hero title, dialog and prominent section titles;
 * - title / body, 13.5: list rows and body copy;
 * - small, 12: subtitles, notes, trailing values;
 * - caption, 11: times, badges, group headings, status pills.
 */
fun appTypography(): Typography {
    val medium = FontWeight(500)
    val semibold = FontWeight(600)
    val page = TextStyle(fontWeight = semibold, fontSize = 18.5.sp, lineHeight = 24.sp, letterSpacing = (-0.25).sp, lineBreak = LineBreak.Heading)
    val large = TextStyle(fontWeight = semibold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.15).sp, lineBreak = LineBreak.Heading)
    val title = TextStyle(fontWeight = semibold, fontSize = 13.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp)
    val body = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp)
    val small = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp,
        fontFeatureSettings = "tnum")
    val smallStrong = small.copy(fontWeight = medium)
    val caption = TextStyle(fontWeight = medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.sp, fontFeatureSettings = "tnum")
    return Typography(
        displayLarge = large, displayMedium = large, displaySmall = large,
        headlineLarge = page, headlineMedium = large, headlineSmall = large,
        titleLarge = large, titleMedium = title, titleSmall = title,
        bodyLarge = body, bodyMedium = body, bodySmall = small,
        labelLarge = smallStrong, labelMedium = caption, labelSmall = caption
    )
}

/**
 * Neutral text inks, soft tinted fills, and the live-status green shared across every screen.
 */
object Ink {
    val primary: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface
    val secondary: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val tertiary: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    val fill: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.048f)
    /** The sunken track of a segmented control, slightly deeper than [fill] so its raised thumb stands out. */
    val track: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.065f)
    val cardBorder: Color @Composable @ReadOnlyComposable get() = LightCardBorder
    val live: Color @Composable @ReadOnlyComposable get() = StatusSuccess
    val liveSoft: Color @Composable @ReadOnlyComposable get() = live.copy(alpha = 0.11f)
}
