package com.local.reproductor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.io.File
import java.util.Calendar

// ───────────────────────── Modelo de pantallas ─────────────────────────

private enum class NavTab(val label: String) { HOME("Inicio"), SEARCH("Buscar"), LIBRARY("Biblioteca") }

private fun NavTab.icon(): ImageVector = when (this) {
    NavTab.HOME -> Icons.Filled.Home
    NavTab.SEARCH -> Icons.Filled.Search
    NavTab.LIBRARY -> Icons.Filled.LibraryMusic
}

private enum class LibFilter(val label: String) {
    MINE("Mis álbumes"), ALBUMS("Álbumes"), ARTISTS("Artistas"), FOLDERS("Carpetas")
}

private data class Group(
    val key: String,
    val title: String,
    val subtitle: String,
    val kind: String,               // LISTA, ÁLBUM, ARTISTA, CARPETA, ÁLBUM PROPIO
    val songs: List<Song>,
    val coverKey: String?,          // clave para portada personalizada
    val fallbackArt: Any?,          // portada original
    val userAlbumId: String? = null,
)

private data class Screen(val tab: NavTab, val open: String?)

private const val K_ALL = "v:all"
private const val K_ADDED = "v:added"
private const val K_MOST = "v:most"
private const val K_RECENT = "v:recent"

private val ListBottomPadding = 200.dp

// ───────────────────────── Raíz ─────────────────────────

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
    val gray by vm.grayCovers.collectAsStateWithLifecycle()
    val historyTick by vm.historyTick.collectAsStateWithLifecycle()
    val history = remember(historyTick, songs) { vm.history() }
    val counts = remember(historyTick, songs) { vm.playCounts() }

    var tab by rememberSaveable { mutableStateOf(NavTab.HOME) }
    var filter by rememberSaveable { mutableStateOf<LibFilter?>(null) }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var songMenu by remember { mutableStateOf<Song?>(null) }
    var newAlbumFor by remember { mutableStateOf<List<Long>?>(null) }

    val groups = remember(songs, userAlbums, history, counts) { buildGroups(songs, userAlbums, history, counts) }

    BackHandler(enabled = showPlayer || showSettings || openKey != null || tab != NavTab.HOME) {
        when {
            showPlayer -> showPlayer = false
            showSettings -> showSettings = false
            openKey != null -> openKey = null
            else -> tab = NavTab.HOME
        }
    }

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
            onDone = { name ->
                val id = vm.createAlbum(name, ids); newAlbumFor = null
                if (ids.isEmpty()) openKey = "u:$id"
            },
            onDismiss = { newAlbumFor = null },
        )
    }

    val open: (String) -> Unit = { openKey = it }
    val createAlbum = { newAlbumFor = emptyList() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            if (!granted) PermissionNeeded { launcher.launch(perms) }
            else AnimatedContent(
                targetState = Screen(tab, openKey),
                transitionSpec = {
                    when {
                        initialState.open == null && targetState.open != null ->
                            (slideInHorizontally(tween(320)) { it / 3 } + fadeIn(tween(320))) togetherWith fadeOut(tween(160))
                        initialState.open != null && targetState.open == null ->
                            fadeIn(tween(240)) togetherWith (slideOutHorizontally(tween(280)) { it / 3 } + fadeOut(tween(200)))
                        else -> (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.97f)) togetherWith fadeOut(tween(140))
                    }
                },
                label = "pantallas",
            ) { s ->
                val g = s.open?.let { groups[it] }
                when {
                    g != null -> GroupDetail(
                        g = g, covers = covers, st = st, vm = vm, allSongs = songs,
                        onBack = { openKey = null }, onSongLongPress = { songMenu = it },
                    )
                    !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    s.tab == NavTab.HOME -> HomeScreen(
                        groups, songs, covers, st, vm, onOpen = open,
                        onSettings = { showSettings = true }, onCreateAlbum = createAlbum, onSongMenu = { songMenu = it },
                    )
                    s.tab == NavTab.SEARCH -> SearchScreen(
                        query, { query = it }, songs, groups, covers, st, vm, onOpen = open,
                        onBrowse = { filter = it; tab = NavTab.LIBRARY }, onSongMenu = { songMenu = it },
                    )
                    else -> LibraryScreen(
                        groups, covers, filter, onFilter = { filter = it }, onOpen = open,
                        onCreate = createAlbum, onSettings = { showSettings = true },
                    )
                }
            }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                AnimatedVisibility(
                    visible = st.currentId != null && granted,
                    enter = slideInVertically(spring(dampingRatio = 0.8f)) { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    MiniPlayer(st, vm) { showPlayer = true }
                }
                NavBar(tab) { t -> openKey = null; tab = t }
            }

            AnimatedVisibility(
                visible = showSettings,
                enter = slideInHorizontally(tween(320)) { it } + fadeIn(),
                exit = slideOutHorizontally(tween(260)) { it } + fadeOut(),
            ) {
                SettingsScreen(
                    theme = theme, onTheme = vm::setTheme,
                    lockOn = lockOn,
                    onLock = { on ->
                        vm.setLockScreen(on)
                        if (on && !AndroidSettings.canDrawOverlays(ctx)) {
                            ctx.startActivity(
                                Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    gray = gray, onGray = vm::setGrayCovers,
                    onBack = { showSettings = false },
                )
            }

            AnimatedVisibility(
                visible = showPlayer && st.currentId != null,
                enter = slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(300)) { it } + fadeOut(tween(250)),
            ) {
                NowPlaying(st, vm, onClose = { showPlayer = false })
            }
        }
    }
}

// ───────────────────────── Datos ─────────────────────────

private fun buildGroups(
    songs: List<Song>,
    userAlbums: List<UserAlbum>,
    history: List<Long>,
    counts: Map<Long, Int>,
): Map<String, Group> {
    val byId = songs.associateBy { it.id }
    return buildMap {
        val all = songs.sortedBy { it.title.lowercase() }
        put(K_ALL, Group(K_ALL, "Todas las canciones", "${songs.size} canciones · ${totalTime(songs)}", "LISTA", all, null, null))
        val added = songs.sortedByDescending { it.dateAdded }.take(50)
        put(K_ADDED, Group(K_ADDED, "Agregadas recientemente", "Lo último que llegó a tu teléfono", "LISTA", added, null, null))
        val most = counts.entries.sortedByDescending { it.value }.mapNotNull { byId[it.key] }.take(50)
        put(K_MOST, Group(K_MOST, "Más escuchadas", if (most.isEmpty()) "Escucha música y aparecerán aquí" else "Tus ${most.size} favoritas", "LISTA", most, null, null))
        val recent = history.mapNotNull { byId[it] }
        put(K_RECENT, Group(K_RECENT, "Escuchadas recientemente", "${recent.size} canciones", "LISTA", recent, null, null))
        userAlbums.forEach { a ->
            val list = a.songIds.mapNotNull { byId[it] }
            val key = "u:${a.id}"
            put(key, Group(key, a.name, "${list.size} canciones · ${totalTime(list)}", "ÁLBUM PROPIO", list,
                LibraryStore.userKey(a.id), list.firstOrNull()?.artUri, a.id))
        }
        albums(songs).forEach { put(it.key, it) }
        artists(songs).forEach { put(it.key, it) }
        folders(songs).forEach { put(it.key, it) }
    }
}

private fun totalTime(list: List<Song>): String {
    val min = list.sumOf { it.durationMs } / 60000
    return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
}

private fun albums(songs: List<Song>) = songs.groupBy { it.albumId }.values.map { list ->
    val s = list.sortedWith(compareBy({ it.track }, { it.title.lowercase() }))
    Group("al:${s.first().albumId}", s.first().album, s.first().artist + " · " + s.size + " canciones", "ÁLBUM", s,
        LibraryStore.albumKey(s.first().albumId), s.first().artUri)
}.sortedBy { it.title.lowercase() }

private fun artists(songs: List<Song>) = songs.groupBy { it.artist }.map { (name, list) ->
    val s = list.sortedWith(compareBy({ it.album.lowercase() }, { it.track }))
    Group("ar:$name", name, "${s.map { it.albumId }.distinct().size} álbumes · ${s.size} canciones", "ARTISTA", s, null, s.first().artUri)
}.sortedBy { it.title.lowercase() }

private fun folders(songs: List<Song>) = songs.groupBy { it.folderPath }.map { (path, list) ->
    val s = list.sortedBy { it.title.lowercase() }
    Group("f:$path", s.first().folderName, "${s.size} canciones · $path", "CARPETA", s, null, null)
}.sortedBy { it.title.lowercase() }

private fun Group.art(covers: Map<String, File>): Any? = coverKey?.let { covers[it] } ?: fallbackArt

private fun Group.kindLabel(): String = when (kind) {
    "ÁLBUM PROPIO" -> "Álbum propio · ${songs.size} canciones"
    "ÁLBUM" -> "Álbum · ${songs.firstOrNull()?.artist ?: ""}"
    "ARTISTA" -> "Artista · ${songs.size} canciones"
    "CARPETA" -> "Carpeta · ${songs.size} canciones"
    else -> "Lista · ${songs.size} canciones"
}

private fun listIcon(key: String): ImageVector = when (key) {
    K_ADDED -> Icons.Filled.NewReleases
    K_MOST -> Icons.Filled.Whatshot
    K_RECENT -> Icons.Filled.History
    else -> Icons.Filled.Favorite
}

private fun greeting(): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        h < 5 -> "Buenas noches"
        h < 12 -> "Buenos días"
        h < 19 -> "Buenas tardes"
        else -> "Buenas noches"
    }
}

// ───────────────────────── Animaciones ─────────────────────────

/** Al aparecer, sube y se desvanece suavemente (escalonado por índice). */
private fun Modifier.rise(index: Int = 0): Modifier = composed {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(35L * index.coerceAtMost(8))
        a.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 22.dp.toPx()
    }
}

/** Clic con un pequeño "hundimiento" al presionar. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.pressable(onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.95f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
        .combinedClickable(
            interactionSource = source,
            indication = LocalIndication.current,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

// ───────────────────────── Piezas comunes ─────────────────────────

@Composable
private fun GroupThumb(g: Group, covers: Map<String, File>, size: Dp, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val radius = if (g.kind == "ARTISTA") size / 2 else size / 7
    when (g.kind) {
        "LISTA" -> Box(
            modifier.size(size).clip(RoundedCornerShape(radius)).background(accentBrush()),
            contentAlignment = Alignment.Center
        ) { Icon(listIcon(g.key), null, tint = cs.onPrimary, modifier = Modifier.size(size * 0.42f)) }
        "CARPETA" -> Box(
            modifier.size(size).clip(RoundedCornerShape(radius)).background(cs.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Filled.Folder, null, tint = cs.primary, modifier = Modifier.size(size * 0.42f)) }
        else -> Artwork(g.art(covers), size, radius, modifier)
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.primary else cs.surfaceContainer, label = "pill")
    val fg by animateColorAsState(if (selected) cs.onPrimary else cs.onSurface, label = "pillText")
    Box(
        Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(bg)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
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
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GradientPill(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .height(42.dp)
            .clip(CircleShape)
            .background(accentBrush())
            .pressable(onClick = onClick)
            .padding(start = 14.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
        Text(text, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleLarge,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 12.dp)
    )
}

@Composable
private fun SongRow(
    song: Song, art: Any?, current: Boolean, playing: Boolean,
    modifier: Modifier = Modifier, leading: String? = null,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val bg by animateColorAsState(if (current) cs.surfaceContainer else Color.Transparent, label = "fila")
    Row(
        modifier
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .pressable(onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Text(leading, style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant,
                modifier = Modifier.width(28.dp))
        }
        Artwork(art, 50.dp, radius = 10.dp)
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
private fun SongCard(song: Song, art: Any?, modifier: Modifier = Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(modifier.width(140.dp).pressable(onLongClick = onLongClick, onClick = onClick)) {
        Artwork(art, 140.dp, radius = 14.dp)
        Spacer(Modifier.height(8.dp))
        Text(song.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(song.artist, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GroupCard(g: Group, covers: Map<String, File>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val artist = g.kind == "ARTISTA"
    Column(
        modifier.width(140.dp).pressable(onClick = onClick),
        horizontalAlignment = if (artist) Alignment.CenterHorizontally else Alignment.Start
    ) {
        GroupThumb(g, covers, 140.dp)
        Spacer(Modifier.height(8.dp))
        Text(g.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (artist) "Artista" else if (g.kind == "ÁLBUM PROPIO") "${g.songs.size} canciones" else g.songs.firstOrNull()?.artist ?: "",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

// ───────────────────────── Inicio ─────────────────────────

@Composable
private fun HomeScreen(
    groups: Map<String, Group>,
    songs: List<Song>,
    covers: Map<String, File>,
    st: PlayerUiState,
    vm: PlayerViewModel,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onCreateAlbum: () -> Unit,
    onSongMenu: (Song) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val black = LocalFullBlack.current
    val recent = groups[K_RECENT]?.songs.orEmpty()
    val most = groups[K_MOST]?.songs.orEmpty()
    val mine = groups.values.filter { it.userAlbumId != null }
    val albums = groups.values.filter { it.kind == "ÁLBUM" }
    val artists = groups.values.filter { it.kind == "ARTISTA" }.sortedByDescending { it.songs.size }
    val quick = buildList {
        groups[K_ALL]?.let { add(it) }
        groups[K_ADDED]?.let { add(it) }
        if (most.isNotEmpty()) groups[K_MOST]?.let { add(it) }
        addAll(mine)
        addAll(albums)
    }.take(6)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ListBottomPadding)) {
        item {
            Box {
                if (!black) Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.30f), Color.Transparent))
                    )
                )
                Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
                    Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(greeting(), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).rise())
                        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Ajustes") }
                    }
                    Spacer(Modifier.height(14.dp))
                    quick.chunked(2).forEachIndexed { row, pair ->
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEachIndexed { col, g ->
                                QuickTile(g, covers, Modifier.weight(1f).rise(row * 2 + col)) { onOpen(g.key) }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (songs.isEmpty()) {
            item { EmptyState("No encontré música en el teléfono todavía.") }
            return@LazyColumn
        }
        item {
            Row(
                Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp).rise(3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GradientPill("Mezclar todo", Icons.Filled.Shuffle) { vm.shuffleAll(songs, source = "Toda tu música") }
                Text("${songs.size} canciones", color = cs.onSurfaceVariant, fontSize = 13.sp)
            }
        }
        if (recent.isNotEmpty()) item {
            SectionTitle("Escuchadas recientemente")
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(recent.take(20), key = { _, s -> s.id }) { i, s ->
                    SongCard(s, s.artModel(covers), Modifier.rise(i),
                        onClick = { vm.playList(recent, i, source = "Escuchadas recientemente") },
                        onLongClick = { onSongMenu(s) })
                }
            }
        }
        item {
            SectionTitle("Tus álbumes")
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                item { CreateAlbumCard(onCreateAlbum) }
                itemsIndexed(mine, key = { _, g -> g.key }) { i, g ->
                    GroupCard(g, covers, Modifier.rise(i + 1)) { onOpen(g.key) }
                }
            }
        }
        if (artists.isNotEmpty()) item {
            SectionTitle("Tus artistas")
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(artists.take(15), key = { _, g -> g.key }) { i, g ->
                    GroupCard(g, covers, Modifier.rise(i)) { onOpen(g.key) }
                }
            }
        }
        if (most.isNotEmpty()) {
            item { SectionTitle("Más escuchadas") }
            itemsIndexed(most.take(5), key = { _, s -> "m${s.id}" }) { i, s ->
                SongRow(
                    s, s.artModel(covers), s.id.toString() == st.currentId, st.isPlaying,
                    modifier = Modifier.rise(i), leading = "${i + 1}",
                    onClick = { vm.playList(most, i, source = "Más escuchadas") },
                    onLongClick = { onSongMenu(s) },
                )
            }
        }
        if (albums.isNotEmpty()) item {
            SectionTitle("Álbumes")
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(albums, key = { _, g -> g.key }) { i, g ->
                    GroupCard(g, covers, Modifier.rise(i)) { onOpen(g.key) }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(g: Group, covers: Map<String, File>, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .height(58.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceContainerHigh.copy(alpha = 0.85f))
            .pressable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GroupThumb(g, covers, 58.dp)
        Spacer(Modifier.width(10.dp))
        Text(g.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 8.dp))
    }
}

@Composable
private fun CreateAlbumCard(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(140.dp).pressable(onClick = onClick)) {
        Box(
            Modifier.size(140.dp).clip(RoundedCornerShape(14.dp))
                .border(2.dp, cs.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Add, null, tint = cs.primary, modifier = Modifier.size(34.dp))
                Text("Imagen o GIF", fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Crear álbum", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text("Tu portada, tus canciones", fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1)
    }
}

// ───────────────────────── Buscar ─────────────────────────

private data class Category(val title: String, val color: Color, val icon: ImageVector, val action: () -> Unit)

@Composable
private fun SearchScreen(
    query: String,
    onQuery: (String) -> Unit,
    songs: List<Song>,
    groups: Map<String, Group>,
    covers: Map<String, File>,
    st: PlayerUiState,
    vm: PlayerViewModel,
    onOpen: (String) -> Unit,
    onBrowse: (LibFilter) -> Unit,
    onSongMenu: (Song) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val black = LocalFullBlack.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("Buscar", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 12.dp))
        TextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text("¿Qué quieres escuchar?") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, "Borrar") }
            },
            shape = RoundedCornerShape(10.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = cs.onBackground,
                unfocusedContainerColor = cs.onBackground,
                focusedTextColor = cs.background,
                unfocusedTextColor = cs.background,
                cursorColor = cs.background,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedPlaceholderColor = cs.background.copy(alpha = 0.6f),
                unfocusedPlaceholderColor = cs.background.copy(alpha = 0.6f),
                focusedLeadingIconColor = cs.background,
                unfocusedLeadingIconColor = cs.background,
                focusedTrailingIconColor = cs.background,
                unfocusedTrailingIconColor = cs.background,
            ),
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        )
        AnimatedContent(targetState = query.isBlank(), label = "busqueda") { blank ->
            if (blank) {
                val palette = if (black) listOf(
                    Color(0xFF262626), Color(0xFF1C1C1C), Color(0xFF333333), Color(0xFF202020),
                    Color(0xFF2C2C2C), Color(0xFF181818), Color(0xFF3A3A3A), Color(0xFF242424),
                ) else listOf(
                    Color(0xFFD9475F), Color(0xFF2E4A8C), Color(0xFF7A5AA6), Color(0xFF1F8A5B),
                    Color(0xFFC2552B), Color(0xFF5B3A5E), Color(0xFF2C7DA0), Color(0xFF9C6B1E),
                )
                val cats = listOf(
                    Category("Mis álbumes", palette[0], Icons.Filled.Collections) { onBrowse(LibFilter.MINE) },
                    Category("Álbumes", palette[1], Icons.Filled.Album) { onBrowse(LibFilter.ALBUMS) },
                    Category("Artistas", palette[2], Icons.Filled.Mic) { onBrowse(LibFilter.ARTISTS) },
                    Category("Carpetas", palette[3], Icons.Filled.Folder) { onBrowse(LibFilter.FOLDERS) },
                    Category("Agregadas recientemente", palette[4], Icons.Filled.NewReleases) { onOpen(K_ADDED) },
                    Category("Más escuchadas", palette[5], Icons.Filled.Whatshot) { onOpen(K_MOST) },
                    Category("Escuchadas recientemente", palette[6], Icons.Filled.History) { onOpen(K_RECENT) },
                    Category("Todas las canciones", palette[7], Icons.Filled.Favorite) { onOpen(K_ALL) },
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = ListBottomPadding),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(cats.size) { i -> CategoryTile(cats[i], Modifier.rise(i)) }
                }
            } else {
                val q = query.trim()
                val hitSongs = remember(q, songs) {
                    songs.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) }
                }
                val hitGroups = remember(q, groups) {
                    groups.values.filter { it.kind != "LISTA" && it.title.contains(q, true) }.take(12)
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = ListBottomPadding)) {
                    if (hitGroups.isNotEmpty()) item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(hitGroups, key = { it.key }) { g -> GroupCard(g, covers) { onOpen(g.key) } }
                        }
                    }
                    itemsIndexed(hitSongs, key = { _, s -> s.id }) { i, s ->
                        SongRow(
                            s, s.artModel(covers), s.id.toString() == st.currentId, st.isPlaying,
                            modifier = Modifier.animateItem(),
                            onClick = { vm.playList(hitSongs, i, source = "Búsqueda: $q") },
                            onLongClick = { onSongMenu(s) },
                        )
                    }
                    if (hitSongs.isEmpty() && hitGroups.isEmpty()) item { EmptyState("Nada coincide con \"$q\"") }
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(c: Category, modifier: Modifier) {
    Box(
        modifier
            .height(100.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(c.color)
            .pressable(onClick = c.action)
    ) {
        Text(
            c.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
            modifier = Modifier.padding(12.dp).fillMaxWidth(0.75f)
        )
        Icon(
            c.icon, null, tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 10.dp, y = 8.dp).size(64.dp).rotate(22f)
        )
    }
}

// ───────────────────────── Biblioteca ─────────────────────────

@Composable
private fun LibraryScreen(
    groups: Map<String, Group>,
    covers: Map<String, File>,
    filter: LibFilter?,
    onFilter: (LibFilter?) -> Unit,
    onOpen: (String) -> Unit,
    onCreate: () -> Unit,
    onSettings: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val list = remember(groups, filter) {
        val all = groups.values
        when (filter) {
            LibFilter.MINE -> all.filter { it.userAlbumId != null }
            LibFilter.ALBUMS -> all.filter { it.kind == "ÁLBUM" }
            LibFilter.ARTISTS -> all.filter { it.kind == "ARTISTA" }
            LibFilter.FOLDERS -> all.filter { it.kind == "CARPETA" }
            null -> all.filter { it.userAlbumId != null } + all.filter { it.kind == "ÁLBUM" } + all.filter { it.kind == "ARTISTA" }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Tu biblioteca", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onCreate) { Icon(Icons.Filled.Add, "Crear álbum") }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Ajustes") }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(filter != null) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(cs.surfaceContainer).clickable { onFilter(null) },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Close, "Quitar filtro", Modifier.size(18.dp)) }
            }
            LibFilter.entries.forEach { f ->
                AnimatedVisibility(filter == null || filter == f) {
                    Pill(f.label, filter == f) { onFilter(if (filter == f) null else f) }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ListBottomPadding)) {
            if (filter == null) {
                listOf(K_ALL, K_ADDED, K_MOST).forEachIndexed { i, k ->
                    groups[k]?.let { g -> item(key = k) { LibRow(g, covers, Modifier.rise(i)) { onOpen(k) } } }
                }
            }
            if (filter == LibFilter.MINE && list.isEmpty()) item {
                Column(Modifier.padding(24.dp)) {
                    Text("Aún no tienes álbumes propios.", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Crea uno, ponle una imagen o un GIF de portada y agrégale canciones. " +
                            "También puedes mantener presionada cualquier canción.",
                        color = cs.onSurfaceVariant, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    GradientPill("Crear álbum", Icons.Filled.Add, onCreate)
                }
            }
            itemsIndexed(list, key = { _, g -> g.key }) { i, g ->
                LibRow(g, covers, Modifier.animateItem().rise(i + 3)) { onOpen(g.key) }
            }
        }
    }
}

@Composable
private fun LibRow(g: Group, covers: Map<String, File>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().pressable(onClick = onClick).padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GroupThumb(g, covers, 60.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(g.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(g.kindLabel(), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

// ───────────────────────── Detalle de álbum / artista / lista ─────────────────────────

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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ListBottomPadding)) {
        item {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                val art = g.art(covers)
                when {
                    g.kind == "LISTA" -> Box(Modifier.fillMaxSize().background(accentBrush()), contentAlignment = Alignment.Center) {
                        Icon(listIcon(g.key), null, tint = cs.onPrimary.copy(alpha = 0.5f), modifier = Modifier.size(120.dp))
                    }
                    art != null -> AsyncImage(
                        art, null, contentScale = ContentScale.Crop, colorFilter = coverFilter(),
                        modifier = Modifier.fillMaxSize()
                    )
                    else -> Box(Modifier.fillMaxSize().background(cs.surfaceContainerHigh))
                }
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to cs.background.copy(alpha = 0.25f), 0.55f to cs.background.copy(alpha = 0.35f), 1f to cs.background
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
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp).rise()) {
                    Text(
                        if (customCover != null) "${g.kind} · PORTADA PROPIA" else g.kind,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp,
                        color = cs.onSurface.copy(alpha = 0.75f)
                    )
                    Text(g.title, style = MaterialTheme.typography.headlineLarge.copy(fontSize = 38.sp, lineHeight = 40.sp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(g.subtitle, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 16.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val playingHere = st.isPlaying && g.songs.any { it.id.toString() == st.currentId }
                GradientPlayButton(playingHere, 58.dp) {
                    if (playingHere) vm.togglePlay() else if (g.songs.isNotEmpty())
                        vm.playList(g.songs, 0, artOverride = override, source = g.title)
                }
                IconButton(onClick = { if (g.songs.isNotEmpty()) vm.shuffleAll(g.songs, override, g.title) }) {
                    Icon(Icons.Filled.Shuffle, "Aleatorio")
                }
                Spacer(Modifier.weight(1f))
                if (g.userAlbumId != null) OutlinedButton(onClick = { adding = true }) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Agregar")
                } else if (g.coverKey != null && customCover == null) OutlinedButton(onClick = { pickCover.launch("image/*") }) {
                    Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Portada o GIF")
                }
            }
            if (g.songs.isEmpty()) {
                Text(
                    if (g.userAlbumId != null) "Este álbum está vacío. Toca \"Agregar\" o mantén presionada una canción."
                    else "Todavía no hay canciones aquí.",
                    color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp)
                )
            }
        }
        itemsIndexed(g.songs, key = { _, s -> s.id }) { i, song ->
            SongRow(
                song, override ?: song.artModel(covers), song.id.toString() == st.currentId, st.isPlaying,
                modifier = Modifier.animateItem().rise(i),
                onClick = { vm.playList(g.songs, i, artOverride = override, source = g.title) },
                onLongClick = { if (g.userAlbumId != null) removing = song else onSongLongPress(song) },
            )
        }
    }
}

// ───────────────────────── Ajustes ─────────────────────────

@Composable
private fun SettingsScreen(
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    lockOn: Boolean,
    onLock: (Boolean) -> Unit,
    gray: Boolean,
    onGray: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = cs.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
                Text("Ajustes", style = MaterialTheme.typography.headlineSmall)
            }
            SectionTitle("Tema")
            ThemeMode.entries.forEachIndexed { i, m ->
                ThemeCard(m, m == theme, Modifier.rise(i)) { onTheme(m) }
            }
            AnimatedVisibility(theme == ThemeMode.BLACK) {
                SettingSwitch(
                    "Portadas en grises",
                    "En Full Black, también las portadas y los GIF se ven en blanco y negro.",
                    gray, onGray,
                )
            }
            SectionTitle("Pantalla de bloqueo")
            SettingSwitch(
                "Reproductor a pantalla completa",
                "Ocupa toda la pantalla de bloqueo mientras suena música. Android te pedirá el permiso " +
                    "\"Mostrar sobre otras apps\".",
                lockOn, onLock,
            )
            Spacer(Modifier.height(24.dp))
            Text(
                "Fuente: Space Grotesk (licencia OFL).",
                fontSize = 12.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
    }
}

@Composable
private fun ThemeCard(mode: ThemeMode, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val border by animateColorAsState(if (selected) cs.primary else cs.outlineVariant, label = "borde")
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .fillMaxWidth()
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, border, shape)
            .pressable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val (bg, a, b) = when (mode) {
            ThemeMode.COVER -> Triple(Color(0xFF0A0A0F), Color(0xFFFF5C7A), Color(0xFFFFB547))
            ThemeMode.BLACK -> Triple(Color.Black, Color.White, Color(0xFF8A8A8A))
            ThemeMode.LIGHT -> Triple(Color(0xFFF6F4F8), Color(0xFFFF5C7A), Color(0xFFFFB547))
        }
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(Brush.linearGradient(listOf(a, b))))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(mode.label, style = MaterialTheme.typography.titleMedium)
            Text(mode.desc, fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        AnimatedVisibility(selected, enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Icon(Icons.Filled.CheckCircle, "Elegido", tint = cs.primary)
        }
    }
}

@Composable
private fun SettingSwitch(title: String, desc: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = value, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = value, onCheckedChange = null)
    }
}

// ───────────────────────── Barra inferior ─────────────────────────

@Composable
private fun NavBar(tab: NavTab, onTab: (NavTab) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(cs.background.copy(alpha = 0.88f), cs.background)))
            .navigationBarsPadding()
            .padding(top = 4.dp, bottom = 2.dp)
    ) {
        NavTab.entries.forEach { t ->
            val sel = t == tab
            val scale by animateFloatAsState(
                if (sel) 1.12f else 1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow), label = "icono"
            )
            val color by animateColorAsState(if (sel) cs.onBackground else cs.onSurfaceVariant, label = "colorIcono")
            val dot by animateDpAsState(if (sel) 18.dp else 0.dp, label = "punto")
            Column(
                Modifier
                    .weight(1f)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onTab(t) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(t.icon(), null, tint = color, modifier = Modifier.size(26.dp).graphicsLayer { scaleX = scale; scaleY = scale })
                Text(t.label, fontSize = 11.sp, color = color, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium)
                Box(Modifier.padding(top = 3.dp).height(3.dp).width(dot).clip(CircleShape).background(cs.primary))
            }
        }
    }
}

@Composable
private fun MiniPlayer(st: PlayerUiState, vm: PlayerViewModel, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val black = LocalFullBlack.current
    val wave by vm.waveform.collectAsStateWithLifecycle()
    val levels by vm.spectrum.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .fillMaxWidth()
            .shadow(14.dp, shape)
            .clip(shape)
            .background(cs.surfaceContainerHigh)
            .background(
                Brush.radialGradient(
                    listOf(cs.primary.copy(alpha = if (black) 0f else 0.32f), Color.Transparent),
                    center = Offset(0f, 80f), radius = 600f
                )
            )
            .clickable(onClick = onOpen)
    ) {
        Column {
            Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(
                    targetState = st.artUri,
                    transitionSpec = { (fadeIn(tween(300)) + scaleIn(initialScale = 0.85f)) togetherWith fadeOut(tween(200)) },
                    label = "miniPortada",
                ) { art -> Artwork(art, 44.dp, radius = 10.dp) }
                Spacer(Modifier.width(12.dp))
                AnimatedContent(
                    targetState = st.title to st.artist,
                    transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
                    },
                    modifier = Modifier.weight(1f),
                    label = "miniTitulo",
                ) { (title, artist) ->
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(artist, fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = vm::togglePlay) {
                    AnimatedContent(
                        targetState = st.isPlaying,
                        transitionSpec = { (scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                        label = "miniPlay",
                    ) { playing ->
                        Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            if (playing) "Pausar" else "Reproducir", Modifier.size(30.dp))
                    }
                }
                IconButton(onClick = vm::next) { Icon(Icons.Filled.SkipNext, "Siguiente") }
            }
            val progress = if (st.durationMs > 0) st.positionMs.toFloat() / st.durationMs else 0f
            WaveformBar(
                wave?.bars, progress,
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().height(16.dp),
                barCount = 56, gap = 2.dp, interactive = false, showHead = false,
                restColor = cs.onSurface.copy(alpha = 0.14f),
                live = if (st.isPlaying) levels else null,
            )
        }
    }
}

// ───────────────────────── Reproduciendo ─────────────────────────

@Composable
private fun NowPlaying(st: PlayerUiState, vm: PlayerViewModel, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val wave by vm.waveform.collectAsStateWithLifecycle()
    val source by vm.source.collectAsStateWithLifecycle()
    val levels by vm.spectrum.collectAsStateWithLifecycle()
    var scrub by remember { mutableStateOf<Float?>(null) }
    val loopOne = st.repeatMode == Player.REPEAT_MODE_ONE

    // La portada se encoge un poco en pausa y "respira" mientras suena.
    val base by animateFloatAsState(
        if (st.isPlaying) 1f else 0.88f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow), label = "portada"
    )
    val breath = rememberInfiniteTransition(label = "respira")
    val pulse by breath.animateFloat(
        initialValue = 1f, targetValue = 1.018f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulso",
    )
    val coverScale = base * (if (st.isPlaying) pulse else 1f)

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
                    .graphicsLayer { scaleX = coverScale; scaleY = coverScale }
                    .shadow(if (LocalFullBlack.current) 0.dp else 36.dp, RoundedCornerShape(24.dp), ambientColor = cs.primary, spotColor = cs.primary)
            ) {
                AnimatedContent(
                    targetState = st.artUri,
                    transitionSpec = {
                        (fadeIn(tween(420)) + scaleIn(tween(420), initialScale = 0.92f)) togetherWith
                            (fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 1.04f))
                    },
                    label = "portadaGrande",
                ) { art ->
                    Artwork(art, 1000.dp, radius = 24.dp, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                AnimatedContent(
                    targetState = st.title to st.artist,
                    transitionSpec = {
                        (slideInHorizontally { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut())
                    },
                    modifier = Modifier.weight(1f),
                    label = "titulo",
                ) { (title, artist) ->
                    Column {
                        Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(artist, fontSize = 16.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            AnimatedVisibility(
                loopOne,
                enter = expandVertically() + fadeIn() + scaleIn(initialScale = 0.8f),
                exit = shrinkVertically() + fadeOut(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(top = 10.dp)) {
                    Row(
                        Modifier.clip(CircleShape).background(cs.primary.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.RepeatOne, null, tint = cs.primary, modifier = Modifier.size(16.dp))
                        Text("En bucle: esta canción", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = cs.primary)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            // Una sola barra: la onda de la canción, que además se mueve con lo que suena.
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
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = vm::cycleSpeed, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(34.dp)) {
                    Text("Velocidad ${"%.2f".format(st.speed).trimEnd('0').trimEnd('.')}x", fontSize = 12.sp, color = cs.onSurfaceVariant)
                }
                val loopBg by animateColorAsState(if (loopOne) cs.primary else Color.Transparent, label = "bucle")
                val loopFg by animateColorAsState(if (loopOne) cs.onPrimary else cs.onSurfaceVariant, label = "bucleTexto")
                Row(
                    Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(loopBg)
                        .border(1.dp, if (loopOne) Color.Transparent else cs.outline, CircleShape)
                        .pressable(onClick = vm::toggleLoopOne)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.RepeatOne, null, tint = loopFg, modifier = Modifier.size(16.dp))
                    Text("Bucle", fontSize = 12.sp, color = loopFg, fontWeight = FontWeight.SemiBold)
                }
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
