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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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

/** Canciones marcadas en modo selección (null = no se está seleccionando). Conserva el orden en que se marcaron. */
private class Selection {
    var ids by mutableStateOf<Set<Long>?>(null)
    val active get() = ids != null
    fun toggle(id: Long) {
        val cur = ids ?: emptySet()
        ids = if (id in cur) cur - id else cur + id
    }
    fun start(id: Long? = null) { ids = if (id == null) emptySet() else setOf(id) }
    fun clear() { ids = null }
}

private val LocalSelection = staticCompositionLocalOf { Selection() }

/** Canción con el menú abierto; albumId si se abrió desde un álbum propio. */
private data class SongMenu(val song: Song, val albumId: String? = null, val albumName: String? = null)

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
    var showStats by rememberSaveable { mutableStateOf(false) }
    var showEq by rememberSaveable { mutableStateOf(false) }
    var showPhones by rememberSaveable { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    val phones by rememberHeadphones()
    var popupPhones by remember { mutableStateOf<Phones?>(null) }
    var lastPhones by remember { mutableStateOf(phones?.name) }
    LaunchedEffect(phones?.name) {
        val name = phones?.name
        if (name != null && name != lastPhones && !showPhones) popupPhones = phones
        if (name == null) popupPhones = null
        lastPhones = name
    }
    var query by rememberSaveable { mutableStateOf("") }
    var songMenu by remember { mutableStateOf<SongMenu?>(null) }
    var addToAlbum by remember { mutableStateOf<Pair<String, List<Long>>?>(null) }
    val selection = remember { Selection() }
    LaunchedEffect(openKey, tab) { selection.clear() }
    var newAlbumFor by remember { mutableStateOf<List<Long>?>(null) }
    var coverFor by remember { mutableStateOf<Song?>(null) }
    val accentColor by vm.accentColor.collectAsStateWithLifecycle()
    val songsById = remember(songs) { songs.associateBy { it.id } }
    val pickSongCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val s = coverFor
        if (uri != null && s != null) vm.setSongCover(s, uri)
        coverFor = null
    }
    // El permiso "Mostrar sobre otras apps" se vuelve a revisar cada vez que regresas a la app.
    var canOverlay by remember { mutableStateOf(AndroidSettings.canDrawOverlays(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canOverlay = AndroidSettings.canDrawOverlays(ctx) }
    val askOverlay = {
        ctx.startActivity(
            Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    val groups = remember(songs, userAlbums, history, counts) { buildGroups(songs, userAlbums, history, counts) }

    BackHandler(enabled = selection.active || showPhones || showEq || showStats || showPlayer || showSettings || openKey != null || tab != NavTab.HOME) {
        when {
            selection.active && !showPlayer && !showPhones && !showEq && !showStats && !showSettings -> selection.clear()
            showEq -> showEq = false
            showPhones -> showPhones = false
            showStats -> showStats = false
            showPlayer -> showPlayer = false
            showSettings -> showSettings = false
            openKey != null -> openKey = null
            else -> tab = NavTab.HOME
        }
    }

    songMenu?.let { m ->
        SongActionsSheet(
            menu = m,
            hasCover = m.song.hasOwnCover(covers),
            covers = covers,
            onAddToAlbum = { addToAlbum = "Agregar \"${m.song.title}\" a…" to listOf(m.song.id); songMenu = null },
            onSelectMany = { selection.start(m.song.id); songMenu = null; showPlayer = false },
            onPickCover = { coverFor = m.song; songMenu = null; pickSongCover.launch("image/*") },
            onRemoveCover = { vm.removeSongCover(m.song); songMenu = null },
            onRemoveFromAlbum = { m.albumId?.let { vm.removeFromAlbum(it, m.song.id) }; songMenu = null },
            onDismiss = { songMenu = null },
        )
    }
    addToAlbum?.let { (title, ids) ->
        AddToAlbumDialog(
            title = title,
            albums = userAlbums,
            onPick = { vm.addToAlbum(it.id, ids); addToAlbum = null; selection.clear() },
            onNew = { newAlbumFor = ids; addToAlbum = null; selection.clear() },
            onDismiss = { addToAlbum = null },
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

    CompositionLocalProvider(LocalSelection provides selection) {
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
                        onBack = { openKey = null }, onSongLongPress = { songMenu = SongMenu(it, g.userAlbumId, g.title) },
                    )
                    !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    s.tab == NavTab.HOME -> HomeScreen(
                        groups, songs, covers, st, vm, onOpen = open,
                        onSettings = { showSettings = true }, onCreateAlbum = createAlbum, onSongMenu = { songMenu = SongMenu(it) },
                        lockBanner = lockOn && !canOverlay, onLockBanner = askOverlay,
                        phones = phones, onPhones = { showPhones = true },
                        onStats = { showStats = true },
                    )
                    s.tab == NavTab.SEARCH -> SearchScreen(
                        query, { query = it }, songs, groups, covers, st, vm, onOpen = open,
                        onBrowse = { filter = it; tab = NavTab.LIBRARY }, onSongMenu = { songMenu = SongMenu(it) },
                    )
                    else -> LibraryScreen(
                        groups, covers, filter, onFilter = { filter = it }, onOpen = open,
                        onCreate = createAlbum, onSettings = { showSettings = true }, onStats = { showStats = true },
                    )
                }
            }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                AnimatedVisibility(
                    visible = st.currentId != null && granted && !selection.active,
                    enter = slideInVertically(spring(dampingRatio = 0.8f)) { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    MiniPlayer(st, vm) { showPlayer = true }
                }
                AnimatedVisibility(
                    visible = selection.active,
                    enter = slideInVertically(spring(dampingRatio = 0.75f)) { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    val ids = selection.ids.orEmpty().toList()
                    val inAlbum = openKey?.takeIf { it.startsWith("u:") }?.let { groups[it] }
                    SelectionBar(
                        count = ids.size,
                        onCancel = selection::clear,
                        onPlay = {
                            val list = ids.mapNotNull { songsById[it] }
                            vm.playList(list, 0, source = "Tu selección"); selection.clear()
                        },
                        onAdd = { addToAlbum = "Agregar ${ids.size} canciones a…" to ids },
                        onRemove = inAlbum?.userAlbumId?.let { albumId ->
                            { ids.forEach { vm.removeFromAlbum(albumId, it) }; selection.clear() }
                        },
                    )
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
                        if (on && !canOverlay) askOverlay()
                    },
                    lockMissing = lockOn && !canOverlay, onFixLock = askOverlay,
                    accentColor = accentColor, onAccent = vm::setAccentColor,
                    gray = gray, onGray = vm::setGrayCovers,
                    onEq = { showEq = true },
                    onBack = { showSettings = false },
                )
            }

            AnimatedVisibility(
                visible = showPlayer && st.currentId != null,
                enter = slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(300)) { it } + fadeOut(tween(250)),
            ) {
                NowPlaying(st, vm, onClose = { showPlayer = false }, onMore = {
                    st.currentId?.toLongOrNull()?.let { songsById[it] }?.let { songMenu = SongMenu(it) }
                }, onEq = { showEq = true }, onPhones = { showPhones = true }, onSleep = { showSleep = true },
                    phonesIcon = phonesIcon(phones))
            }

            AnimatedVisibility(
                visible = popupPhones != null,
                enter = slideInVertically(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow)) { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                popupPhones?.let { pp ->
                    HeadphonesPopup(pp, onOpen = { popupPhones = null; showPhones = true }, onDismiss = { popupPhones = null })
                }
            }

            AnimatedVisibility(
                visible = showPhones,
                enter = slideInVertically(tween(360)) { it } + fadeIn(),
                exit = slideOutVertically(tween(280)) { it } + fadeOut(),
            ) {
                HeadphonesScreen(onBack = { showPhones = false }, onEq = { showEq = true })
            }

            if (showSleep) SleepSheet(onDismiss = { showSleep = false })

            AnimatedVisibility(
                visible = showStats,
                enter = slideInHorizontally(tween(320)) { it } + fadeIn(),
                exit = slideOutHorizontally(tween(260)) { it } + fadeOut(),
            ) {
                StatsScreen(vm, songs, covers, onBack = { showStats = false })
            }

            AnimatedVisibility(
                visible = showEq,
                enter = slideInVertically(tween(340)) { it } + fadeIn(),
                exit = slideOutVertically(tween(280)) { it } + fadeOut(),
            ) {
                EqualizerScreen(onBack = { showEq = false })
            }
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
    else -> Icons.Filled.MusicNote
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
internal fun Modifier.rise(index: Int = 0): Modifier = composed {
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
internal fun Modifier.pressable(onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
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
internal fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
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
internal fun EmptyState(text: String) {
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
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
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
    val sel = LocalSelection.current
    val selecting = sel.active
    val checked = sel.ids?.contains(song.id) == true
    val bg by animateColorAsState(
        when {
            checked -> cs.primary.copy(alpha = 0.16f)
            current && !selecting -> cs.surfaceContainer
            else -> Color.Transparent
        }, label = "fila"
    )
    Row(
        modifier
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .pressable(
                onLongClick = if (selecting) ({ sel.toggle(song.id) }) else onLongClick,
                onClick = if (selecting) ({ sel.toggle(song.id) }) else onClick,
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(selecting, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            val dot by animateColorAsState(if (checked) cs.primary else Color.Transparent, label = "marca")
            Box(
                Modifier.padding(end = 12.dp).size(24.dp).clip(CircleShape).background(dot)
                    .border(2.dp, if (checked) cs.primary else cs.onSurfaceVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                val tick by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.5f), label = "palomita")
                Icon(Icons.Filled.Check, null, tint = cs.onPrimary,
                    modifier = Modifier.size(16.dp).graphicsLayer { scaleX = tick; scaleY = tick; alpha = tick })
            }
        }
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
    lockBanner: Boolean = false,
    onLockBanner: () -> Unit = {},
    onStats: () -> Unit = {},
    phones: Phones? = null,
    onPhones: () -> Unit = {},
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
                        IconButton(onClick = onPhones) {
                            Icon(phonesIcon(phones), "Audífonos", tint = if (phones != null) cs.primary else cs.onSurfaceVariant)
                        }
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
        if (lockBanner) item { LockBanner(onLockBanner) }
        if (songs.isNotEmpty()) item { StatsCard(counts = groups[K_MOST]?.songs?.size ?: 0, modifier = Modifier.rise(2), onClick = onStats) }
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
                    Category("Todas las canciones", palette[7], Icons.Filled.LibraryMusic) { onOpen(K_ALL) },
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
    onStats: () -> Unit = {},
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
                item(key = "resumen") {
                    Row(
                        Modifier.fillMaxWidth().pressable(onClick = onStats).padding(horizontal = 20.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(60.dp).clip(RoundedCornerShape(9.dp)).background(accentBrush()), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Insights, null, tint = cs.onPrimary, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Tu resumen", style = MaterialTheme.typography.titleMedium)
                            Text("Cuántas veces escuchaste cada canción", fontSize = 13.sp, color = cs.onSurfaceVariant)
                        }
                    }
                }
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
    // En "Todas las canciones" se puede ordenar por nombre, fecha o más escuchadas.
    val sortable = g.key == K_ALL
    var sort by rememberSaveable { mutableStateOf(0) }
    val tick by vm.historyTick.collectAsStateWithLifecycle()
    val shown = remember(g.songs, sort, tick, sortable) {
        if (!sortable) g.songs else when (sort) {
            1 -> g.songs.sortedByDescending { it.dateAdded }
            2 -> { val c = vm.playCounts(); g.songs.sortedWith(compareByDescending<Song> { c[it.id] ?: 0 }.thenBy { it.title.lowercase() }) }
            else -> g.songs.sortedBy { it.title.lowercase() }
        }
    }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && g.coverKey != null) vm.setCover(g.coverKey, uri)
    }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    // Cada canción conserva su propia portada; la del álbum es solo para el álbum.
    val override: File? = null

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
                        vm.playList(shown, 0, artOverride = override, source = g.title)
                }
                IconButton(onClick = { if (g.songs.isNotEmpty()) vm.shuffleAll(g.songs, override, g.title) }) {
                    Icon(Icons.Filled.Shuffle, "Aleatorio")
                }
                val sel = LocalSelection.current
                IconButton(onClick = { if (sel.active) sel.clear() else sel.start() }) {
                    Icon(Icons.Filled.Checklist, "Seleccionar varias", tint = if (sel.active) cs.primary else cs.onSurface)
                }
                Spacer(Modifier.weight(1f))
                if (sel.active) {
                    val all = g.songs.isNotEmpty() && sel.ids?.size == g.songs.size
                    OutlinedButton(onClick = { sel.ids = if (all) emptySet() else g.songs.map { it.id }.toSet() }) {
                        Text(if (all) "Ninguna" else "Todas")
                    }
                } else if (g.userAlbumId != null) OutlinedButton(onClick = { adding = true }) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Agregar")
                } else if (g.coverKey != null && customCover == null) OutlinedButton(onClick = { pickCover.launch("image/*") }) {
                    Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Portada o GIF")
                }
            }
            if (sortable) Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Sort, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                listOf("A-Z", "Más recientes", "Más escuchadas").forEachIndexed { k, label ->
                    Pill(label, sort == k) { sort = k }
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
        itemsIndexed(shown, key = { _, s -> s.id }) { i, song ->
            SongRow(
                song, override ?: song.artModel(covers), song.id.toString() == st.currentId, st.isPlaying,
                modifier = Modifier.animateItem().rise(i),
                onClick = { vm.playList(shown, i, artOverride = override, source = g.title) },
                onLongClick = { onSongLongPress(song) },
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
    lockMissing: Boolean,
    onFixLock: () -> Unit,
    accentColor: Int,
    onAccent: (Int) -> Unit,
    onEq: () -> Unit,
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
            AnimatedVisibility(theme != ThemeMode.BLACK) {
                Column {
                    SectionTitle("Color predominante")
                    AccentPicker(accentColor, onAccent)
                }
            }
            AnimatedVisibility(theme == ThemeMode.BLACK) {
                SettingSwitch(
                    "Portadas en grises",
                    "En Full Black, también las portadas y los GIF se ven en blanco y negro.",
                    gray, onGray,
                )
            }
            SectionTitle("Sonido")
            Row(
                Modifier.fillMaxWidth().pressable(onClick = onEq).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.GraphicEq, null, tint = cs.primary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Ecualizador", fontWeight = FontWeight.SemiBold)
                    Text("Ajusta graves, medios y agudos, o usa un preajuste.", fontSize = 12.sp, color = cs.onSurfaceVariant)
                }
                Icon(Icons.Filled.ChevronRight, null, tint = cs.onSurfaceVariant)
            }
            SectionTitle("Pantalla de bloqueo")
            SettingSwitch(
                "Reproductor a pantalla completa",
                "Ocupa toda la pantalla de bloqueo mientras suena música. Android te pedirá el permiso " +
                    "\"Mostrar sobre otras apps\".",
                lockOn, onLock,
            )
            AnimatedVisibility(lockMissing) { LockBanner(onFixLock) }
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
private fun NowPlaying(st: PlayerUiState, vm: PlayerViewModel, onClose: () -> Unit, onMore: () -> Unit, onEq: () -> Unit,
    onPhones: () -> Unit, onSleep: () -> Unit, phonesIcon: ImageVector,
) {
    val sleep by SleepTimer.state.collectAsStateWithLifecycle()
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
                IconButton(onClick = onPhones) { Icon(phonesIcon, "Audífonos") }
                IconButton(onClick = onMore) { Icon(Icons.Filled.MoreVert, "Opciones de la canción") }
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
            SleepCountdown(sleep)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = vm::cycleSpeed, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(34.dp)) {
                    Text("${"%.2f".format(st.speed).trimEnd('0').trimEnd('.')}x", fontSize = 12.sp, color = cs.onSurfaceVariant)
                }
                OutlinedButton(onClick = onEq, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(34.dp)) {
                    Icon(Icons.Filled.GraphicEq, "Ecualizador", Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                }
                OutlinedButton(onClick = onSleep, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(34.dp)) {
                    Icon(Icons.Filled.Bedtime, "Modo dormir", Modifier.size(18.dp), tint = if (sleep.active) cs.primary else cs.onSurfaceVariant)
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

// ───────────────────────── Piezas nuevas ─────────────────────────

/** Aviso cuando falta el permiso para el reproductor de pantalla de bloqueo. */
@Composable
private fun LockBanner(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceContainerHigh)
            .border(1.dp, cs.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .pressable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Lock, null, tint = cs.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Activa el reproductor en la pantalla de bloqueo", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(
                "Toca aquí y activa \"Mostrar sobre otras apps\" para Reproductor. Sin ese permiso Android solo muestra el control pequeño.",
                fontSize = 12.sp, color = cs.onSurfaceVariant
            )
        }
    }
}

/** Colores para elegir el predominante del modo Color (0 = automático según la portada). */
private val AccentChoices = listOf(
    0xFFFF5C7A.toInt(), 0xFFE5484D.toInt(), 0xFFB86CFF.toInt(), 0xFF7C83FF.toInt(), 0xFF3E9BFF.toInt(),
    0xFF2FD1C5.toInt(), 0xFF46D17A.toInt(), 0xFFB8E04A.toInt(), 0xFFFFD24A.toInt(), 0xFFFF8A3D.toInt(),
    0xFFE6E6E6.toInt(),
)

@Composable
private fun AccentPicker(selected: Int, onPick: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column {
        Text(
            if (selected == 0) "Automático: cambia con la portada de cada canción." else "Fijo: este color se usa con todas las canciones.",
            fontSize = 13.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AccentDot(
                Brush.sweepGradient(listOf(Color(0xFFFF5C7A), Color(0xFFFFD24A), Color(0xFF46D17A), Color(0xFF3E9BFF), Color(0xFFB86CFF), Color(0xFFFF5C7A))),
                selected == 0, "Automático",
            ) { onPick(0) }
            AccentChoices.forEach { c ->
                AccentDot(Brush.linearGradient(listOf(Color(c), Color(c))), selected == c, null) { onPick(c) }
            }
        }
    }
}

@Composable
private fun AccentDot(brush: Brush, selected: Boolean, label: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ring by animateDpAsState(if (selected) 3.dp else 0.dp, label = "aro")
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, spring(dampingRatio = 0.5f), label = "punto")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(46.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .border(ring, cs.onBackground, CircleShape)
                .padding(5.dp)
                .clip(CircleShape)
                .background(brush)
                .clickable(onClick = onClick)
        )
        if (label != null) Text(label, fontSize = 11.sp, color = cs.onSurfaceVariant)
    }
}

/** Menú de una canción: álbum, portada propia (imagen o GIF) y quitarla. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongActionsSheet(
    menu: SongMenu,
    hasCover: Boolean,
    covers: Map<String, File>,
    onAddToAlbum: () -> Unit,
    onPickCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onRemoveFromAlbum: () -> Unit,
    onSelectMany: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = cs.surfaceContainerHigh) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(menu.song.artModel(covers), 56.dp, radius = 10.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(menu.song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(menu.song.artist, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 1)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = cs.outline)
            SheetAction(Icons.Filled.Gif, if (hasCover) "Cambiar portada de esta canción" else "Poner portada o GIF a esta canción",
                "Solo esta canción; las demás no cambian.", onPickCover)
            if (hasCover) SheetAction(Icons.Filled.HideImage, "Quitar portada de esta canción", "Vuelve a la portada original.", onRemoveCover)
            SheetAction(Icons.Filled.PlaylistAdd, "Agregar a un álbum", null, onAddToAlbum)
            SheetAction(Icons.Filled.Checklist, "Seleccionar varias", "Marca más canciones y agrégalas juntas a un álbum.", onSelectMany)
            if (menu.albumId != null) SheetAction(Icons.Filled.RemoveCircleOutline, "Quitar de \"${menu.albumName}\"", null, onRemoveFromAlbum)
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, title: String, desc: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (desc != null) Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Tarjeta de Inicio que abre "Tu resumen". */
@Composable
private fun StatsCard(counts: Int, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .padding(start = 16.dp, end = 16.dp, top = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(accentBrush())
            .pressable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Insights, null, tint = cs.onPrimary, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Tu resumen", color = cs.onPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(
                if (counts == 0) "Escucha música y mira aquí tus favoritas" else "Tus canciones, artistas y minutos más escuchados",
                color = cs.onPrimary.copy(alpha = 0.8f), fontSize = 13.sp
            )
        }
        Icon(Icons.Filled.ChevronRight, null, tint = cs.onPrimary)
    }
}

/** Barra inferior del modo selección. */
@Composable
private fun SelectionBar(
    count: Int,
    onCancel: () -> Unit,
    onPlay: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .fillMaxWidth()
            .shadow(14.dp, shape)
            .clip(shape)
            .background(cs.surfaceContainerHigh)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Cancelar selección") }
        AnimatedContent(targetState = count, label = "conteo",
            transitionSpec = { (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) }
        ) { n ->
            Text(if (n == 1) "1 seleccionada" else "$n seleccionadas", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.weight(1f))
        val enabled = count > 0
        IconButton(onClick = onPlay, enabled = enabled) { Icon(Icons.Filled.PlayArrow, "Reproducir selección") }
        if (onRemove != null) IconButton(onClick = onRemove, enabled = enabled) {
            Icon(Icons.Filled.RemoveCircleOutline, "Quitar del álbum")
        }
        Button(
            onClick = onAdd, enabled = enabled,
            contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier.padding(end = 6.dp).height(38.dp)
        ) {
            Icon(Icons.Filled.PlaylistAdd, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Agregar")
        }
    }
}
