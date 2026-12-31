package flow

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Source art is in 1024px coordinates. Only the unmarked capsule stretches on tablets. */
internal class NavigationArt(
    private val pearl: ImageBitmap, private val drop: ImageBitmap, private val crest: ImageBitmap,
    private val width: Float, private val arc: Arc, private val look: Look
) {
    private val shape = Path()
    private val ends = Brush.horizontalGradient(
        0f to Color.Transparent, .067f to Color.Transparent, .124f to Color.Black,
        .876f to Color.Black, .933f to Color.Transparent, 1f to Color.Transparent,
        endX = width
    )
    private val layer = Paint()
    // Subtract the warm paper tone while retaining green transmission and bright rims.
    private val night = if (!look.dark) null else ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        .08f,.48f,.12f,0f,-129f,
        -.82f,1.52f,0f,0f,-127f,
        -.60f,.80f,.47f,0f,-121f,
        0f,0f,0f,1f,0f
    )))

    fun DrawScope.paintBar(dip: Arc.Dip, wave: Float, frost: DrawScope.() -> Unit) {
        val x = dip.x * density
        val y = dip.y * density
        val floor = (arc.height - arc.bottom - 7f) * density
        val scale = (floor - 35f * density) / (259 - 77)
        fun texture(bitmap: ImageBitmap, centerX: Float, top: Float, w: Float, h: Float, opacity: Float) {
            drawImage(bitmap, dstOffset = androidx.compose.ui.unit.IntOffset(
                (centerX - w / 2).roundToInt(), top.roundToInt()),
                dstSize = androidx.compose.ui.unit.IntSize(w.roundToInt(), h.roundToInt()),
                alpha = opacity, colorFilter = night, filterQuality = FilterQuality.Medium)
        }
        if (wave < 1f) {
            val alpha = 1f - wave
            val origin = 35f * density - 77 * scale
            val bounds = Rect(width * .046f, origin + 91 * scale, width * .954f, floor)
            shape.rewind()
            shape.addRoundRect(RoundRect(bounds, CornerRadius(bounds.height / 2)))
            halo(shape, look.bar, look.shadow.copy(alpha = alpha * if (look.dark) .5f else .19f), 10.dp, 4.dp)
            clipPath(shape) { frost() }
            texture(pearl, width / 2, origin, width, 294 * scale, alpha)
            // Fade only the moving layer at the fixed end caps. The neck tracks the lens.
            val region = Rect(0f, 0f, width, floor)
            drawContext.canvas.saveLayer(region, layer)
            try {
                texture(drop, x, y - 77 * scale, 524 * scale, 294 * scale, alpha)
                drawRect(ends, blendMode = BlendMode.DstIn)
            } finally {
                drawContext.canvas.restore()
            }
        }
        if (wave > 0f) {
            // The outer quarters are reflected tails, so neither edge exposes a gap.
            val unit = 35f * density / 80
            val top = y - 80 * unit
            drawRect(look.bar, Offset(0f, top + 115 * unit), alpha = wave)
            texture(crest, x, top, width * 2, 250 * unit, wave)
        }
    }
}
