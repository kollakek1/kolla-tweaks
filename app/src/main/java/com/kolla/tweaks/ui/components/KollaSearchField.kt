package com.kolla.tweaks.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.ui.theme.KollaTheme

/**
 * Search field of the Tweaks hub (design.md §4.4): 52 dp pill on `surfaceContainerHigh`, 1 dp
 * transparent border that becomes 1.5 dp `primary` when focused, leading search glyph, placeholder
 * and a 48 dp clear button when non-empty. IME search hides the keyboard.
 */
@Composable
fun KollaSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Поиск: AOD, остров, стекло…",
    focusRequester: FocusRequester? = null,
    onSearch: () -> Unit = {},
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    val fieldModifier = if (focusRequester != null) {
        modifier.fillMaxWidth().height(52.dp).focusRequester(focusRequester)
    } else {
        modifier.fillMaxWidth().height(52.dp)
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = fieldModifier,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = m.onSurface),
        cursorBrush = SolidColor(m.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                onSearch()
                keyboard?.hide()
            },
        ),
        interactionSource = interaction,
        decorationBox = { innerTextField ->
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = CircleShape,
                color = m.surfaceContainerHigh,
                border = BorderStroke(
                    width = if (focused) 1.5.dp else 1.dp,
                    color = if (focused) m.primary else androidx.compose.ui.graphics.Color.Transparent,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 16.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = KollaIcons.Search,
                        contentDescription = null,
                        tint = if (focused) m.primary else m.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = m.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                    if (value.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, radius = 24.dp),
                                    role = Role.Button,
                                    onClickLabel = "Очистить поиск",
                                    onClick = { onValueChange("") },
                                )
                                .semantics { contentDescription = "Очистить поиск" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = KollaIcons.Close,
                                contentDescription = null,
                                tint = m.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        Spacer(Modifier.width(14.dp))
                    }
                }
            }
        },
    )
}
