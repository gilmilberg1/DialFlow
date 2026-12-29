package flow

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

/** Line icons drawn to match the reference: 24 unit grid, round joins, about 1.8 units of stroke. */
object Glyphs {
    private const val W = 1.8f

    private fun glyph(name: String, block: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()
    private fun ImageVector.Builder.line(width: Float = W, block: PathBuilder.() -> Unit) = path(
        stroke = SolidColor(Color.Black), strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
    private fun ImageVector.Builder.solid(even: Boolean = false, block: PathBuilder.() -> Unit) = path(
        fill = SolidColor(Color.Black), pathFillType = if (even) PathFillType.EvenOdd else PathFillType.NonZero, pathBuilder = block)
    private fun PathBuilder.disc(x: Float, y: Float, r: Float) {
        moveTo(x - r, y)
        arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
        close()
    }

    val search by lazy { glyph("search") {
        line(1.9f) { disc(10.3f, 10.3f, 7.1f); moveTo(15.5f, 15.5f); lineTo(21f, 21f) }
    } }
    val plus by lazy { glyph("plus") {
        line(1.9f) { moveTo(12f, 2.6f); lineTo(12f, 21.4f); moveTo(2.6f, 12f); lineTo(21.4f, 12f) }
    } }
    val close by lazy { glyph("close") {
        line { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    } }
    val erase by lazy { glyph("erase") {
        line {
            moveTo(9f, 5f); lineTo(20f, 5f); quadTo(22f, 5f, 22f, 7f); lineTo(22f, 17f); quadTo(22f, 19f, 20f, 19f)
            lineTo(9f, 19f); lineTo(2.6f, 12f); close()
            moveTo(12f, 9.3f); lineTo(17.4f, 14.7f); moveTo(17.4f, 9.3f); lineTo(12f, 14.7f)
        }
    } }

    private fun PathBuilder.star() {
        moveTo(12f, 2.4f); lineTo(14.95f, 8.5f); lineTo(21.6f, 9.4f); lineTo(16.75f, 14.05f); lineTo(17.95f, 20.7f)
        lineTo(12f, 17.5f); lineTo(6.05f, 20.7f); lineTo(7.25f, 14.05f); lineTo(2.4f, 9.4f); lineTo(9.05f, 8.5f); close()
    }
    val star by lazy { glyph("star") { line { star() } } }
    val starFull by lazy { glyph("starFull") { solid { star() }; line { star() } } }

    val people by lazy { glyph("people") { line {
        disc(9f, 7.6f, 3.9f)
        moveTo(1.9f, 20.3f); lineTo(1.9f, 19.2f); curveTo(1.9f, 16f, 4.6f, 14.4f, 9f, 14.4f)
        curveTo(13.4f, 14.4f, 16.1f, 16f, 16.1f, 19.2f); lineTo(16.1f, 20.3f); close()
        moveTo(15.6f, 3.9f); curveTo(17.7f, 4.4f, 18.8f, 5.9f, 18.8f, 7.6f); curveTo(18.8f, 9.4f, 17.7f, 10.8f, 15.6f, 11.3f)
        moveTo(18.6f, 14.4f); curveTo(21f, 15.2f, 22.2f, 16.8f, 22.2f, 19.2f); lineTo(22.2f, 20.3f); lineTo(19.6f, 20.3f)
    } } }
    val peopleFull by lazy { glyph("peopleFull") { solid {
        disc(9f, 7.4f, 4.8f)
        moveTo(1f, 21.2f); lineTo(1f, 19.2f); curveTo(1f, 15.4f, 4.4f, 13.4f, 9f, 13.4f)
        curveTo(13.6f, 13.4f, 17f, 15.4f, 17f, 19.2f); lineTo(17f, 21.2f); close()
        moveTo(14.7f, 2.9f); curveTo(18f, 2.7f, 19.8f, 4.9f, 19.8f, 7.4f); curveTo(19.8f, 10f, 17.9f, 12.1f, 14.7f, 11.9f)
        curveTo(15.5f, 10.7f, 15.9f, 9.1f, 15.9f, 7.4f); curveTo(15.9f, 5.7f, 15.5f, 4.1f, 14.7f, 2.9f); close()
        moveTo(17.2f, 13.6f); curveTo(20.7f, 13.9f, 23f, 15.8f, 23f, 19.2f); lineTo(23f, 21.2f); lineTo(19f, 21.2f)
        lineTo(19f, 19.2f); curveTo(19f, 17f, 18.4f, 15f, 17.2f, 13.6f); close()
    } } }

    // Eight rounded teeth around a hub.
    val gear by lazy { glyph("gear") { line {
        disc(12f, 12f, 3.2f)
        val teeth = 8
        for (i in 0 until teeth) {
            fun at(turn: Float, r: Float): Pair<Float, Float> {
                val a = Math.toRadians((i + turn) * 360.0 / teeth - 90 - 22.5)
                return 12f + r * kotlin.math.cos(a).toFloat() to 12f + r * kotlin.math.sin(a).toFloat()
            }
            val (ax, ay) = at(.10f, 7.6f); val (bx, by) = at(.27f, 9.9f); val (cx, cy) = at(.73f, 9.9f)
            val (dx, dy) = at(.90f, 7.6f); val (ex, ey) = at(1.10f, 7.6f); val (mx, my) = at(1f, 7.1f)
            if (i == 0) moveTo(ax, ay) else lineTo(ax, ay)
            lineTo(bx, by); lineTo(cx, cy); lineTo(dx, dy); quadTo(mx, my, ex, ey)
        }
        close()
    } } }

    val heart by lazy { glyph("heart") { solid {
        moveTo(12f, 21.2f); curveTo(4.6f, 15.6f, 1.6f, 12.2f, 1.6f, 8.3f); curveTo(1.6f, 5f, 4.1f, 2.7f, 7.1f, 2.7f)
        curveTo(9.1f, 2.7f, 10.9f, 3.7f, 12f, 5.5f); curveTo(13.1f, 3.7f, 14.9f, 2.7f, 16.9f, 2.7f)
        curveTo(19.9f, 2.7f, 22.4f, 5f, 22.4f, 8.3f); curveTo(22.4f, 12.2f, 19.4f, 15.6f, 12f, 21.2f); close()
    } } }
    val briefcase by lazy { glyph("briefcase") {
        line(2f) { moveTo(8.4f, 6.4f); lineTo(8.4f, 4.6f); quadTo(8.4f, 3.4f, 9.6f, 3.4f); lineTo(14.4f, 3.4f)
            quadTo(15.6f, 3.4f, 15.6f, 4.6f); lineTo(15.6f, 6.4f) }
        solid { moveTo(4f, 6.2f); lineTo(20f, 6.2f); quadTo(22.2f, 6.2f, 22.2f, 8.4f); lineTo(22.2f, 11.4f)
            lineTo(13.6f, 13.6f); lineTo(10.4f, 13.6f); lineTo(1.8f, 11.4f); lineTo(1.8f, 8.4f); quadTo(1.8f, 6.2f, 4f, 6.2f); close()
            moveTo(1.8f, 13.1f); lineTo(9.6f, 15.1f); lineTo(9.6f, 16.4f); lineTo(14.4f, 16.4f); lineTo(14.4f, 15.1f); lineTo(22.2f, 13.1f)
            lineTo(22.2f, 18.6f); quadTo(22.2f, 20.8f, 20f, 20.8f); lineTo(4f, 20.8f); quadTo(1.8f, 20.8f, 1.8f, 18.6f); close() }
    } }

    // Classic handset, earpiece at the upper left.
    private fun PathBuilder.handset() {
        moveTo(6.9f, 2f); curveTo(8f, 1.7f, 9f, 2.2f, 9.4f, 3.2f); lineTo(10.9f, 6.9f); curveTo(11.3f, 7.9f, 11f, 8.9f, 10.2f, 9.6f)
        lineTo(8.8f, 10.8f); curveTo(9.9f, 13f, 11.2f, 14.4f, 13.3f, 15.6f); lineTo(14.7f, 14.1f)
        curveTo(15.4f, 13.4f, 16.4f, 13.2f, 17.3f, 13.6f); lineTo(20.9f, 15.3f); curveTo(21.9f, 15.8f, 22.3f, 16.8f, 22f, 17.8f)
        curveTo(21.3f, 20.4f, 19.3f, 22.2f, 16.6f, 22f); curveTo(8.6f, 21.2f, 2.8f, 15.3f, 2.1f, 7.3f)
        curveTo(1.9f, 4.7f, 4.2f, 2.7f, 6.9f, 2f); close()
    }
    val phone by lazy { glyph("phone") { solid { handset() } } }
    val bubble by lazy { glyph("bubble") {
        line { moveTo(4.4f, 3f); lineTo(19.6f, 3f); quadTo(22f, 3f, 22f, 5.4f); lineTo(22f, 14.6f); quadTo(22f, 17f, 19.6f, 17f)
            lineTo(9.4f, 17f); lineTo(5.6f, 21f); lineTo(5.6f, 17f); lineTo(4.4f, 17f); quadTo(2f, 17f, 2f, 14.6f)
            lineTo(2f, 5.4f); quadTo(2f, 3f, 4.4f, 3f); close() }
        solid { disc(8f, 10f, 1.15f); disc(12f, 10f, 1.15f); disc(16f, 10f, 1.15f) }
    } }
    val dots by lazy { glyph("dots") { solid { disc(4f, 12f, 2.3f); disc(12f, 12f, 2.3f); disc(20f, 12f, 2.3f) } } }
    val conversation by lazy { glyph("conversation") {
        line(1.9f) { moveTo(2.4f, 21.6f); lineTo(3.8f, 16.7f); curveTo(2.7f, 14.9f, 2.2f, 13.2f, 2.3f, 11.4f)
            curveTo(2.6f, 6.1f, 6.8f, 2.2f, 12.1f, 2.2f); curveTo(17.5f, 2.2f, 21.8f, 6.5f, 21.8f, 11.9f)
            curveTo(21.8f, 17.3f, 17.5f, 21.6f, 12.1f, 21.6f); curveTo(10.4f, 21.6f, 8.8f, 21.2f, 7.4f, 20.4f); close() }
        group(scaleX = .54f, scaleY = .54f, translationX = 5.7f, translationY = 5.5f) { solid { handset() } }
    } }
    val person by lazy { glyph("person") { line {
        disc(12f, 7.8f, 4.4f); moveTo(4f, 21f); curveTo(4f, 16.6f, 7.2f, 14.6f, 12f, 14.6f); curveTo(16.8f, 14.6f, 20f, 16.6f, 20f, 21f); close()
    } } }
    val pencil by lazy { glyph("pencil") { line {
        moveTo(4f, 20f); lineTo(4.8f, 16f); lineTo(16.2f, 4.6f); quadTo(17.4f, 3.4f, 18.6f, 4.6f); lineTo(19.4f, 5.4f)
        quadTo(20.6f, 6.6f, 19.4f, 7.8f); lineTo(8f, 19.2f); close()
    } } }
}

fun Action.glyph() = when (this) {
    Action.Chat -> Glyphs.conversation
    Action.Call -> Glyphs.phone
    Action.Sms -> Glyphs.bubble
    Action.Details -> Glyphs.person
    else -> Glyphs.dots
}
