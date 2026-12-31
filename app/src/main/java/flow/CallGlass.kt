package flow

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

/** Local coordinates use a 96-unit diameter. The neck starts underneath the portrait rim. */
internal fun DrawScope.glass(drop: Drop, tint: CallTint, level: Float, press: Float, enabled: Boolean, orbit: Boolean) {
    val dye = drop.dye
    val k = size.width / 160f
    translate(center.x, center.y) {
        scale(k, k, Offset.Zero) {
            val origin = Offset.Zero
            if (!enabled) {
                drawCircle(tint.key, 48f, origin)
                drawCircle(tint.mute.copy(.45f), 48f, origin, style = Stroke(1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))))
                return@scale
            }
            if (level > 0f && orbit) {
                rotate(atan2(drop.dy, drop.dx) * 180f / PI.toFloat(), origin) {
                    val end = -172f + 149f * level
                    val neck = Path().apply {
                        moveTo(-178f, -40f)
                        cubicTo(-137f, -7f, end - 38f, -8f, end, -34f)
                        lineTo(end, 34f)
                        cubicTo(end - 38f, 8f, -137f, 7f, -178f, 40f)
                        close()
                    }
                    drawPath(neck, Brush.horizontalGradient(listOf(dye.copy(.32f), dye), -178f, -23f), level)
                    drawLine(Color.White, Offset(-163f, -6f), Offset(end, -6f), 2f, alpha = .7f * level)
                }
            }
            val glow = max(level, press)
            drawCircle(Brush.radialGradient(.52f to dye.copy(.12f + .51f * glow), 1f to dye.copy(0f), center = origin, radius = 79f), 79f, origin)
            val base = if (tint.dark) tint.key else Color.White
            drawCircle(Brush.verticalGradient(listOf(base, base, lerp(base, dye, .19f + .32f * press)), -48f, 48f), 48f, origin)
            if (level > 0f) clipPath(Path().apply { addOval(Rect(origin, 47f)) }) {
                val y = 49f - 84f * level
                val wave = 7f + 4f * sin(level * 2f * PI.toFloat())
                val liquid = Path().apply {
                    moveTo(-49f, y)
                    cubicTo(-14f, y - wave, 12f, y + wave, 49f, y)
                    lineTo(49f, 50f); lineTo(-49f, 50f); close()
                }
                drawPath(liquid, Brush.verticalGradient(listOf(lerp(dye, Color.White, .24f), dye), y, 48f))
                drawPath(liquid, Color.White.copy(.63f), style = Stroke(2f))
                clipPath(liquid) {
                    drawCircle(Color.White.copy(.58f), 2.8f, Offset(-25f, 32f - 10f * level))
                    drawCircle(Color.White.copy(.47f), 2f, Offset(19f, 35f - 7f * level))
                    drawCircle(Color.White.copy(.54f), 1.7f, Offset(32f, 20f - 13f * level))
                    drawArc(Color.White.copy(.7f), 196f, 42f, false, Offset(-42f, -42f), Size(84f,84f), style = Stroke(3f, cap = StrokeCap.Round))
                }
            }
            drawCircle(lerp(dye.copy(.47f), Color.White, glow), 48f, origin, style = Stroke(1.6f + glow))
        }
    }
}
