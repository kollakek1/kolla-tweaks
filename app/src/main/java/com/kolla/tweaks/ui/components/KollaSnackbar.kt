package com.kolla.tweaks.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.ui.theme.KollaTheme

/**
 * Snackbar visual: 18 dp radius, inverseSurface / inverseOnSurface, inversePrimary action.
 * Position is controlled by the caller (above the dock: bottom 92 dp + navigation bar inset).
 */
@Composable
fun KollaSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val m = KollaTheme.colors.material
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(18.dp),
            containerColor = m.inverseSurface,
            contentColor = m.inverseOnSurface,
            actionColor = m.inversePrimary,
            dismissActionContentColor = m.inverseOnSurface,
        )
    }
}
