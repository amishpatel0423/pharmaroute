package com.pharmaroute.ui.route

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pharmaroute.data.FailReason
import com.pharmaroute.data.Stop
import com.pharmaroute.platform.MapsLauncher
import com.pharmaroute.ui.common.Format
import com.pharmaroute.ui.components.PRSheet
import com.pharmaroute.ui.components.FormField
import com.pharmaroute.ui.components.GroupCard
import com.pharmaroute.ui.components.GroupRow
import com.pharmaroute.ui.components.LinkButton
import com.pharmaroute.ui.components.PrimaryButton
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing
import java.io.File

/** "Couldn't deliver": pick a reason in an iOS-style sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FailDialog(stop: Stop, onDismiss: () -> Unit, onConfirm: (FailReason, String?) -> Unit) {
    var reason by remember { mutableStateOf(FailReason.NO_ANSWER) }
    var other by remember { mutableStateOf("") }
    PRSheet(onDismiss) {
        Column(Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl).navigationBarsPadding()) {
            Text("Why couldn't you deliver #${stop.sequence ?: "?"}?", style = PRType.Title, modifier = Modifier.padding(bottom = Spacing.m))
            GroupCard {
                FailReason.entries.forEachIndexed { i, r ->
                    GroupRow(
                        r.label,
                        onClick = { reason = r },
                        trailing = { if (reason == r) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = PRColors.SkyInk) },
                    )
                    if (i < FailReason.entries.lastIndex) RowDivider()
                }
                if (reason == FailReason.OTHER) {
                    RowDivider()
                    FormField("What happened? (stays on this phone)", other, { other = it }, placeholder = "Optional")
                }
            }
            Spacer(Modifier.height(Spacing.l))
            PrimaryButton("Mark as failed", onClick = { onConfirm(reason, other.ifBlank { null }) }, accent = Accent.Sunshine)
            LinkButton("Cancel", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun CodDialog(stop: Stop, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PRColors.Surface,
        title = { Text("Collect ${Format.money(stop.codAmountCents ?: 0)}", style = PRType.Title) },
        text = { Text("Confirm you collected the payment before marking this stop delivered.", style = PRType.Body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Collected", style = PRType.Headline.copy(color = PRColors.SkyInk)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", style = PRType.Headline.copy(color = PRColors.SkyInk)) } },
    )
}

@Composable
fun PreviewDialog(chunks: List<MapsLauncher.PreviewChunk>, onDismiss: () -> Unit, onOpen: (MapsLauncher.PreviewChunk) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PRColors.Surface,
        title = { Text("Preview route", style = PRType.Title) },
        text = {
            Column {
                Text("Google Maps shows up to 10 stops per link.", style = PRType.Caption)
                chunks.forEach { c -> LinkButton("Stops ${c.fromIndex} to ${c.toIndex}", onClick = { onOpen(c) }, inline = true) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", style = PRType.Headline.copy(color = PRColors.SkyInk)) } },
    )
}

/**
 * Full-screen signature pad. The signature is saved as a PNG in app-private storage
 * (deleted by Undo and by Clear day).
 */
@Composable
fun SignatureDialog(stop: Stop, signatureDir: File, onDismiss: () -> Unit, onSigned: (String) -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val ink = Color(0xFF1C1C1E)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(Spacing.m).background(PRColors.Surface, PRShapes.Card).padding(Spacing.l),
        ) {
            Text("Signature for #${stop.sequence ?: "?"}", style = PRType.Title)
            stop.codAmountCents?.takeIf { it > 0 }?.let {
                Text("Collect ${Format.money(it)}", style = PRType.Headline.copy(color = PRColors.SunshineInk))
            }
            Spacer(Modifier.height(Spacing.m))
            Canvas(
                Modifier.fillMaxWidth().height(260.dp)
                    .background(Color.White, PRShapes.Button)
                    .border(1.dp, PRColors.Divider, PRShapes.Button)
                    .onSizeChanged { size = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { current = listOf(it) },
                            onDrag = { change, _ -> current = current + change.position },
                            onDragEnd = {
                                strokes += current
                                current = emptyList()
                            },
                        )
                    },
            ) {
                (strokes + listOf(current)).forEach { pts ->
                    if (pts.size > 1) {
                        val path = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            pts.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path, ink, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            Text("Sign above", style = PRType.Caption, modifier = Modifier.padding(top = Spacing.xs))
            Spacer(Modifier.height(Spacing.m))
            PrimaryButton(
                "Save & deliver",
                enabled = strokes.isNotEmpty(),
                accent = Accent.Mint,
                onClick = { onSigned(saveSignature(strokes, size, signatureDir, stop.id).absolutePath) },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LinkButton("Cancel", onClick = onDismiss)
                LinkButton("Clear", onClick = { strokes.clear() })
            }
        }
    }
}

private fun saveSignature(strokes: List<List<Offset>>, size: IntSize, dir: File, stopId: String): File {
    dir.mkdirs()
    val bitmap = Bitmap.createBitmap(size.width.coerceAtLeast(1), size.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = Paint().apply {
        color = android.graphics.Color.BLACK
        strokeWidth = 6f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }
    strokes.forEach { pts ->
        for (i in 1 until pts.size) canvas.drawLine(pts[i - 1].x, pts[i - 1].y, pts[i].x, pts[i].y, paint)
    }
    val file = File(dir, "$stopId-${System.currentTimeMillis()}.png")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    return file
}

