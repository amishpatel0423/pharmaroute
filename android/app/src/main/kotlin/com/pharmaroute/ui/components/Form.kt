package com.pharmaroute.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing

/** A white grouped card with no inner padding, for stacks of [GroupRow]s separated by [RowDivider]s. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    PRCard(modifier = modifier, color = if (LocalInSheet.current) PRColors.Background else PRColors.Surface, contentPadding = PaddingValues(0.dp), content = content)
}

/** Grouped rows sit on Surface in screens; inside a Surface sheet they use Background, as in Rally's sheets. */
val LocalInSheet = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Wraps a bottom sheet's content so grouped cards use the sheet fill (Rally: Surface sheet, Background groups). */
@Composable
fun SheetContent(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalInSheet provides true, content = content)
}

/**
 * Borderless text input used inside grouped cards (Rally's BasicTextField style): a caption label
 * above, placeholder in TextSecondary, no outline or underline.
 */
@Composable
fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    secret: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Spacing.l, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = PRType.Caption)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                textStyle = PRType.Body.copy(color = PRColors.TextPrimary),
                cursorBrush = SolidColor(PRColors.Sky),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp).semantics { contentDescription = label },
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, style = PRType.Body.copy(color = PRColors.TextSecondary))
                        }
                        inner()
                    }
                },
            )
        }
        trailing?.invoke()
    }
}

/** A grouped row with a green iOS switch; the whole row toggles. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    GroupRow(
        title = title,
        subtitle = subtitle,
        leading = leading,
        titleColor = if (enabled) PRColors.TextPrimary else PRColors.TextSecondary,
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        trailing = { PRSwitch(checked) },
    )
}

/** Undo snackbar restyled as a dark rounded pill with the action in Sky. */
@Composable
fun PRSnackbar(data: SnackbarData) {
    Snackbar(
        snackbarData = data,
        shape = PRShapes.Button,
        containerColor = PRColors.TextPrimary,
        contentColor = PRColors.Surface,
        actionColor = PRColors.Sky,
        dismissActionContentColor = PRColors.Surface,
    )
}

/** Secondary button: white card-style, Sky ink text, 14dp radius, 56dp tall. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .heightIn(min = 56.dp)
            .clip(PRShapes.Button)
            .background(PRColors.Surface)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        icon?.invoke()
        Text(text, style = PRType.Button.copy(color = if (enabled) PRColors.SkyInk else PRColors.TextSecondary))
    }
}

/** Rally's sheet: Surface container, 28dp top corners, no tonal tint; grouped cards inside use Background. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PRSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = com.pharmaroute.ui.theme.PRShapes.Sheet,
        containerColor = PRColors.Surface,
        tonalElevation = 0.dp,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalInSheet provides true) {
            androidx.compose.foundation.layout.Column(content = content)
        }
    }
}

/** Fill for cards and grouped rows: Surface on screens, Background inside a Surface sheet. */
@Composable
fun groupFill(): androidx.compose.ui.graphics.Color = if (LocalInSheet.current) PRColors.Background else PRColors.Surface
