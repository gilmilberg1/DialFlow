package flow

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.*

/**
 * Design tokens sampled from the four images in docs/design/concept. Screens never hardcode a color.
 * The dark theme is ours, the concept does not draw one.
 */
@Immutable
data class Look(
    val dark: Boolean,
    val canvas: Color, val field: Color, val card: Color, val line: Color,
    val ink: Color, val soft: Color, val muted: Color,
    /** Quiet icons. Lighter than [muted], which has to stay readable as text. */
    val faint: Color,
    val accent: Color, val star: Color, val mint: Color, val pressed: Color,
    /** Frosted bottom bar: its surface, the slice behind the raised node, the hairline, and its round nodes. */
    val bar: Color, val behind: Color, val edge: Color, val node: Color,
    /** Orbital ring: the warm disc, the white lines and the dashed place the picture left. */
    val disc: Color, val orbit: Color, val dash: Color,
    val shadow: Color, val missed: Color,
    /** Controls, from docs/design/settings: a green that acts, its text on a card, the chosen mint, an empty track, and a warning. */
    val leaf: Color, val leafInk: Color, val chosen: Color, val track: Color, val danger: Color
)

val Day = Look(
    dark = false,
    canvas = Color(0xfff5f4ef), field = Color(0xffebeae5), card = Color(0xfffcfcfa), line = Color(0xffe7e5de),
    ink = Color(0xff0f1214), soft = Color(0xff464d4c), muted = Color(0xff6a6964), faint = Color(0xff7f7e7a),
    accent = Color(0xff1f7a4d), star = Color(0xff36a26b), mint = Color(0xffa9dfcb), pressed = Color(0xffe6ece6),
    bar = Color(0xfff9f9f8), behind = Color(0xffeeeeea), edge = Color.White, node = Color(0xfff4f1ee),
    disc = Color(0xffefe2cd), orbit = Color.White, dash = Color(0xffc6c7c3),
    shadow = Color(0xff4a4a40), missed = Color(0xffb93a32),
    leaf = Color(0xff219f50), leafInk = Color(0xff198541), chosen = Color(0xffb4f1d1), track = Color(0xffd9dbde), danger = Color(0xffdb2728)
)

val Night = Look(
    dark = true,
    canvas = Color(0xff121514), field = Color(0xff202524), card = Color(0xff1b201f), line = Color(0xff2b3230),
    ink = Color(0xfff2f5f3), soft = Color(0xffc7cfcb), muted = Color(0xff9ba5a1), faint = Color(0xff96a09c),
    accent = Color(0xff74d9a3), star = Color(0xff74d9a3), mint = Color(0xff2f7d60), pressed = Color(0xff28302d),
    bar = Color(0xff1d2221), behind = Color(0xff181c1b), edge = Color(0xff3b4442), node = Color(0xff2a302e),
    disc = Color(0xff2b2b25), orbit = Color(0xffaab5b0), dash = Color(0xff4c5552),
    shadow = Color.Black, missed = Color(0xffff8d84),
    leaf = Color(0xff35a663), leafInk = Color(0xff74d9a3), chosen = Color(0xff20503a), track = Color(0xff3c4643), danger = Color(0xffd94840)
)

val LocalLook = staticCompositionLocalOf { Day }

/** Every color one action needs: its pastel pill, its solid target and its label at the moment of release. */
@Immutable
data class Tone(val pale: Color, val ink: Color, val top: Color, val low: Color, val glow: Color, val tip: Color, val tipInk: Color)

private val dayTones = mapOf(
    Action.Chat to Tone(Color(0xffe6f6e9), Color(0xff3fa867), Color(0xff60ee84), Color(0xff22c556), Color(0xff8cf0aa), Color(0xfff1fdf5), Color(0xff14432b)),
    Action.Call to Tone(Color(0xffe7eef8), Color(0xff3d6791), Color(0xff8cc2f8), Color(0xff4a8edb), Color(0xff9cc6f5), Color(0xfff1f7fe), Color(0xff173a61)),
    Action.Sms to Tone(Color(0xfff3e9f6), Color(0xff83589b), Color(0xffd0a8e9), Color(0xffa06ac4), Color(0xffd6b1ec), Color(0xfffaf3fd), Color(0xff45255c)),
    Action.Menu to Tone(Color(0xfff1f1ee), Color(0xff6a7075), Color(0xffb9c0c4), Color(0xff828c92), Color(0xffc3cacc), Color(0xfff8f9f8), Color(0xff2f3639))
)
private val nightTones = mapOf(
    Action.Chat to Tone(Color(0xff1f3a2a), Color(0xff7fe3a4), Color(0xff4fd67a), Color(0xff1d9f4a), Color(0xff2f9a59), Color(0xff1e3528), Color(0xffd3f7e0)),
    Action.Call to Tone(Color(0xff1e3148), Color(0xff9cc6f5), Color(0xff5d9be0), Color(0xff2a66ad), Color(0xff336fae), Color(0xff1d2e43), Color(0xffd6e8fc)),
    Action.Sms to Tone(Color(0xff35243f), Color(0xffd6b1ec), Color(0xffb07fd0), Color(0xff784399), Color(0xff80509d), Color(0xff30213a), Color(0xfff0dffa)),
    Action.Menu to Tone(Color(0xff2b302f), Color(0xffc9d1cd), Color(0xff8b9599), Color(0xff586166), Color(0xff626c70), Color(0xff2a2f2e), Color(0xffe8edea))
)

/** Direction marks of the gesture dial in docs/design/settings. */
fun Look.mark(action: Action) = if (dark) tone(action).low else when (action) {
    Action.Chat -> Color(0xff55c281)
    Action.Call -> Color(0xff5295f0)
    Action.Sms -> Color(0xffad77f3)
    else -> Color(0xffaab1c1)
}

fun Look.tone(action: Action) = (if (dark) nightTones else dayTones).run { get(action) ?: getValue(Action.Menu) }

/** Soft grounds for people without a photo, in the four hues of the ring. */
fun Look.ground(name: String): Pair<Color, Color> {
    val t = tone(listOf(Action.Chat, Action.Call, Action.Sms, Action.Menu)[name.hashCode().mod(4)])
    return (if (dark) t.pale else lerp(t.pale, t.glow, .22f)) to t.ink
}

private val family = FontFamily(
    Font(R.font.noto_hebrew_400, FontWeight.Normal), Font(R.font.noto_hebrew_500, FontWeight.Medium),
    Font(R.font.noto_hebrew_600, FontWeight.SemiBold), Font(R.font.noto_hebrew_700, FontWeight.Bold)
)

private val type = Typography().run {
    fun TextStyle.ours(weight: FontWeight? = null) = copy(fontFamily = family, fontWeight = weight ?: fontWeight,
        letterSpacing = 0.sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    copy(
        headlineMedium = headlineMedium.ours(FontWeight.Normal).copy(fontSize = 26.sp, lineHeight = 34.sp),
        headlineSmall = headlineSmall.ours(FontWeight.Normal),
        titleLarge = titleLarge.ours(FontWeight.SemiBold), titleMedium = titleMedium.ours(FontWeight.Medium),
        titleSmall = titleSmall.ours(FontWeight.SemiBold),
        bodyLarge = bodyLarge.ours(), bodyMedium = bodyMedium.ours(), bodySmall = bodySmall.ours(),
        labelLarge = labelLarge.ours(FontWeight.Medium), labelMedium = labelMedium.ours(FontWeight.Medium),
        labelSmall = labelSmall.ours(FontWeight.Medium)
    )
}

@Composable
fun FlowTheme(dark: Boolean, content: @Composable () -> Unit) {
    val look = if (dark) Night else Day
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = look.accent, onPrimary = if (dark) Color(0xff06301b) else Color.White,
        primaryContainer = look.mint, onPrimaryContainer = look.ink,
        secondary = look.accent, secondaryContainer = look.pressed, onSecondaryContainer = look.ink,
        background = look.canvas, onBackground = look.ink, surface = look.canvas, onSurface = look.ink,
        surfaceVariant = look.field, onSurfaceVariant = look.muted, surfaceTint = Color.Transparent,
        surfaceContainerLowest = look.card, surfaceContainerLow = look.card, surfaceContainer = look.card,
        surfaceContainerHigh = look.card, surfaceContainerHighest = look.field,
        outline = look.faint, outlineVariant = look.line
    )
    MaterialTheme(colorScheme = colors, typography = type) {
        CompositionLocalProvider(LocalLook provides look, LocalContentColor provides look.ink,
            LocalTextStyle provides type.bodyLarge, content = content)
    }
}

internal enum class Drop(val dx: Float, val dy: Float, val dye: Color) {
    Add(-127f, -220f, Color(0xff30b6ba)),
    Hold(127f, -220f, Color(0xffdfa342)),
    Keys(-254f, 0f, Color(0xff9078e3)),
    Bluetooth(254f, 0f, Color(0xff508ff3)),
    Speaker(-127f, 220f, Color(0xff30b76c)),
    Mute(127f, 220f, Color(0xffef6165))
}
