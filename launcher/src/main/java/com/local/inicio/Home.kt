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
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

private val ES = Locale("es", "MX")

@Composable
fun HomeScreen(vm: LauncherViewModel, onOpenDrawer: () -> Unit, onSettings: () -> Unit) {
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

    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onSettings() }) }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total < -120f) onOpenDrawer()
                        else if (total > 120f) expandNotifications(ctx)
                    },
                ) { _, dy -> total += dy }
            }
            .systemBarsPadding()
            .padding(horizontal = 28.dp)
    ) {
        Spacer(Modifier.height(56.dp))
        Clock(seconds)
        Spacer(Modifier.height(10.dp))
        if (totalToday >= 60_000L) Text(
            "Hoy: " + formatDuration(totalToday) + " de pantalla",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(interactionSource = null, indication = null) { usageSheet = true }.padding(vertical = 2.dp),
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
                "Desliza hacia arriba para ver tus apps.\nMantén presionada una para fijarla aquí.",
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
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onOpenDrawer() }
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.KeyboardArrowUp, "Todas las apps", tint = MaterialTheme.colorScheme.outline)
        }
    }
    if (usageSheet) UsageSheet(vm) { usageSheet = false }
    if (filteredSheet) FilteredSheet(vm) { filteredSheet = false }
}

/** Algo fijado en la pantalla principal: una app o una carpeta. */
data class HomeItem(val key: String, val label: String, val app: AppEntry?, val folder: Folder?)

@Composable
private fun Clock(seconds: Boolean) {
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
    val date = dt.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES)).replaceFirstChar { it.titlecase(ES) }
    val battery = remember(tick / 60_000) { batteryPercent(ctx) }
    val alarm = remember(tick / 60_000) { nextAlarm(ctx, is24) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Text(
        time,
        style = MaterialTheme.typography.displayLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.clickable(interactionSource = null, indication = null) {
            ctx.safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        },
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            date + (battery?.let { "  ·  $it%" } ?: ""),
            style = MaterialTheme.typography.titleMedium,
            color = muted,
            modifier = Modifier.clickable(interactionSource = null, indication = null) {
                ctx.safeStart(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
            },
        )
    }
    if (alarm != null) {
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Alarm, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(alarm, style = MaterialTheme.typography.bodyMedium, color = muted)
        }
    }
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
