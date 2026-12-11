package com.local.inicio

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Menú al mantener presionada una app (en inicio, en la lista o en una carpeta). */
@Composable
fun AppMenu(
    vm: LauncherViewModel,
    app: AppEntry,
    expanded: Boolean,
    onDismiss: () -> Unit,
    folder: Folder? = null,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val ctx = LocalContext.current
    val favs by vm.favorites.collectAsState()
    val rules by Detox.rules.collectAsState()
    var renaming by remember { mutableStateOf(false) }
    var choosingFolder by remember { mutableStateOf(false) }
    var blocking by remember { mutableStateOf(false) }
    val pkg = app.component.packageName
    val shortcuts = remember(expanded) { if (expanded) vm.shortcuts(app) else emptyList() }
    val pinned = app.key in favs
    val blocked = remember(expanded, rules) { Detox.blockReason(pkg) }

    DropdownMenu(expanded, onDismissRequest = onDismiss) {
        shortcuts.forEach { s ->
            DropdownMenuItem(
                text = { Text(s.shortLabel?.toString() ?: s.id, color = MaterialTheme.colorScheme.primary) },
                onClick = { onDismiss(); vm.startShortcut(app, s) },
            )
        }
        if (shortcuts.isNotEmpty()) HorizontalDivider()
        extra()
        DropdownMenuItem(
            text = { Text(if (pinned) "Quitar de inicio" else "Fijar en inicio") },
            onClick = { vm.toggleFavorite(app.key); onDismiss() },
        )
        if (folder != null) DropdownMenuItem(
            text = { Text("Sacar de ${folder.name}") },
            onClick = { vm.removeFromFolder(folder.id, app.key); onDismiss() },
        ) else DropdownMenuItem(
            text = { Text("Agregar a carpeta") },
            onClick = { choosingFolder = true; onDismiss() },
        )
        DropdownMenuItem(text = { Text("Cambiar nombre") }, onClick = { renaming = true; onDismiss() })
        HorizontalDivider()
        if (blocked == null) DropdownMenuItem(
            text = { Text("Bloquear 1 hora") },
            onClick = {
                Detox.update(pkg) { it.copy(blockedUntil = System.currentTimeMillis() + 3_600_000L) }
                onDismiss()
            },
        )
        DropdownMenuItem(text = { Text("Bloqueo y límites…") }, onClick = { blocking = true; onDismiss() })
        HorizontalDivider()
        DropdownMenuItem(text = { Text("Ocultar") }, onClick = { vm.setHidden(app.key, true); onDismiss() })
        DropdownMenuItem(text = { Text("Información de la app") }, onClick = { vm.appInfo(app); onDismiss() })
        DropdownMenuItem(
            text = { Text("Desinstalar") },
            onClick = {
                onDismiss()
                ctx.safeStart(
                    Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).putExtra(Intent.EXTRA_USER, app.user)
                )
            },
        )
    }
    if (renaming) RenameDialog(vm, app) { renaming = false }
    if (choosingFolder) FolderPicker(vm, app) { choosingFolder = false }
    if (blocking) BlockSheet(vm, app.label, listOf(pkg)) { blocking = false }
}

@Composable
private fun FolderPicker(vm: LauncherViewModel, app: AppEntry, onDismiss: () -> Unit) {
    val folders by vm.folders.collectAsState()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agregar a carpeta") },
        text = {
            Column {
                folders.forEach { f ->
                    Text(
                        f.name,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.addToFolder(f.id, app.key); onDismiss() }
                            .padding(vertical = 12.dp),
                    )
                }
                OutlinedTextField(
                    name, { name = it }, singleLine = true,
                    label = { Text("Nueva carpeta") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { vm.newFolder(name, app.key); onDismiss() }) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
