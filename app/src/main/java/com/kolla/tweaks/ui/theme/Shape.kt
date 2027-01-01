package com.kolla.tweaks.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Shape tokens (design.md §3.4). */
object KollaShapes {
    val extraSmall = RoundedCornerShape(8.dp)
    val small = RoundedCornerShape(12.dp)
    val medium = RoundedCornerShape(16.dp)
    val large = RoundedCornerShape(20.dp)
    val xl = RoundedCornerShape(24.dp)
    val xxl = RoundedCornerShape(28.dp)
    val sheet = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    val dialog = RoundedCornerShape(30.dp)
    val dock = RoundedCornerShape(25.dp)
    val pill = RoundedCornerShape(50)
    val iconTileSmall = RoundedCornerShape(12.dp)
    val iconTile = RoundedCornerShape(14.dp)
    val iconTileLarge = RoundedCornerShape(20.dp)

    /** Material [Shapes] mirror used by Material3 components. */
    val material: Shapes = Shapes(
        extraSmall = extraSmall,
        small = small,
        medium = medium,
        large = large,
        extraLarge = xxl,
    )
}
