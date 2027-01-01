package flow

import android.content.*
import android.content.pm.PackageManager
import android.graphics.drawable.AdaptiveIconDrawable
import android.util.Log
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlin.math.*

/**
 * The icons to choose from, drawn in docs/design/icons. Each is a door of its own into the same app ([door], an alias in
 * the manifest), and only one of them is open. The first keeps the name that the app's only door has had since 0.1, so
 * that an icon on somebody's home screen stays where it is when this version comes.
 */
enum class AppIcon(val door: String, val label: Int, val art: Int) {
    Ball("flow.MainActivity", R.string.icon_ball, R.mipmap.launcher),
    Handset("flow.IconHandset", R.string.icon_handset, R.mipmap.launcher_handset),
    Bridge("flow.IconBridge", R.string.icon_bridge, R.mipmap.launcher_bridge),
    Ring("flow.IconRing", R.string.icon_ring, R.mipmap.launcher_ring),
    Line("flow.IconLine", R.string.icon_line, R.mipmap.launcher_line);

    companion object {
        /** What the phone shows now. */
        fun now(context: Context): AppIcon = entries.find { open(context, it) } ?: Ball
        private fun open(context: Context, icon: AppIcon) = when (context.packageManager.getComponentEnabledSetting(ComponentName(context, icon.door))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == Ball
            else -> false
        }
        /** The new door opens before the old one closes. There is never a moment without one. */
        fun put(context: Context, icon: AppIcon) {
            fun set(one: AppIcon, on: Boolean) = context.packageManager.setComponentEnabledSetting(ComponentName(context, one.door),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            if (now(context) == icon && entries.count { open(context, it) } == 1) return
            set(icon, true)
            entries.forEach { if (it != icon && open(context, it)) set(it, false) }
        }

        /**
         * The choice waits here until the app is left, because Android closes an app whose door is shut under it. Never
         * during a call.
         */
        @Volatile private var wish: AppIcon? = null
        fun wish(icon: AppIcon) { wish = icon }
        fun settle(context: Context) {
            val icon = wish ?: return
            if (Desk.board.value.live) return
            try { put(context, icon); wish = null } catch (e: RuntimeException) { Log.w("DialFlowIcon", "the icon stays", e) }
        }
    }
}

/** An icon as a launcher cuts it, in a soft square. */
@Composable
private fun rememberArt(icon: AppIcon, side: Dp): ImageBitmap? {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { side.roundToPx() }
    return remember(icon, px) {
        try {
            val drawable = context.getDrawable(icon.art) ?: return@remember null
            val out = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            // The layers are half as large again as what is seen of them.
            val more = (px * AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
            if (drawable is AdaptiveIconDrawable) listOf(drawable.background, drawable.foreground).forEach { it?.setBounds(-more, -more, px + more, px + more); it?.draw(canvas) }
            else { drawable.setBounds(0, 0, px, px); drawable.draw(canvas) }
            out.asImageBitmap()
        } catch (_: RuntimeException) { null }
    }
}

/** The row of icons in the settings. The green frame flows from the old one to the new one like the dip in the bar. */
@Composable
fun IconPicker() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by remember { context.store.data }.collectAsStateWithLifecycle(null)
    val first = remember { AppIcon.now(context) }
    val chosen = AppIcon.entries.find { it.name == prefs?.get(ICON) } ?: first
    // A choice whose turn has not come yet, for instance because the phone was switched off, still counts.
    LaunchedEffect(chosen) { if (chosen != AppIcon.now(context)) AppIcon.wish(chosen) }
    IconRow(chosen) { icon -> AppIcon.wish(icon); scope.launch { context.store.edit { it[ICON] = icon.name } } }
}
val ICON = stringPreferencesKey("icon")

@Composable
internal fun IconRow(chosen: AppIcon, choose: (AppIcon) -> Unit) {
    val look = LocalLook.current
    val icons = AppIcon.entries
    val side = 50.dp
    val goal = chosen.ordinal.toFloat()
    // Both ends of the frame go to the same place at a different pace, so it stretches on the way and closes again.
    val quick by animateFloatAsState(goal, spring(dampingRatio = .74f, stiffness = 300f), label = "quick")
    val slow by animateFloatAsState(goal, spring(dampingRatio = .82f, stiffness = 110f), label = "slow")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).selectableGroup().drawBehind {
        fun x(n: Float) = size.width / icons.size * (n + .5f).let { if (rtl) icons.size - it else it }
        val half = side.toPx() / 2 + 5.dp.toPx()
        val a = min(x(quick), x(slow)) - half; val b = max(x(quick), x(slow)) + half
        // Liquid that is stretched gets thinner.
        val thin = (1f - (b - a - 2 * half) / size.width * .5f).coerceIn(.7f, 1f)
        val high = 2 * half * thin
        val box = Size(b - a, high); val at = Offset(a, size.height / 2 - high / 2); val round = CornerRadius(min(high / 2, 19.dp.toPx()))
        drawRoundRect(look.chosen, at, box, round, alpha = if (look.dark) .55f else .6f)
        drawRoundRect(look.leaf, at, box, round, style = Stroke(1.8.dp.toPx()))
    }, verticalAlignment = Alignment.CenterVertically) {
        icons.forEach { icon ->
            val on = icon == chosen
            val source = remember { MutableInteractionSource() }
            val lift by animateFloatAsState(if (on) 1f else .9f, spring(dampingRatio = .55f, stiffness = 320f), label = "lift")
            val name = stringResource(icon.label)
            Box(Modifier.weight(1f).height(72.dp).gives(source).selectable(on, source, null, role = Role.RadioButton) { choose(icon) }.semantics { contentDescription = name }, Alignment.Center) {
                val shape = RoundedCornerShape(15.dp)
                Box(Modifier.size(side).graphicsLayer { scaleX = lift; scaleY = lift }.soft(3.dp, shape, look).clip(shape).background(Color(0xfff4f3ee))) {
                    rememberArt(icon, side)?.let { Image(it, null, Modifier.fillMaxSize()) }
                }
                Mark(on, Modifier.align(Alignment.Center).offset(x = 19.dp, y = 19.dp).graphicsLayer { val s = ((lift - .9f) * 10f).coerceIn(0f, 1.15f); scaleX = s * .84f; scaleY = s * .84f; alpha = s.coerceAtMost(1f) })
            }
        }
    }
    AnimatedContent(chosen, Modifier.fillMaxWidth(), { (fadeIn(tween(220, 70)) + slideInVertically(tween(260, 50)) { it / 3 }) togetherWith fadeOut(tween(110)) }, Alignment.Center, label = "name") { icon ->
        Text(stringResource(icon.label), Modifier.fillMaxWidth(), fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
    }
    Text(stringResource(R.string.icon_info), Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), color = look.muted, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
}
