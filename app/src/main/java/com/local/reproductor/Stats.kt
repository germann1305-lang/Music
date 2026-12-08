package com.local.reproductor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Calendar

private enum class Period(val label: String) { MONTH("Este mes"), YEAR("Este año"), ALL("Siempre") }

private data class Ranked<T>(val item: T, val plays: Int)

private data class Summary(
    val plays: Int,
    val minutes: Long,
    val distinct: Int,
    val songs: List<Ranked<Song>>,
    val artists: List<Ranked<String>>,
    val albums: List<Ranked<Song>>,   // canción representativa del álbum
    val favHour: Int?,
)

private fun summarize(period: Period, songs: Map<Long, Song>, counts: Map<Long, Int>, log: List<Pair<Long, Long>>): Summary {
    val cal = Calendar.getInstance()
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH)
    val inPeriod = log.filter { (t, _) ->
        cal.timeInMillis = t
        when (period) {
            Period.MONTH -> cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == month
            Period.YEAR -> cal.get(Calendar.YEAR) == year
            Period.ALL -> true
        }
    }
    // "Siempre" usa el conteo total (incluye lo escuchado antes de que existiera el registro).
    val perSong: Map<Long, Int> = if (period == Period.ALL) counts
    else inPeriod.groupingBy { it.second }.eachCount()
    val known = perSong.filterKeys { it in songs }
    val songsRanked = known.entries.sortedByDescending { it.value }.map { Ranked(songs.getValue(it.key), it.value) }
    val artists = songsRanked.groupBy { it.item.artist }.map { (a, l) -> Ranked(a, l.sumOf { it.plays }) }
        .sortedByDescending { it.plays }
    val albums = songsRanked.groupBy { it.item.albumId }.map { (_, l) -> Ranked(l.first().item, l.sumOf { it.plays }) }
        .sortedByDescending { it.plays }
    val minutes = songsRanked.sumOf { it.item.durationMs * it.plays } / 60000
    val hours = (if (period == Period.ALL) log else inPeriod).map { (t, _) ->
        cal.timeInMillis = t; cal.get(Calendar.HOUR_OF_DAY)
    }
    val favHour = hours.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    return Summary(songsRanked.sumOf { it.plays }, minutes, songsRanked.size, songsRanked, artists, albums, favHour)
}

/** "Tu resumen": tus números de escucha, cuando quieras. */
@Composable
fun StatsScreen(vm: PlayerViewModel, songs: List<Song>, covers: Map<String, File>, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tick by vm.historyTick.collectAsState()
    var period by remember { mutableStateOf(Period.MONTH) }
    val byId = remember(songs) { songs.associateBy { it.id } }
    val counts = remember(tick) { vm.playCounts() }
    val log = remember(tick) { vm.playLog() }
    val sum = remember(period, byId, counts, log) { summarize(period, byId, counts, log) }

    Surface(Modifier.fillMaxSize(), color = cs.background) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 60.dp)) {
            item {
                Box {
                    if (!LocalFullBlack.current) Box(
                        Modifier.matchParentSize().background(
                            Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.35f), Color.Transparent))
                        )
                    )
                    Column(Modifier.statusBarsPadding()) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
                        }
                        Text("Tu resumen", style = MaterialTheme.typography.headlineLarge,
                            modifier = Modifier.padding(horizontal = 20.dp).rise())
                        Text("Tu música en números, cuando quieras verla.", color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp).rise(1))
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Period.entries.forEach { p -> Pill(p.label, p == period) { period = p } }
                        }
                    }
                }
            }
            item {
                AnimatedContent(
                    targetState = sum,
                    transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(150)) },
                    label = "resumen",
                ) { s ->
                    if (s.plays == 0) {
                        EmptyState(
                            if (period == Period.ALL) "Todavía no hay reproducciones. Escucha música y aquí aparecerán tus favoritas."
                            else "Aún no hay reproducciones en este periodo."
                        )
                    } else Column {
                        BigNumbers(s)
                        s.songs.firstOrNull()?.let { TopSongCard(it, covers) }
                    }
                }
            }
            if (sum.songs.isNotEmpty()) {
                item { SectionTitle("Canciones más escuchadas") }
                val top = sum.songs.take(10)
                val max = top.first().plays
                itemsIndexed(top, key = { _, r -> "s${r.item.id}${period}" }) { i, r ->
                    RankRow(i + 1, r.item.artModel(covers), r.item.title, r.item.artist, r.plays, max, Modifier.rise(i)) {
                        vm.playList(top.map { it.item }, i, source = "Tu resumen")
                    }
                }
                item { SectionTitle("Artistas") }
                val artists = sum.artists.take(5)
                itemsIndexed(artists, key = { _, r -> "a${r.item}${period}" }) { i, r ->
                    RankRow(i + 1, sum.songs.first { it.item.artist == r.item }.item.artModel(covers), r.item, null,
                        r.plays, artists.first().plays, Modifier.rise(i), round = true) {}
                }
                item { SectionTitle("Álbumes") }
                val albums = sum.albums.take(5)
                itemsIndexed(albums, key = { _, r -> "al${r.item.albumId}${period}" }) { i, r ->
                    RankRow(i + 1, r.item.artModel(covers), r.item.album, r.item.artist, r.plays, albums.first().plays, Modifier.rise(i)) {}
                }
            }
        }
    }
}

@Composable
private fun BigNumbers(s: Summary) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(accentBrush()).padding(22.dp)
    ) {
        Text("MINUTOS ESCUCHADOS", color = cs.onPrimary.copy(alpha = 0.75f), fontSize = 12.sp, letterSpacing = 1.5.sp,
            fontWeight = FontWeight.SemiBold)
        CountUp(s.minutes, MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold, fontSize = 64.sp), cs.onPrimary)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            Stat("Reproducciones", s.plays.toLong())
            Stat("Canciones", s.distinct.toLong())
            s.favHour?.let { h ->
                Column {
                    Text("%02d:00".format(h), color = cs.onPrimary, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    Text("Tu hora", color = cs.onPrimary.copy(alpha = 0.75f), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Long) {
    val c = MaterialTheme.colorScheme.onPrimary
    Column {
        CountUp(value, MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp), c)
        Text(label, color = c.copy(alpha = 0.75f), fontSize = 12.sp)
    }
}

/** Número que cuenta hacia arriba al aparecer. */
@Composable
private fun CountUp(target: Long, style: androidx.compose.ui.text.TextStyle, color: Color) {
    val anim = remember(target) { Animatable(0f) }
    LaunchedEffect(target) { anim.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    Text("%,d".format((target * anim.value).toLong()), style = style, color = color)
}

@Composable
private fun TopSongCard(r: Ranked<Song>, covers: Map<String, File>) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainerHigh).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(r.item.artModel(covers), 96.dp, radius = 16.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("TU CANCIÓN #1", fontSize = 11.sp, letterSpacing = 1.5.sp, color = cs.primary, fontWeight = FontWeight.Bold)
            Text(r.item.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(r.item.artist, color = cs.onSurfaceVariant, fontSize = 13.sp, maxLines = 1)
            Text("${r.plays} ${if (r.plays == 1) "vez" else "veces"}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun RankRow(
    rank: Int, art: Any?, title: String, subtitle: String?, plays: Int, max: Int,
    modifier: Modifier, round: Boolean = false, onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val fill = remember { Animatable(0f) }
    LaunchedEffect(plays, max) { fill.animateTo(plays / max.coerceAtLeast(1).toFloat(), tween(800, easing = FastOutSlowInEasing)) }
    Row(
        modifier.fillMaxWidth().pressable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("$rank", style = MaterialTheme.typography.titleLarge, color = if (rank == 1) cs.primary else cs.onSurfaceVariant,
            modifier = Modifier.width(34.dp))
        Artwork(art, 48.dp, radius = if (round) 24.dp else 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(cs.surfaceContainerHigh)) {
                Box(Modifier.fillMaxWidth(fill.value).fillMaxHeight().clip(CircleShape).background(accentBrush()))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text("$plays", fontWeight = FontWeight.Bold)
    }
}

// ───────────────────────── Ecualizador ─────────────────────────

@Composable
fun EqualizerScreen(onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ui by Eq.ui.collectAsState()
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
                Text("Ecualizador", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                ui?.let { u -> Switch(checked = u.enabled, onCheckedChange = Eq::setEnabled, modifier = Modifier.padding(end = 12.dp)) }
            }
            val u = ui
            if (u == null) {
                EmptyState("Reproduce una canción para usar el ecualizador.")
                return@Column
            }
            val alpha = if (u.enabled) 1f else 0.4f
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Pill("Plano", u.preset == -1 && u.levels.all { it == 0 }) { Eq.reset() }
                u.presets.forEachIndexed { i, name -> Pill(name, u.preset == i) { Eq.usePreset(i) } }
            }
            if (!u.enabled) Text(
                "Actívalo con el interruptor de arriba.", color = cs.onSurfaceVariant, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Row(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                u.freqsHz.forEachIndexed { band, hz ->
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        val db = u.levels[band] / 100f
                        Text((if (db > 0) "+" else "") + "%.0f".format(db), fontSize = 12.sp, color = cs.onSurfaceVariant)
                        VerticalBandSlider(
                            value = u.levels[band].toFloat(),
                            range = u.minLevel.toFloat()..u.maxLevel.toFloat(),
                            enabled = u.enabled,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        ) { Eq.setLevel(band, it.toInt()) }
                        Text(if (hz >= 1000) "${hz / 1000}k" else "$hz", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface.copy(alpha = alpha))
                    }
                }
            }
            if (u.bass >= 0) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text("Refuerzo de bajos", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = u.bass.toFloat(), onValueChange = { Eq.setBass(it.toInt()) },
                        valueRange = 0f..1000f, enabled = u.enabled,
                    )
                }
            }
        }
    }
}

/** Barra vertical de una banda: arrastra hacia arriba para subir. */
@Composable
private fun VerticalBandSlider(
    value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean,
    modifier: Modifier, onChange: (Float) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val change by rememberUpdatedState(onChange)
    val frac = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    val shown by animateFloatAsState(frac, spring(stiffness = Spring.StiffnessMediumLow), label = "banda")
    androidx.compose.foundation.Canvas(
        modifier.padding(vertical = 10.dp).then(
            if (!enabled) Modifier else Modifier.pointerInputBand { y, h ->
                val f = (1f - y / h).coerceIn(0f, 1f)
                change(range.start + f * (range.endInclusive - range.start))
            }
        )
    ) {
        val cx = size.width / 2
        val track = 6.dp.toPx()
        val mid = size.height / 2
        drawRoundRect(
            cs.surfaceContainerHigh, topLeft = androidx.compose.ui.geometry.Offset(cx - track / 2, 0f),
            size = androidx.compose.ui.geometry.Size(track, size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(track / 2)
        )
        val y = size.height * (1f - shown)
        val top = minOf(y, mid)
        val col = if (enabled) cs.primary else cs.onSurfaceVariant
        drawRoundRect(
            col, topLeft = androidx.compose.ui.geometry.Offset(cx - track / 2, top),
            size = androidx.compose.ui.geometry.Size(track, kotlin.math.abs(y - mid).coerceAtLeast(1f)),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(track / 2)
        )
        drawCircle(if (enabled) Color.White else cs.onSurfaceVariant, radius = 11.dp.toPx(),
            center = androidx.compose.ui.geometry.Offset(cx, y))
    }
}

private fun Modifier.pointerInputBand(onPos: (Float, Float) -> Unit): Modifier =
    this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            onPos(down.position.y, size.height.toFloat())
            drag(down.id) { c ->
                onPos(c.position.y, size.height.toFloat())
                c.consume()
            }
        }
    }
