package com.local.reproductor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.StateFlow
import java.io.File

private enum class LibTab(val label: String) {
    SONGS("Canciones"), MINE("Mis álbumes"), ALBUMS("Álbumes"), ARTISTS("Artistas"), FOLDERS("Carpetas")
}

private data class Group(
    val title: String,
    val subtitle: String,
    val kind: String,               // ÁLBUM, ARTISTA, CARPETA, ÁLBUM PROPIO
    val songs: List<Song>,
    val coverKey: String?,          // clave para portada personalizada
    val fallbackArt: Any?,          // portada original
    val userAlbumId: String? = null,
)

private val ListBottomPadding = 130.dp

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
    val userAlbums by vm.userAlbums.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val theme by vm.theme.collectAsStateWithLifecycle()
    val lockOn by vm.lockScreen.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(LibTab.SONGS) }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var songMenu by remember { mutableStateOf<Song?>(null) }
    var newAlbumFor by remember { mutableStateOf<List<Long>?>(null) }

    val songsById = remember(songs) { songs.associateBy { it.id } }
    val groups: Map<String, Group> = remember(songs, userAlbums) {
        buildMap {
            userAlbums.forEach { a ->
                val list = a.songIds.mapNotNull { songsById[it] }
                put(
                    "u:${a.id}",
                    Group(a.name, "${list.size} canciones · ${totalTime(list)}", "ÁLBUM PROPIO", list,
                        LibraryStore.userKey(a.id), list.firstOrNull()?.artUri, a.id)
                )
            }
            albums(songs).forEach { put("al:${it.coverKey}", it) }
            artists(songs).forEach { put("ar:${it.title}", it) }
            folders(songs).forEach { put("f:${it.subtitle}", it) }
        }
    }
    val openGroup = openKey?.let { groups[it] }

    BackHandler(enabled = showPlayer || openKey != null || searching) {
        when {
            showPlayer -> showPlayer = false
            openKey != null -> openKey = null
            else -> { searching = false; query = "" }
        }
    }

    if (showSettings) SettingsDialog(
        theme = theme,
        lockOn = lockOn,
        onTheme = vm::setTheme,
        onLock = { on ->
            vm.setLockScreen(on)
            if (on && !Settings.canDrawOverlays(ctx)) {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        },
        onDismiss = { showSettings = false },
    )

    songMenu?.let { song ->
        AddToAlbumDialog(
            song = song,
            albums = userAlbums,
            onPick = { vm.addToAlbum(it.id, listOf(song.id)); songMenu = null },
            onNew = { newAlbumFor = listOf(song.id); songMenu = null },
            onDismiss = { songMenu = null },
        )
    }
    newAlbumFor?.let { ids ->
        NameDialog(
            title = "Crear álbum",
            initial = "",
            onDone = { name -> val id = vm.createAlbum(name, ids); newAlbumFor = null; if (ids.isEmpty()) openKey = "u:$id" },
            onDismiss = { newAlbumFor = null },
        )
    }

    if (showPlayer && st.currentId != null) {
        NowPlaying(st, vm, onClose = { showPlayer = false })
        return
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                when {
                    !granted -> PermissionNeeded { launcher.launch(perms) }
                    openKey != null && openGroup != null -> GroupDetail(
                        g = openGroup,
                        covers = covers,
                        st = st,
                        vm = vm,
                        allSongs = songs,
                        onBack = { openKey = null },
                        onSongLongPress = { songMenu = it },
                    )
                    else -> {
                        Spacer(Modifier.statusBarsPadding())
                        Row(
                            Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Tu música", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                                Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Buscar")
                            }
                            IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, "Ajustes") }
                        }
                        if (searching) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                placeholder = { Text("Canción, artista o álbum") },
                                leadingIcon = { Icon(Icons.Filled.Search, null) },
                                singleLine = true,
                                shape = RoundedCornerShape(28.dp),
                            )
                        }
                        if (searching && query.isNotBlank()) {
                            val q = query.trim()
                            val results = songs.filter {
                                it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
                            }
                            SongList(results, covers, st, vm, source = "Búsqueda", onLongPress = { songMenu = it })
                        } else {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LibTab.entries.forEach { t -> Pill(t.label, tab == t) { tab = t } }
                            }
                            if (loaded && songs.isEmpty() && tab != LibTab.MINE) {
                                EmptyState("No encontré música en el teléfono.")
                            } else when (tab) {
                                LibTab.SONGS -> SongList(songs, covers, st, vm, showShuffleHeader = true,
                                    source = "Tu música", onLongPress = { songMenu = it })
                                LibTab.MINE -> MyAlbums(
                                    groups.filterKeys { it.startsWith("u:") }.toList(),
                                    covers,
                                    onCreate = { newAlbumFor = emptyList() },
                                    onOpen = { openKey = it },
                                )
                                LibTab.ALBUMS -> GroupList(groups.filterKeys { it.startsWith("al:") }.toList(), covers) { openKey = it }
                                LibTab.ARTISTS -> GroupList(groups.filterKeys { it.startsWith("ar:") }.toList(), covers) { openKey = it }
                                LibTab.FOLDERS -> GroupList(groups.filterKeys { it.startsWith("f:") }.toList(), covers) { openKey = it }
                            }
                        }
                    }
                }
            }
            if (st.currentId != null) {
                MiniPlayer(st, vm, Modifier.align(Alignment.BottomCenter), onOpen = { showPlayer = true })
            }
        }
    }
}

private fun totalTime(list: List<Song>): String {
    val min = list.sumOf { it.durationMs } / 60000
    return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
}

private fun albums(songs: List<Song>) = songs.groupBy { it.albumId }.values.map { list ->
    val s = list.sortedWith(compareBy({ it.track }, { it.title.lowercase() }))
    Group(s.first().album, s.first().artist + " · " + s.size + " canciones", "ÁLBUM", s,
        LibraryStore.albumKey(s.first().albumId), s.first().artUri)
}.sortedBy { it.title.lowercase() }

private fun artists(songs: List<Song>) = songs.groupBy { it.artist }.map { (name, list) ->
    val s = list.sortedWith(compareBy({ it.album.lowercase() }, { it.track }))
    Group(name, "${s.map { it.albumId }.distinct().size} álbumes · ${s.size} canciones", "ARTISTA", s, null, s.first().artUri)
}.sortedBy { it.title.lowercase() }

private fun folders(songs: List<Song>) = songs.groupBy { it.folderPath }.map { (path, list) ->
    val s = list.sortedBy { it.title.lowercase() }
    Group(s.first().folderName, "${s.size} canciones · $path", "CARPETA", s, null, null)
}.sortedBy { it.title.lowercase() }

private fun Group.art(covers: Map<String, File>): Any? = coverKey?.let { covers[it] } ?: fallbackArt

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(if (selected) cs.onBackground else cs.surfaceContainer)
            .then(if (selected) Modifier else Modifier.border(1.dp, cs.outline, CircleShape))
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (selected) cs.background else cs.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 14.sp,
        )
    }
}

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
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GradientPill(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(accentBrush())
            .clickable(onClick = onClick, role = Role.Button)
            .padding(start = 14.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
        Text(text, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun SongList(
    songs: List<Song>,
    covers: Map<String, File>,
    st: PlayerUiState,
    vm: PlayerViewModel,
    showShuffleHeader: Boolean = false,
    artOverride: File? = null,
    source: String,
    onLongPress: (Song) -> Unit = {},
    header: (@Composable () -> Unit)? = null,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ListBottomPadding)) {
        if (header != null) item { header() }
        if (showShuffleHeader && songs.isNotEmpty()) {
            item {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GradientPill("Aleatorio", Icons.Filled.Shuffle) { vm.shuffleAll(songs, source = source) }
                    Text("${songs.size} canciones · ${totalTime(songs)}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp)
                }
            }
        }
        itemsIndexed(songs, key = { _, s -> s.id }) { i, song ->
            SongRow(
                song, song.artModel(covers), song.id.toString() == st.currentId, st.isPlaying,
                onClick = { vm.playList(songs, i, artOverride = artOverride, source = source) },
                onLongClick = { onLongPress(song) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(song: Song, art: Any?, current: Boolean, playing: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .fillMaxWidth()
            .clip(shape)
            .then(if (current) Modifier.background(cs.surfaceContainer).border(1.dp, cs.outline, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(art, 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp, color = if (current) cs.primary else cs.onSurface)
            Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        if (current) PlayingIndicator(playing)
        else Text(formatTime(song.durationMs), fontSize = 12.sp, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun GroupList(groups: List<Pair<String, Group>>, covers: Map<String, File>, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ListBottomPadding)) {
        items(groups.sortedBy { it.second.title.lowercase() }, key = { it.first }) { (key, g) ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(key) }.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (g.kind == "CARPETA") {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh),
                        contentAlignment = Alignment.Center) { Icon(Icons.Filled.Folder, null, tint = cs.primary) }
                } else Artwork(g.art(covers), 56.dp, radius = if (g.kind == "ARTISTA") 28.dp else 14.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(g.subtitle, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun MyAlbums(
    groups: List<Pair<String, Group>>,
    covers: Map<String, File>,
    onCreate: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sorted = remember(groups) { groups.sortedBy { it.second.title.lowercase() } }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = ListBottomPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Column(Modifier.clickable(onClick = onCreate, role = Role.Button)) {
                val dash = cs.onSurfaceVariant.copy(alpha = 0.5f)
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).drawBehind {
                        drawRoundRect(
                            dash, cornerRadius = CornerRadius(18.dp.toPx()),
                            style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                        )
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Add, null, tint = cs.primary, modifier = Modifier.size(34.dp))
                        Text("Imagen o GIF", fontSize = 13.sp, color = cs.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Crear álbum", style = MaterialTheme.typography.titleMedium)
                Text("Tus canciones, tu portada", fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
        }
        items(sorted.size) { i ->
            val (key, g) = sorted[i]
            Column(Modifier.clickable { onOpen(key) }) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(cs.surfaceContainerHigh),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.MusicNote, null, tint = cs.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
                    g.art(covers)?.let {
                        AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(g.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${g.songs.size} canciones", fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
        }
        if (groups.isEmpty()) item(span = { GridItemSpan(2) }) {
            Text(
                "Crea un álbum, ponle una imagen o un GIF de portada y agrégale canciones. También puedes mantener presionada cualquier canción.",
                color = cs.onSurfaceVariant, fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun GroupDetail(
    g: Group,
    covers: Map<String, File>,
    st: PlayerUiState,
    vm: PlayerViewModel,
    allSongs: List<Song>,
    onBack: () -> Unit,
    onSongLongPress: (Song) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val customCover = g.coverKey?.let { covers[it] }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && g.coverKey != null) vm.setCover(g.coverKey, uri)
    }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Song?>(null) }
    // En un álbum propio con portada, esa portada (o GIF) acompaña a cada canción al reproducir.
    val override = if (g.userAlbumId != null) customCover else null

    if (renaming && g.userAlbumId != null) NameDialog("Renombrar álbum", g.title,
        onDone = { vm.renameAlbum(g.userAlbumId, it); renaming = false }, onDismiss = { renaming = false })
    if (confirmDelete && g.userAlbumId != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Borrar \"${g.title}\"?") },
        text = { Text("Solo se borra el álbum; tus canciones siguen en el teléfono.") },
        confirmButton = { TextButton(onClick = { vm.deleteAlbum(g.userAlbumId); confirmDelete = false; onBack() }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
    if (adding && g.userAlbumId != null) AddSongsDialog(
        allSongs = allSongs,
        already = g.songs.map { it.id }.toSet(),
        onDone = { vm.addToAlbum(g.userAlbumId, it); adding = false },
        onDismiss = { adding = false },
    )
    removing?.let { s ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Quitar \"${s.title}\"") },
            text = { Text("¿Quitar esta canción del álbum \"${g.title}\"?") },
            confirmButton = { TextButton(onClick = { vm.removeFromAlbum(g.userAlbumId!!, s.id); removing = null }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar") } },
        )
    }

    val hero: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().height(380.dp)) {
            val art = g.art(covers)
            if (art != null) AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(cs.surfaceContainerHigh))
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to cs.background.copy(alpha = 0.2f), 0.5f to cs.background.copy(alpha = 0.35f), 1f to cs.background
                    )
                )
            )
            Row(Modifier.statusBarsPadding().padding(horizontal = 8.dp).fillMaxWidth()) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", tint = Color.White) }
                Spacer(Modifier.weight(1f))
                if (g.coverKey != null) IconButton(onClick = { pickCover.launch("image/*") }) {
                    Icon(Icons.Filled.Image, "Cambiar portada o GIF", tint = Color.White)
                }
                if (g.userAlbumId != null || customCover != null) Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones", tint = Color.White) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (g.userAlbumId != null) {
                            DropdownMenuItem(text = { Text("Renombrar") }, onClick = { menu = false; renaming = true })
                            DropdownMenuItem(text = { Text("Borrar álbum") }, onClick = { menu = false; confirmDelete = true })
                        }
                        if (customCover != null) DropdownMenuItem(text = { Text("Quitar portada") },
                            onClick = { menu = false; vm.removeCover(g.coverKey!!) })
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp)) {
                Text(
                    if (customCover != null) "${g.kind} · PORTADA PROPIA" else g.kind,
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp,
                    color = Color.White.copy(alpha = 0.75f)
                )
                Text(g.title, style = MaterialTheme.typography.headlineLarge.copy(fontSize = 40.sp, lineHeight = 42.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(g.subtitle, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GradientPlayButton(false, 60.dp) { vm.playList(g.songs, 0, artOverride = override, source = g.title) }
            IconButton(onClick = { vm.shuffleAll(g.songs, override, g.title) }) { Icon(Icons.Filled.Shuffle, "Aleatorio") }
            Spacer(Modifier.weight(1f))
            if (g.userAlbumId != null) OutlinedButton(onClick = { adding = true }) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Agregar")
            } else if (g.coverKey != null && customCover == null) OutlinedButton(onClick = { pickCover.launch("image/*") }) {
                Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Portada o GIF")
            }
        }
        if (g.songs.isEmpty() && g.userAlbumId != null) {
            Text(
                "Este álbum está vacío. Toca \"Agregar\" o mantén presionada una canción en la biblioteca.",
                color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp)
            )
        }
    }

    SongList(
        g.songs, covers, st, vm,
        artOverride = override,
        source = g.title,
        onLongPress = { if (g.userAlbumId != null) removing = it else onSongLongPress(it) },
        header = hero,
    )
}

@Composable
private fun SettingsDialog(
    theme: ThemeMode,
    lockOn: Boolean,
    onTheme: (ThemeMode) -> Unit,
    onLock: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustes") },
        text = {
            Column {
                Text("Tema", style = MaterialTheme.typography.titleMedium)
                ThemeMode.entries.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = m == theme, onClick = { onTheme(m) }, role = Role.RadioButton)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = m == theme, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(m.label)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(value = lockOn, role = Role.Switch, onValueChange = onLock)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Reproductor en pantalla de bloqueo", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Ocupa toda la pantalla cuando bloqueas el teléfono con música sonando. " +
                                "Android te pedirá el permiso \"Mostrar sobre otras apps\".",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = lockOn, onCheckedChange = null)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } },
    )
}

@Composable
private fun NameDialog(title: String, initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true,
                label = { Text("Nombre") })
        },
        confirmButton = { TextButton(onClick = { onDone(text) }, enabled = text.isNotBlank()) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun AddToAlbumDialog(
    song: Song,
    albums: List<UserAlbum>,
    onPick: (UserAlbum) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agregar \"${song.title}\" a…", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    ListItem(
                        modifier = Modifier.clickable(onClick = onNew),
                        leadingContent = { Icon(Icons.Filled.Add, null) },
                        headlineContent = { Text("Nuevo álbum") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
                items(albums, key = { it.id }) { a ->
                    ListItem(
                        modifier = Modifier.clickable { onPick(a) },
                        leadingContent = { Icon(Icons.Filled.LibraryMusic, null) },
                        headlineContent = { Text(a.name) },
                        supportingContent = { Text("${a.songIds.size} canciones") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun AddSongsDialog(
    allSongs: List<Song>,
    already: Set<Long>,
    onDone: (List<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<Long>() }
    val shown = remember(q, allSongs) {
        allSongs.filter { q.isBlank() || it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agregar canciones") },
        text = {
            Column {
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text("Buscar") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(shown, key = { it.id }) { s ->
                        val inAlbum = s.id in already
                        val checked = inAlbum || s.id in picked
                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(value = checked, enabled = !inAlbum, role = Role.Checkbox) {
                                    if (it) picked.add(s.id) else picked.remove(s.id)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null, enabled = !inAlbum)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(s.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(picked.toList()) }, enabled = picked.isNotEmpty()) {
                Text(if (picked.isEmpty()) "Agregar" else "Agregar (${picked.size})")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun MiniPlayer(st: PlayerUiState, vm: PlayerViewModel, modifier: Modifier, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val wave by vm.waveform.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 12.dp)
            .fillMaxWidth()
            .shadow(16.dp, shape)
            .clip(shape)
            .background(cs.surfaceContainerHigh)
            .background(
                Brush.radialGradient(
                    listOf(cs.primary.copy(alpha = 0.3f), Color.Transparent),
                    center = Offset(0f, 80f), radius = 600f
                )
            )
            .clickable(onClick = onOpen)
    ) {
        Column {
            Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(st.artUri, 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(st.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(st.artist, fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = vm::togglePlay) {
                    Icon(if (st.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Reproducir/Pausar", Modifier.size(28.dp))
                }
                IconButton(onClick = vm::next) { Icon(Icons.Filled.SkipNext, "Siguiente") }
            }
            val progress = if (st.durationMs > 0) st.positionMs.toFloat() / st.durationMs else 0f
            WaveformBar(
                wave?.bars, progress,
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().height(14.dp),
                barCount = 48, gap = 2.dp, interactive = false, showHead = false,
                restColor = cs.onSurface.copy(alpha = 0.14f),
            )
        }
    }
}

/** Barras del espectro de audio; bajan suavemente al pausar. */
@Composable
fun SpectrumBars(levels: StateFlow<FloatArray>, playing: Boolean, modifier: Modifier = Modifier) {
    val target by levels.collectAsStateWithLifecycle()
    val shown = remember { FloatArray(Spectrum.BANDS) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame = it }
    }
    val top = MaterialTheme.colorScheme.secondary
    val bottom = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        frame // redibuja en cada cuadro
        val n = shown.size
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val t = if (playing) target.getOrElse(i) { 0f } else 0f
            shown[i] = if (t > shown[i]) shown[i] + (t - shown[i]) * 0.6f else shown[i] * 0.88f + t * 0.12f
            val h = maxOf(2.dp.toPx(), shown[i] * size.height)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(top, bottom), startY = size.height - h, endY = size.height),
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2, w / 2),
                alpha = 0.5f + 0.5f * shown[i],
            )
        }
    }
}

@Composable
private fun NowPlaying(st: PlayerUiState, vm: PlayerViewModel, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val wave by vm.waveform.collectAsStateWithLifecycle()
    val source by vm.source.collectAsStateWithLifecycle()
    var scrub by remember { mutableStateOf<Float?>(null) }
    Box(Modifier.fillMaxSize().background(cs.background)) {
        BlurredBackdrop(st.artUri, Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Cerrar", Modifier.size(30.dp)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("REPRODUCIENDO DESDE", fontSize = 11.sp, letterSpacing = 1.5.sp, color = cs.onSurfaceVariant)
                    Text(source, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(48.dp))
            }
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.weight(1f, fill = false).aspectRatio(1f)
                    .shadow(36.dp, RoundedCornerShape(24.dp), ambientColor = cs.primary, spotColor = cs.primary)
            ) {
                Artwork(st.artUri, 1000.dp, radius = 24.dp, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(24.dp))
            Column(Modifier.fillMaxWidth()) {
                Text(st.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(st.artist, fontSize = 16.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(20.dp))
            val levels by vm.spectrum.collectAsStateWithLifecycle()
            val progress = if (st.durationMs > 0) st.positionMs.toFloat() / st.durationMs else 0f
            WaveformBar(
                wave?.bars, progress,
                Modifier.fillMaxWidth().height(64.dp),
                live = if (st.isPlaying) levels else null,
                onScrub = { scrub = it },
                onSeek = vm::seekToFraction,
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                val shownMs = scrub?.let { (it * st.durationMs).toLong() } ?: st.positionMs
                Text(formatTime(shownMs), fontSize = 12.sp, color = cs.onSurface)
                Spacer(Modifier.weight(1f))
                Text(formatTime(st.durationMs), fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            PlayerControls(st, vm)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = vm::cycleSpeed, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(32.dp)) {
                Text("Velocidad ${"%.2f".format(st.speed).trimEnd('0').trimEnd('.')}x", fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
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
