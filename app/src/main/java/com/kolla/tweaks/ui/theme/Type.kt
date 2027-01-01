package com.kolla.tweaks.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.R

/**
 * Typography of «Тихий пульт»: Onest (variable 400–800) for UI, JetBrains Mono (variable 400–700)
 * for values, keys, diffs and logs. Scale and tracking follow design.md §3.3.
 */

@OptIn(ExperimentalTextApi::class)
val Onest: FontFamily = FontFamily(
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800)),
    ),
)

@OptIn(ExperimentalTextApi::class)
val JetBrainsMono: FontFamily = FontFamily(
    Font(
        resId = R.font.jetbrains_mono_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.jetbrains_mono_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.jetbrains_mono_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.jetbrains_mono_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

private fun onest(
    size: Int,
    line: Int,
    weight: FontWeight,
    tracking: Double = 0.0,
    letterSpacingExtra: Double = 0.0,
): TextStyle = TextStyle(
    fontFamily = Onest,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = (tracking + letterSpacingExtra).sp,
)

val KollaTypography: Typography = Typography(
    displayLarge = onest(48, 54, FontWeight.ExtraBold, tracking = -0.8),
    displayMedium = onest(40, 46, FontWeight.ExtraBold, tracking = -0.6),
    displaySmall = onest(34, 40, FontWeight.Bold, tracking = -0.5),
    headlineLarge = onest(32, 38, FontWeight.Bold, tracking = -0.5),
    headlineMedium = onest(28, 34, FontWeight.Bold, tracking = -0.4),
    headlineSmall = onest(24, 30, FontWeight.Bold, tracking = -0.2),
    titleLarge = onest(20, 26, FontWeight.Bold, tracking = -0.2),
    titleMedium = onest(16, 22, FontWeight.SemiBold, tracking = -0.1),
    titleSmall = onest(14, 20, FontWeight.SemiBold),
    bodyLarge = onest(16, 24, FontWeight.Normal),
    bodyMedium = onest(14, 21, FontWeight.Normal),
    bodySmall = onest(12, 17, FontWeight.Normal),
    labelLarge = onest(14, 20, FontWeight.SemiBold),
    labelMedium = onest(12, 16, FontWeight.SemiBold, tracking = 0.1),
    labelSmall = onest(11, 16, FontWeight.Medium, tracking = 0.2),
)

/** Monospace styles for values, technical ids, diffs, logs and uppercase eyebrows. */
@Immutable
data class KollaMonoStyles(
    /** 12 / 18 Medium, tabular figures — values, keys, diffs, technical ids. */
    val value: TextStyle,
    /** 10.5 / 15 Medium +0.2 sp — metadata, timestamps, small caps labels. */
    val meta: TextStyle,
    /** 12 / 18 Normal — log lines. */
    val code: TextStyle,
    /** 10 / 15 SemiBold +1.3 sp — uppercase eyebrows (СОСТОЯНИЕ СИСТЕМЫ). */
    val eyebrow: TextStyle,
) {
    /** Mono label with extra tracking for section eyebrows. */
    fun label(size: Int = 10, line: Int = 15, tracking: Double = 0.85, weight: FontWeight = FontWeight.SemiBold): TextStyle =
        TextStyle(
            fontFamily = JetBrainsMono,
            fontWeight = weight,
            fontSize = size.sp,
            lineHeight = line.sp,
            letterSpacing = tracking.sp,
        )
}

val KollaMono: KollaMonoStyles = KollaMonoStyles(
    value = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    ),
    meta = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
    ),
    code = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    eyebrow = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 15.sp,
        letterSpacing = 1.3.sp,
        fontFeatureSettings = "tnum",
    ),
)
