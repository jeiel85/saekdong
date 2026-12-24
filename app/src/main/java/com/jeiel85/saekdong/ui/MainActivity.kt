package com.jeiel85.saekdong.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.saekdong.core.Piling
import com.jeiel85.saekdong.core.Step
import com.jeiel85.saekdong.core.Floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("floor", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val piling = remember(number) { Piling(Floor(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) ROOMS[0] else piling.floor.room
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (piling.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(piling, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("floor", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("같은 빛깔끼리 모이면 마음도 가지런해져요.", "자리가 없으면 치워 드릴게요.", "한 장씩 쌓다 보면 어느새 가득이에요.", "서두르지 않아도 다 모여요.", "고운 빛깔이 한자리에 모였어요.")

private class Fly(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)
private class Puff(val at: Offset, val colour: Int, var age: Float)

@Composable
private fun Play(piling: Piling, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val floor = piling.floor; val room = floor.room
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(piling.done) }
    // The waiting pile that a tap has chosen, the one under a moving finger, where that finger is, and the one that last would not lie down (it shakes its head).
    var picked by remember { mutableIntStateOf(-1) }
    var dragged by remember { mutableIntStateOf(-1) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var tried by remember { mutableIntStateOf(-1) }
    var shake by remember { mutableFloatStateOf(1f) }
    // What is drawn runs a little behind what has happened: the piles as they are shown, the steps still to be shown, and how far the first of them has come.
    val shown = remember { List(floor.places.size) { ArrayList(piling.pile(it)) } }
    val pending = remember { ArrayDeque<Step>() }
    var moving by remember { mutableFloatStateOf(0f) }
    var notes by remember { mutableIntStateOf(0) }
    val puffs = remember { ArrayList<Puff>() }
    val flies = remember { ArrayList<Fly>() }
    /** Shows at once all that has happened. */
    fun catchUp() { pending.clear(); moving = 0f; for (i in shown.indices) { shown[i].clear(); shown[i] += piling.pile(i) } }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val wide = w > h; val bar = 60 * px; val gap = 16 * px
        // The piles wait in a strip below the floor, or beside it on a wide screen.
        val strip = if (wide) Rect(w * .6f, h / 2 - 70 * px, w - gap, h / 2 + 70 * px) else Rect(gap, h - bar - minOf(132 * px, h * .2f), w - gap, h - bar)
        val area = if (wide) Rect(gap, bar, w * .58f, h - bar) else Rect(gap, bar, w - gap, strip.top - 8 * px)
        val mat = remember(w, h) { Mat(floor, area, 60 * px) }
        val c = mat.cell
        val small = minOf(c * .85f, strip.width / 3 / 1.7f, strip.height / 2.5f).coerceAtLeast(2f)
        fun slot(k: Int) = Rect(strip.left + strip.width * k / 3, strip.top, strip.left + strip.width * (k + 1) / 3, strip.bottom)
        // A pile under the finger is held a little above it, so that the finger does not hide where it goes.
        fun held(p: Offset) = p - Offset(0f, c * 1.2f)

        /** Sets the pile of [slot] down on [place], or has it shake its head when it cannot lie there. */
        fun put(slot: Int, place: Int?): Boolean {
            catchUp()
            val heap = piling.waiting.getOrNull(slot)
            val steps = if (heap != null && place != null) piling.place(slot, place) else null
            if (heap == null || place == null || steps == null) { tried = slot; shake = 0f; sound.tok(.1f); return false }
            // The pile lies down as it came; what it sets off is shown step by step.
            shown[place] += heap; pending += steps; notes = 0
            sound.tok(.16f); picked = -1; version++; save(piling.log)
            return true
        }

        LaunchedEffect(w, h) {
            dragged = -1
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                val step = pending.firstOrNull()
                if (step != null) {
                    moving += dt / if (step.to < 0) .34f else .22f
                    if (moving >= 1f) {
                        // The step is over: the cushions lie where they went, or are gone.
                        val heap = shown[step.from]; val high = heap.size
                        repeat(minOf(step.count, heap.size)) { heap.removeAt(heap.lastIndex) }
                        if (step.to >= 0) { repeat(step.count) { shown[step.to] += step.colour }; sound.tok(.12f) }
                        else { puffs += Puff(mat.at(step.from) - Offset(0f, heap.size * rise(high, c)), step.colour, 0f); sound.place(notes++); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        pending.removeFirst(); moving = 0f
                    }
                } else if (!finished && piling.done) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                // The floor is drawn anew only while something on it moves.
                if (finished || step != null || puffs.isNotEmpty() || flies.isNotEmpty() || shake < 1f) time += dt
                if (shake < 1f) shake = (shake + dt / .35f).coerceAtMost(1f)
                puffs.removeAll { it.age += dt / .7f; it.age >= 1f }
                flies.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && flies.size < 26 && Random.nextFloat() < dt * 5) flies += Fly(Offset(Random.nextFloat() * w, h * (.2f + Random.nextFloat() * .6f)), Offset((Random.nextFloat() - .5f) * 30 * px, -(8 + Random.nextFloat() * 22) * px), 1f, (1.6f + Random.nextFloat() * 2) * px, Random.nextFloat() * 6f)
            }
        }

        val saying = when { version < 0 -> ""; finished -> "${floor.number}번째 마루의 방석 ${floor.goal}장을 모두 걷었어요"; else -> "방석 ${floor.goal}장 중 ${minOf(piling.carried, floor.goal)}장을 걷었어요" }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); if (finished) return@awaitEachGesture
                // A drag that was broken off, by a turn of the screen for one, leaves nothing in the hand.
                down.consume(); dragged = -1; var far = false; var taken = false
                val from = (0..2).firstOrNull { slot(it).contains(down.position) && piling.waiting[it] != null } ?: -1
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: nothing is set down for that.
                    if (!change.pressed && change.isConsumed) taken = true
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) far = true
                    change.consume()
                    if (!taken) finger = change.position
                    if (far && from >= 0 && dragged < 0) { dragged = from; picked = -1 }
                    if (!change.pressed) break
                }
                val was = dragged; dragged = -1
                when {
                    taken -> {}
                    // A pile let go over the floor lies down on the free place under it; let go anywhere else it goes back.
                    was >= 0 -> mat.placeAt(held(finger)) { piling.pile(it).isEmpty() }?.let { put(was, it) }
                    far -> {}
                    from >= 0 -> { picked = if (picked == from) -1 else from; sound.tok(.1f) }
                    // A chosen pile goes to the place that is tapped.
                    picked >= 0 -> mat.placeAt(down.position)?.let { put(picked, it) }
                }
                version++
            }
        }) {
            time; version
            boards(mat, room)
            val step = pending.firstOrNull()
            // The free place the pile in the hand would come to lie on.
            if (dragged >= 0) mat.placeAt(held(finger)) { piling.pile(it).isEmpty() }?.let { tile(mat.at(it), c * .95f, room.ink.copy(alpha = .16f)) }
            for (i in mat.order) {
                val heap = shown[i]; if (heap.isEmpty()) continue
                val leaving = if (step != null && step.from == i) minOf(step.count, heap.size) else 0
                pile(heap, mat.at(i), c, leaving)
                // Cushions that are carried off grow small where they lay.
                if (step != null && leaving > 0 && step.to < 0) { val up = rise(heap.size, c); for (k in heap.size - leaving until heap.size) cushion(heap[k], mat.at(i) - Offset(0f, k * up), c * (1f - moving * .8f), k == heap.lastIndex, 1f - moving) }
            }
            // Cushions on their way to the pile beside them go in a low arc.
            if (step != null && step.to >= 0) {
                val from = shown[step.from]; val to = shown[step.to]; val e = moving * moving * (3 - 2 * moving)
                val a = mat.at(step.from) - Offset(0f, (from.size - step.count).coerceAtLeast(0) * rise(from.size, c)); val b = mat.at(step.to) - Offset(0f, to.size * rise(to.size + step.count, c))
                val at = a + (b - a) * e - Offset(0f, sin(e * 3.1416f) * c * .8f)
                for (k in 0 until step.count) cushion(step.colour, at - Offset(0f, k * c * .2f), c, k == step.count - 1)
            }
            for (p in puffs) puff(p.colour, p.at, c, p.age, room.ink)
            // When the floor is done the piles that are left go: the closing words stand where they waited.
            if (!finished) for (k in 0..2) {
                val heap = piling.waiting[k] ?: continue; val s = slot(k)
                if (k == picked) drawRoundRect(room.ink.copy(alpha = .14f), s.topLeft + Offset(4 * px, 4 * px), Size(s.width - 8 * px, s.height - 8 * px), CornerRadius(16 * px))
                if (k == dragged) pile(heap, held(finger), c, alpha = .96f)
                else pile(heap, Offset(s.center.x, s.center.y + small * .5f) + if (k == tried && shake < 1f) Offset(sin(shake * 19f) * (1 - shake) * small * .5f, 0f) else Offset.Zero, small)
            }
            for (f in flies) { val a = (f.life * 3).coerceAtMost(1f) * (.5f + .5f * sin(time * 4f + f.beat)); drawCircle(Color(0xFFFFD98A).copy(alpha = .25f * a), f.size * 3.2f, f.at); drawCircle(Color(0xFFFFF6DC).copy(alpha = a), f.size, f.at) }
        }
        // The floor and the waiting piles as a screen reader meets them: a pile is chosen, and then a place for it.
        if (version >= 0 && !finished) {
            for (i in floor.places.indices) {
                val words = "${i + 1}번 자리, ${told(piling.pile(i))}"
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((mat.at(i).x - c * .7f).roundToInt(), (mat.at(i).y - c * .7f).roundToInt()) }.size((c * 1.4f / px).dp).semantics {
                    contentDescription = words
                    onClick("놓기") { if (picked >= 0) put(picked, i); version++; true }
                })
            }
            for (k in 0..2) {
                val heap = piling.waiting[k] ?: continue; val s = slot(k)
                val words = "${k + 1}번째 방석 더미, ${told(heap)}" + if (k == picked) ", 고름" else ""
                Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset(s.left.roundToInt(), s.top.roundToInt()) }.size((s.width / px).dp, (s.height / px).dp).semantics {
                    contentDescription = words
                    onClick("고르기") { picked = k; version++; true }
                })
            }
        }
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${floor.number}번째 마루", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = room.ink)
            Text(if (version >= 0) "방석 ${minOf(piling.carried, floor.goal)}/${floor.goal} · ${room.name.substringBefore(' ')}" else "", Modifier.weight(1f).padding(start = 10.dp), color = room.ink, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", room.ink, setSound)
            Tool(Icons.Outlined.GridView, "다 걷은 마루 보기", room.ink, album)
        }
        if (!finished) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (version >= 0 && piling.full) "빈 자리가 없어요. 전구를 누르면 가장 높은 더미를 치워요"
                else if (floor.number < 3) "방석 더미를 끌어다 놓아요. 같은 빛깔 ${Floor.FULL}장이 모이면 걷어 가요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = room.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            // While a pile is in the hand the buttons wait: the floor does not change under it.
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", room.ink) { if (dragged < 0 && piling.undo()) { catchUp(); puffs.clear(); picked = -1; version++; save(piling.log); sound.tok(.18f) } }
            Tool(Icons.Outlined.Lightbulb, "하나 놓아 주기", room.ink) {
                val h = if (dragged < 0) piling.hint() else return@Tool
                if (h != null) put(h.first, h.second) else piling.clear()?.let { place -> catchUp(); puffs += Puff(mat.at(place), -1, 0f); picked = -1; version++; save(piling.log); sound.tok(.2f) }
            }
        }
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).fillMaxWidth(if (wide) .42f else 1f), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
                Text("방석 ${floor.goal}장을\n가지런히 걷었어요", color = room.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text(WORDS[floor.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = room.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(room.ink, room.ground)) { Text("다음 마루로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Room, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 다 걷은 마루가\n없어요" else "방석을 다 걷은 마루\n${done}곳", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Floor, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Floor(i).let { it to portrait(it) } } }
            val light = card?.first?.room ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 마루" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Room) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
