package flow

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

/**
 * Local coordinates use a 96-unit diameter. The neck starts underneath the portrait rim, [reach] units away at [angle],
 * and is as thick and as visible as [neck] says. On the call screen it goes with the liquid.
 */
internal fun DrawScope.glass(drop: Drop, tint: CallTint, level: Float, press: Float, enabled: Boolean, orbit: Boolean, time: Float? = null,
                             angle: Float = atan2(drop.dy, drop.dx), neck: Float = level, reach: Float = 178f) {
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
            if (neck > 0f && orbit) {
                rotate(angle * 180f / PI.toFloat(), origin) {
                    val end = -reach + 6f + (reach - 29f) * neck
                    val tube = Path().apply {
                        moveTo(-reach, -40f)
                        cubicTo(-reach + 41f, -7f, end - 38f, -8f, end, -34f)
                        lineTo(end, 34f)
                        cubicTo(end - 38f, 8f, -reach + 41f, 7f, -reach, 40f)
                        close()
                    }
                    drawPath(tube, Brush.horizontalGradient(listOf(dye.copy(.32f), dye), -reach, -23f), neck)
                    drawLine(Color.White, Offset(-reach + 15f, -6f), Offset(end, -6f), 2f, alpha = .7f * level)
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

/**
 * The button that ends a call: red liquid in a glass, drawn in units around its middle. Its picture is docs/design/calls/hang-up.html,
 * approved by the owner on 2027-01-01. [force] from 0 to 1 is the pull, [after] from 0 to 1 the nine tenths of a second
 * after the end, in which the liquid runs out and comes back green for calling again.
 */
internal fun DrawScope.hangGlass(tint: CallTint, t: Float, force: Float, closed: Boolean, after: Float, alpha: Float) {
    if (alpha < .01f) return
    val e = after * .9f
    val turned = if (closed) soft(e / .45f) else 0f
    val dye = lerp(tint.red, if (tint.dark) tint.go else tint.green, soft(turned * 2f - .5f))
    val pale = lerp(tint.redSoft, tint.go, soft(turned * 2f - .5f))
    val beat = .5f + .5f * sin(t * 2.2f)
    val r = 58.5f * (1f + if (closed) 0f else .012f * beat)
    val level = if (closed) .12f + .62f * soft((e - .3f) / .5f) else .74f + .26f * force
    translate(center.x, center.y) {
        val k = size.width / 150f
        scale(k, k, Offset.Zero) {
            val o = Offset.Zero
            val wide = 88f + 6f * beat + 16f * force
            drawCircle(Brush.radialGradient(40f / wide to dye, 1f to dye.copy(0f), center = o, radius = wide), wide, o, alpha * (.3f + .12f * beat + .22f * force))
            if (closed && after < 1f) drawCircle(tint.red, r + 6f + 70f * soft(after), o, alpha * .55f * (1f - after), Stroke(4f * (1f - after) + 1f))
            drawCircle(if (tint.dark) tint.sheet else Color.White, r + 6f, o, alpha * .95f)
            drawCircle(if (tint.dark) Color(0xff3a2323) else Color.White, r, o, alpha)
            drawCircle(Brush.verticalGradient(listOf(pale.copy(.72f), dye.copy(.9f)), -r, r), r, o, alpha)
            clipPath(Path().apply { addOval(Rect(o, r)) }) {
                for ((low, thick, pace) in waves) {
                    val sea = Path().apply {
                        moveTo(-r, r + 1f)
                        for (i in 0..24) {
                            val q = i / 24f
                            lineTo(-r + 2f * r * q, r - 2f * r * level + low + 4.5f * sin(q * 6.5f + t * pace + low) + force * 6f * sin(q * 11f - t * 9f))
                        }
                        lineTo(r, r + 1f); close()
                    }
                    drawPath(sea, dye, alpha * thick)
                }
                for (i in 0..3) {
                    val a = (t / 3.2f + i * .27f) % 1f
                    drawCircle(Color.White, 2.4f, Offset(-30f + i * 20f + 4f * sin(t * 2f + i), r - a * 2f * r * level), alpha * .5f * sin(PI.toFloat() * a))
                }
            }
            val shine = r - 9f
            drawArc(Color.White, 203f, 53f, false, Offset(-shine, -shine), Size(2f * shine, 2f * shine), alpha * .75f, Stroke(3.5f, cap = StrokeCap.Round))
        }
    }
}
private val waves = listOf(Triple(0f, .45f, 1.9f), Triple(7f, .85f, 2.6f))
private fun soft(v: Float): Float { val z = v.coerceIn(0f, 1f); return z * z * (3f - 2f * z) }

/** Three arrows that rise above the button and say that it can be pulled. Only while nobody touches it. */
internal fun DrawScope.hangHint(tint: CallTint, t: Float, alpha: Float) {
    if (alpha < .01f) return
    val k = size.width / 150f
    for (i in 0..2) {
        val a = (t / 1.9f + i / 3f) % 1f
        val y = center.y - (58.5f + 22f + a * 58f) * k
        val arrow = Path().apply { moveTo(center.x - 11f * k, y + 7f * k); lineTo(center.x, y - 3f * k); lineTo(center.x + 11f * k, y + 7f * k) }
        drawPath(arrow, tint.red, alpha * .6f * sin(PI.toFloat() * a), Stroke(4.5f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The liquid that holds the pulled button to its place. [pulled] is in pixels. */
internal fun DrawScope.hangNeck(tint: CallTint, t: Float, pulled: Offset, force: Float, alpha: Float) {
    val k = size.width / 150f
    val d = -pulled.y / k; val dx = pulled.x / k
    if (d < 4f || alpha < .01f) return
    translate(center.x, center.y) {
        scale(k, k, Offset.Zero) {
            val r = 58.5f
            val foot = r * (1f - .25f * force); val thin = max(7f, r * .62f * (1f - d / 210f)); val sway = 5f * sin(t * 6f) * (d / 60f).coerceAtMost(1f)
            fun m(f: Float) = dx * f + sway
            val neck = Path().apply {
                moveTo(-foot, 22f)
                cubicTo(-foot * .5f, -6f, m(.3f) - thin, -d * .3f, m(.5f) - thin, -d * .5f)
                cubicTo(m(.75f) - thin, -d * .75f, dx - r * .75f, -d + r * .9f, dx - r * .9f, -d + 10f)
                lineTo(dx + r * .9f, -d + 10f)
                cubicTo(dx + r * .75f, -d + r * .9f, m(.75f) + thin, -d * .75f, m(.5f) + thin, -d * .5f)
                cubicTo(m(.3f) + thin, -d * .3f, foot * .5f, -6f, foot, 22f)
                quadraticTo(0f, 50f, -foot, 22f); close()
            }
            drawPath(neck, Brush.linearGradient(listOf(tint.redSoft.copy(.25f), tint.red.copy(.75f)), Offset(0f, r), Offset(dx, -d)), alpha)
        }
    }
}
