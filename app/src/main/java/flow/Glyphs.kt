package flow

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

/** Line icons drawn to match the concept images: 24 unit grid, round joins, about 1.8 units of stroke. */
object Glyphs {
    private const val W = 1.45f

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
        line(1.45f) { disc(10.3f, 10.3f, 7.1f) }
        line(1.9f) { moveTo(15.7f, 15.7f); lineTo(20.8f, 20.8f) }
    } }
    val plus by lazy { glyph("plus") {
        line(1.5f) { moveTo(12f, 2.6f); lineTo(12f, 21.4f); moveTo(2.6f, 12f); lineTo(21.4f, 12f) }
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
    val star by lazy { glyph("star") { line(1.4f) { star() } } }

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

    // Slim receiver traced from the call button of concept image 1.
    private fun PathBuilder.handset() {
        moveTo(6.1f, 2.7f); curveTo(6.9f, 2.5f, 7.6f, 2.9f, 8.1f, 3.7f); lineTo(10f, 6.9f); curveTo(10.4f, 7.6f, 10.2f, 8.2f, 9.6f, 8.6f)
        lineTo(8.5f, 9.3f); curveTo(8f, 9.7f, 7.9f, 10.1f, 8.2f, 10.7f); curveTo(9.3f, 13f, 11f, 14.9f, 13.1f, 16f)
        curveTo(13.6f, 16.2f, 14f, 16.1f, 14.3f, 15.7f); lineTo(15.2f, 14.6f); curveTo(15.7f, 14f, 16.4f, 13.9f, 17f, 14.2f)
        lineTo(20.6f, 16.6f); curveTo(21.4f, 17.2f, 21.6f, 18f, 21.1f, 18.8f); curveTo(20.4f, 20.2f, 19.2f, 21.3f, 17.6f, 21.4f)
        curveTo(14.9f, 21.3f, 11.4f, 18.7f, 8.4f, 15.4f); curveTo(5.2f, 11.8f, 3f, 8.2f, 2.9f, 5.6f)
        curveTo(2.9f, 4.1f, 4.3f, 3.1f, 6.1f, 2.7f); close()
    }
    val phone by lazy { glyph("phone") { solid { handset() } } }
    /** Outline receiver of the concept's call pill. */
    val receiver by lazy { glyph("receiver") { line(1.55f) { handset() } } }
    val bubble by lazy { glyph("bubble") { line(1.55f) {
        moveTo(5.9f, 17.31f); curveTo(5.9f, 19f, 5.1f, 20.3f, 3.7f, 21.2f); curveTo(6f, 21f, 7.7f, 20f, 9f, 18.49f)
        arcTo(10.1f, 7.9f, 0f, true, false, 5.9f, 17.31f); close()
    } } }
    val mic by lazy { glyph("mic") {
        solid { moveTo(8.3f, 6f); arcToRelative(3.7f, 3.7f, 0f, false, true, 7.4f, 0f); lineTo(15.7f, 11.2f)
            arcToRelative(3.7f, 3.7f, 0f, false, true, -7.4f, 0f); close() }
        line(1.35f) { moveTo(4.9f, 10.8f); curveTo(4.9f, 15f, 8f, 18f, 12f, 18f); curveTo(16f, 18f, 19.1f, 15f, 19.1f, 10.8f)
            moveTo(12f, 18f); lineTo(12f, 21.8f); moveTo(8.2f, 21.8f); lineTo(15.8f, 21.8f) }
    } }
    val edit by lazy { glyph("edit") { line(1.5f) {
        moveTo(12.6f, 4f); lineTo(5.6f, 4f); quadTo(3f, 4f, 3f, 6.6f); lineTo(3f, 18.4f); quadTo(3f, 21f, 5.6f, 21f)
        lineTo(17.4f, 21f); quadTo(20f, 21f, 20f, 18.4f); lineTo(20f, 11.4f)
        moveTo(10.2f, 13.8f); lineTo(20.6f, 3.4f)
    } } }
    val account by lazy { glyph("account") { line(1.25f) {
        disc(12f, 12f, 9.9f); disc(12f, 9.3f, 3.4f)
        moveTo(5.6f, 19.3f); curveTo(6.6f, 16.4f, 8.9f, 15f, 12f, 15f); curveTo(15.1f, 15f, 17.4f, 16.4f, 18.4f, 19.3f)
    } } }
    val clock by lazy { glyph("clock") { line(1.25f) {
        disc(12f, 12f, 9.9f); moveTo(12f, 6.4f); lineTo(12f, 12.4f); lineTo(15.9f, 14.6f)
    } } }
    val keys by lazy { glyph("keys") { solid {
        for (y in listOf(4.2f, 12f, 19.8f)) for (x in listOf(4.2f, 12f, 19.8f)) disc(x, y, 2.3f)
    } } }
    /** Arrow of a call. Outgoing points up and away, incoming is the same arrow turned around. */
    val outgoing by lazy { glyph("outgoing") { line(2f) {
        moveTo(6f, 18f); lineTo(18f, 6f); moveTo(9f, 6f); lineTo(18f, 6f); lineTo(18f, 15f)
    } } }
    val incoming by lazy { glyph("incoming") { line(2f) {
        moveTo(18f, 6f); lineTo(6f, 18f); moveTo(6f, 9f); lineTo(6f, 18f); lineTo(15f, 18f)
    } } }
    val dots by lazy { glyph("dots") { solid { disc(4f, 12f, 2.3f); disc(12f, 12f, 2.3f); disc(20f, 12f, 2.3f) } } }
    /** Conversation sign of the WhatsApp actions, measured on images 1 and 2. It fills the whole grid. */
    val conversation by lazy { glyph("conversation") {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.05f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Miter) {
            moveTo(2.7f, 17.2f); lineTo(1.5f, 22.5f); lineTo(6.9f, 21.2f); arcTo(10.7f, 10.7f, 0f, true, false, 2.7f, 17.2f); close()
        }
        solid {
            moveTo(7.7f, 6.1f); curveTo(8.4f, 6.1f, 8.8f, 6.8f, 9.2f, 7.9f); curveTo(9.5f, 8.8f, 9.3f, 9.5f, 8.6f, 10.2f)
            curveTo(9.4f, 12f, 11.2f, 13.7f, 13f, 14.4f); curveTo(13.6f, 13.5f, 14.2f, 13.1f, 15f, 13.3f); lineTo(17f, 14.1f)
            curveTo(17.8f, 14.5f, 17.8f, 15.2f, 17.3f, 15.9f); curveTo(16.5f, 17.1f, 15.3f, 17.6f, 13.9f, 17.4f)
            curveTo(9.9f, 16.7f, 6.5f, 13.2f, 6f, 9.4f); curveTo(5.8f, 7.7f, 6.6f, 6.2f, 7.7f, 6.1f); close()
        }
    } }
    val person by lazy { glyph("person") { line {
        disc(12f, 7.8f, 4.4f); moveTo(4f, 21f); curveTo(4f, 16.6f, 7.2f, 14.6f, 12f, 14.6f); curveTo(16.8f, 14.6f, 20f, 16.6f, 20f, 21f); close()
    } } }
}

fun Action.glyph() = when (this) {
    Action.Chat -> Glyphs.conversation
    Action.Call -> Glyphs.receiver
    Action.Sms -> Glyphs.bubble
    Action.Details -> Glyphs.person
    else -> Glyphs.dots
}
