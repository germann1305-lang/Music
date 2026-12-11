package com.local.inicio

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

private val ES = Locale("es", "MX")

@Composable
fun HomeScreen(vm: LauncherViewModel, onOpenDrawer: (search: Boolean) -> Unit, onSettings: () -> Unit, onScreenTime: () -> Unit) {
    val ctx = LocalContext.current
    val apps by vm.apps.collectAsState()
    val favKeys by vm.favorites.collectAsState()
    val folders by vm.folders.collectAsState()
    val favs = remember(apps, favKeys, folders) {
        val byKey = apps.associateBy { it.key }
        val fByKey = folders.associateBy { it.key }
        favKeys.mapNotNull { k ->
            byKey[k]?.let { HomeItem(k, it.label, it, null) } ?: fByKey[k]?.let { HomeItem(k, it.name, null, it) }
        }
    }
    val usage by Detox.usage.collectAsState()
    val filtered by Detox.filtered.collectAsState()
    val own = LocalContext.current.packageName
    val totalToday = remember(usage) { usage.filterKeys { it != own }.values.sum() }
    var usageSheet by remember { mutableStateOf(false) }
    var filteredSheet by remember { mutableStateOf(false) }
    val showMusic by vm.showMusic.collectAsState()
    val now by vm.music.state.collectAsState()
    val seconds by vm.showSeconds.collectAsState()
    val tutorial by vm.tutorial.collectAsState()
    val step = Tutorial.steps.getOrNull(tutorial)

    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { vm.tutorialEvent("ajustes"); onSettings() }) }
            .pointerInput(Unit) {
                var dx = 0f
                var dy = 0f
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f },
                    onDragEnd = {
                        // Gana la dirección en la que más se movió el dedo.
                        if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                            if (dx < -120f) { vm.tutorialEvent("izquierda"); onOpenDrawer(false) }
                            else if (dx > 120f) { vm.tutorialEvent("derecha"); onScreenTime() }
                        } else {
                            if (dy < -120f) { vm.tutorialEvent("arriba"); onOpenDrawer(true) }
                            else if (dy > 120f) { vm.tutorialEvent("abajo"); expandNotifications(ctx) }
                        }
                    },
                ) { _, d -> dx += d.x; dy += d.y }
            }
            .systemBarsPadding()
            .padding(horizontal = 28.dp)
    ) {
        Spacer(Modifier.height(28.dp))
        Clock(seconds) { vm.tutorialEvent("reloj") }
        if (step != null && !step.inDrawer) {
            Spacer(Modifier.height(16.dp))
            TutorialCard(tutorial, onNext = { vm.tutorialEvent("siguiente") }, onSkip = vm::skipTutorial)
        }
        Spacer(Modifier.height(10.dp))
        if (totalToday >= 60_000L) Text(
            "Hoy: " + formatDuration(totalToday) + " de pantalla",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(interactionSource = null, indication = null) { onScreenTime() }.padding(vertical = 2.dp),
        )
        if (filtered.isNotEmpty()) Text(
            "${filtered.size} " + (if (filtered.size == 1) "notificación filtrada" else "notificaciones filtradas"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(interactionSource = null, indication = null) { filteredSheet = true }.padding(vertical = 2.dp),
        )
        Spacer(Modifier.weight(1f))

        if (favs.isEmpty()) {
            Text(
                "Desliza a la izquierda para ver tus apps.\nMantén presionada una para fijarla aquí.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                favs.forEachIndexed { i, item ->
                    FavoriteItem(vm, item, first = i == 0, last = i == favs.lastIndex)
                }
            }
        }

        Spacer(Modifier.weight(1f))
        val np = now
        if (showMusic && np != null) {
            MusicCard(np, vm.music)
            Spacer(Modifier.height(14.dp))
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { ctx.safeStart(Intent(Intent.ACTION_DIAL)) }) {
                Icon(Icons.Rounded.Call, "Teléfono", tint = MaterialTheme.colorScheme.onBackground)
            }
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onOpenDrawer(false) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, "Todas las apps", tint = MaterialTheme.colorScheme.outline)
            }
            IconButton(onClick = { openCamera(ctx) }) {
                Icon(Icons.Rounded.PhotoCamera, "Cámara", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
    if (filteredSheet) FilteredSheet(vm) { filteredSheet = false }
}

/** Algo fijado en la pantalla principal: una app o una carpeta. */
data class HomeItem(val key: String, val label: String, val app: AppEntry?, val folder: Folder?)

/** Hora y fecha dentro de un arco que muestra la batería. */
@Composable
private fun Clock(seconds: Boolean, onClockTap: () -> Unit) {
    val ctx = LocalContext.current
    val tick by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000 - value % 1000)
        }
    }
    val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(tick), ZoneId.systemDefault())
    val is24 = DateFormat.is24HourFormat(ctx)
    val time = dt.format(DateTimeFormatter.ofPattern((if (is24) "HH:mm" else "h:mm") + if (seconds) ":ss" else "", ES))
    val date = dt.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", ES))
    val battery = remember(tick / 30_000) { batteryPercent(ctx) }
    val alarm = remember(tick / 60_000) { nextAlarm(ctx, is24) }
    val scheme = MaterialTheme.colorScheme
    val c1 = scheme.primary
    val c2 = scheme.secondary
    val track = scheme.outline

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(232.dp)
                .clip(CircleShape)
                .clickable {
                    onClockTap()
                    ctx.safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 3.dp.toPx()
                val tl = Offset(sw, sw)
                val sz = Size(size.width - 2 * sw, size.height - 2 * sw)
                drawArc(track.copy(alpha = 0.5f), 0f, 360f, false, tl, sz, style = Stroke(sw))
                val pct = (battery ?: 0) / 100f
                drawArc(
                    Brush.sweepGradient(listOf(c1, c2, c1)), -90f, 360f * pct, false, tl, sz,
                    style = Stroke(sw, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    time,
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = if (seconds) 50.sp else 64.sp, lineHeight = 68.sp),
                    color = scheme.onBackground,
                )
                Text(
                    date,
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.clickable(interactionSource = null, indication = null) {
                        ctx.safeStart(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
                    },
                )
                if (battery != null) Text(
                    "$battery%", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (alarm != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Alarm, null, tint = scheme.primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(alarm, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

private fun openCamera(ctx: Context) {
    val still = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    if (runCatching { ctx.startActivity(still.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
        ctx.safeStart(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteItem(vm: LauncherViewModel, item: HomeItem, first: Boolean, last: Boolean) {
    var menu by remember { mutableStateOf(false) }
    var openFolder by remember { mutableStateOf(false) }
    val move: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        if (!first) DropdownMenuItem(text = { Text("Subir") }, onClick = { vm.moveFavorite(item.key, -1); menu = false })
        if (!last) DropdownMenuItem(text = { Text("Bajar") }, onClick = { vm.moveFavorite(item.key, 1); menu = false })
    }
    Box {
        Text(
            item.label + if (item.folder != null) "  ›" else "",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .combinedClickable(
                    onClick = { if (item.app != null) vm.launch(item.app) else openFolder = true },
                    onLongClick = { menu = true },
                )
                .padding(vertical = 8.dp, horizontal = 2.dp),
        )
        if (item.app != null) AppMenu(vm, item.app, menu, { menu = false }, extra = move)
        else DropdownMenu(menu, onDismissRequest = { menu = false }) {
            move()
            DropdownMenuItem(text = { Text("Quitar de inicio") }, onClick = { vm.toggleFavorite(item.key); menu = false })
        }
    }
    if (openFolder && item.folder != null) FolderSheet(vm, item.folder.id) { openFolder = false }
}

@Composable
private fun MusicCard(np: NowPlaying, music: MusicLink) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(scheme.surfaceContainer)
            .clickable { music.openPlayer() }
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(accentBrush()),
                contentAlignment = Alignment.Center,
            ) {
                val art = np.art
                if (art != null) Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Rounded.MusicNote, null, tint = scheme.onPrimary)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    if (np.hasQueue) np.title.ifEmpty { "Sin título" } else "Reproductor",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (np.hasQueue) np.artist.ifEmpty { "Artista desconocido" } else "Toca play para seguir escuchando",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (np.hasQueue) IconButton(onClick = { music.previous() }) {
                Icon(Icons.Rounded.SkipPrevious, "Anterior", tint = scheme.onSurface)
            }
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accentBrush())
                    .clickable { music.playPause() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (np.isPlaying) "Pausa" else "Reproducir",
                    tint = scheme.onPrimary,
                )
            }
            if (np.hasQueue) IconButton(onClick = { music.next() }) {
                Icon(Icons.Rounded.SkipNext, "Siguiente", tint = scheme.onSurface)
            }
        }
        if (np.hasQueue && np.durationMs > 0) {
            Spacer(Modifier.height(10.dp))
            WaveProgress(np.bars, np.positionMs.toFloat() / np.durationMs, onSeek = music::seekTo)
        }
    }
}

/** La misma onda del Reproductor: la parte ya escuchada lleva el color de la portada. */
@Composable
private fun WaveProgress(bars: FloatArray?, fraction: Float, onSeek: (Float) -> Unit) {
    val c1 = MaterialTheme.colorScheme.primary
    val c2 = MaterialTheme.colorScheme.secondary
    val dim = MaterialTheme.colorScheme.outline
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(if (bars != null) 28.dp else 6.dp)
            .pointerInput(Unit) { detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) } }
    ) {
        val f = fraction.coerceIn(0f, 1f)
        val brush = Brush.horizontalGradient(listOf(c1, c2), startX = 0f, endX = size.width)
        if (bars == null || bars.isEmpty()) {
            val h = 3.dp.toPx()
            val y = (size.height - h) / 2
            drawRoundRect(dim, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(brush, Offset(0f, y), Size(size.width * f, h), CornerRadius(h / 2))
            return@Canvas
        }
        val n = 56
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        val minH = 3.dp.toPx()
        for (i in 0 until n) {
            // Toma el valor más alto del tramo de la onda que cae en esta barra.
            val from = i * bars.size / n
            val to = max(from + 1, (i + 1) * bars.size / n)
            var v = 0f
            for (j in from until to.coerceAtMost(bars.size)) v = max(v, bars[j])
            val h = max(minH, v.coerceIn(0f, 1f) * size.height)
            val x = i * (w + gap)
            val top = (size.height - h) / 2
            val played = (x + w / 2) / size.width <= f
            if (played) drawRoundRect(brush, Offset(x, top), Size(w, h), CornerRadius(w / 2))
            else drawRoundRect(dim, Offset(x, top), Size(w, h), CornerRadius(w / 2))
        }
    }
}

fun Context.safeStart(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun batteryPercent(ctx: Context): Int? = runCatching {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) null else level * 100 / scale
}.getOrNull()

private fun nextAlarm(ctx: Context, is24: Boolean): String? = runCatching {
    val next = ctx.getSystemService(AlarmManager::class.java).nextAlarmClock ?: return null
    val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(next.triggerTime), ZoneId.systemDefault())
    if (dt.isAfter(LocalDateTime.now().plusHours(24))) return null
    dt.format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", ES))
}.getOrNull()

@SuppressLint("WrongConstant")
fun expandNotifications(ctx: Context) {
    runCatching {
        val sb = ctx.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
    }
}
