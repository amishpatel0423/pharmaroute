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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pharmaroute.data.FailReason
import com.pharmaroute.data.Stop
import com.pharmaroute.platform.MapsLauncher
import com.pharmaroute.ui.common.Format
import java.io.File

@Composable
fun FailDialog(stop: Stop, onDismiss: () -> Unit, onConfirm: (FailReason, String?) -> Unit) {
    var reason by remember { mutableStateOf(FailReason.NO_ANSWER) }
    var other by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Why did #${stop.sequence ?: "?"} fail?") },
        text = {
            Column {
                FailReason.entries.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = reason == r, onClick = { reason = r }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = reason == r, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(r.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (reason == FailReason.OTHER) {
                    OutlinedTextField(
                        value = other,
                        onValueChange = { other = it },
                        label = { Text("What happened? (stays on this phone)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(reason, other.ifBlank { null }) }) { Text("Mark failed") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun CodDialog(stop: Stop, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Collect ${Format.money(stop.codAmountCents ?: 0)}") },
        text = { Text("Confirm you collected the payment before marking this stop delivered.") },
        confirmButton = { Button(onClick = onConfirm) { Text("Collected, deliver") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { Button(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun PreviewDialog(chunks: List<MapsLauncher.PreviewChunk>, onDismiss: () -> Unit, onOpen: (MapsLauncher.PreviewChunk) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Preview route") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Google Maps shows up to 10 stops per link.")
                chunks.forEach { c ->
                    OutlinedButton(onClick = { onOpen(c) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Stops ${c.fromIndex} to ${c.toIndex}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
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
    val ink = Color(0xFF0D1B2A)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Signature for #${stop.sequence ?: "?"}", style = MaterialTheme.typography.titleLarge)
                stop.codAmountCents?.takeIf { it > 0 }?.let {
                    Text("Collect ${Format.money(it)}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                Canvas(
                    Modifier.fillMaxWidth().height(260.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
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
                Text("Sign above", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 52.dp)) { Text("Cancel") }
                    OutlinedButton(onClick = { strokes.clear() }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Clear") }
                    Spacer(Modifier.weight(1f))
                    Button(
                        enabled = strokes.isNotEmpty(),
                        modifier = Modifier.heightIn(min = 52.dp),
                        onClick = {
                            val file = saveSignature(strokes, size, signatureDir, stop.id)
                            onSigned(file.absolutePath)
                        },
                    ) { Text("Save & deliver") }
                }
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
