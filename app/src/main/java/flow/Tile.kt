package flow

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*

/** One favorite. The photo is the gesture surface, the name below it stays free for scrolling. */
@Composable
fun Tile(person: Person, options: Options, modifier: Modifier, perform: (Action) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateAsState()
    val haptic = LocalHapticFeedback.current
    val stage = LocalStage.current
    val current by rememberUpdatedState(perform)
    var pressed by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(stiffness = 900f), label = "press")
    val hold by animateFloatAsState(if (held) 1f else 0f, spring(stiffness = 900f), label = "hold")
    val actions = Action.entries.filter { it != Action.None }.map { a ->
        CustomAccessibilityAction(stringResource(a.label)) { current(a); true }
    }
    Box(modifier.onPlaced { place[0] = it }.semantics {
        contentDescription = person.name
        customActions = actions
        onClick { current(Action.Menu); true }
    }.pointerInput(person, options, state) {
        if (state != Lifecycle.State.RESUMED) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            val reducer = GestureReducer(viewConfiguration.touchSlop / density, options.vertical)
            reducer.start()
            pressed = true
            var armed: Motion? = null
            var elapsed = 0L
            var moved = false
            var opened = false
            var done = false
            fun preview(displacement: Offset) {
                val frame = reducer.reveal?.takeUnless { options.mapping[it.direction] == Action.None }
                held = frame?.direction == Motion.Hold
                if (opened) stage.drag(displacement, frame)
                val now = frame?.takeIf { it.armed }?.direction
                // One pulse per crossing into an armed state, driven by the reducer and never by an animation.
                if (now != null && now != armed && options.vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                armed = now
            }
            try {
                while (true) {
                    val event = if (!moved && elapsed < HOLD_MS) withTimeoutOrNull(HOLD_MS - elapsed) { awaitPointerEvent() }
                        else awaitPointerEvent()
                    if (event == null) {
                        elapsed = HOLD_MS
                        reducer.move(0f, 0f, elapsed)
                        preview(Offset.Zero)
                        continue
                    }
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed || lifecycle.currentState != Lifecycle.State.RESUMED) break
                    elapsed = change.uptimeMillis - down.uptimeMillis
                    val d = change.position - down.position
                    if (d.getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved && !opened && !options.vertical && kotlin.math.abs(d.y) > kotlin.math.abs(d.x)) break
                    reducer.move(d.x / density, d.y / density, elapsed)
                    if (reducer.phase == Phase.Cancelled) break
                    if (moved) {
                        change.consume()
                        val at = place[0]?.takeIf { it.isAttached }
                        if (!opened && at != null) {
                            val origin = at.localToRoot(Offset(at.size.width / 2f, at.size.height / 2f))
                            stage.open(Session(person, origin, at.size.width.toFloat(), options.mapping))
                            opened = true
                        }
                    }
                    if (!change.pressed) {
                        change.consume()
                        reducer.release(elapsed)?.let {
                            val action = options.mapping.getValue(it)
                            done = action != Action.None
                            current(action)
                        }
                        break
                    }
                    preview(d)
                }
            } finally {
                pressed = false
                held = false
                reducer.cancel()
                if (opened) stage.close(done)
            }
        }
    }, contentAlignment = Alignment.Center) {
        // The slot keeps its size while the picture is under the finger.
        Portrait(person, Modifier.fillMaxWidth().yields(stage, person.key, slot = true).graphicsLayer {
            scaleX = 1f - .03f * press
            scaleY = scaleX
        }, live = hold)
    }
    Text(person.name, Modifier.padding(top = 7.dp).yields(stage, person.key, slot = false), fontSize = listOf(15, 18, 21)[options.font].sp,
        lineHeight = listOf(20, 24, 28)[options.font].sp, fontWeight = FontWeight.SemiBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

// Sibling tiles may receive disjoint pointer streams. Cancel the entire sequence at their common ancestor.
fun Modifier.singleTouch() = pointerInput(Unit) {
    awaitPointerEventScope {
        var blocked = false
        while (true) {
            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
            if (changes.size > 1) blocked = true
            if (blocked) changes.forEach { it.consume() }
            if (changes.none { it.pressed }) blocked = false
        }
    }
}
