package com.pharmaroute.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object PRShapes {
    val Card = RoundedCornerShape(20.dp)
    val Button = RoundedCornerShape(14.dp)
    val Sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val Pill = RoundedCornerShape(percent = 50)
}

object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Horizontal screen gutter. */
    val screen = 16.dp

    /** Gap between stacked cards. */
    val cardGap = 12.dp
}

val PRMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = PRShapes.Button,
    medium = PRShapes.Button,
    large = PRShapes.Card,
    extraLarge = RoundedCornerShape(28.dp),
)
