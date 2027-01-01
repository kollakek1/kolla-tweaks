package com.kolla.tweaks.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.ui.theme.CodePalette
import com.kolla.tweaks.ui.theme.KollaCodePalette
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme
import kotlinx.coroutines.delay

/**
 * Always-dark log console (design.md §4.8): `codeBackground`, 16 dp radius, JetBrains Mono 12/18,
 * colour-coded prefixes (`$ ` command, `✓ ` success, `! ` warning, `× ` error), selectable text,
 * vertical scroll capped at [maxHeight] and a 48 dp copy action in the top-right corner.
 *
 * Shared by journal rows, checks and any screen that needs to show raw output.
 */
@Composable
fun LogConsole(
    text: String,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 220.dp,
) {
    val code = KollaTheme.colors.code
    val clipboard = LocalClipboardManager.current
    val isEmpty = text.isBlank()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    val interaction = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = code.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ВЫВОД",
                    style = KollaMono.label(size = 9, line = 13, tracking = 1.0, weight = FontWeight.SemiBold),
                    color = code.muted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(bounded = true, radius = 24.dp),
                            enabled = !isEmpty,
                            role = Role.Button,
                            onClickLabel = "Копировать вывод",
                            onClick = {
                                clipboard.setText(AnnotatedString(text))
                                copied = true
                            },
                        )
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (copied) KollaIcons.Check else KollaIcons.Copy,
                        contentDescription = null,
                        tint = if (isEmpty) code.muted else code.foreground,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (copied) "Скопировано" else "Копировать",
                        style = KollaMono.label(size = 10, line = 14, tracking = 0.2, weight = FontWeight.Medium),
                        color = if (isEmpty) code.muted else code.foreground,
                        maxLines = 1,
                    )
                }
            }
            if (isEmpty) {
                Text(
                    text = "Вывод появится после выполнения операции",
                    style = KollaMono.code,
                    color = code.muted,
                    modifier = Modifier.padding(end = 8.dp, bottom = 2.dp),
                )
            } else {
                SelectionContainer(modifier = Modifier.padding(end = 8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxHeight)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = styledLogLines(text, code),
                            style = KollaMono.code,
                            color = code.foreground,
                        )
                    }
                }
            }
        }
    }
}

private val LOG_PREFIXES: List<Pair<String, (CodePalette) -> Color>> = listOf(
    "$ " to { p -> p.command },
    "✓ " to { p -> p.success },
    "! " to { p -> p.warning },
    "× " to { p -> p.error },
)

/**
 * Builds the coloured console text: each line that starts with a known prefix gets its prefix
 * painted with the matching palette role (`$ ` command, `✓ ` success, `! ` warning, `× ` error);
 * the rest of the line and all other lines use [CodePalette.foreground]. Pure, unit-testable.
 */
fun styledLogLines(text: String, palette: CodePalette = KollaCodePalette): AnnotatedString {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    return buildAnnotatedString {
        normalized.split('\n').forEachIndexed { index, line ->
            if (index > 0) append('\n')
            val prefix = LOG_PREFIXES.firstOrNull { line.startsWith(it.first) }
            if (prefix == null) {
                withStyle(SpanStyle(color = palette.foreground)) { append(line) }
            } else {
                withStyle(SpanStyle(color = prefix.second(palette), fontWeight = FontWeight.Medium)) {
                    append(prefix.first)
                }
                withStyle(SpanStyle(color = palette.foreground)) {
                    append(line.removePrefix(prefix.first))
                }
            }
        }
    }
}
