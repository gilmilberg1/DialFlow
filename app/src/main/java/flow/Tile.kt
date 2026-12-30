package flow

import android.util.Log
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*
import kotlin.math.*
import kotlinx.coroutines.*

private fun LayoutCoordinates.middle() = localToRoot(Offset(size.width / 2f, size.height / 2f))

/**
 * One favorite. The photo is the gesture surface, the name below it stays free for scrolling.
 * A tap calls, a drag chooses, a rest opens the ring, and a longer rest hands the person to [shuffle].
 */
@Composable
fun Tile(person: Person, options: Options, face: androidx.compose.ui.unit.Dp, shuffle: Shuffle, named: () -> Float = { 1f }, perform: (Action) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateAsState()
    val haptic = LocalHapticFeedback.current
    val stage = LocalStage.current
    val scope = rememberCoroutineScope()
    val look = LocalLook.current
    val width = LocalWindowInfo.current.containerSize.width
    val current by rememberUpdatedState(perform)
    var pressed by remember { mutableStateOf(false) }
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = .6f, stiffness = 800f), label = "press")
    val mapping = remember(options.mapping, person.chats) { options.mappingFor(person) }
    val actions = Action.entries.filter { it != Action.None && (it != Action.Chat || person.chats) }.map { a ->
        CustomAccessibilityAction(stringResource(a.label)) { current(a); true }
    } + shuffle.steps(person.key, stringResource(R.string.earlier), stringResource(R.string.later))
    // Beside the screen edge a pull must not become the system's back gesture.
    Box(Modifier.size(face).keeps(whole = true).systemGestureExclusion().onPlaced { place[0] = it }.semantics {
        contentDescription = person.name
        customActions = actions
        onClick { current(Action.Menu); true }
    }.pointerInput(person, options, state) {
        if (state != Lifecycle.State.RESUMED) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            trace { "tile down" }
            val at = place[0]?.takeIf { it.isAttached } ?: return@awaitEachGesture
            val start = at.localToRoot(down.position)
            val reducer = GestureReducer(viewConfiguration.touchSlop / density, options.vertical) { way ->
                // A person in an outer column has little room to the outside, so the way there is shorter.
                when (way) {
                    Motion.Left -> reach(at.middle().x / density, start.x / density)
                    Motion.Right -> reach((width - at.middle().x) / density, (width - start.x) / density)
                    else -> ARM_DP
                }
            }
            // The picture answers a short pull with the full way, so it looks the same in every column.
            fun shown(d: Offset) = Offset(d.x * ARM_DP / reducer.way(if (d.x > 0) Motion.Right else Motion.Left), d.y)
            reducer.start()
            pressed = true
            var armed: Motion? = null
            var elapsed = 0L
            var moved = false
            var opened = false
            var done = false
            fun session() = at.middle().let { home -> Session(person, stage.middle(home), at.size.width.toFloat(), mapping, nameSize(options), home) }
            fun preview(displacement: Offset) {
                if (reducer.phase == Phase.Lifted) {
                    if (stage.lifted) return
                    // Two pulses, clearly unlike the single one that arms an action.
                    if (options.vibrate) scope.launch { repeat(2) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); delay(110) } }
                    shuffle.take(person.key)
                    stage.raise(session(), hint = true)
                    opened = true
                    return
                }
                if (!opened && (moved || reducer.phase == Phase.Held)) {
                    stage.open(session(), rests = !moved)
                    if (moved) stage.follow()
                    opened = true
                }
                val frame = reducer.reveal?.takeUnless { mapping[it.direction] == Action.None }
                if (opened) stage.drag(if (moved) shown(displacement) else Offset.Zero, frame)
                val now = frame?.takeIf { it.armed }?.direction
                // One pulse per crossing into an armed state, driven by the reducer and never by an animation.
                if (now != null && now != armed && options.vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                armed = now
            }
            try {
                while (true) {
                    val next = when { moved || reducer.phase == Phase.Lifted -> null; elapsed < HOLD_MS -> HOLD_MS; elapsed < LIFT_MS -> LIFT_MS; else -> null }
                    val event = if (next != null) withTimeoutOrNull(next - elapsed) { awaitPointerEvent() } else awaitPointerEvent()
                    if (event == null) {
                        elapsed = next!!
                        reducer.move(0f, 0f, elapsed)
                        preview(Offset.Zero)
                        continue
                    }
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed || lifecycle.currentState != Lifecycle.State.RESUMED) {
                        trace { "tile lost it, consumed ${change.isConsumed}, ${lifecycle.currentState}" }
                        break
                    }
                    elapsed = change.uptimeMillis - down.uptimeMillis
                    // The slot itself moves while people are rearranged, so distances are taken in the window.
                    val finger = place[0]?.takeIf { it.isAttached }?.localToRoot(change.position) ?: break
                    val d = finger - start
                    if (reducer.phase == Phase.Lifted) {
                        change.consume()
                        if (!change.pressed) break
                        stage.carry(d)
                        shuffle.over(finger)
                        continue
                    }
                    if (d.getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved && !opened && !options.vertical && abs(d.y) > abs(d.x)) break
                    if (moved && opened && armed == null && reducer.phase == Phase.Held) stage.follow()
                    reducer.move(d.x / density, d.y / density, elapsed)
                    if (reducer.phase == Phase.Cancelled) break
                    if (moved || opened) change.consume()
                    if (!change.pressed) {
                        change.consume()
                        reducer.release(elapsed)?.let {
                            val action = mapping.getValue(it)
                            done = action != Action.None
                            current(action)
                        }
                        break
                    }
                    preview(d)
                }
            } finally {
                trace { "tile up, ${reducer.phase}, $armed, $done" }
                pressed = false
                if (reducer.phase == Phase.Lifted) {
                    shuffle.drop()
                    // The slot may still be on its way to its new place, one frame settles it.
                    shuffle.scope.launch { withFrameNanos {}; withFrameNanos {}; stage.land(place[0]?.takeIf { it.isAttached }?.middle() ?: start) }
                } else {
                    reducer.cancel()
                    if (opened) stage.close(done)
                }
            }
        }
    }, contentAlignment = Alignment.Center) {
        // The slot keeps its size while the picture is under the finger.
        Avatar(person, Modifier.fillMaxWidth().yields(stage, person.key).graphicsLayer {
            scaleX = 1f - .06f * press
            scaleY = scaleX
        }.drawWithContent { drawContent(); if (press > .01f) drawCircle(Color.Black, alpha = .07f * press.coerceIn(0f, 1f)) })
    }
    Name(person, options, Modifier.yields(stage, person.key, face / 2 + 17.dp).graphicsLayer { alpha = named() }, look.ink)
}

fun nameSize(options: Options) = listOf(13, 15, 18)[options.font]

@Composable
fun Name(person: Person, options: Options, modifier: Modifier = Modifier, color: Color = LocalLook.current.ink) =
    Text(person.name, modifier.padding(top = 7.dp), color = color, fontSize = nameSize(options).sp, lineHeight = (nameSize(options) + 5).sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)

// Sibling tiles may receive disjoint pointer streams. Cancel the entire sequence at their common ancestor.
fun Modifier.singleTouch() = pointerInput(Unit) {
    awaitPointerEventScope {
        var blocked = false
        while (true) {
            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
            if (changes.any { it.pressed != it.previousPressed }) trace { "page ${if (changes[0].pressed) "down" else "up"}, consumed ${changes[0].isConsumed}" }
            if (changes.size > 1) blocked = true
            if (blocked) changes.forEach { it.consume() }
            if (changes.none { it.pressed }) blocked = false
        }
    }
}

internal const val TOUCHES = "DialFlow"

/** Where touches go, for the emulator walk: `adb shell setprop log.tag.DialFlow DEBUG`. Silent otherwise, and never names anyone. */
internal inline fun trace(text: () -> String) { if (Log.isLoggable(TOUCHES, Log.DEBUG)) Log.d(TOUCHES, text()) }
