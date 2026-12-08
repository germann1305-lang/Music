package com.local.reproductor

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage

private enum class LibTab(val label: String) {
    SONGS("Canciones"), ALBUMS("Álbumes"), ARTISTS("Artistas"), FOLDERS("Carpetas")
}

private data class Group(
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val artUri: Uri?,
)

@Composable
fun App(vm: PlayerViewModel) {
    val ctx = LocalContext.current
    val audioPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val perms = if (Build.VERSION.SDK_INT >= 33)
        arrayOf(audioPerm, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(audioPerm)

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, audioPerm) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted = res[audioPerm] == true
        if (granted) vm.loadSongs()
    }
    LaunchedEffect(Unit) { if (granted) vm.loadSongs() else launcher.launch(perms) }

    val songs by vm.songs.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val st by vm.state.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(LibTab.SONGS) }
    var openGroup by remember { mutableStateOf<Group?>(null) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = showPlayer || openGroup != null || query.isNotEmpty()) {
        when {
            showPlayer -> showPlayer = false
            openGroup != null -> openGroup = null
            else -> query = ""
        }
    }

    if (showPlayer && st.currentId != null) {
        NowPlaying(st, vm, onClose = { showPlayer = false })
        return
    }

    Scaffold(
        bottomBar = {
            if (st.currentId != null) MiniPlayer(st, vm, onOpen = { showPlayer = true })
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            when {
                !granted -> PermissionNeeded { launcher.launch(perms) }
                openGroup != null -> {
                    val g = openGroup!!
                    GroupDetail(g, st.currentId, vm, onBack = { openGroup = null })
                }
                else -> {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        placeholder = { Text("Buscar canción, artista o álbum") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, "Borrar")
                            }
                        },
                        singleLine = true,
                    )
                    if (query.isNotBlank()) {
                        val q = query.trim()
                        val results = songs.filter {
                            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
                        }
                        SongList(results, st.currentId, vm)
                    } else {
                        ScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 8.dp) {
                            LibTab.entries.forEach { t ->
                                Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.label) })
                            }
                        }
                        if (loaded && songs.isEmpty()) {
                            EmptyState("No encontré música en el teléfono.")
                        } else when (tab) {
                            LibTab.SONGS -> SongList(songs, st.currentId, vm, showShuffleHeader = true)
                            LibTab.ALBUMS -> GroupList(albums(songs)) { openGroup = it }
                            LibTab.ARTISTS -> GroupList(artists(songs)) { openGroup = it }
                            LibTab.FOLDERS -> GroupList(folders(songs)) { openGroup = it }
                        }
                    }
                }
            }
        }
    }
}

private fun albums(songs: List<Song>) = songs.groupBy { it.albumId }.values.map { list ->
    val s = list.sortedWith(compareBy({ it.track }, { it.title.lowercase() }))
    Group(s.first().album, s.first().artist + " · " + s.size + " canciones", s, s.first().artUri)
}.sortedBy { it.title.lowercase() }

private fun artists(songs: List<Song>) = songs.groupBy { it.artist }.map { (name, list) ->
    val s = list.sortedWith(compareBy({ it.album.lowercase() }, { it.track }))
    Group(name, "${s.map { it.albumId }.distinct().size} álbumes · ${s.size} canciones", s, s.first().artUri)
}.sortedBy { it.title.lowercase() }

private fun folders(songs: List<Song>) = songs.groupBy { it.folderPath }.map { (path, list) ->
    val s = list.sortedBy { it.title.lowercase() }
    Group(s.first().folderName, "${s.size} canciones · $path", s, null)
}.sortedBy { it.title.lowercase() }

@Composable
private fun PermissionNeeded(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Necesito permiso para leer la música de tu teléfono.", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRequest) { Text("Dar permiso") }
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text(text) }
}

@Composable
fun Artwork(uri: Uri?, size: Int, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size.dp)
            .clip(RoundedCornerShape(if (size > 100) 16.dp else 6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.MusicNote, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size((size / 2).dp)
        )
        if (uri != null) {
            AsyncImage(
                model = uri, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun SongList(
    songs: List<Song>,
    currentId: String?,
    vm: PlayerViewModel,
    showShuffleHeader: Boolean = false,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        if (showShuffleHeader && songs.isNotEmpty()) {
            item {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    AssistChip(
                        onClick = { vm.shuffleAll(songs) },
                        label = { Text("Aleatorio (${songs.size})") },
                        leadingIcon = { Icon(Icons.Filled.Shuffle, null) }
                    )
                }
            }
        }
        itemsIndexed(songs, key = { _, s -> s.id }) { i, song ->
            SongRow(song, song.id.toString() == currentId) { vm.playList(songs, i) }
        }
    }
}

@Composable
private fun SongRow(song: Song, playing: Boolean, onClick: () -> Unit) {
    val color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Artwork(song.artUri, 48) },
        headlineContent = {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = color,
                fontWeight = if (playing) FontWeight.Bold else FontWeight.Normal)
        },
        supportingContent = {
            Text("${song.artist} · ${song.album}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = { Text(formatTime(song.durationMs), style = MaterialTheme.typography.labelMedium) },
    )
}

@Composable
private fun GroupList(groups: List<Group>, onOpen: (Group) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(groups, key = { it.subtitle + it.title }) { g ->
            ListItem(
                modifier = Modifier.clickable { onOpen(g) },
                leadingContent = { Artwork(g.artUri, 56) },
                headlineContent = { Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(g.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
private fun GroupDetail(g: Group, currentId: String?, vm: PlayerViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
            Column(Modifier.weight(1f)) {
                Text(g.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(g.subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { vm.playList(g.songs, 0) }, label = { Text("Reproducir") },
                leadingIcon = { Icon(Icons.Filled.PlayArrow, null) })
            AssistChip(onClick = { vm.shuffleAll(g.songs) }, label = { Text("Aleatorio") },
                leadingIcon = { Icon(Icons.Filled.Shuffle, null) })
        }
        HorizontalDivider(Modifier.padding(top = 8.dp))
        SongList(g.songs, currentId, vm)
    }
}

@Composable
private fun MiniPlayer(st: PlayerUiState, vm: PlayerViewModel, onOpen: () -> Unit) {
    Surface(tonalElevation = 6.dp) {
        Column {
            val progress = if (st.durationMs > 0) st.positionMs.toFloat() / st.durationMs else 0f
            Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(2.dp)
                    .background(MaterialTheme.colorScheme.primary))
            }
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen)
                    .padding(horizontal = 12.dp, vertical = 8.dp).padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(st.artUri, 44)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(st.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(st.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = vm::togglePlay) {
                    Icon(if (st.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Reproducir/Pausar")
                }
                IconButton(onClick = vm::next) { Icon(Icons.Filled.SkipNext, "Siguiente") }
            }
        }
    }
}

@Composable
private fun NowPlaying(st: PlayerUiState, vm: PlayerViewModel, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth()) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Cerrar") }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                Artwork(st.artUri, 320, Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(24.dp))
            Text(st.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(st.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(st.album, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))

            var dragging by remember { mutableStateOf<Float?>(null) }
            val max = st.durationMs.toFloat().coerceAtLeast(1f)
            Slider(
                value = (dragging ?: st.positionMs.toFloat()).coerceIn(0f, max),
                valueRange = 0f..max,
                onValueChange = { dragging = it },
                onValueChangeFinished = { dragging?.let { vm.seekTo(it.toLong()) }; dragging = null },
            )
            Row(Modifier.fillMaxWidth()) {
                Text(formatTime(dragging?.toLong() ?: st.positionMs), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                Text(formatTime(st.durationMs), style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val on = MaterialTheme.colorScheme.primary
                val off = MaterialTheme.colorScheme.onSurfaceVariant
                IconButton(onClick = vm::toggleShuffle) {
                    Icon(Icons.Filled.Shuffle, "Aleatorio", tint = if (st.shuffle) on else off)
                }
                IconButton(onClick = vm::previous) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(36.dp)) }
                FilledIconButton(onClick = vm::togglePlay, modifier = Modifier.size(72.dp)) {
                    Icon(if (st.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        "Reproducir/Pausar", Modifier.size(40.dp))
                }
                IconButton(onClick = vm::next) { Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(36.dp)) }
                IconButton(onClick = vm::cycleRepeat) {
                    Icon(
                        if (st.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        "Repetir",
                        tint = if (st.repeatMode == Player.REPEAT_MODE_OFF) off else on
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = vm::cycleSpeed) { Text("Velocidad ${"%.2f".format(st.speed).trimEnd('0').trimEnd('.')}x") }
        }
    }
}

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
