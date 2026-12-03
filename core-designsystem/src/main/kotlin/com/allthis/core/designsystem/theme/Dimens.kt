package com.allthis.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object Spacing {
    val xxs = 2.dp; val xs = 4.dp; val sm = 8.dp; val md = 12.dp; val lg = 16.dp; val xl = 20.dp; val xxl = 24.dp; val xxxl = 32.dp
    val screen = 16.dp
}

object Radii {
    val sm = 10.dp; val md = 14.dp; val lg = 20.dp; val xl = 24.dp; val pill = 999.dp
}

object Elevation {
    val card = 10.dp
    val tile = 6.dp
    val fab = 14.dp
}

val AllThisShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(Radii.sm),
    medium = RoundedCornerShape(Radii.md),
    large = RoundedCornerShape(Radii.lg),
    extraLarge = RoundedCornerShape(Radii.xl),
)
