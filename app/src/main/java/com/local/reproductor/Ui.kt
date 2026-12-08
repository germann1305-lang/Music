package com.local.reproductor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.StateFlow
import java.io.File

private enum class LibTab(val label: String) {
    SONGS("Canciones"), MINE("Mis álbumes"), ALBUMS("Álbumes"), ARTISTS("Artistas"), FOLDERS("Carpetas")
}

private data class Group(
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val coverKey: String?,          // clave para portada personalizada
    val fallbackArt: Any?,          // portada original
    val userAlbumId: String? = null,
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
    val userAlbums by vm.userAlbums.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val theme by vm.theme.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(LibTab.SONGS) }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) } // grupo abierto
    var showPlayer by rememberSaveable { mutableStateOf(false) }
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
                    Group(a.name, "${list.size} canciones · creado por ti", list,
                        LibraryStore.userKey(a.id), list.firstOrNull()?.artUri, a.id)
                )
            }
            albums(songs).forEach { put("al:${it.coverKey}", it) }
            artists(songs).forEach { put("ar:${it.title}", it) }
            folders(songs).forEach { put("f:${it.subtitle}", it) }
        }
    }
    val openGroup = openKey?.let { groups[it] }

    BackHandler(enabled = showPlayer || openKey != null || query.isNotEmpty()) {
        when {
            showPlayer -> showPlayer = false
            openKey != null -> openKey = null
            else -> query = ""
        }
    }

    if (showSettings) ThemeDialog(theme, onPick = { vm.setTheme(it); showSettings = false }) { showSettings = false }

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

    Scaffold(
        bottomBar = {
            if (st.currentId != null) MiniPlayer(st, vm, onOpen = { showPlayer = true })
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            when {
                !granted -> PermissionNeeded { launcher.launch(perms) }
                openKey != null && openGroup != null -> GroupDetail(
                    g = openGroup,
                    covers = covers,
                    currentId = st.currentId,
                    vm = vm,
                    allSongs = songs,
                    onBack = { openKey = null },
                    onSongLongPress = { songMenu = it },
                )
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                            placeholder = { Text("Buscar canción, artista o álbum") },
                            leadingIcon = { Icon(Icons.Filled.Search, null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Filled.Close, "Borrar")
                                }
                            },
                            singleLine = true,
                        )
                        IconButton(onClick = { showSettings = true }, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Icon(Icons.Filled.Settings, "Ajustes")
                        }
                    }
                    if (query.isNotBlank()) {
                        val q = query.trim()
                        val results = songs.filter {
                            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
                        }
                        SongList(results, covers, st.currentId, vm, onLongPress = { songMenu = it })
                    } else {
                        ScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 8.dp) {
                            LibTab.entries.forEach { t ->
                                Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.label) })
                            }
                        }
                        if (loaded && songs.isEmpty() && tab != LibTab.MINE) {
                            EmptyState("No encontré música en el teléfono.")
                        } else when (tab) {
                            LibTab.SONGS -> SongList(songs, covers, st.currentId, vm, showShuffleHeader = true,
                                onLongPress = { songMenu = it })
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
    }
}

private fun albums(songs: List<Song>) = songs.groupBy { it.albumId }.values.map { list ->
    val s = list.sortedWith(compareBy({ it.track }, { it.title.lowercase() }))
    Group(s.first().album, s.first().artist + " · " + s.size + " canciones", s,
        LibraryStore.albumKey(s.first().albumId), s.first().artUri)
}.sortedBy { it.title.lowercase() }

private fun artists(songs: List<Song>) = songs.groupBy { it.artist }.map { (name, list) ->
    val s = list.sortedWith(compareBy({ it.album.lowercase() }, { it.track }))
    Group(name, "${s.map { it.albumId }.distinct().size} álbumes · ${s.size} canciones", s, null, s.first().artUri)
}.sortedBy { it.title.lowercase() }

private fun folders(songs: List<Song>) = songs.groupBy { it.folderPath }.map { (path, list) ->
    val s = list.sortedBy { it.title.lowercase() }
    Group(s.first().folderName, "${s.size} canciones · $path", s, null, null)
}.sortedBy { it.title.lowercase() }

private fun Group.art(covers: Map<String, File>): Any? = coverKey?.let { covers[it] } ?: fallbackArt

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

/** Portada: acepta Uri o File; los GIF se animan. */
@Composable
fun Artwork(model: Any?, size: Int, modifier: Modifier = Modifier) {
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
        if (model != null) {
            AsyncImage(
                model = model, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun SongList(
    songs: List<Song>,
    covers: Map<String, File>,
    currentId: String?,
    vm: PlayerViewModel,
    showShuffleHeader: Boolean = false,
    artOverride: File? = null,
    onLongPress: (Song) -> Unit = {},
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
            SongRow(
                song, song.artModel(covers), song.id.toString() == currentId,
                onClick = { vm.playList(songs, i, artOverride = artOverride) },
                onLongClick = { onLongPress(song) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(song: Song, art: Any?, playing: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        leadingContent = { Artwork(art, 48) },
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
private fun GroupList(groups: List<Pair<String, Group>>, covers: Map<String, File>, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(groups.sortedBy { it.second.title.lowercase() }, key = { it.first }) { (key, g) ->
            ListItem(
                modifier = Modifier.clickable { onOpen(key) },
                leadingContent = { Artwork(g.art(covers), 56) },
                headlineContent = { Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(g.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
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
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ListItem(
                modifier = Modifier.clickable(onClick = onCreate),
                leadingContent = {
                    Box(
                        Modifier.size(56.dp).clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                },
                headlineContent = { Text("Crear álbum", fontWeight = FontWeight.SemiBold) },
                supportingContent = { Text("Con tus canciones y tu propia portada o GIF") },
            )
        }
        items(groups.sortedBy { it.second.title.lowercase() }, key = { it.first }) { (key, g) ->
            ListItem(
                modifier = Modifier.clickable { onOpen(key) },
                leadingContent = { Artwork(g.art(covers), 56) },
                headlineContent = { Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(g.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
private fun GroupDetail(
    g: Group,
    covers: Map<String, File>,
    currentId: String?,
    vm: PlayerViewModel,
    allSongs: List<Song>,
    onBack: () -> Unit,
    onSongLongPress: (Song) -> Unit,
) {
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

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
            Spacer(Modifier.weight(1f))
            if (g.userAlbumId != null) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Renombrar") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Borrar álbum") }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(g.art(covers), 112)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(g.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(g.subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AssistChip(onClick = { vm.playList(g.songs, 0, artOverride = override) }, label = { Text("Reproducir") },
                leadingIcon = { Icon(Icons.Filled.PlayArrow, null) })
            AssistChip(onClick = { vm.shuffleAll(g.songs, override) }, label = { Text("Aleatorio") },
                leadingIcon = { Icon(Icons.Filled.Shuffle, null) })
            if (g.userAlbumId != null) AssistChip(onClick = { adding = true }, label = { Text("Agregar canciones") },
                leadingIcon = { Icon(Icons.Filled.Add, null) })
            if (g.coverKey != null) AssistChip(onClick = { pickCover.launch("image/*") },
                label = { Text(if (customCover != null) "Cambiar portada" else "Portada o GIF") },
                leadingIcon = { Icon(Icons.Filled.Image, null) })
            if (customCover != null) AssistChip(onClick = { vm.removeCover(g.coverKey!!) },
                label = { Text("Quitar portada") })
        }
        HorizontalDivider()
        if (g.songs.isEmpty() && g.userAlbumId != null) {
            EmptyState("Este álbum está vacío. Toca \"Agregar canciones\" o mantén presionada una canción en la biblioteca.")
        } else {
            SongList(
                g.songs, covers, currentId, vm,
                artOverride = override,
                onLongPress = { if (g.userAlbumId != null) removing = it else onSongLongPress(it) },
            )
        }
    }
}

@Composable
private fun ThemeDialog(current: ThemeMode, onPick: (ThemeMode) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tema") },
        text = {
            Column {
                ThemeMode.entries.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = m == current, onClick = { onPick(m) }, role = Role.RadioButton)
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = m == current, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(m.label)
                    }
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
                    )
                }
                items(albums, key = { it.id }) { a ->
                    ListItem(
                        modifier = Modifier.clickable { onPick(a) },
                        leadingContent = { Icon(Icons.Filled.LibraryMusic, null) },
                        headlineContent = { Text(a.name) },
                        supportingContent = { Text("${a.songIds.size} canciones") },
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
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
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

/** Barras del espectro de audio; bajan suavemente al pausar. */
@Composable
private fun SpectrumBars(levels: StateFlow<FloatArray>, playing: Boolean, modifier: Modifier = Modifier) {
    val target by levels.collectAsStateWithLifecycle()
    val shown = remember { FloatArray(Spectrum.BANDS) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame = it }
    }
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        frame // redibuja en cada cuadro
        val n = shown.size
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val t = if (playing) target.getOrElse(i) { 0f } else 0f
            shown[i] = if (t > shown[i]) shown[i] + (t - shown[i]) * 0.6f else shown[i] * 0.88f + t * 0.12f
            val h = maxOf(3.dp.toPx(), shown[i] * size.height)
            drawRoundRect(
                color = color.copy(alpha = 0.35f + 0.65f * shown[i]),
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
    }
}

@Composable
private fun NowPlaying(st: PlayerUiState, vm: PlayerViewModel, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth()) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Cerrar") }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().weight(1f, fill = false).aspectRatio(1f)) {
                Artwork(st.artUri, 320, Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(20.dp))
            Text(st.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(st.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(st.album, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            SpectrumBars(vm.spectrum, st.isPlaying, Modifier.fillMaxWidth().height(56.dp))
            Spacer(Modifier.height(8.dp))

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
            Spacer(Modifier.height(12.dp))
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
