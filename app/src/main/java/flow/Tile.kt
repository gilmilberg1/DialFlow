package flow

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.*
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*

@Composable
fun Tile(person: Person, options: Options, modifier: Modifier, perform: (Action) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateAsState()
    val haptic = LocalHapticFeedback.current
    val current by rememberUpdatedState(perform)
    var live by remember(person, options) { mutableStateOf<Reveal?>(null) }
    var returning by remember(person, options) { mutableStateOf<Reveal?>(null) }
    val rebound = remember { Animatable(1f) }
    LaunchedEffect(returning) {
        if (returning != null) {
            rebound.snapTo(1f)
            rebound.animateTo(0f, tween(GestureStyle.returnMs, easing = FastOutSlowInEasing))
            returning = null
        }
    }
    val frame = live ?: returning?.let { it.copy(progress = it.progress * rebound.value, armed = false) }
    val action = live?.let { options.mapping[it.direction] }
    val actions = Action.entries.filter { it != Action.None }.map { a ->
        CustomAccessibilityAction(stringResource(a.label)) { current(a); true }
    }
    Box(modifier.semantics {
        contentDescription = person.name
        customActions = actions
        onClick { current(Action.Menu); true }
    }.pointerInput(person, options, state) {
        if (state != Lifecycle.State.RESUMED) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            returning = null
            val reducer = GestureReducer(viewConfiguration.touchSlop / density, options.vertical)
            reducer.start()
            var buzzed = false
            var elapsed = 0L
            var moved = false
            fun preview() {
                live = reducer.reveal?.takeUnless { options.mapping[it.direction] == Action.None }
                if (!buzzed && reducer.phase == Phase.Armed && options.vibrate && live != null) {
                    buzzed = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
            try {
                while (true) {
                    val event = if (!moved && elapsed < HOLD_MS) withTimeoutOrNull(HOLD_MS - elapsed) { awaitPointerEvent() }
                        else awaitPointerEvent()
                    if (event == null) {
                        elapsed = HOLD_MS
                        reducer.move(0f, 0f, elapsed)
                        preview()
                        continue
                    }
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed || lifecycle.currentState != Lifecycle.State.RESUMED) break
                    elapsed = change.uptimeMillis - down.uptimeMillis
                    val d = change.position - down.position
                    if (d.getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved && !options.vertical && kotlin.math.abs(d.y) > kotlin.math.abs(d.x)) break
                    reducer.move(d.x / density, d.y / density, elapsed)
                    if (reducer.phase == Phase.Cancelled) break
                    if (moved) change.consume()
                    preview()
                    if (!change.pressed) {
                        change.consume()
                        reducer.release(elapsed)?.let { current(options.mapping.getValue(it)) }
                        break
                    }
                }
            } finally {
                returning = live
                live = null
                reducer.cancel()
            }
        }
    }, contentAlignment = Alignment.Center) {
        GesturePortrait(person, frame, frame?.let { options.mapping.getValue(it.direction) })
    }
    Text(if (action == null) person.name else stringResource(action.label),
        Modifier.padding(top = 8.dp), fontSize = listOf(13,15,18)[options.font].sp,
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
