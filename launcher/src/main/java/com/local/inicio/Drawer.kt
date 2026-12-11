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

@Composable
fun AppDrawer(vm: LauncherViewModel, onClose: () -> Unit) {
    BackHandler { onClose() }
    val apps by vm.apps.collectAsState()
    val hidden by vm.hidden.collectAsState()
    val favs by vm.favorites.collectAsState()
    val autoKb by vm.autoKeyboard.collectAsState()
    val folders by vm.folders.collectAsState()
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
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (autoKb) {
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

    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .systemBarsPadding()
            .imePadding()
    ) {
        Row(
            Modifier
                .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(scheme.surfaceContainer)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                if (query.isEmpty()) Text("Buscar apps", style = MaterialTheme.typography.titleLarge, color = scheme.onSurfaceVariant)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { shown.firstOrNull()?.let(::open) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            IconButton(onClick = { if (query.isNotEmpty()) query = "" else { keyboard?.hide(); onClose() } }) {
                Icon(Icons.Rounded.Close, if (query.isNotEmpty()) "Borrar" else "Cerrar", tint = scheme.onSurfaceVariant)
            }
        }
        LazyColumn(
            Modifier.fillMaxSize().nestedScroll(pullToClose),
            contentPadding = PaddingValues(start = 28.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        ) {
            if (query.isBlank()) items(folders, key = { it.key }) { f ->
                FolderRow(f) { openFolder = f.id }
            }
            items(shown, key = { it.key }) { app ->
                AppRow(vm, app, pinned = app.key in favs, onOpen = { open(app) })
            }
            if (shown.isEmpty() && query.isNotBlank()) item {
                Text(
                    "Ninguna app se llama así",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
    }
    openFolder?.let { id -> FolderSheet(vm, id) { openFolder = null } }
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
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                app.label,
                style = MaterialTheme.typography.titleLarge,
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
