package flow

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal object GestureStyle {
    const val returnMs = 210
    const val travel = .151f
    const val shrink = .34f
    const val badge = .38f
    val ring = 2.dp
    val chat = Color(0xff087c51)
    val call = Color(0xff256454)
    val sms = Color(0xff335d96)
    val other = Color(0xff695443)

    val conversation by lazy {
        ImageVector.Builder("Conversation", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f,21f)
                lineTo(4.3f,16.6f)
                curveTo(-.2f,8.5f,7.7f,-.1f,15.8f,3.4f)
                curveTo(25.9f,8f,20.5f,24.8f,7.6f,19.6f)
                close()
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(8.8f,7f)
                curveTo(5.1f,8.4f,9.3f,15.3f,14.4f,16.3f)
                curveTo(16.2f,16.6f,17.6f,14.6f,16.8f,13.9f)
                lineTo(14.4f,12.7f)
                lineTo(13.1f,14f)
                quadTo(10.7f,12.8f,10f,11f)
                lineTo(11.2f,9.8f)
                lineTo(10f,7.1f)
                close()
            }
        }.build()
    }
}

@Composable
internal fun GesturePortrait(person: Person, frame: Reveal?, action: Action?) {
    val p = frame?.progress ?: 0f
    val axis = when (frame?.direction) {
        Motion.Right -> Offset(1f,0f)
        Motion.Left -> Offset(-1f,0f)
        Motion.Down -> Offset(0f,1f)
        else -> Offset(0f,-1f)
    }
    val accent = when (action) {
        Action.Chat -> GestureStyle.chat
        Action.Call -> GestureStyle.call
        Action.Sms -> GestureStyle.sms
        else -> GestureStyle.other
    }
    val base = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape), contentAlignment = Alignment.Center) {
        if (frame != null) Spacer(Modifier.matchParentSize().background(lerp(base, accent, .16f)))
        Avatar(person, Modifier.fillMaxWidth().graphicsLayer {
            scaleX = 1f - GestureStyle.shrink * p
            scaleY = scaleX
            translationX = axis.x * size.width * GestureStyle.travel * p
            translationY = axis.y * size.height * GestureStyle.travel * p
        })
        if (frame != null && action != null) {
            val icon = when (action) {
                Action.Chat -> GestureStyle.conversation
                Action.Call -> Icons.Default.Phone
                Action.Sms -> Icons.Default.Email
                Action.Menu -> Icons.Default.MoreVert
                Action.Details -> Icons.Default.Person
                Action.None -> return@Box
            }
            val opacity = (p * 7f).coerceAtMost(1f)
            Box(Modifier.fillMaxWidth(GestureStyle.badge).aspectRatio(1f).graphicsLayer {
                val shift = (.365f - .101f * p) / GestureStyle.badge
                translationX = -axis.x * size.width * shift
                translationY = -axis.y * size.height * shift
                scaleX = .43f + .57f * p
                scaleY = scaleX
            }.background(accent.copy(alpha = opacity), CircleShape)
                .border(1.dp, base.copy(alpha = opacity), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.fillMaxSize(.73f), tint = Color.White.copy(alpha = opacity))
            }
            Canvas(Modifier.matchParentSize().padding(1.dp)) {
                val angle = when (frame.direction) {
                    Motion.Right -> 180f
                    Motion.Left -> 0f
                    Motion.Down -> -90f
                    else -> 90f
                }
                drawArc(if (frame.armed) accent else accent.copy(alpha = .72f),
                    angle - 180f * p, 360f * p, false,
                    style = Stroke(GestureStyle.ring.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}
