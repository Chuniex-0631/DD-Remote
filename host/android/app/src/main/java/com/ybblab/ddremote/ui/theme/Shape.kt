// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Corner radius scale aligned with design/ui.css. Pills use CircleShape. */
internal object AppShapes {
    /** A card's corner, for cards built from list rows that round only their ends. */
    val CardRadius = 14.dp
    /** Thumbnails, badges and other small surfaces. */
    val Small = RoundedCornerShape(7.dp)
    /** Icon tiles, text fields, chips and controls nested inside cards. */
    val Control = RoundedCornerShape(9.dp)
    /** Cards, panels, dialogs and grouped lists. */
    val Card = RoundedCornerShape(CardRadius)
    /** Full-width primary actions and prominent buttons. */
    val Large = RoundedCornerShape(12.dp)
}

/** Material defaults follow the same scale so unstyled menus, fields and sheets match. */
internal val MaterialShapes = Shapes(
    extraSmall = AppShapes.Control,
    small = AppShapes.Control,
    medium = AppShapes.Card,
    large = AppShapes.Large,
    extraLarge = RoundedCornerShape(20.dp)
)
