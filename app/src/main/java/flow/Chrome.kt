package flow

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

/** Height of the bar without the raised keypad button and without the system navigation inset. */
val BarHeight = 72.dp
private val Hump = 21.dp

/** Warm gradient with the two soft waves that rise behind the bottom bar in the reference. */
@Composable
fun Backdrop(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(modifier.fillMaxSize().drawWithCache {
        val w = size.width
        // The waves crest above the bar, wherever the system navigation puts it.
        val base = size.height - (BarHeight + Hump + inset + 46.dp).toPx()
        val h = 78.dp.toPx()
        fun wave(vararg p: Float) = Path().apply {
            moveTo(0f, base + h * p[0])
            cubicTo(w * p[1], base + h * p[2], w * p[3], base + h * p[4], w * p[5], base + h * p[6])
            cubicTo(w * p[7], base + h * p[8], w * p[9], base + h * p[10], w, base + h * p[11])
            lineTo(w, size.height); lineTo(0f, size.height); close()
        }
        val back = wave(.95f, .16f, 1.05f, .30f, .34f, .50f, .33f, .68f, .32f, .80f, 1.05f, -.05f)
        val front = wave(.0f, .18f, .28f, .28f, 1.05f, .46f, 1.10f, .66f, 1.12f, .84f, .95f, .42f)
        val fill = Brush.verticalGradient(listOf(look.canvasTop, look.canvasLow))
        val backFill = Brush.verticalGradient(listOf(look.wave.copy(alpha = .42f), look.wave.copy(alpha = .06f)), base, base + h * 1.4f)
        val frontFill = Brush.verticalGradient(listOf(look.waveLight.copy(alpha = .85f), look.waveLight.copy(alpha = .10f)), base, base + h * 1.5f)
        val edge = Stroke(1.dp.toPx())
        onDrawBehind {
            drawRect(fill)
            drawPath(back, backFill)
            drawPath(back, look.wave.copy(alpha = .35f), style = edge)
            drawPath(front, frontFill)
        }
    })
}

@Composable
fun Logo(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    // The mark reads left to right in both languages, as in the reference.
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.clearAndSetSemantics { contentDescription = "DialFlow"; heading() }.drawBehind {
            val u = size.height
            val swoosh = Path().apply {
                moveTo(-u * .04f, u * .52f)
                cubicTo(u * .10f, u * 1.02f, u * .72f, u * 1.22f, u * 1.42f, u * .98f)
                cubicTo(u * .92f, u * 1.02f, u * .40f, u * .92f, -u * .04f, u * .52f)
                close()
            }
            drawPath(swoosh, Brush.horizontalGradient(listOf(Color(0xffe9bd74), Color(0xffd29a48), Color(0x33d29a48)), 0f, u * 1.42f))
            val tail = Path().apply {
                moveTo(u * 1.2f, u * 1.06f)
                cubicTo(u * 2.3f, u * 1.30f, size.width * .84f, u * .96f, size.width + u * .10f, u * .02f)
            }
            drawPath(tail, Brush.horizontalGradient(listOf(Color(0x00d9ab66), Color(0x66d9ab66)), u * 1.2f, size.width), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        }, verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyphs.phone, null, Modifier.size(27.dp), tint = look.ink)
            Spacer(Modifier.width(4.dp))
            Text("DialFlow", fontWeight = FontWeight.Bold, fontSize = 25.sp, maxLines = 1, softWrap = false)
        }
    }
}

/** Header row: optional leading and trailing icon around a centered title. */
@Composable
fun Header(leading: @Composable () -> Unit = {}, trailing: @Composable () -> Unit = {}, title: @Composable () -> Unit) {
    val low = LocalConfiguration.current.screenHeightDp < 480
    Box(Modifier.fillMaxWidth().padding(top = if (low) 0.dp else 8.dp).heightIn(min = if (low) 48.dp else 64.dp).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart)) { leading() }
        title()
        Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
    }
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() },
    style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
fun GlyphButton(icon: ImageVector, label: String, onClick: () -> Unit) =
    IconButton(onClick) { Icon(icon, label, Modifier.size(23.dp), tint = LocalLook.current.ink) }

fun Modifier.soft(elevation: Dp, shape: Shape, look: Look) =
    shadow(elevation, shape, ambientColor = look.shadow.copy(alpha = .45f), spotColor = look.shadow.copy(alpha = .55f))

/** Pill used for groups and choices. The visual is 36 dp inside a 48 dp touch target. */
@Composable
fun Pill(selected: Boolean, text: String, icon: ImageVector? = null, tint: Color = Color.Unspecified,
         modifier: Modifier = Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    val ink = if (selected) Color.White else look.ink
    Box(modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
        .selectable(selected, remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center, propagateMinConstraints = true) {
        Row(Modifier.padding(vertical = 6.dp).soft(if (selected) 5.dp else 4.dp, CircleShape, look)
            .background(if (selected) Gold.fill else SolidColor(look.chip), CircleShape)
            .border(1.dp, if (selected) Color(0x55ffe3b0) else look.barEdge.copy(alpha = .7f), CircleShape)
            .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = if (selected) ink else tint)
            Text(text, color = ink, style = MaterialTheme.typography.labelLarge, fontSize = 14.sp, maxLines = 1)
        }
    }
}

@Composable
fun GoldButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 48.dp).soft(6.dp, CircleShape, LocalLook.current).clip(CircleShape).background(Gold.fill)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 26.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

private class BarShape(private val hump: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = with(density) {
        Outline.Generic(barPath(size, hump.toPx(), 22.dp.toPx(), 34.dp.toPx(), 34.dp.toPx()))
    }
}

private fun barPath(size: Size, rise: Float, corner: Float, half: Float, ease: Float) = Path().apply {
    val c = size.width / 2
    moveTo(0f, rise + corner)
    quadraticTo(0f, rise, corner, rise)
    lineTo(c - half - ease, rise)
    cubicTo(c - half, rise, c - half * .72f, 0f, c, 0f)
    cubicTo(c + half * .72f, 0f, c + half, rise, c + half + ease, rise)
    lineTo(size.width - corner, rise)
    quadraticTo(size.width, rise, size.width, rise + corner)
    lineTo(size.width, size.height); lineTo(0f, size.height); close()
}

/**
 * Bottom bar from GESTURE_REFERENCE.png, panel 1. That panel omits call history, which DialFlow does not have,
 * and keeps the remaining items at their original five-column positions.
 */
@Composable
fun BottomBar(page: Page, modifier: Modifier = Modifier, go: (Page) -> Unit) {
    val look = LocalLook.current
    val shape = remember { BarShape(Hump) }
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().soft(14.dp, shape, look)
            .background(Brush.verticalGradient(listOf(look.bar, look.barLow)), shape).border(1.dp, look.barEdge, shape))
        // Five narrow slots: labels follow the system text size up to the point where they would collide.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1.12f))) { Row(Modifier.fillMaxWidth().padding(top = Hump)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .height(BarHeight).padding(horizontal = 4.dp).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            BarItem(page == Page.Favorites, Page.Favorites, Glyphs.star, Glyphs.starFull, Modifier.weight(1f), go)
            BarItem(page == Page.Contacts, Page.Contacts, Glyphs.people, Glyphs.peopleFull, Modifier.weight(1f), go)
            Spacer(Modifier.weight(1.1f))
            Spacer(Modifier.weight(1f))
            BarItem(page == Page.Settings, Page.Settings, Glyphs.gear, Glyphs.gear, Modifier.weight(1f), go)
        } }
        val label = stringResource(R.string.keypad)
        Box(Modifier.align(Alignment.TopCenter).padding(top = 11.dp).size(67.dp).soft(8.dp, CircleShape, look)
            .background(Gold.fill, CircleShape).border(1.dp, Color(0x77ffe6b8), CircleShape).clip(CircleShape)
            .selectable(page == Page.Keypad, role = Role.Tab) { go(Page.Keypad) }
            .semantics { contentDescription = label }
            .drawBehind {
                val step = 8.6.dp.toPx()
                val r = 2.9.dp.toPx()
                val top = center.y - step * 1.5f
                for (row in 0..2) for (col in -1..1) drawCircle(Color.White, r, Offset(center.x + col * step, top + row * step))
                drawCircle(Color.White, r, Offset(center.x, top + 3 * step))
            })
    }
}

@Composable
private fun BarItem(on: Boolean, page: Page, icon: ImageVector, full: ImageVector, modifier: Modifier, go: (Page) -> Unit) {
    val look = LocalLook.current
    val tint by animateColorAsState(when { !on -> look.ink; page == Page.Contacts -> look.ink; else -> look.accent }, label = "tab")
    Column(modifier.fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { go(page) },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(if (on) full else icon, null, Modifier.size(27.dp), tint = tint)
        Text(stringResource(page.label), Modifier.padding(top = 4.dp), color = if (on) tint else look.muted, fontSize = 13.sp,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
    }
}
