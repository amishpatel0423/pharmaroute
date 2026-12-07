package com.pharmaroute.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRType

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PRColors.Surface,
        title = { Text(title, style = PRType.Title) },
        text = { Text(message, style = PRType.Body) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, style = PRType.Headline.copy(color = if (destructive) PRColors.CoralInk else PRColors.SkyInk))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", style = PRType.Headline.copy(color = PRColors.SkyInk)) }
        },
    )
}
