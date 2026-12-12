package com.local.inicio

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch

@Composable
fun AppDrawer(vm: LauncherViewModel, search: Boolean, onClose: () -> Unit, onSettings: () -> Unit) {
    BackHandler { onClose() }
    val apps by vm.apps.collectAsState()
    val hidden by vm.hidden.collectAsState()
    val favs by vm.favorites.collectAsState()
    val autoKb by vm.autoKeyboard.collectAsState()
    val folders by vm.folders.collectAsState()
    val tutorial by vm.tutorial.collectAsState()
    val step = Tutorial.steps.getOrNull(tutorial)
    var openFolder by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val inFolders = remember(folders) { folders.flatMap { it.keys }.toSet() }
    val shown = remember(apps, hidden, query, inFolders) {
        val q = fold(query.trim())
        // Las apps que están en una carpeta solo aparecen al buscar.
        val visible = apps.filter { it.key !in hidden && (q.isNotEmpty() || it.key !in inFolders) }
        if (q.isEmpty()) visible
        else visible.filter { q in it.search }.sortedBy { if (it.search.startsWith(q)) 0 else 1 }
    }
    // Instaladas en los últimos 7 días (máximo 3).
    val recent = remember(apps, hidden) {
        val since = System.currentTimeMillis() - 7 * 86_400_000L
        apps.filter { it.key !in hidden && it.installedAt > since }.sortedByDescending { it.installedAt }.take(3)
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (search && autoKb) {
            delay(180)
            runCatching { focus.requestFocus() }
        }
    }

    fun open(app: AppEntry) {
        keyboard?.hide()
        if (vm.launch(app)) onClose()
    }

    // Jalar hacia abajo cuando la lista ya está arriba cierra la lista.
    val pullToClose = remember {
        object : NestedScrollConnection {
            var pulled = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f) {
                    pulled += available.y
                    if (pulled > 220f) { pulled = 0f; keyboard?.hide(); onClose() }
                } else if (consumed.y != 0f) pulled = 0f
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity { pulled = 0f; return Velocity.Zero }
        }
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val searching = query.isNotBlank()
    // Posición en la lista de la primera app de cada letra (para el índice de la derecha).
    val headerCount = if (searching) 0 else (if (recent.isNotEmpty()) recent.size + 2 else 0) + folders.size
    // Apps agrupadas por letra; letters guarda en qué renglón de la lista empieza cada letra.
    val groups = remember(shown) { shown.groupBy { initialOf(it) } }
    val letters = remember(groups) {
        val m = LinkedHashMap<Char, Int>()
        var i = 0
        groups.forEach { (c, list) -> m[c] = i; i += 1 + list.size }
        m
    }

    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .systemBarsPadding()
            .imePadding()
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 8.dp, top = 14.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(scheme.surfaceContainer)
                    .border(1.dp, if (query.isNotEmpty()) scheme.primary.copy(alpha = 0.6f) else scheme.outline, RoundedCornerShape(26.dp))
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                val fieldStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontFamily = MaterialTheme.typography.titleLarge.fontFamily)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(
                        "Buscar una app", style = fieldStyle, color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = fieldStyle.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { shown.firstOrNull()?.let(::open) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                    Icon(Icons.Rounded.Close, "Borrar", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            IconButton(onClick = { keyboard?.hide(); onSettings() }) {
                Icon(Icons.Rounded.Settings, "Ajustes", tint = scheme.onSurfaceVariant)
            }
        }
        Text(
            if (searching) "${shown.size} " + (if (shown.size == 1) "resultado" else "resultados")
            else "${apps.size - hidden.size} apps" + if (hidden.isNotEmpty()) " · ${hidden.size} ocultas" else "",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 36.dp, top = 8.dp, bottom = 4.dp),
        )
        if (step != null && step.inDrawer) TutorialCard(
            tutorial, onNext = { vm.tutorialEvent("siguiente") }, onSkip = vm::skipTutorial,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().nestedScroll(pullToClose),
                state = listState,
                contentPadding = PaddingValues(start = 28.dp, end = 44.dp, top = 8.dp, bottom = 24.dp),
            ) {
                if (!searching && recent.isNotEmpty()) {
                    item(key = "titulo_nuevas") {
                        Text("Instaladas hace poco", style = MaterialTheme.typography.labelLarge, color = scheme.primary, modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                    }
                    items(recent, key = { "nueva_" + it.key }) { app ->
                        AppRow(vm, app, pinned = app.key in favs, onOpen = { open(app) })
                    }
                    item(key = "separador") { HorizontalDivider(color = scheme.outline, modifier = Modifier.padding(vertical = 8.dp)) }
                }
                if (!searching) items(folders, key = { it.key }) { f ->
                    FolderRow(f) { openFolder = f.id }
                }
                if (searching) items(shown, key = { it.key }) { app ->
                    AppRow(vm, app, pinned = app.key in favs, onOpen = { open(app) })
                } else groups.forEach { (c, list) ->
                    item(key = "letra_$c") {
                        Text(
                            c.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary,
                            modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
                        )
                    }
                    items(list, key = { it.key }) { app ->
                        AppRow(vm, app, pinned = app.key in favs, onOpen = { open(app) })
                    }
                }
                if (shown.isEmpty() && searching) item {
                    Text(
                        "Ninguna app se llama así",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            if (!searching && letters.size > 3) LetterIndex(
                letters.keys.toList(),
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.86f),
            ) { c ->
                letters[c]?.let { i -> scope.launch { listState.scrollToItem(headerCount + i) } }
            }
        }
    }
    openFolder?.let { id -> FolderSheet(vm, id) { openFolder = null } }
}

/**
 * Índice de letras a la derecha. Al deslizar el dedo, las letras cercanas se
 * abren en curva hacia la izquierda y la letra elegida aparece en grande.
 */
private fun initialOf(a: AppEntry): Char =
    a.search.firstOrNull()?.uppercaseChar()?.let { if (it in 'A'..'Z') it else '#' } ?: '#'

@Composable
private fun LetterIndex(letters: List<Char>, modifier: Modifier, onLetter: (Char) -> Unit) {
    var active by remember { mutableStateOf<Int?>(null) }
    var height by remember { mutableIntStateOf(1) }
    val scheme = MaterialTheme.colorScheme
    fun pick(y: Float) {
        val i = ((y / height) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        if (i != active) { active = i; onLetter(letters[i]) }
    }
    Box(
        modifier
            .width(36.dp)
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .pointerInput(letters) {
                detectVerticalDragGestures(
                    onDragStart = { pick(it.y) },
                    onDragEnd = { active = null },
                    onDragCancel = { active = null },
                ) { change, _ -> pick(change.position.y) }
            }
            .pointerInput(letters) { detectTapGestures(onPress = { pick(it.y); tryAwaitRelease(); active = null }) },
    ) {
        Column(Modifier.fillMaxHeight().align(Alignment.Center), verticalArrangement = Arrangement.SpaceEvenly) {
            letters.forEachIndexed { i, c ->
                val a = active
                val dist = if (a == null) 99 else kotlin.math.abs(i - a)
                val shift = if (dist < 5) (1f - (dist / 5f) * (dist / 5f)) * 48f else 0f
                Text(
                    c.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = if (i == a) scheme.primary else scheme.onSurfaceVariant.copy(alpha = if (a == null) 0.6f else 0.9f),
                    modifier = Modifier.offset(x = (-shift).dp),
                )
            }
        }
        active?.let { a ->
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-96).dp, y = with(LocalDensity.current) { (height * (a + 0.5f) / letters.size).toDp() - 26.dp })
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(accentBrush()),
                contentAlignment = Alignment.Center,
            ) {
                Text(letters[a].toString(), style = MaterialTheme.typography.titleLarge, color = scheme.onPrimary)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(vm: LauncherViewModel, app: AppEntry, pinned: Boolean, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val rules by Detox.rules.collectAsState()
    val limited = rules[app.component.packageName]?.let { !it.isEmpty } == true
    val scheme = MaterialTheme.colorScheme
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                app.label,
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (app.isWork) {
                Spacer(Modifier.width(8.dp))
                Text("trabajo", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
            if (limited) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.HourglassBottom, "Con límites", tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
            if (pinned) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.PushPin, "Fijada", tint = scheme.primary, modifier = Modifier.size(14.dp))
            }
        }
        AppMenu(vm, app, menu, { menu = false })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRow(folder: Folder, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onOpen, onLongClick = onOpen)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(folder.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(8.dp))
        Text("${folder.keys.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun RenameDialog(vm: LauncherViewModel, app: AppEntry, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(app.label) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cambiar nombre") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text("Original: ${app.originalLabel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.rename(app.key, name.takeIf { it.trim() != app.originalLabel }); onDismiss() }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = { vm.rename(app.key, null); onDismiss() }) { Text("Restablecer") }
        },
    )
}
