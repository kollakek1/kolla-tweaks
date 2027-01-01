package com.kolla.tweaks.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.ui.theme.CAT_ROOT_TOOLS
import com.kolla.tweaks.ui.theme.KollaBrand
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.LocalMotionEnabled

/**
 * Semantic icon map. Only this file knows which Material Rounded glyph backs a semantic name, so
 * switching to Material Symbols later never touches screens or cards.
 */
object KollaIcons {
    val Home = Icons.Rounded.Home
    val Tweaks = Icons.Rounded.GridView
    val Rollback: ImageVector = ShieldCheckGlyph
    val System = Icons.Rounded.MonitorHeart
    val Settings = Icons.Rounded.Tune

    val RootTools = Icons.Rounded.Terminal
    val SystemUi = Icons.Rounded.Tune
    val LockAod = Icons.Rounded.Bedtime
    val Island: ImageVector = IslandGlyph
    val Glass = Icons.Rounded.AutoAwesome
    val Games = Icons.Rounded.SportsEsports

    val Restart = Icons.Rounded.RestartAlt
    val RollbackAction = Icons.Rounded.Undo
    val Risk = Icons.Rounded.Shield
    val Root = Icons.Rounded.Bolt
    val Vector = Icons.Rounded.Layers
    val Warning = Icons.Rounded.ErrorOutline
    val Error = Icons.Rounded.ErrorOutline
    val Success = Icons.Rounded.CheckCircle
    val Check = Icons.Rounded.Check
    val Info = Icons.Rounded.Info
    val Lock = Icons.Rounded.Lock
    val Edit = Icons.Rounded.Edit

    val Chevron = Icons.Rounded.ExpandMore
    val ChevronRight = Icons.Rounded.ChevronRight
    val ArrowForward = Icons.Rounded.ArrowForward
    val Back = Icons.AutoMirrored.Rounded.ArrowBack
    val Close = Icons.Rounded.Close
    val Search = Icons.Rounded.Search
    val Refresh = Icons.Rounded.Refresh
    val Filter = Icons.Rounded.FilterList
    val Copy = Icons.Rounded.ContentCopy
    val Journal = Icons.Rounded.ReceiptLong
    val Power = Icons.Rounded.PowerSettingsNew
    val Delete = Icons.Rounded.DeleteOutline
    val Export = Icons.Rounded.FileUpload
    val Import = Icons.Rounded.FileDownload
    val Restore = Icons.Rounded.SettingsBackupRestore
    val History = Icons.Rounded.History
    val Speed = Icons.Rounded.Speed
}

/** Icon for a category id or `root_tools`. Unknown ids fall back to the tweaks grid glyph. */
fun categoryIcon(categoryId: String): ImageVector = when (categoryId) {
    KollaCatalog.CAT_SYSTEM_UI -> KollaIcons.SystemUi
    KollaCatalog.CAT_ISLAND -> KollaIcons.Island
    KollaCatalog.CAT_LOCK_AOD -> KollaIcons.LockAod
    KollaCatalog.CAT_LAUNCHER_GLASS -> KollaIcons.Glass
    KollaCatalog.CAT_GAMES -> KollaIcons.Games
    CAT_ROOT_TOOLS -> KollaIcons.RootTools
    else -> KollaIcons.Tweaks
}

// ---------------------------------------------------------------------------------------------
// Custom vectors (24 dp grid, 1.9 stroke weight to match Material Rounded)
// ---------------------------------------------------------------------------------------------

/** Rounded capsule with a dot and a line — the «Island» glyph. */
val IslandGlyph: ImageVector by lazy {
    ImageVector.Builder(
        name = "IslandGlyph",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val stroke = SolidColor(Color.Black)
        path(
            stroke = stroke,
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(6.9f, 8.1f)
            horizontalLineTo(17.1f)
            arcToRelative(3.9f, 3.9f, 0f, false, true, 0f, 7.8f)
            horizontalLineTo(6.9f)
            arcToRelative(3.9f, 3.9f, 0f, false, true, 0f, -7.8f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(8.2f, 10.7f)
            arcToRelative(1.3f, 1.3f, 0f, true, true, 0f, 2.6f)
            arcToRelative(1.3f, 1.3f, 0f, true, true, 0f, -2.6f)
            close()
        }
        path(stroke = stroke, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
            moveTo(11.8f, 12f)
            horizontalLineTo(16.8f)
        }
    }.build()
}

/** Shield with a check mark — rollback / undo glyph. */
val ShieldCheckGlyph: ImageVector by lazy {
    ImageVector.Builder(
        name = "ShieldCheckGlyph",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        val stroke = SolidColor(Color.Black)
        path(
            stroke = stroke,
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 3f)
            lineTo(4.6f, 5.9f)
            verticalLineTo(11.2f)
            curveToRelative(0f, 4.5f, 3f, 7.8f, 7.4f, 9.6f)
            curveToRelative(4.4f, -1.8f, 7.4f, -5.1f, 7.4f, -9.6f)
            verticalLineTo(5.9f)
            lineTo(12f, 3f)
            close()
        }
        path(
            stroke = stroke,
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(8.8f, 12f)
            lineTo(11f, 14.2f)
            lineTo(15.3f, 9.8f)
        }
    }.build()
}

// ---------------------------------------------------------------------------------------------
// Brand mark
// ---------------------------------------------------------------------------------------------

/**
 * Rounded-square mint-to-teal gradient tile with the abstract «K», rounded strokes and an apricot
 * dot. Pass `contentDescription = null` when adjacent text already says «Kolla Tweaks».
 */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    contentDescription: String? = null,
) {
    val sem = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    } else {
        Modifier
    }
    Canvas(modifier.then(sem).size(size)) {
        val s = this.size.minDimension / 44f
        val brush = Brush.linearGradient(
            colors = listOf(KollaBrand.GradientStart, KollaBrand.GradientMid, KollaBrand.GradientEnd),
            start = Offset(4f * s, 2f * s),
            end = Offset(40f * s, 44f * s),
        )
        drawRoundRect(
            brush = brush,
            topLeft = Offset.Zero,
            size = Size(44f * s, 44f * s),
            cornerRadius = CornerRadius(15f * s, 15f * s),
        )
        val glyph = KollaBrand.Glyph
        drawLine(
            color = glyph,
            start = Offset(14.6f * s, 11.8f * s),
            end = Offset(14.6f * s, 32.2f * s),
            strokeWidth = 4.3f * s,
            cap = StrokeCap.Round,
        )
        val arm = Path().apply {
            moveTo(29.2f * s, 11.8f * s)
            lineTo(18.4f * s, 22f * s)
            lineTo(29.2f * s, 32.2f * s)
        }
        drawPath(
            path = arm,
            color = glyph,
            style = Stroke(width = 4.3f * s, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val dotCenter = Offset(33.8f * s, 11.6f * s)
        drawCircle(color = KollaBrand.Dot, radius = 3.5f * s, center = dotCenter)
        drawCircle(
            color = KollaBrand.DotOutline,
            radius = 3.5f * s,
            center = dotCenter,
            style = Stroke(width = 1.5f * s),
        )
    }
}

/** Alias of [BrandMark] matching the design name «Kolla mark». */
@Composable
fun KollaMark(
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    contentDescription: String? = null,
) {
    BrandMark(modifier = modifier, size = size, contentDescription = contentDescription)
}

// ---------------------------------------------------------------------------------------------
// Orbit rings / pulse dot / empty shield / backdrop
// ---------------------------------------------------------------------------------------------

/**
 * Decorative System Pulse orbit: three concentric rings (the middle one dashed), one apricot dot and
 * one small primary dot. Draw on the 200×200 normalized grid from the mockup ([OrbitRings] takes
 * care of scaling); it is static in v1 and purely decorative.
 */
@Composable
fun OrbitRings(
    modifier: Modifier = Modifier,
    primary: Color = KollaTheme.colors.material.primary,
    strong: Color = KollaTheme.colors.extended.orbitStrong,
    soft: Color = KollaTheme.colors.extended.orbitSoft,
    accent: Color = KollaTheme.colors.material.tertiary,
) {
    Canvas(modifier) {
        val s = size.minDimension / 200f
        val center = Offset(156f * s, 42f * s)
        drawCircle(
            color = primary.copy(alpha = 0.16f),
            radius = 88f * s,
            center = center,
            style = Stroke(width = 1f * s),
        )
        drawCircle(
            color = strong,
            radius = 65f * s,
            center = center,
            style = Stroke(
                width = 1.2f * s,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * s, 7f * s), 0f),
            ),
        )
        drawCircle(
            color = soft,
            radius = 42f * s,
            center = center,
            style = Stroke(width = 1.2f * s),
        )
        drawCircle(color = accent, radius = 4.2f * s, center = Offset(115f * s, 24f * s))
        drawCircle(color = primary.copy(alpha = 0.7f), radius = 2.8f * s, center = Offset(190f * s, 78f * s))
    }
}

/** Small status dot with an optional pulsing halo (2.4 s loop, gated by motion settings). */
@Composable
fun PulseDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 6.dp,
    pulsing: Boolean = false,
) {
    val motionEnabled = LocalMotionEnabled.current
    if (pulsing && motionEnabled) {
        val transition = rememberInfiniteTransition(label = "pulseDot")
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = KollaMotion.PulseMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "pulseProgress",
        )
        Canvas(modifier.size(size)) {
            val r = this.size.minDimension / 2f
            drawCircle(
                color = color.copy(alpha = 0.55f * (1f - progress)),
                radius = r * (1f + 0.7f * progress),
                center = center,
            )
            drawCircle(color = color, radius = r, center = center)
        }
    } else {
        Canvas(modifier.size(size)) {
            drawCircle(color = color, radius = this.size.minDimension / 2f, center = center)
        }
    }
}

/**
 * Mini-scene for empty rollback states: shield outline inside two orbit rings with a floating check
 * dot. Used as the `leading` slot of [EmptyState].
 */
@Composable
fun EmptyShield(modifier: Modifier = Modifier, size: Dp = 96.dp) {
    val colors = KollaTheme.colors
    val primary = colors.material.primary
    val tertiary = colors.material.tertiary
    val outline = colors.material.outlineVariant
    Canvas(modifier.size(size)) {
        val w = this.size.minDimension
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val strokePx = 1.4.dp.toPx()
        // outer orbit ring
        drawCircle(
            color = outline.copy(alpha = 0.65f),
            radius = w * 0.47f,
            center = c,
            style = Stroke(width = strokePx),
        )
        // inner dashed orbit ring
        drawCircle(
            color = colors.extended.orbitStrong,
            radius = w * 0.36f,
            center = c,
            style = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()), 0f),
            ),
        )
        // shield
        val scale = w * 0.34f / 24f
        val dx = c.x - 12f * scale
        val dy = c.y - 12f * scale
        val shield = Path().apply {
            moveTo(dx + 12f * scale, dy + 3f * scale)
            lineTo(dx + 4.6f * scale, dy + 5.9f * scale)
            relativeLineTo(0f, 5.3f * scale)
            relativeCubicTo(0f, 4.5f * scale, 3f * scale, 7.8f * scale, 7.4f * scale, 9.6f * scale)
            relativeCubicTo(4.4f * scale, -1.8f * scale, 7.4f * scale, -5.1f * scale, 7.4f * scale, -9.6f * scale)
            relativeLineTo(0f, -5.3f * scale)
            lineTo(dx + 12f * scale, dy + 3f * scale)
            close()
        }
        drawPath(shield, color = colors.material.primaryContainer.copy(alpha = 0.55f))
        drawPath(shield, color = primary, style = Stroke(width = 1.9.dp.toPx(), join = StrokeJoin.Round))
        val check = Path().apply {
            moveTo(dx + 8.8f * scale, dy + 12f * scale)
            lineTo(dx + 11f * scale, dy + 14.2f * scale)
            lineTo(dx + 15.3f * scale, dy + 9.8f * scale)
        }
        drawPath(
            check,
            color = primary,
            style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // floating check dot on the inner ring
        val angle = -0.9f
        val ringR = w * 0.36f
        val dotCenter = Offset(c.x + kotlin.math.cos(angle) * ringR, c.y + kotlin.math.sin(angle) * ringR)
        val dotR = w * 0.075f
        drawCircle(color = colors.material.surfaceContainerLow, radius = dotR + 2.5.dp.toPx(), center = dotCenter)
        drawCircle(color = tertiary, radius = dotR, center = dotCenter)
        val dc = dotCenter
        val ds = dotR * 0.55f
        val dotCheck = Path().apply {
            moveTo(dc.x - ds, dc.y + ds * 0.05f)
            lineTo(dc.x - ds * 0.2f, dc.y + ds * 0.7f)
            lineTo(dc.x + ds, dc.y - ds * 0.6f)
        }
        drawPath(
            dotCheck,
            color = colors.material.onTertiary,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * Root backdrop: warm oat / deep ink background with two static radial glows (primary top-right,
 * apricot bottom-left). Never blurs or animates.
 */
@Composable
fun KollaBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = KollaTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.material.background)
            .drawBehind {
                val w = size.width
                val h = size.height
                val glowPrimary = colors.extended.backdropGlowPrimary
                val glowTertiary = colors.extended.backdropGlowTertiary
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowPrimary, glowPrimary.copy(alpha = 0f)),
                        center = Offset(w * 0.95f, h * 0.06f),
                        radius = 420.dp.toPx(),
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowTertiary, glowTertiary.copy(alpha = 0f)),
                        center = Offset(0f, h * 0.48f),
                        radius = 360.dp.toPx(),
                    ),
                )
            },
        content = content,
    )
}

// ---------------------------------------------------------------------------------------------
// Family tiles
// ---------------------------------------------------------------------------------------------

/**
 * Rounded-square icon tile painted with a category family tint (iris / aqua / gold / violet /
 * berry / ember). Family tints live only here, never on status chips.
 */
@Composable
fun FamilyTile(
    categoryId: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    icon: ImageVector? = null,
    contentDescription: String? = null,
) {
    val colors = KollaTheme.colors
    val family = colors.family(categoryId)
    val shape = when {
        size >= 56.dp -> KollaShapesLocal.iconTileLarge
        size >= 40.dp -> KollaShapesLocal.iconTile
        else -> KollaShapesLocal.iconTileSmall
    }
    val iconSize: Dp = when {
        size >= 56.dp -> size * 0.46f
        size >= 40.dp -> 21.dp
        size >= 30.dp -> 18.dp
        else -> 16.dp
    }
    val sem = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .then(sem)
            .size(size)
            .clip(shape)
            .background(family.container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon ?: categoryIcon(categoryId),
            contentDescription = null,
            tint = family.accent,
            modifier = Modifier.size(iconSize),
        )
    }
}

private object KollaShapesLocal {
    val iconTileSmall = RoundedCornerShape(12.dp)
    val iconTile = RoundedCornerShape(14.dp)
    val iconTileLarge = RoundedCornerShape(20.dp)
}
