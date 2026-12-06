package io.github.xheisenbugx.grandmentor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

/**
 * `.input` / `.textarea`: surface-2 field, 1dp border, primary border when focused, red when
 * [isError]. [label] is the accessible name (shown as the placeholder when [placeholder] is null).
 */
@Composable
fun GmTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    mono: Boolean = false,
    small: Boolean = false,
    isError: Boolean = false,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: @Composable (() -> Unit)? = null,
) {
    val c = gm
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(if (small) Radius.sm else Radius.md)
    val border = when {
        isError -> c.danger
        focused -> c.primary
        else -> c.border
    }
    val style = TextStyle(
        color = if (enabled) c.text else c.textSubtle,
        fontSize = if (mono || small) FontSize.sm else FontSize.md,
        fontFamily = if (mono) FontFamily.Monospace else null,
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.semantics {
            contentDescription = label
            if (isError) error(label)
        },
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else maxOf(minLines, 3),
        textStyle = style,
        cursorBrush = SolidColor(c.primary),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        interactionSource = interaction,
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (small) 32.dp else if (singleLine) 40.dp else 96.dp)
                    .background(c.surface2, shape)
                    .border(if (focused) 2.dp else 1.dp, border, shape)
                    .padding(horizontal = Space.s3, vertical = if (singleLine) 0.dp else Space.s2),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, null, tint = c.textSubtle, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Space.s2))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder ?: label, style = style.copy(color = c.textSubtle), maxLines = if (singleLine) 1 else Int.MAX_VALUE)
                    inner()
                }
                trailing?.invoke()
            }
        },
    )
}
