package app.multidrive.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull

/** What is being held in a list, and where the rows are. */
class DragState {
    internal val rows = mutableMapOf<String, Rect>()
    internal var origin = Offset.Zero
    internal var height = 0

    /** The row that was long-pressed. */
    var held by mutableStateOf<String?>(null)
        internal set

    /** True once the finger has travelled, which tells a drag from a plain long press. */
    var moving by mutableStateOf(false)
        internal set
    internal var pointer by mutableStateOf(Offset.Zero)

    /** The row under the finger. */
    val over: String? get() = if (!moving) null else rows.entries.firstOrNull { it.value.contains(pointer) }?.key
}

/** Marks a list row as something that can be picked up, or dropped on. */
@Composable
fun Modifier.dragRow(state: DragState, key: String): Modifier {
    DisposableEffect(state, key) { onDispose { state.rows.remove(key) } }
    return onGloballyPositioned { state.rows[key] = it.boundsInRoot() }
}

/**
 * Wraps a list whose rows can be long-pressed and dragged onto one another. The gesture is watched
 * here, not on the rows, so it survives the held row scrolling out of sight. Letting go without
 * moving calls [onLongPress]; dropping onto a row calls [onDrop] with both keys.
 */
@Composable
fun DragList(
    state: DragState,
    list: LazyListState,
    label: (String) -> String,
    onLongPress: (String) -> Unit,
    onDrop: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val longPress by rememberUpdatedState(onLongPress)
    val drop by rememberUpdatedState(onDrop)

    // Holding near the top or bottom scrolls, to reach folders that are out of sight.
    LaunchedEffect(state.moving) {
        while (state.moving) {
            withFrameNanos {}
            val y = state.pointer.y - state.origin.y
            val edge = state.height * 0.12f
            if (y < edge) list.scrollBy(-12f) else if (y > state.height - edge) list.scrollBy(12f)
        }
    }

    Box(
        modifier
            .onGloballyPositioned {
                state.origin = it.positionInRoot()
                state.height = it.size.height
            }
            .pointerInput(state) {
                awaitEachGesture {
                    // The initial pass sees events before the rows do, so a drag doesn't also click.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val start = down.position + state.origin
                    val key = state.rows.entries.firstOrNull { it.value.contains(start) }?.key
                        ?: return@awaitEachGesture
                    // Released or scrolled before the time is up: not a long press.
                    val abandoned = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == down.id } ?: break
                            val gone = !change.pressed ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            if (gone) break
                        }
                        true
                    }
                    if (abandoned == true) return@awaitEachGesture
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    state.held = key
                    state.pointer = start
                    var released = false
                    try {
                        while (!released) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            event.changes.forEach { it.consume() }
                            state.pointer = change.position + state.origin
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                state.moving = true
                            }
                            released = !change.pressed
                        }
                        if (released) {
                            val target = state.over
                            if (!state.moving) longPress(key) else if (target != null) drop(key, target)
                        }
                    } finally {
                        state.held = null
                        state.moving = false
                    }
                }
            },
    ) {
        content()
        val held = state.held
        if (held != null && state.moving) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = 8.dp,
                modifier = Modifier.offset {
                    val at = state.pointer - state.origin
                    // Above the finger, so it doesn't hide the folder underneath.
                    IntOffset(at.x.toInt() - 80.dp.roundToPx(), at.y.toInt() - 64.dp.roundToPx())
                },
            ) {
                Text(
                    label(held),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}
