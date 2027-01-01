package com.kolla.tweaks

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val vm: TweaksViewModel = viewModel { TweaksViewModel() }
            val state by vm.state.collectAsStateWithLifecycle()
            KollaTheme {
                TweaksScreen(
                    state = state,
                    onRefresh = vm::refresh,
                    onEnableFullAod = vm::enableFullAod,
                    onDisableFullAod = vm::disableFullAod,
                )
            }
        }
    }
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF006B54),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9BF6D7),
    onPrimaryContainer = Color(0xFF002118),
    secondary = Color(0xFF4B635A),
    secondaryContainer = Color(0xFFCDE9DC),
    onSecondaryContainer = Color(0xFF082019),
    background = Color(0xFFF5FBF7),
    surface = Color(0xFFF5FBF7),
    surfaceContainerLow = Color(0xFFEFF6F1),
    surfaceContainerHigh = Color(0xFFE4EBE6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FDBBB),
    onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF00513D),
    onPrimaryContainer = Color(0xFF9BF6D7),
    secondary = Color(0xFFB1CCC0),
    secondaryContainer = Color(0xFF344B43),
    onSecondaryContainer = Color(0xFFCDE9DC),
    background = Color(0xFF101512),
    surface = Color(0xFF101512),
    surfaceContainerLow = Color(0xFF181D1A),
    surfaceContainerHigh = Color(0xFF222824),
)

@Composable
fun KollaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
