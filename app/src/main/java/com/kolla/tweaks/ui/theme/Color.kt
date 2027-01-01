package com.kolla.tweaks.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.kolla.tweaks.feature.KollaCatalog

/**
 * Design direction «Тихий пульт» — colour system.
 *
 * Core Material roles come from `unified/design/tokens.json`. Everything the Material scheme cannot
 * express (semantic washes, hairlines, glows, code palette, category family tints) lives in
 * [KollaExtendedColors] / [FamilyTint] so the components never hardcode a hex value.
 */

// ---------------------------------------------------------------------------------------------
// Brand mark («Kolla mark»)
// ---------------------------------------------------------------------------------------------

object KollaBrand {
    val GradientStart = Color(0xFF9BF0D2)
    val GradientMid = Color(0xFF4DC2A6)
    val GradientEnd = Color(0xFF1E8A84)
    val Glyph = Color(0xFF06231C)
    val Dot = Color(0xFFFFB38A)
    val DotOutline = Color(0xFF10372D)
}

// ---------------------------------------------------------------------------------------------
// Code / log palette (always dark, both themes)
// ---------------------------------------------------------------------------------------------

@Immutable
data class CodePalette(
    val background: Color = Color(0xFF07110E),
    val foreground: Color = Color(0xFFD5E5DE),
    val muted: Color = Color(0xFF8CA79D),
    val command: Color = Color(0xFF7EE0C4),
    val success: Color = Color(0xFF8BE0A9),
    val warning: Color = Color(0xFFF6CC70),
    val error: Color = Color(0xFFFF9E96),
)

val KollaCodePalette: CodePalette = CodePalette()

// ---------------------------------------------------------------------------------------------
// Extended semantic colours
// ---------------------------------------------------------------------------------------------

@Immutable
data class KollaExtendedColors(
    // semantic full-container roles
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    // tonal washes for banners / inline callouts
    val warnWash: Color,
    val warnBorder: Color,
    val infoWash: Color,
    val infoBorder: Color,
    val errorWash: Color,
    val errorBorder: Color,
    val successWash: Color,
    val successBorder: Color,
    // hairlines and tracks derived from onSurface
    val line: Color,
    val lineStrong: Color,
    val track: Color,
    // chrome
    val iconButton: Color,
    val livePill: Color,
    val dockBg: Color,
    val dockBorder: Color,
    val dockHighlight: Color,
    val dockShadow: Color,
    // decorative glows and orbit rings
    val heroGlowPrimary: Color,
    val heroGlowTertiary: Color,
    val backdropGlowPrimary: Color,
    val backdropGlowTertiary: Color,
    val orbitStrong: Color,
    val orbitSoft: Color,
    /** Clean, readable disabled label colour (never below 4.5 : 1 on surfaceContainerHighest). */
    val disabledLabel: Color,
)

// ---------------------------------------------------------------------------------------------
// Category family tints (icon tiles only; never for status)
// ---------------------------------------------------------------------------------------------

@Immutable
data class FamilyTint(
    val container: Color,
    val accent: Color,
    val onContainer: Color,
)

private val FamilySystemUiLight = FamilyTint(Color(0xFFE1E2FF), Color(0xFF3D42B0), Color(0xFF2A2D7A))
private val FamilySystemUiDark = FamilyTint(Color(0xFF30347A), Color(0xFFC2C5FF), Color(0xFFC6C8FF))
private val FamilyIslandLight = FamilyTint(Color(0xFFC4ECF5), Color(0xFF075F76), Color(0xFF003640))
private val FamilyIslandDark = FamilyTint(Color(0xFF004E5D), Color(0xFF9ADFEC), Color(0xFFC4ECF5))
private val FamilyLockAodLight = FamilyTint(Color(0xFFFFE3B0), Color(0xFF7C5A00), Color(0xFF3D2C00))
private val FamilyLockAodDark = FamilyTint(Color(0xFF554000), Color(0xFFF3C34F), Color(0xFFFFE3B0))
private val FamilyLauncherGlassLight = FamilyTint(Color(0xFFEADDFF), Color(0xFF5E4398), Color(0xFF321E5C))
private val FamilyLauncherGlassDark = FamilyTint(Color(0xFF46317B), Color(0xFFD4BBFF), Color(0xFFEADDFF))
private val FamilyGamesLight = FamilyTint(Color(0xFFF6D8E1), Color(0xFF8C3B57), Color(0xFF4A1B2B))
private val FamilyGamesDark = FamilyTint(Color(0xFF5A2740), Color(0xFFF2B8CC), Color(0xFFF7D6E0))
private val FamilyRootToolsLight = FamilyTint(Color(0xFFFFDCC9), Color(0xFF9A4A25), Color(0xFF381100))
private val FamilyRootToolsDark = FamilyTint(Color(0xFF6B2F0C), Color(0xFFFFB68E), Color(0xFFFFDCC9))

// ---------------------------------------------------------------------------------------------
// Complete colour scheme
// ---------------------------------------------------------------------------------------------

@Immutable
data class KollaColorScheme(
    val material: ColorScheme,
    val extended: KollaExtendedColors,
    val code: CodePalette,
    /** Family tints keyed by category id + `root_tools`. */
    val families: Map<String, FamilyTint>,
    val isDark: Boolean,
) {
    fun family(categoryId: String): FamilyTint =
        families[categoryId] ?: families.getValue(KollaCatalog.CAT_SYSTEM_UI)
}

private fun families(dark: Boolean): Map<String, FamilyTint> = mapOf(
    KollaCatalog.CAT_SYSTEM_UI to if (dark) FamilySystemUiDark else FamilySystemUiLight,
    KollaCatalog.CAT_ISLAND to if (dark) FamilyIslandDark else FamilyIslandLight,
    KollaCatalog.CAT_LOCK_AOD to if (dark) FamilyLockAodDark else FamilyLockAodLight,
    KollaCatalog.CAT_LAUNCHER_GLASS to if (dark) FamilyLauncherGlassDark else FamilyLauncherGlassLight,
    KollaCatalog.CAT_GAMES to if (dark) FamilyGamesDark else FamilyGamesLight,
    CAT_ROOT_TOOLS to if (dark) FamilyRootToolsDark else FamilyRootToolsLight,
)

/** Fixed screen id for the pushed Root tools route (not a tweak category). */
const val CAT_ROOT_TOOLS: String = "root_tools"

// ---------------------------------------------------------------------------------------------
// Light
// ---------------------------------------------------------------------------------------------

private val LightMaterial: ColorScheme = lightColorScheme(
    primary = Color(0xFF0E6B55),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA9EFD7),
    onPrimaryContainer = Color(0xFF002118),
    inversePrimary = Color(0xFF74DDB9),
    secondary = Color(0xFF4D635B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFE8DC),
    onSecondaryContainer = Color(0xFF0A1F18),
    tertiary = Color(0xFF9A4A25),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDBC9),
    onTertiaryContainer = Color(0xFF381100),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF1EFE7),
    onBackground = Color(0xFF181C19),
    surface = Color(0xFFF1EFE7),
    onSurface = Color(0xFF181C19),
    surfaceVariant = Color(0xFFDDE4DD),
    onSurfaceVariant = Color(0xFF414942),
    surfaceTint = Color(0xFF0E6B55),
    inverseSurface = Color(0xFF2D322E),
    inverseOnSurface = Color(0xFFEEF1EC),
    outline = Color(0xFF6E766F),
    outlineVariant = Color(0xFFC3C9C1),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFBF9F4),
    surfaceDim = Color(0xFFE5E1D8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF9F4),
    surfaceContainer = Color(0xFFF6F3EC),
    surfaceContainerHigh = Color(0xFFEDEAE2),
    surfaceContainerHighest = Color(0xFFE5E1D8),
)

private val LightExtended = KollaExtendedColors(
    success = Color(0xFF1B6B46),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFB5F2CE),
    onSuccessContainer = Color(0xFF002110),
    warning = Color(0xFF7A5600),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFDFA0),
    onWarningContainer = Color(0xFF271900),
    info = Color(0xFF3C5CA6),
    onInfo = Color(0xFFFFFFFF),
    infoContainer = Color(0xFFDCE3FF),
    onInfoContainer = Color(0xFF001847),
    warnWash = Color(0xFFFFF1D8),
    warnBorder = Color(122, 86, 0, 46),
    infoWash = Color(0xFFEEF2FF),
    infoBorder = Color(60, 92, 166, 46),
    errorWash = Color(0xFFFDEDEB),
    errorBorder = Color(179, 38, 30, 46),
    successWash = Color(0xFFEAF8F0),
    successBorder = Color(27, 107, 70, 46),
    line = Color(24, 28, 25, 23),
    lineStrong = Color(24, 28, 25, 38),
    track = Color(24, 28, 25, 23),
    iconButton = Color(255, 255, 255, 158),
    livePill = Color(14, 107, 85, 20),
    dockBg = Color(253, 252, 248, 237),
    dockBorder = Color(24, 28, 25, 26),
    dockHighlight = Color(255, 255, 255, 178),
    dockShadow = Color(46, 56, 48, 64),
    heroGlowPrimary = Color(14, 107, 85, 31),
    heroGlowTertiary = Color(255, 176, 134, 61),
    backdropGlowPrimary = Color(14, 107, 85, 26),
    backdropGlowTertiary = Color(255, 166, 120, 41),
    orbitStrong = Color(14, 107, 85, 48),
    orbitSoft = Color(14, 107, 85, 23),
    disabledLabel = Color(24, 28, 25, 166),
)

val LightKollaColorScheme: KollaColorScheme = KollaColorScheme(
    material = LightMaterial,
    extended = LightExtended,
    code = KollaCodePalette,
    families = families(dark = false),
    isDark = false,
)

// ---------------------------------------------------------------------------------------------
// Dark
// ---------------------------------------------------------------------------------------------

private val DarkMaterial: ColorScheme = darkColorScheme(
    primary = Color(0xFF74DDB9),
    onPrimary = Color(0xFF003828),
    primaryContainer = Color(0xFF00513E),
    onPrimaryContainer = Color(0xFFA9EFD7),
    inversePrimary = Color(0xFF0E6B55),
    secondary = Color(0xFFB3CCC0),
    onSecondary = Color(0xFF1F352D),
    secondaryContainer = Color(0xFF354B42),
    onSecondaryContainer = Color(0xFFCFE8DC),
    tertiary = Color(0xFFFFB690),
    onTertiary = Color(0xFF562200),
    tertiaryContainer = Color(0xFF76340F),
    onTertiaryContainer = Color(0xFFFFDBC9),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0B100E),
    onBackground = Color(0xFFE4EAE4),
    surface = Color(0xFF0B100E),
    onSurface = Color(0xFFE4EAE4),
    surfaceVariant = Color(0xFF404942),
    onSurfaceVariant = Color(0xFFC0C9C0),
    surfaceTint = Color(0xFF74DDB9),
    inverseSurface = Color(0xFFE4EAE4),
    inverseOnSurface = Color(0xFF2D322E),
    outline = Color(0xFF8A938B),
    outlineVariant = Color(0xFF404942),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF29322C),
    surfaceDim = Color(0xFF0B100E),
    surfaceContainerLowest = Color(0xFF070B09),
    surfaceContainerLow = Color(0xFF131916),
    surfaceContainer = Color(0xFF171E1A),
    surfaceContainerHigh = Color(0xFF1F2722),
    surfaceContainerHighest = Color(0xFF29322C),
)

private val DarkExtended = KollaExtendedColors(
    success = Color(0xFF83D9AA),
    onSuccess = Color(0xFF00391F),
    successContainer = Color(0xFF095131),
    onSuccessContainer = Color(0xFFB5F2CE),
    warning = Color(0xFFF3C34F),
    onWarning = Color(0xFF402D00),
    warningContainer = Color(0xFF5D4500),
    onWarningContainer = Color(0xFFFFDF9F),
    info = Color(0xFFB5C7FF),
    onInfo = Color(0xFF0D2D6B),
    infoContainer = Color(0xFF25458D),
    onInfoContainer = Color(0xFFDCE3FF),
    warnWash = Color(0xFF231E10),
    warnBorder = Color(243, 195, 79, 61),
    infoWash = Color(0xFF151B28),
    infoBorder = Color(181, 199, 255, 56),
    errorWash = Color(0xFF261413),
    errorBorder = Color(255, 180, 171, 61),
    successWash = Color(0xFF0D1D15),
    successBorder = Color(131, 217, 169, 56),
    line = Color(214, 232, 222, 26),
    lineStrong = Color(214, 232, 222, 43),
    track = Color(214, 232, 222, 31),
    iconButton = Color(255, 255, 255, 11),
    livePill = Color(116, 221, 185, 31),
    dockBg = Color(26, 34, 29, 230),
    dockBorder = Color(214, 232, 222, 33),
    dockHighlight = Color(255, 255, 255, 18),
    dockShadow = Color(0, 0, 0, 140),
    heroGlowPrimary = Color(116, 221, 185, 48),
    heroGlowTertiary = Color(255, 182, 144, 23),
    backdropGlowPrimary = Color(116, 221, 185, 38),
    backdropGlowTertiary = Color(255, 182, 144, 20),
    orbitStrong = Color(116, 221, 185, 56),
    orbitSoft = Color(116, 221, 185, 28),
    disabledLabel = Color(228, 234, 228, 166),
)

val DarkKollaColorScheme: KollaColorScheme = KollaColorScheme(
    material = DarkMaterial,
    extended = DarkExtended,
    code = KollaCodePalette,
    families = families(dark = true),
    isDark = true,
)
