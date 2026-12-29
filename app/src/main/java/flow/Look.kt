package flow

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.*

/**
 * Design tokens measured from docs/design/DialFlow_REFERENCE.png and GESTURE_REFERENCE.png.
 * Screens never hardcode a color. See DESIGN_SYSTEM.md for the sampling points.
 */
@Immutable
data class Look(
    val dark: Boolean,
    val canvasTop: Color, val canvasLow: Color,
    val card: Color, val chip: Color, val selected: Color, val button: Color, val buttonActive: Color,
    val bar: Color, val barLow: Color, val barEdge: Color,
    val line: Color, val wave: Color, val waveLight: Color,
    val ink: Color, val muted: Color, val accent: Color, val shadow: Color
)

val Cream = Look(
    dark = false,
    canvasTop = Color(0xfff9f2ea), canvasLow = Color(0xfff4eae0),
    card = Color(0xfffbf5ee), chip = Color(0xfffdf9f4), selected = Color(0xfff3e7d9),
    button = Color(0xfff1e7dd), buttonActive = Color(0xffead4b6),
    bar = Color(0xfff8f0e8), barLow = Color(0xfff1e7dd), barEdge = Color(0xfffffdfa),
    line = Color(0xffe9ddd0), wave = Color(0xffe6d0b2), waveLight = Color(0xfffdf8f1),
    ink = Color(0xff181411), muted = Color(0xff6a5e54), accent = Color(0xff80521a), shadow = Color(0xff8d6a42)
)

val Night = Look(
    dark = true,
    canvasTop = Color(0xff1f1a16), canvasLow = Color(0xff15110e),
    card = Color(0xff262019), chip = Color(0xff2d261f), selected = Color(0xff3a2f22),
    button = Color(0xff342c24), buttonActive = Color(0xff57442a),
    bar = Color(0xff282119), barLow = Color(0xff1d1813), barEdge = Color(0xff43382b),
    line = Color(0xff3a3128), wave = Color(0xff4a3a25), waveLight = Color(0xff2f2820),
    ink = Color(0xfff6ede3), muted = Color(0xffbcad9d), accent = Color(0xffe6b86f), shadow = Color.Black
)

val LocalLook = staticCompositionLocalOf { Cream }

/** Champagne gold shared by both themes. Kept flatter than the mockup, as the brief asks. */
object Gold {
    val light = Color(0xffdba95d)
    val mid = Color(0xffb88541)
    val deep = Color(0xff9e6e31)
    val fill = Brush.verticalGradient(listOf(Color(0xffd6a255), mid, deep))
    val ring = Brush.linearGradient(
        listOf(Color(0xfff2d597), Color(0xffd09a4c), Color(0xffeac27c), Color(0xffb57f3a)),
        Offset.Zero, Offset.Infinite
    )
    val ringLive = Color(0xfffff1d2)
    val ringHeld = Color(0xff8a5a1e)
}

/** Fill and rim of the round action buttons in the dialogs. */
@Immutable
data class Hue(val top: Color, val low: Color, val rim: Color)

fun Action.hue() = when (this) {
    Action.Chat -> Hue(Color(0xff3b9450), Color(0xff0f4a20), Color(0xff6ccf7c))
    Action.Call -> Hue(Color(0xff5c8a3a), Color(0xff1b3a15), Color(0xff83b856))
    Action.Sms -> Hue(Color(0xff66548a), Color(0xff2a2147), Color(0xff9a7dc6))
    else -> Hue(Color(0xffb27c3c), Color(0xff553619), Color(0xffdca35c))
}

/** Flat pill colors of the drag. White text on each keeps a 4.5:1 contrast. */
fun Action.solid() = when (this) {
    Action.Chat -> Color(0xff24803f)
    Action.Call -> Color(0xff44702a)
    Action.Sms -> Color(0xff5b4a86)
    else -> Color(0xff8a5a1e)
}

private val family = FontFamily(
    Font(R.font.noto_hebrew_400, FontWeight.Normal), Font(R.font.noto_hebrew_500, FontWeight.Medium),
    Font(R.font.noto_hebrew_600, FontWeight.SemiBold), Font(R.font.noto_hebrew_700, FontWeight.Bold)
)

private val type = Typography().run {
    fun TextStyle.ours(weight: FontWeight? = null) = copy(fontFamily = family, fontWeight = weight ?: fontWeight,
        letterSpacing = 0.sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    copy(
        headlineMedium = headlineMedium.ours(FontWeight.Bold).copy(fontSize = 24.sp, lineHeight = 30.sp),
        headlineSmall = headlineSmall.ours(FontWeight.SemiBold),
        titleLarge = titleLarge.ours(FontWeight.Bold), titleMedium = titleMedium.ours(FontWeight.SemiBold),
        titleSmall = titleSmall.ours(FontWeight.SemiBold),
        bodyLarge = bodyLarge.ours(), bodyMedium = bodyMedium.ours(), bodySmall = bodySmall.ours(),
        labelLarge = labelLarge.ours(FontWeight.SemiBold), labelMedium = labelMedium.ours(FontWeight.Medium),
        labelSmall = labelSmall.ours(FontWeight.Medium)
    )
}

@Composable
fun FlowTheme(dark: Boolean, content: @Composable () -> Unit) {
    val look = if (dark) Night else Cream
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = look.accent, onPrimary = if (dark) Color(0xff33220b) else Color.White,
        primaryContainer = look.buttonActive, onPrimaryContainer = look.ink,
        secondary = look.accent, secondaryContainer = look.selected, onSecondaryContainer = look.ink,
        background = look.canvasTop, onBackground = look.ink, surface = look.canvasTop, onSurface = look.ink,
        surfaceVariant = look.button, onSurfaceVariant = look.muted, surfaceTint = Color.Transparent,
        surfaceContainerLowest = look.card, surfaceContainerLow = look.card, surfaceContainer = look.card,
        surfaceContainerHigh = look.card, surfaceContainerHighest = look.button,
        outline = look.muted, outlineVariant = look.line
    )
    MaterialTheme(colorScheme = colors, typography = type) {
        CompositionLocalProvider(LocalLook provides look, LocalContentColor provides look.ink, content = content)
    }
}
