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
    val help by lazy { glyph("help") {
        line(1.4f) { disc(12f, 12f, 9.6f); moveTo(9.3f, 9.5f); curveTo(9.3f, 7.8f, 10.5f, 6.9f, 12f, 6.9f)
            curveTo(13.6f, 6.9f, 14.8f, 7.9f, 14.8f, 9.4f); curveTo(14.8f, 11.3f, 12f, 11.5f, 12f, 13.7f) }
        solid { disc(12f, 16.8f, 1f) }
    } }
    val again by lazy { glyph("again") { line(1.45f) {
        moveTo(10.2f, 5.2f); arcTo(8f, 8f, 0f, true, true, 4.1f, 11.6f)
        moveTo(12.9f, 1.9f); lineTo(9.6f, 5.2f); lineTo(13.1f, 8.2f)
    } } }
    /** Points in the reading direction of a left to right page. */
    val onward by lazy { glyph("onward") { line(1.6f) { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) } } }
    val below by lazy { glyph("below") { line(1.6f) { moveTo(5f, 8.8f); lineTo(12f, 15.8f); lineTo(19f, 8.8f) } } }
    val arrow by lazy { glyph("arrow") { line(1.8f) { moveTo(12f, 19.4f); lineTo(12f, 4.8f); moveTo(5.9f, 10.9f); lineTo(12f, 4.8f); lineTo(18.1f, 10.9f) } } }
    val check by lazy { glyph("check") { line(1.7f) { moveTo(4.5f, 12.8f); lineTo(9.8f, 18f); lineTo(19.8f, 6.8f) } } }
    val dash by lazy { glyph("dash") { line(1.5f) { moveTo(4.5f, 12f); lineTo(19.5f, 12f) } } }
    val sun by lazy { glyph("sun") {
        solid { disc(12f, 12f, 4.4f) }
        line(1.6f) { for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0); val x = kotlin.math.cos(a).toFloat(); val y = kotlin.math.sin(a).toFloat()
            moveTo(12f + 7.5f * x, 12f + 7.5f * y); lineTo(12f + 9.7f * x, 12f + 9.7f * y)
        } }
    } }
    val moon by lazy { glyph("moon") { line(1.5f) {
        moveTo(20.3f, 14.6f); curveTo(16f, 16.4f, 9.4f, 13.2f, 10f, 3.6f); arcTo(9f, 9f, 0f, true, false, 20.3f, 14.6f); close()
    } } }
    /** Follows the phone: half light, half dark. */
    val half by lazy { glyph("half") {
        line(1.5f) { disc(12f, 12f, 8.6f) }
        solid { moveTo(12f, 3.4f); arcTo(8.6f, 8.6f, 0f, false, true, 12f, 20.6f); close() }
    } }
    val pencil by lazy { glyph("pencil") { line(1.4f) {
        moveTo(3.8f, 20.2f); lineTo(5f, 15.6f); lineTo(16.3f, 4.3f); quadTo(18f, 2.8f, 19.7f, 4.3f); quadTo(21.2f, 6f, 19.7f, 7.7f)
        lineTo(8.4f, 19f); close(); moveTo(14.4f, 6.2f); lineTo(17.8f, 9.6f)
    } } }
    val bin by lazy { glyph("bin") { line(1.4f) {
        moveTo(3.8f, 6.2f); lineTo(20.2f, 6.2f); moveTo(8.8f, 6f); lineTo(9.2f, 3.4f); lineTo(14.8f, 3.4f); lineTo(15.2f, 6f)
        moveTo(5.7f, 6.2f); lineTo(6.6f, 19.2f); quadTo(6.8f, 21f, 8.6f, 21f); lineTo(15.4f, 21f); quadTo(17.2f, 21f, 17.4f, 19.2f); lineTo(18.3f, 6.2f)
        moveTo(10f, 10f); lineTo(10.2f, 17.2f); moveTo(14f, 10f); lineTo(13.8f, 17.2f)
    } } }
    val camera by lazy { glyph("camera") { line(1.5f) {
        moveTo(4f, 8f); lineTo(7.5f, 8f); lineTo(9.2f, 5.4f); lineTo(14.8f, 5.4f); lineTo(16.5f, 8f); lineTo(20f, 8f); quadTo(21.6f, 8f, 21.6f, 9.6f)
        lineTo(21.6f, 17.8f); quadTo(21.6f, 19.4f, 20f, 19.4f); lineTo(4f, 19.4f); quadTo(2.4f, 19.4f, 2.4f, 17.8f); lineTo(2.4f, 9.6f); quadTo(2.4f, 8f, 4f, 8f); close()
        disc(12f, 13.4f, 3.6f)
    } } }
    /** A picture: two hills and the sun. */
    val picture by lazy { glyph("picture") { line(1.5f) {
        moveTo(5.4f, 3.6f); lineTo(18.6f, 3.6f); quadTo(20.8f, 3.6f, 20.8f, 5.8f); lineTo(20.8f, 18.2f); quadTo(20.8f, 20.4f, 18.6f, 20.4f)
        lineTo(5.4f, 20.4f); quadTo(3.2f, 20.4f, 3.2f, 18.2f); lineTo(3.2f, 5.8f); quadTo(3.2f, 3.6f, 5.4f, 3.6f); close()
        disc(8.6f, 8.8f, 1.7f); moveTo(3.6f, 17.4f); lineTo(8.8f, 13f); lineTo(12f, 15.6f); lineTo(16.2f, 11.2f); lineTo(20.6f, 15.4f)
    } } }
    val badge by lazy { glyph("badge") { line(1.4f) {
        moveTo(4.4f, 4.6f); lineTo(19.6f, 4.6f); quadTo(21.6f, 4.6f, 21.6f, 6.6f); lineTo(21.6f, 17.4f); quadTo(21.6f, 19.4f, 19.6f, 19.4f)
        lineTo(4.4f, 19.4f); quadTo(2.4f, 19.4f, 2.4f, 17.4f); lineTo(2.4f, 6.6f); quadTo(2.4f, 4.6f, 4.4f, 4.6f); close()
        disc(8.2f, 10f, 1.9f); moveTo(4.9f, 15.8f); curveTo(5.4f, 13.4f, 11f, 13.4f, 11.5f, 15.8f)
        moveTo(14.4f, 9.4f); lineTo(18.6f, 9.4f); moveTo(14.4f, 13.4f); lineTo(18.6f, 13.4f)
    } } }
    /** The two reels of voicemail. */
    val tape by lazy { glyph("tape") { line(1.7f) { disc(6f, 11f, 4.2f); disc(18f, 11f, 4.2f); moveTo(6f, 15.2f); lineTo(18f, 15.2f) } } }
    /** A SIM card with its cut corner. */
    val card by lazy { glyph("card") { line(1.4f) {
        moveTo(8f, 2.8f); lineTo(14.2f, 2.8f); lineTo(19f, 7.6f); lineTo(19f, 19f); quadTo(19f, 21.2f, 16.8f, 21.2f); lineTo(7.2f, 21.2f); quadTo(5f, 21.2f, 5f, 19f)
        lineTo(5f, 5.8f); quadTo(5f, 2.8f, 8f, 2.8f); close()
        moveTo(8.4f, 12f); lineTo(15.6f, 12f); moveTo(8.4f, 15f); lineTo(15.6f, 15f); moveTo(8.4f, 18f); lineTo(15.6f, 18f)
    } } }
    /** A person and a pencil: someone new is written down. */
    val enrol by lazy { glyph("enrol") { line(1.4f) {
        disc(9.6f, 7.4f, 4.1f)
        moveTo(2.4f, 20.4f); curveTo(2.4f, 16.4f, 5.2f, 14.4f, 9.6f, 14.4f); quadTo(11.8f, 14.4f, 13.4f, 15f)
        moveTo(13.4f, 21.4f); lineTo(14f, 18.7f); lineTo(19.2f, 13.5f); quadTo(20.2f, 12.7f, 21.2f, 13.6f); quadTo(22f, 14.6f, 21.3f, 15.6f); lineTo(16.1f, 20.8f); close()
    } } }
    /** One sheet over another. */
    val copy by lazy { glyph("copy") { line(1.4f) {
        moveTo(10.4f, 8f); lineTo(18.4f, 8f); quadTo(20.6f, 8f, 20.6f, 10.2f); lineTo(20.6f, 18.8f); quadTo(20.6f, 21f, 18.4f, 21f)
        lineTo(10.4f, 21f); quadTo(8.2f, 21f, 8.2f, 18.8f); lineTo(8.2f, 10.2f); quadTo(8.2f, 8f, 10.4f, 8f); close()
        moveTo(5.4f, 16f); quadTo(3.4f, 15.8f, 3.4f, 13.8f); lineTo(3.4f, 5.4f); quadTo(3.4f, 3.2f, 5.6f, 3.2f); lineTo(13.6f, 3.2f); quadTo(15.6f, 3.2f, 15.8f, 5.2f)
    } } }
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
