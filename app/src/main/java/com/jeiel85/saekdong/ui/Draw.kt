package com.jeiel85.saekdong.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.saekdong.core.Floor
import kotlin.math.cos
import kotlin.math.sin

/** The light a floor lies in. */
class Room(val name: String, ground: Long, boards: Long, ink: Long) { val ground = Color(ground); val boards = Color(boards); val ink = Color(ink) }
val ROOMS = listOf(Room("아침 마루", 0xFFF6EEDF, 0xFFE3CFA6, 0xFF4A3724), Room("한낮 마루", 0xFFEDF2E4, 0xFFD3C196, 0xFF2F4030), Room("노을 마루", 0xFFF9E5D8, 0xFFDDB88F, 0xFF5A3226), Room("달밤 마루", 0xFF1B2030, 0xFF434A61, 0xFFE8E6F2))
val Floor.room get() = ROOMS[(number - 1) % ROOMS.size]
val NAMES = listOf("빨강", "노랑", "파랑", "초록", "분홍")
private val CLOTH = listOf(0xFFE2574C, 0xFFF2C14E, 0xFF4C82C8, 0xFF5BA66C, 0xFFF29DB8).map { Color(it) }
private val HEX = Path().apply { for (k in 0 until 6) { val a = Math.toRadians(60.0 * k - 90); if (k == 0) moveTo(cos(a).toFloat(), sin(a).toFloat()) else lineTo(cos(a).toFloat(), sin(a).toFloat()) }; close() }

/** What a pile holds, from the top, in words. */
fun told(heap: List<Int>): String {
    if (heap.isEmpty()) return "빈 자리"
    val parts = ArrayList<String>(); var k = heap.lastIndex
    while (k >= 0) { val colour = heap[k]; var n = 0; while (k >= 0 && heap[k] == colour) { n++; k-- }; parts += "${NAMES[colour.mod(NAMES.size)]} ${n}장" }
    return "위에서부터 " + parts.joinToString(", ")
}

/** Where the places of a floor lie in [area]; the same for the screen and the touches. A pile stands on its place and rises above it. */
class Mat(val floor: Floor, area: Rect, most: Float) {
    /** From the middle of a place to its corner. A split screen can leave no room at all; the places are then small, never of no size. */
    val cell = minOf(area.width / 9f, area.height / 10.2f, most).coerceAtLeast(4f)
    private val mid = Offset(area.center.x, area.center.y + cell * .85f)
    private val spots = floor.places.map { (q, r) -> mid + Offset(cell * 1.7321f * (q + r / 2f), cell * 1.5f * r) }
    /** The places in the order they are drawn: the rows at the back first, so that a pile stands in front of the row behind it. */
    val order = floor.places.indices.sortedBy { floor.places[it].second * 10 + floor.places[it].first }
    fun at(place: Int) = spots[place]
    /** The place nearest to [p] among those that [only] lets through, when [p] is on it or close by. */
    fun placeAt(p: Offset, only: (Int) -> Boolean = { true }): Int? =
        spots.indices.filter(only).minByOrNull { (spots[it] - p).getDistanceSquared() }?.takeIf { (spots[it] - p).getDistance() < cell * .95f }
}

/** How much higher each cushion of a pile of [count] lies than the one under it: a high pile is pressed together, so that it never hides the row behind it. */
fun rise(count: Int, s: Float) = s * .2f * minOf(1f, 11f / count.coerceAtLeast(1))

/** One cushion of [colour] with its middle at [at]; the one on [top] of its pile shows its mark. */
fun DrawScope.cushion(colour: Int, at: Offset, s: Float, top: Boolean, alpha: Float = 1f) {
    if (s <= 0f || alpha <= 0f) return
    val kind = colour.mod(CLOTH.size); val cloth = CLOTH[kind]; val w = s * 1.36f; val h = s * .9f
    drawOval(lerp(cloth, Color.Black, .3f).copy(alpha = alpha), Offset(at.x - w / 2, at.y - h / 2 + s * .2f), Size(w, h))
    drawOval(cloth.copy(alpha = alpha), Offset(at.x - w / 2, at.y - h / 2), Size(w, h))
    if (!top) return
    // The mark tells the colour too, for eyes that do not tell the colours apart.
    val ink = lerp(cloth, Color.White, .62f).copy(alpha = alpha); val u = s * .17f; val f = h / w; val pen = s * .075f
    when (kind) {
        0 -> drawOval(ink, Offset(at.x - u, at.y - u * f), Size(u * 2, u * 2 * f))
        1 -> drawOval(ink, Offset(at.x - u * 1.5f, at.y - u * 1.5f * f), Size(u * 3, u * 3 * f), style = Stroke(pen))
        2 -> drawLine(ink, at - Offset(u * 1.8f, 0f), at + Offset(u * 1.8f, 0f), pen, StrokeCap.Round)
        3 -> { drawLine(ink, at - Offset(u * 1.6f, 0f), at + Offset(u * 1.6f, 0f), pen, StrokeCap.Round); drawLine(ink, at - Offset(0f, u * 1.6f * f), at + Offset(0f, u * 1.6f * f), pen, StrokeCap.Round) }
        else -> { drawOval(ink, Offset(at.x - u * 1.9f, at.y - u * .6f * f), Size(u * 1.2f, u * 1.2f * f)); drawOval(ink, Offset(at.x + u * .7f, at.y - u * .6f * f), Size(u * 1.2f, u * 1.2f * f)) }
    }
}

/** A pile standing on [at], its lowest cushion first; the top [hide] cushions are left out, as they are while they are on their way elsewhere. */
fun DrawScope.pile(cushions: List<Int>, at: Offset, s: Float, hide: Int = 0, alpha: Float = 1f) {
    val up = rise(cushions.size, s); val seen = cushions.size - hide
    for (k in 0 until seen) cushion(cushions[k], at - Offset(0f, k * up), s, k == seen - 1, alpha)
}

/** One six-sided board of the floor. */
fun DrawScope.tile(at: Offset, s: Float, colour: Color) { if (s > 0f) withTransform({ translate(at.x, at.y); scale(s, s, Offset.Zero) }) { drawPath(HEX, colour) } }

/** The bare floor. */
fun DrawScope.boards(mat: Mat, room: Room) {
    val c = mat.cell; val under = lerp(room.boards, Color.Black, .22f)
    for (i in mat.order) tile(mat.at(i) + Offset(0f, c * .1f), c * .95f, under)
    for (i in mat.order) tile(mat.at(i), c * .95f, room.boards)
}

/** What is left for a moment where cushions were carried off: a ring of their colour that opens and fades; [age] runs from 0 to 1. */
fun DrawScope.puff(colour: Int, at: Offset, s: Float, age: Float, ink: Color) {
    if (s <= 0f || age >= 1f) return
    val tint = if (colour < 0) ink else lerp(CLOTH[colour.mod(CLOTH.size)], Color.White, .35f)
    for (k in 0 until 8) { val a = k * .7854f + .3f; drawCircle(tint.copy(alpha = 1f - age), s * .09f * (1f - age * .5f), at + Offset(cos(a), sin(a) * .66f) * (s * (.5f + age * .7f))) }
}

/** A floor as it lay at the start, as a picture for the album. */
fun portrait(floor: Floor, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val mat = Mat(floor, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .03f), side.toFloat())
        boards(mat, floor.room)
        for (i in mat.order) pile(floor.start[i], mat.at(i), mat.cell)
    }
}
