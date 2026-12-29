package flow

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt
import kotlinx.coroutines.*

/** The picture that was picked up. Coordinates are root pixels and never mirrored. */
@Immutable
class Session(val person: Person, val origin: Offset, val diameter: Float, val mapping: Map<Motion, Action>)

/**
 * Appearance of one drag: the picture under the finger, the pill that names the action, and how far everyone else
 * fades. All of it derives from the finger's displacement. It cannot dispatch an action.
 */
@Stable
class Stage(private val scope: CoroutineScope) {
    var session by mutableStateOf<Session?>(null)
        private set
    var reveal by mutableStateOf<Reveal?>(null)
        private set
    private var travel by mutableStateOf(Offset.Zero)
    // Touch slop is already behind the finger when a drag starts. This closes that gap without a jump.
    private val catchUp = Animatable(1f)
    private var moving: Job? = null
    /** Opacity of the pill, 1 during the drag. */
    val presence = Animatable(1f)

    /** Displacement of the picture in pixels. */
    val offset get() = travel * catchUp.value

    /** Opacity taken from the other people, from 0 to [FADE]. */
    fun fade(density: Float) = if (session == null) 0f else FADE * ease((offset.getDistance() / density - 8f) / (ARM_DP - 8f))

    fun open(next: Session) {
        moving?.cancel()
        session = next
        reveal = null
        travel = Offset.Zero
        moving = scope.launch {
            presence.snapTo(1f)
            catchUp.snapTo(0f)
            catchUp.animateTo(1f, tween(90, easing = LinearOutSlowInEasing))
        }
    }

    fun drag(displacement: Offset, frame: Reveal?) {
        if (session == null) return
        travel = displacement
        reveal = frame
    }

    /** The picture returns to its own place. After a [done] action the pill stays readable on the way. */
    fun close(done: Boolean) {
        if (session == null) return
        val from = offset
        moving?.cancel()
        if (!done) reveal = reveal?.copy(armed = false)
        moving = scope.launch {
            catchUp.snapTo(1f)
            travel = from
            launch { presence.animateTo(0f, tween(130, if (done) 90 else 0)) }
            animate(Offset.VectorConverter, from, Offset.Zero, animationSpec = spring(dampingRatio = .9f, stiffness = 500f)) { value, _ -> travel = value }
            reveal = null
            session = null
        }
    }

    private companion object { const val FADE = .45f }
}

private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

@Composable
fun rememberStage(): Stage {
    val scope = rememberCoroutineScope()
    return remember(scope) { Stage(scope) }
}

val LocalStage = staticCompositionLocalOf<Stage> { error("No stage") }

/** Fades a tile while someone else is dragged, and empties the slot of the one who is. [slot] marks the picture. */
fun Modifier.yields(stage: Stage, key: String, slot: Boolean) = layout { measurable, constraints ->
    // A translucent layer clips to its bounds, so it is a little larger than the picture to keep the soft shadow.
    val bleed = BLEED.roundToPx()
    val placeable = measurable.measure(constraints.offset(2 * bleed, 2 * bleed))
    layout(placeable.width - 2 * bleed, placeable.height - 2 * bleed) { placeable.place(-bleed, -bleed) }
}.graphicsLayer {
    val mine = stage.session?.person?.key == key
    alpha = if (mine) (if (slot) 0f else 1f) else 1f - stage.fade(density)
}.padding(BLEED)

private val BLEED = 14.dp

/** Keeps the whole picture visible. The finger may slide a little off its middle near an edge. */
fun keepInside(center: Offset, radius: Float, area: Rect) = Offset(
    if (area.width < 2 * radius) area.center.x else center.x.coerceIn(area.left + radius, area.right - radius),
    if (area.height < 2 * radius) area.center.y else center.y.coerceIn(area.top + radius, area.bottom - radius))

/**
 * Top left corner of the pill. It sits above the picture, where a hand never covers it, leans towards the
 * movement, and drops below the picture only when there is no room above.
 */
fun pillCorner(face: Offset, radius: Float, pill: Size, lean: Float, gap: Float, area: Rect): Offset {
    val x = (face.x + lean - pill.width / 2).coerceIn(area.left, maxOf(area.left, area.right - pill.width))
    val above = face.y - radius - gap - pill.height
    return Offset(x, if (above >= area.top) above else face.y + radius + gap)
}

@Composable
fun StageLayer(stage: Stage) {
    val session = stage.session ?: return
    val density = LocalDensity.current
    val safe = WindowInsets.safeDrawing
    // Positions are physical, so the layer itself is always laid out left to right.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val margin = with(density) { 8.dp.toPx() }
            val area = Rect(safe.getLeft(density, LayoutDirection.Ltr) + margin, safe.getTop(density) + margin,
                constraints.maxWidth - safe.getRight(density, LayoutDirection.Ltr) - margin, constraints.maxHeight - safe.getBottom(density) - margin)
            val radius = session.diameter / 2
            fun face() = keepInside(session.origin + stage.offset, radius, area)

            Portrait(session.person, Modifier.size(with(density) { session.diameter.toDp() }).graphicsLayer {
                val at = face()
                translationX = at.x - radius
                translationY = at.y - radius
            }.clearAndSetSemantics {})

            val reveal = stage.reveal ?: return@BoxWithConstraints
            val action = session.mapping[reveal.direction]?.takeIf { it != Action.None } ?: return@BoxWithConstraints
            val lean by animateFloatAsState(when (reveal.direction) { Motion.Right -> 1f; Motion.Left -> -1f; else -> 0f } * with(density) { 28.dp.toPx() },
                spring(stiffness = 900f), label = "lean")
            ActionPill(action, reveal, { stage.presence.value }, Modifier.layout { measurable, limits ->
                val pill = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                val at = pillCorner(face(), radius, Size(pill.width.toFloat(), pill.height.toFloat()), lean, 10.dp.toPx(), area)
                layout(limits.maxWidth, limits.maxHeight) { pill.place(at.x.roundToInt(), at.y.roundToInt()) }
            })
        }
    }
}

/** Pale with colored text while the finger is on its way, solid once letting go will act. */
@Composable
private fun ActionPill(action: Action, reveal: Reveal, presence: () -> Float, modifier: Modifier) {
    val look = LocalLook.current
    val solid = action.solid()
    val fill by animateColorAsState(if (reveal.armed) solid else look.chip, tween(110), label = "fill")
    val ink by animateColorAsState(if (reveal.armed) Color.White else if (look.dark) action.hue().rim else solid, tween(110), label = "ink")
    val pop by animateFloatAsState(if (reveal.armed) 1.06f else 1f, spring(dampingRatio = .7f, stiffness = 900f), label = "pop")
    Row(modifier.graphicsLayer {
        alpha = ease((reveal.progress - .08f) / .5f) * presence()
        scaleX = (.88f + .12f * ease(reveal.progress / .7f)) * pop
        scaleY = scaleX
    }.soft(4.dp, CircleShape, look).background(fill, CircleShape).height(38.dp).padding(start = 12.dp, end = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(action.glyph(), null, Modifier.size(20.dp), tint = ink)
        Text(stringResource(action.label), Modifier.semantics { if (reveal.armed) liveRegion = LiveRegionMode.Assertive },
            color = ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}
