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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

/** Position a person takes when the finger is over [column] of [row]. Beyond the end means last. */
fun landing(row: Int, column: Int, columns: Int, count: Int) = (row * columns + column.coerceIn(0, columns - 1)).coerceIn(0, maxOf(0, count - 1))

/**
 * Live reordering of the visible favorites. While a person is carried the others make room at once, and the order is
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
    var mirrored = false
    var finger = Offset.Zero
        private set
    var frame: LayoutCoordinates? = null

    fun take(key: String) { finger = Offset.Zero; held = key; order = keys }

    fun over(root: Offset) {
        finger = root
        val key = held ?: return
        val now = order ?: return
        val box = frame?.takeIf { it.isAttached } ?: return
        val at = box.windowless(root)
        val info = grid.layoutInfo
        val y = at.y - info.beforeContentPadding
        val line = info.visibleItemsInfo.minByOrNull { item ->
            if (y >= item.offset.y && y < item.offset.y + item.size.height) 0f
            else minOf(kotlin.math.abs(y - item.offset.y), kotlin.math.abs(y - item.offset.y - item.size.height))
        } ?: return
        val step = box.size.width / columns
        val column = (at.x / step).toInt().coerceIn(0, columns - 1).let { if (mirrored) columns - 1 - it else it }
        val target = landing(line.row, column, columns, now.size)
        if (now.getOrNull(target) == key) return
        // Without this the grid would follow its first item when that one moves away.
        grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        order = now.toMutableList().apply { remove(key); add(target, key) }
    }

    fun drop() {
        held = null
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
fun FavoritesGrid(people: List<Person>, options: Options, editing: Boolean, modifier: Modifier, save: (List<String>) -> Unit, perform: (Action, Person) -> Unit) {
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val stage = LocalStage.current
    val density = LocalDensity.current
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
        // Carrying someone to the edge brings the hidden rows closer.
        LaunchedEffect(shuffle.held) {
            while (shuffle.held != null) {
                withFrameNanos {}
                val box = shuffle.frame?.takeIf { it.isAttached } ?: continue
                val y = shuffle.finger.y - box.localToRoot(Offset.Zero).y
                val zone = with(density) { 44.dp.toPx() }
                val low = height - with(density) { bottom.toPx() }
                val speed = with(density) { 7.dp.toPx() }
                val by = when { shuffle.finger == Offset.Zero -> 0f; y < zone -> -speed; y > low -> speed; else -> 0f }
                if (by != 0f && state.scrollBy(by) != 0f) shuffle.over(shuffle.finger)
            }
        }
        val earlier = stringResource(R.string.earlier)
        val later = stringResource(R.string.later)
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize().fadesUnder().onPlaced { shuffle.frame = it }, state,
            PaddingValues(top = 16.dp, bottom = bottom + 8.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
            itemsIndexed(shown, key = { _, p -> p.key }) { index, p ->
                val room = if (shuffle.held == p.key || stage.session?.person?.key == p.key) Modifier
                    else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = spring(dampingRatio = .8f, stiffness = 380f))
                Column(room.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val avatar = Modifier.size(face)
                    if (editing) {
                        val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
                        Avatar(p, avatar.onPlaced { place[0] = it }.semantics {
                            contentDescription = p.name
                            customActions = shuffle.steps(p.key, earlier, later)
                        }.yields(stage, p.key, slot = true).pointerInput(p) {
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
                        Name(p, options)
                        Row(Modifier.height(40.dp)) {
                            IconButton({ shuffle.nudge(p.key, -1) }, enabled = index > 0) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, earlier, tint = LocalLook.current.muted.copy(alpha = if (index > 0) 1f else .3f))
                            }
                            if (columns <= 3) IconButton({ shuffle.nudge(p.key, 1) }, enabled = index < shown.lastIndex) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, later, tint = LocalLook.current.muted.copy(alpha = if (index < shown.lastIndex) 1f else .3f))
                            }
                        }
                    } else Tile(p, options, avatar, shuffle) { perform(it, p) }
                }
            }
        }
    }
}
