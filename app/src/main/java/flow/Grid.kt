package flow

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

/** Stiffness of the glide into a freed place. The arc uses the same one, so both end together. */
private const val GLIDE = 240f

/**
 * Live reordering of the visible favorites. While a person is carried over someone else the two trade places, and the order is
 * saved only when the finger lets go. It is the user's own order, which the import from Android never touches.
 */
@Stable
class Shuffle(val grid: LazyGridState, val scope: CoroutineScope, private val save: (List<String>) -> Unit) {
    var keys by mutableStateOf<List<String>>(emptyList())
    /** Order shown instead of the stored one, from the first movement until the database has caught up. */
    var order by mutableStateOf<List<String>?>(null)
    var held by mutableStateOf<String?>(null)
        private set
    var columns = 1
    var gap = 0f
    var mirrored = false
    var finger = Offset.Zero
        private set
    var frame: LayoutCoordinates? = null
    /** Calm part of the grid. Beyond it the page scrolls: -1 up, 1 down. */
    var calm = 0f..Float.MAX_VALUE
    var push by mutableIntStateOf(0)
        private set

    /** Someone who just gave up their place sets off with this sideways speed in pixels per second. */
    class Kick(val speed: Offset)
    val kicks = mutableStateMapOf<String, Kick>()
    var face = 0f
    var tick: () -> Unit = {}

    fun take(key: String) { held = key; order = keys; kicks.clear() }

    fun over(root: Offset) {
        finger = root
        val key = held ?: return
        val now = order ?: return
        val box = frame?.takeIf { it.isAttached } ?: return
        val at = box.windowless(root)
        val info = grid.layoutInfo
        // Down only as far as the last favorite. What stands below the favorites is no place for them.
        val end = info.visibleItemsInfo.any { it.index == now.lastIndex && it.offset.y + it.size.height + info.beforeContentPadding <= calm.endInclusive }
        push = when { at.y < calm.start -> -1; at.y > calm.endInclusive && !end -> 1; else -> 0 }
        val y = at.y - info.beforeContentPadding
        val line = info.visibleItemsInfo.filter { it.index < now.size }.minByOrNull { item ->
            if (y >= item.offset.y && y < item.offset.y + item.size.height) 0f
            else minOf(kotlin.math.abs(y - item.offset.y), kotlin.math.abs(y - item.offset.y - item.size.height))
        } ?: return
        val step = box.size.width / columns.toFloat()
        val column = (at.x / step).toInt().coerceIn(0, columns - 1).let { if (mirrored) columns - 1 - it else it }
        val target = line.row * columns + column
        val from = now.indexOf(key)
        if (target == from || target !in now.indices) return
        // Only close to the other picture, so that crossing back and forth between two places never flickers.
        fun middle(index: Int) = Offset((index % columns).let { if (mirrored) columns - 1 - it else it } * step + step / 2, 0f)
        if ((Offset(at.x, y) - Offset(middle(target).x, line.offset.y + face / 2)).getDistance() > step * .42f) return
        // Without this the grid would follow its first item when that one moves away.
        grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        // The two trade places. Everyone else stays calm.
        val other = now[target]
        val way = Offset(middle(from).x - middle(target).x, (from / columns - target / columns) * (line.size.height + gap))
        // Up for a sideways way, towards the page for an upright one: a gentle arc, a sixth of the way high.
        val side = Offset(way.y, -way.x).let { if (it.y > 0 || (it.y == 0f && it.x * (box.size.width / 2 - middle(target).x) < 0)) -it else it }
        kicks[other] = Kick(side * (.17f * sqrt(GLIDE) * E.toFloat()))
        order = now.toMutableList().apply { this[target] = key; this[from] = other }
        tick()
    }

    fun drop() {
        held = null
        push = 0
        val next = order ?: return
        if (next == keys) order = null else save(next)
    }

    /** One step earlier or later, for screen readers and for the arrows of the arrange screen. */
    fun nudge(key: String, by: Int) {
        val next = keys.toMutableList()
        val from = next.indexOf(key)
        val to = from + by
        if (from < 0 || to !in next.indices) return
        next.removeAt(from); next.add(to, key)
        order = next
        save(next)
    }

    fun steps(key: String, earlier: String, later: String) = listOf(
        CustomAccessibilityAction(earlier) { nudge(key, -1); true }, CustomAccessibilityAction(later) { nudge(key, 1); true })
}

private fun LayoutCoordinates.windowless(root: Offset) = root - localToRoot(Offset.Zero)

@Composable
fun FavoritesGrid(people: List<Person>, options: Options, editing: Boolean, modifier: Modifier, save: (List<String>) -> Unit,
                  below: (@Composable () -> Unit)? = null, perform: (Action, Person) -> Unit) {
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val stage = LocalStage.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val bottom = LocalBottom.current
    val current by rememberUpdatedState(save)
    val shuffle = remember(state) { Shuffle(state, scope) { current(it) } }
    val stored = remember(people) { people.map { it.key } }
    shuffle.keys = stored
    shuffle.mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    LaunchedEffect(stored, shuffle.order, shuffle.held) {
        // The stored order normally arrives within a frame or two. If saving failed, the page goes back to the truth.
        if (shuffle.held == null && shuffle.order != null) { if (shuffle.order != stored) delay(1200); shuffle.order = null }
    }
    val byKey = remember(people) { people.associateBy { it.key } }
    val shown = shuffle.order?.mapNotNull { byKey[it] }?.takeIf { it.size == people.size } ?: people
    BoxWithConstraints(modifier) {
        // The setting describes a phone held upright. Wide windows add columns instead of blowing pictures up.
        val columns = maxOf(minOf(options.columns, ((maxWidth.value + 8) / 56).toInt().coerceAtLeast(1)), (maxWidth / 150.dp).toInt())
        shuffle.columns = columns
        val cell = maxWidth / columns
        val face = minOf(cell * listOf(.52f, .61f, .72f)[options.size], listOf(72, 92, 112)[options.size].dp)
        val gap = if (columns == 3) 30.dp else 22.dp
        val height = with(density) { maxHeight.toPx() }
        shuffle.face = with(density) { face.toPx() }
        shuffle.gap = with(density) { gap.toPx() }
        shuffle.tick = { if (options.vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        // Carrying someone to the edge brings the hidden rows closer.
        shuffle.calm = with(density) { 40.dp.toPx()..(height - (bottom - 16.dp).toPx()).coerceAtLeast(41.dp.toPx()) }
        LaunchedEffect(shuffle.push) {
            val speed = with(density) { 7.dp.toPx() } * shuffle.push
            while (speed != 0f && state.scrollBy(speed) != 0f) {
                shuffle.over(shuffle.finger)
                withFrameNanos {}
            }
        }
        LaunchedEffect(state) { snapshotFlow { state.isScrollInProgress }.collect { trace { "grid scrolls $it at ${state.firstVisibleItemIndex}, ${state.firstVisibleItemScrollOffset}" } } }
        val earlier = stringResource(R.string.earlier)
        val later = stringResource(R.string.later)
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize().fadesUnder().onPlaced { shuffle.frame = it }, state,
            PaddingValues(top = 16.dp, bottom = bottom + 16.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
            itemsIndexed(shown, key = { _, p -> p.key }) { index, p ->
                val room = if (shuffle.held == p.key || stage.session?.person?.key == p.key) Modifier
                    else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = spring(dampingRatio = .9f, stiffness = GLIDE))
                val bow = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
                val kick = shuffle.kicks[p.key]
                // The name waits until the picture has arrived, so that it does not run over other names.
                val named = remember { Animatable(1f) }
                LaunchedEffect(kick) { if (kick != null) {
                    launch { named.animateTo(0f, tween(70)); named.animateTo(1f, tween(160, delayMillis = 170)) }
                    bow.animateTo(Offset.Zero, spring(1f, GLIDE), kick.speed)
                } }
                Column(room.graphicsLayer { translationX = bow.value.x; translationY = bow.value.y }.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val avatar = Modifier.size(face)
                    if (editing) {
                        val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
                        Avatar(p, avatar.onPlaced { place[0] = it }.semantics {
                            contentDescription = p.name
                            customActions = shuffle.steps(p.key, earlier, later)
                        }.yields(stage, p.key).keeps(whole = true).pointerInput(p) {
                            fun root(at: Offset) = place[0]?.takeIf { it.isAttached }?.localToRoot(at)
                            fun middle() = root(Offset(size.width / 2f, size.height / 2f))
                            var from = Offset.Zero
                            fun put() {
                                shuffle.drop()
                                shuffle.scope.launch { withFrameNanos {}; withFrameNanos {}; stage.land(middle() ?: from) }
                            }
                            detectDragGestures(onDragStart = { at ->
                                from = root(at) ?: Offset.Zero
                                shuffle.take(p.key)
                                stage.raise(Session(p, middle() ?: from, size.width.toFloat(), options.mapping))
                            }, onDragCancel = ::put, onDragEnd = ::put) { change, _ ->
                                change.consume()
                                root(change.position)?.let { stage.carry(it - from); shuffle.over(it) }
                            }
                        })
                        Name(p, options, Modifier.graphicsLayer { alpha = named.value })
                        Row(Modifier.height(40.dp)) {
                            IconButton({ shuffle.nudge(p.key, -1) }, enabled = index > 0) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, earlier, tint = LocalLook.current.muted.copy(alpha = if (index > 0) 1f else .3f))
                            }
                            if (columns <= 3) IconButton({ shuffle.nudge(p.key, 1) }, enabled = index < shown.lastIndex) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, later, tint = LocalLook.current.muted.copy(alpha = if (index < shown.lastIndex) 1f else .3f))
                            }
                        }
                    } else Tile(p, options, face, shuffle, { named.value }) { perform(it, p) }
                }
            }
            // Never alone: the grid holds on to its first item, so people who arrive later would appear above the page.
            if (below != null && shown.isNotEmpty()) item("below", { GridItemSpan(maxLineSpan) }, "below") { below() }
        }
        Veil()
    }
}
