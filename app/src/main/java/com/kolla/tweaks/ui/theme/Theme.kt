package com.kolla.tweaks.ui.theme

import android.app.Activity
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Theme options: Системная / Светлая / Тёмная. Persisted by the UI layer as `ui_theme_mode`. */
enum class ThemeMode(val storageValue: String, val label: String) {
    SYSTEM("system", "Системная"),
    LIGHT("light", "Светлая"),
    DARK("dark", "Тёмная");

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

val LocalKollaColors = staticCompositionLocalOf { LightKollaColorScheme }

/** CompositionLocal mirror of [LocalMotionEnabled] exposed through [KollaTheme.motionEnabled]. */
private val LocalKollaMotion = compositionLocalOf { true }

/**
 * Kolla Tweaks theme.
 *
 * Usage:
 * ```
 * KollaTheme(themeMode = ThemeMode.SYSTEM) { KollaRoot(vm) }
 * // inside composables:
 * val colors = KollaTheme.colors
 * val material = MaterialTheme.colorScheme
 * ```
 */
object KollaTheme {
    /** Full palette: Material scheme + extended semantics + code palette + family tints. */
    val colors: KollaColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalKollaColors.current

    /** Shorthand for `KollaTheme.colors.material`. */
    val material: androidx.compose.material3.ColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalKollaColors.current.material

    /** `false` when the OS animator duration scale is 0 (reduced motion). */
    val motionEnabled: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalKollaMotion.current

    @Composable
    operator fun invoke(
        themeMode: ThemeMode = ThemeMode.SYSTEM,
        content: @Composable () -> Unit,
    ) {
        val dark = when (themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        val kollaColors = if (dark) DarkKollaColorScheme else LightKollaColorScheme
        val motionEnabled = rememberSystemMotionEnabled()

        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }

        CompositionLocalProvider(
            LocalKollaColors provides kollaColors,
            LocalKollaMotion provides motionEnabled,
            LocalMotionEnabled provides motionEnabled,
            LocalContentColor provides kollaColors.material.onBackground,
            LocalTextStyle provides KollaTypography.bodyMedium,
        ) {
            MaterialTheme(
                colorScheme = kollaColors.material,
                typography = KollaTypography,
                shapes = KollaShapes.material,
                content = content,
            )
        }
    }
}

/**
 * Reads `Settings.Global.ANIMATOR_DURATION_SCALE` once at start and again on every resume; returns
 * `false` when animations are disabled in developer options / accessibility settings.
 */
@Composable
fun rememberSystemMotionEnabled(): Boolean {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(readMotionScale(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled = readMotionScale(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return enabled
}

private fun readMotionScale(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
}.getOrDefault(true)
