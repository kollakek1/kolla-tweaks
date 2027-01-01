package com.kolla.tweaks.ui.screens.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.ui.components.BadgePill
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.theme.CodePalette
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaShapes
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.kollaPressScale
import java.util.Locale

/**
 * Shared building blocks of Система, Настройки and Root-инструменты: the cards, tonal icon tiles,
 * status lines, mono info rows and the private always-dark log console (design.md §4.8).
 *
 * The console is deliberately private to this file family (not the Rollback agent's LogConsole) so
 * both agents can work in parallel without touching shared files.
 */

/** Copies [text] to the system clipboard. Returns false when no clipboard service is available. */
fun copyPlainText(context: Context, label: String, text: String): Boolean = runCatching {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return@runCatching false
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    true
}.getOrDefault(false)

/** Card shell of the Kolla design language: 24 dp radius, `surfaceContainerLow`, 1 dp hairline. */
@Composable
fun SystemCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = KollaTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.material.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.extended.line),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/** Rounded-square tonal icon tile (40 dp default) using semantic container roles. */
@Composable
fun ToneTile(
    icon: ImageVector,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    contentDescription: String? = null,
) {
    val shape = when {
        size >= 56.dp -> KollaShapes.iconTileLarge
        size >= 40.dp -> KollaShapes.iconTile
        else -> KollaShapes.iconTileSmall
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = content,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

/** Status dot (8 dp) + semibold text: colour is never the only signal because the text says it. */
@Composable
fun StatusLine(
    dotColor: Color,
    text: String,
    modifier: Modifier = Modifier,
    pulse: Boolean = false,
) {
    val m = KollaTheme.colors.material
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pulse) {
            com.kolla.tweaks.ui.components.PulseDot(color = dotColor, size = 8.dp, pulsing = true)
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = m.onSurface,
        )
    }
}

/** Read-only label → mono value row (device card, about block, root session). */
@Composable
fun MonoInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
) {
    val m = KollaTheme.colors.material
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = m.onSurfaceVariant,
            modifier = Modifier.weight(0.8f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = KollaMono.value,
            color = valueColor ?: m.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.2f),
        )
    }
}

/** Small uppercase mono eyebrow label (≤ 22 chars). */
@Composable
fun EyebrowLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
) {
    Text(
        text = text.uppercase(Locale.ROOT),
        style = KollaMono.eyebrow,
        color = color ?: KollaTheme.colors.material.onSurfaceVariant,
        modifier = modifier,
    )
}

/**
 * «Выдан» / «Не выдан» pill for a Vector scope row of [com.kolla.tweaks.feature.KollaCatalog.RECOMMENDED_SCOPES].
 */
@Composable
fun ScopeStateBadge(granted: Boolean, modifier: Modifier = Modifier) {
    val colors = KollaTheme.colors
    val ext = colors.extended
    val container = if (granted) ext.successContainer else ext.warningContainer
    val content = if (granted) ext.onSuccessContainer else ext.onWarningContainer
    BadgePill(
        text = if (granted) "Выдан" else "Не выдан",
        container = container,
        content = content,
        modifier = modifier,
        leading = {
            Icon(
                imageVector = if (granted) KollaIcons.Check else KollaIcons.Close,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(11.dp),
            )
        },
    )
}

/** 1 dp hairline divider in the shared line token. */
@Composable
fun SystemDivider(modifier: Modifier = Modifier, startInset: Dp = 0.dp) {
    val line = KollaTheme.colors.extended.line
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(1.dp)
            .background(line),
    )
}

// ---------------------------------------------------------------------------------------------
// Dark log console (design.md §4.8) — always dark in both themes
// ---------------------------------------------------------------------------------------------

/** 48 dp touch copy pill painted for the dark console surface. */
@Composable
fun ConsoleCopyButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String = "Копировать",
    enabled: Boolean = true,
) {
    val code = KollaTheme.colors.code
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = code.foreground.copy(alpha = 0.35f)),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .kollaPressScale(interaction, KollaMotion.ButtonPressScale, enabled)
                .heightIn(min = 32.dp)
                .clip(shape)
                .background(code.foreground.copy(alpha = if (enabled) 0.10f else 0.04f))
                .border(1.dp, code.foreground.copy(alpha = 0.16f), shape)
                .padding(start = 10.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = KollaIcons.Copy,
                contentDescription = null,
                tint = if (enabled) code.foreground else code.muted,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = if (enabled) code.foreground else code.muted,
                maxLines = 1,
            )
        }
    }
}

/**
 * Always-dark terminal panel: `codeBackground`, 16 dp radius, mono 12/18, selectable text, vertical
 * scroll capped to [maxHeight] and a 48 dp touch «Копировать» button in the header. Lines starting
 * with `✓ ! × $` (or carrying an obvious logcat `E`/`W` level) are tinted with the code palette.
 */
@Composable
fun SystemLogConsole(
    text: String,
    modifier: Modifier = Modifier,
    label: String = "Вывод",
    emptyText: String = "Вывод пуст",
    maxHeight: Dp = 220.dp,
    onCopy: (() -> Unit)? = null,
    copyLabel: String = "Копировать",
) {
    val code = KollaTheme.colors.code
    val shape = RoundedCornerShape(16.dp)
    val scrollState = rememberScrollState()
    val hasText = text.isNotBlank()
    val body: AnnotatedString = rememberConsoleBody(text, code)
    CompositionLocalProvider(LocalContentColor provides code.foreground) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = code.background,
            border = BorderStroke(1.dp, code.foreground.copy(alpha = 0.08f)),
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label.uppercase(Locale.ROOT),
                        style = KollaMono.label(size = 9, line = 13, tracking = 1.0),
                        color = code.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 2.dp),
                    )
                    if (onCopy != null) {
                        ConsoleCopyButton(
                            onClick = onCopy,
                            text = copyLabel,
                            enabled = hasText,
                            modifier = Modifier.padding(end = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = (maxHeight - 56.dp).coerceAtLeast(48.dp))
                        .verticalScroll(scrollState)
                        .padding(end = 8.dp),
                ) {
                    SelectionContainer {
                        if (hasText) {
                            Text(
                                text = body,
                                style = KollaMono.code,
                                color = code.foreground,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = emptyText,
                                style = KollaMono.code,
                                color = code.muted,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private val LogcatErrorLevel = Regex("""(^|\s)E[/\s]""")
private val LogcatWarnLevel = Regex("""(^|\s)W[/\s]""")

private fun consoleLineColor(line: String, code: CodePalette): Color {
    val trimmed = line.trimStart()
    return when {
        trimmed.isEmpty() -> code.foreground
        trimmed.startsWith("✓") -> code.success
        trimmed.startsWith("×") || trimmed.startsWith("✗") -> code.error
        trimmed.startsWith("!") -> code.warning
        trimmed.startsWith("$") -> code.command
        LogcatErrorLevel.containsMatchIn(line) -> code.error
        LogcatWarnLevel.containsMatchIn(line) -> code.warning
        else -> code.foreground
    }
}

@Composable
private fun rememberConsoleBody(text: String, code: CodePalette): AnnotatedString {
    return remember(text, code) {
        val normalized = text.trimEnd().replace("\r\n", "\n").replace('\r', '\n')
        buildAnnotatedString {
            normalized.lines().forEachIndexed { index, line ->
                if (index > 0) append('\n')
                val color = consoleLineColor(line, code)
                withStyle(SpanStyle(color = color, fontWeight = if (color == code.foreground) FontWeight.Normal else FontWeight.Medium)) {
                    append(line)
                }
            }
        }
    }
}
