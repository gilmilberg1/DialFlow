package flow

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

/** Local coordinates use a 96-unit diameter. The neck starts underneath the portrait rim. */
internal fun DrawScope.glass(drop: Drop, tint: CallTint, level: Float, press: Float, enabled: Boolean, orbit: Boolean, time: Float? = null) {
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
                val phase = time?.let { it * 2.15f + drop.ordinal * 1.37f }
                val motion = ((level - .8f) * 5f).coerceIn(0f, 1f)
                val liquid = Path().apply {
                    moveTo(-49f, y)
                    if (phase == null || motion == 0f) {
                        cubicTo(-14f, y - wave, 12f, y + wave, 49f, y)
                    } else {
                        // Whole periods across the visible chord keep the mean surface at y.
                        val half = sqrt(47f * 47f - y * y)
                        for (i in 0..48) {
                            val u = i / 48f
                            val x = 98f * u - 49f
                            val angle = PI.toFloat() * x / half
                            val rest = 3f * wave * u * (1f - u) * (2f * u - 1f)
                            val swell = 3.6f * sin(angle - phase) + 1.15f * sin(2f * angle + .73f * phase)
                            lineTo(x, y + rest + motion * (swell - rest))
                        }
                    }
                    lineTo(49f, 50f); lineTo(-49f, 50f); close()
                }
                drawPath(liquid, Brush.verticalGradient(listOf(lerp(dye, Color.White, .24f), dye), y, 48f))
                drawPath(liquid, Color.White.copy(.63f), style = Stroke(2f))
                clipPath(liquid) {
                    fun drift(x: Float, baseY: Float, delay: Float): Offset {
                        if (phase == null || motion == 0f) return Offset(x, baseY)
                        val t = phase * .54f + delay
                        return Offset(x + motion * 2.4f * sin(t), baseY + motion * 6f * cos(t * 1.23f))
                    }
                    drawCircle(Color.White.copy(.58f), 2.8f, drift(-25f, 32f - 10f * level, 0f))
                    drawCircle(Color.White.copy(.47f), 2f, drift(19f, 35f - 7f * level, 2f))
                    drawCircle(Color.White.copy(.54f), 1.7f, drift(32f, 20f - 13f * level, 4f))
                    drawArc(Color.White.copy(.7f), 196f, 42f, false, Offset(-42f, -42f), Size(84f,84f), style = Stroke(3f, cap = StrokeCap.Round))
                }
            }
            drawCircle(lerp(dye.copy(.47f), Color.White, glow), 48f, origin, style = Stroke(1.6f + glow))
        }
    }
}
