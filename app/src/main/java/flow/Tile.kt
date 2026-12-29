package flow

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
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
    var hint by remember { mutableStateOf<Action?>(null) }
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
            val reducer = GestureReducer(viewConfiguration.touchSlop / density, options.vertical)
            reducer.start()
            var buzzed = false
            var elapsed = 0L
            var moved = false
            fun preview() {
                hint = reducer.motion?.let { options.mapping[it] }
                if (!buzzed && reducer.phase == Phase.Armed && options.vibrate && hint != Action.None) {
                    buzzed = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
            try {
                while (true) {
                    val event = if (!moved && elapsed < 500) withTimeoutOrNull(500 - elapsed) { awaitPointerEvent() }
                        else awaitPointerEvent()
                    if (event == null) {
                        elapsed = 500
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
            } finally { reducer.cancel(); hint = null }
        }
    }, contentAlignment = Alignment.Center) {
        Avatar(person, Modifier.fillMaxWidth())
        hint?.let { a ->
            Surface(Modifier.matchParentSize(), shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(when (a) {
                        Action.Call -> Icons.Default.Phone
                        Action.Sms -> Icons.Default.Email
                        Action.Chat -> Icons.AutoMirrored.Filled.Send
                        Action.Details -> Icons.Default.Person
                        Action.Menu -> Icons.Default.MoreVert
                        Action.None -> Icons.Default.Close
                    }, null)
                    Text(stringResource(a.label), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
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
