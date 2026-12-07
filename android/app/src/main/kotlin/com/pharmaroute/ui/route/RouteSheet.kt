package com.pharmaroute.ui.route

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import androidx.compose.foundation.gestures.animateTo
import kotlin.math.abs
import kotlin.math.roundToInt

/** Apple Maps-style snap points for the route sheet. */
enum class SheetStop { Peek, Half, Full }

/** Sheet anchors as y offsets of the sheet's top edge, from the top of the screen area. */
fun sheetAnchors(containerPx: Float, fullTopPx: Float, peekPx: Float): DraggableAnchors<SheetStop> {
    val peek = (containerPx - peekPx).coerceAtLeast(fullTopPx)
    val half = (containerPx * 0.48f).coerceIn(fullTopPx, peek)
    return DraggableAnchors {
        SheetStop.Full at fullTopPx
        SheetStop.Half at half
        SheetStop.Peek at peek
    }
}

/**
 * A three-position sheet over the map. Scrolling the list inside drags the sheet first (up to Full),
 * and dragging down at the top of the list drags the sheet down, as in Apple Maps.
 */
@Composable
fun RouteSheet(
    state: AnchoredDraggableState<SheetStop>,
    height: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val connection = remember(state) { sheetScrollConnection(state) }
    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(state)
    Box(
        modifier
            .offset { IntOffset(0, if (state.offset.isNaN()) 0 else state.offset.roundToInt()) }
            .fillMaxWidth()
            .height(height)
            // A very soft shadow so the white sheet separates from a light map.
            .shadow(16.dp, PRShapes.Sheet, clip = false, ambientColor = Color.Black.copy(alpha = 0.08f), spotColor = Color.Black.copy(alpha = 0.12f))
            .clip(PRShapes.Sheet)
            .background(PRColors.Surface)
            .nestedScroll(connection)
            .anchoredDraggable(state, Orientation.Vertical, flingBehavior = flingBehavior),
    ) {
        Column {
            // Drag handle
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 40.dp, height = 5.dp).clip(RoundedCornerShape(50)).background(PRColors.Divider))
            }
            content()
        }
    }
}

private fun sheetScrollConnection(state: AnchoredDraggableState<SheetStop>) = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val delta = available.y
        // Scrolling up: expand the sheet before the list scrolls.
        return if (delta < 0 && source == NestedScrollSource.UserInput) Offset(0f, state.dispatchRawDelta(delta)) else Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        // List is at the top and the finger keeps going down: collapse the sheet.
        if (source == NestedScrollSource.UserInput) Offset(0f, state.dispatchRawDelta(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        val toFling = available.y
        val current = state.offset
        val top = state.anchors.minPosition()
        return if (toFling < 0 && !current.isNaN() && current > top) {
            state.settleBy(toFling)
            available
        } else {
            Velocity.Zero
        }
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        state.settleBy(available.y)
        return available
    }
}

private const val FLING_PX_PER_SEC = 1000f

/** Snaps to the nearest stop, or to the next one in the fling direction for a quick flick. */
private suspend fun AnchoredDraggableState<SheetStop>.settleBy(velocity: Float) {
    val current = offset.takeUnless { it.isNaN() } ?: return
    val target = if (abs(velocity) > FLING_PX_PER_SEC) {
        // Positive velocity moves the sheet down (towards larger offsets).
        anchors.closestAnchor(current, velocity > 0)
    } else {
        anchors.closestAnchor(current)
    }
    target?.let { animateTo(it) }
}
