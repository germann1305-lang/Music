package com.local.inicio

import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId

// ---------- Piezas comunes ----------

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
}

@Composable
fun Toggle(title: String, subtitle: String?, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!value) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = value,
            enabled = enabled,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = scheme.primary, checkedThumbColor = scheme.onPrimary),
        )
    }
}

@Composable
fun Choice(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(14.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = scheme.primary,
            selectedLabelColor = scheme.onPrimary,
        ),
    )
}

/** Un "ahora" que avanza cada 15 segundos, para que los textos de bloqueo se actualicen. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { delay(15_000); now = System.currentTimeMillis() }
    }
    return now
}

// ---------- Bloqueo y límites de una app o carpeta ----------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BlockSheet(vm: LauncherViewModel, title: String, pkgs: List<String>, onDismiss: () -> Unit) {
    if (pkgs.isEmpty()) { onDismiss(); return }
    val ctx = LocalContext.current
    val rules by Detox.rules.collectAsState()
    val usage by Detox.usage.collectAsState()
    val tick by vm.resumeTick.collectAsState()
    val now = rememberNow()
    val main = pkgs.first()
    val rule = rules[main] ?: AppRule()
    val reason = remember(rules, usage, now) { pkgs.firstNotNullOfOrNull { Detox.blockReason(it) } }
    val locked = remember(rules, usage, now) { pkgs.any { Detox.isLocked(it) } }
    val used = pkgs.sumOf { usage[it] ?: 0L }
    val guardOn = remember(tick) { vm.guardEnabled() }
    val grayOk = remember(tick) { vm.grayAllowed() }
    fun edit(f: (AppRule) -> AppRule) { if (!locked) pkgs.forEach { Detox.update(it, f) } }
    val scheme = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surfaceContainer) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (reason ?: "Sin bloqueo ahora") + "  ·  Hoy: " + formatDuration(used),
                style = MaterialTheme.typography.bodyMedium,
                color = if (reason != null) scheme.primary else scheme.onSurfaceVariant,
            )
            if (!guardOn) WarnCard(
                "Activa el servicio de bloqueo de Inicio para que esto funcione.",
                "Activar",
            ) { ctx.safeStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            if (locked) WarnCard("Modo estricto: no puedes cambiar nada hasta que termine el bloqueo.", null) {}

            SectionTitle("Bloquear ahora")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15 to "15 min", 30 to "30 min", 60 to "1 h", 120 to "2 h").forEach { (m, l) ->
                    Choice(l, false, enabled = !locked) { edit { it.copy(blockedUntil = System.currentTimeMillis() + m * 60_000L) } }
                }
                Choice("Hasta mañana", false, enabled = !locked) {
                    val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    edit { it.copy(blockedUntil = midnight) }
                }
            }
            if (rule.blockedUntil > now) TextButton(enabled = !locked, onClick = { edit { it.copy(blockedUntil = 0) } }) {
                Text("Quitar bloqueo (hasta las ${hhmm(rule.blockedUntil)})")
            }

            SectionTitle("Límite diario")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 15, 30, 60, 90, 120).forEach { m ->
                    Choice(if (m == 0) "Sin límite" else formatMinutes(m), rule.dailyLimitMin == m, enabled = !locked) {
                        edit { it.copy(dailyLimitMin = m) }
                    }
                }
            }

            SectionTitle("Horario de bloqueo")
            Toggle("Bloquear en un horario", "Por ejemplo de noche o en horas de estudio", rule.schedule != null, enabled = !locked) { on ->
                edit { it.copy(schedule = if (on) Schedule() else null) }
            }
            rule.schedule?.let { sch ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TimeButton("De", sch.startMin, !locked) { m -> edit { it.copy(schedule = sch.copy(startMin = m)) } }
                    Spacer(Modifier.width(8.dp))
                    TimeButton("a", sch.endMin, !locked) { m -> edit { it.copy(schedule = sch.copy(endMin = m)) } }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("L", "M", "M", "J", "V", "S", "D").forEachIndexed { i, d ->
                        val bit = 1 shl i
                        Choice(d, sch.days and bit != 0, enabled = !locked) {
                            edit { it.copy(schedule = sch.copy(days = sch.days xor bit)) }
                        }
                    }
                }
            }

            SectionTitle("Más")
            Toggle(
                "Preguntar cuánto tiempo al abrir", "Elige 1 a 30 minutos; una barra arriba te muestra cuánto queda",
                rule.mindful, enabled = !locked,
            ) { v -> edit { it.copy(mindful = v) } }
            Toggle("Pausa de 15 segundos al abrir", "Para respirar y decidir si de verdad la quieres abrir", rule.pause, enabled = !locked) { v ->
                edit { it.copy(pause = v) }
            }
            Toggle(
                "Cuenta como productiva", "Para la comparación en Tiempo de pantalla",
                vm.isProductive(main),
            ) { v -> pkgs.forEach { p -> Detox.update(p) { it.copy(productive = v) } } }
            Toggle("Filtrar sus notificaciones", "Se guardan en Inicio en lugar de sonar", rule.filterNotifs, enabled = !locked) { v ->
                edit { it.copy(filterNotifs = v) }
            }
            Toggle(
                "Monocromo en esta app",
                if (grayOk) "La pantalla se pone en gris mientras la usas" else "Necesita activarse una vez desde una PC (ver Ajustes › Bienestar)",
                rule.mono, enabled = !locked && grayOk,
            ) { v -> edit { it.copy(mono = v) } }
            Toggle(
                "Modo estricto", "Mientras esté bloqueada no se puede quitar el bloqueo ni pedir más tiempo",
                rule.strict, enabled = !locked,
            ) { v -> edit { it.copy(strict = v) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TimeButton(label: String, minutes: Int, enabled: Boolean, onPick: (Int) -> Unit) {
    val ctx = LocalContext.current
    TextButton(enabled = enabled, onClick = {
        TimePickerDialog(ctx, { _, h, m -> onPick(h * 60 + m) }, minutes / 60, minutes % 60, true).show()
    }) {
        Text("$label  %d:%02d".format(minutes / 60, minutes % 60), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun WarnCard(text: String, action: String?, onAction: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.primaryContainer)
            .padding(14.dp)
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onPrimaryContainer)
        if (action != null) TextButton(onClick = onAction) { Text(action, color = scheme.primary) }
    }
}

// ---------- Tiempo de pantalla ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageSheet(vm: LauncherViewModel, onDismiss: () -> Unit) {
    val usage by Detox.usage.collectAsState()
    val rules by Detox.rules.collectAsState()
    val apps by vm.apps.collectAsState()
    val labels = remember(apps) { apps.associate { it.component.packageName to it.label } }
    val list = usage.entries.filter { it.value >= 60_000L && it.key in labels }.sortedByDescending { it.value }
    val total = list.sumOf { it.value }
    var blocking by remember { mutableStateOf<String?>(null) }
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()
        ) {
            Text("Hoy", style = MaterialTheme.typography.headlineMedium)
            Text(formatDuration(total) + " en el teléfono", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            if (list.isEmpty()) Text(
                "Aún no hay datos. El tiempo se cuenta con el servicio de bloqueo activado.",
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
            )
            val max = list.firstOrNull()?.value ?: 1L
            list.forEach { (pkg, ms) ->
                val lim = rules[pkg]?.dailyLimitMin ?: 0
                Column(Modifier.fillMaxWidth().clickable { blocking = pkg }.padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(labels[pkg] ?: pkg, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            formatDuration(ms) + if (lim > 0) " de ${formatMinutes(lim)}" else "",
                            style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(scheme.outline)) {
                        Box(
                            Modifier.fillMaxWidth(ms.toFloat() / max).height(4.dp).clip(RoundedCornerShape(2.dp)).background(accentBrush())
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    blocking?.let { pkg -> BlockSheet(vm, labels[pkg] ?: pkg, listOf(pkg)) { blocking = null } }
}

// ---------- Notificaciones filtradas ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilteredSheet(vm: LauncherViewModel, onDismiss: () -> Unit) {
    val items by Detox.filtered.collectAsState()
    val apps by vm.apps.collectAsState()
    val byPkg = remember(apps) { apps.groupBy { it.component.packageName } }
    val groups = items.groupBy { it.pkg }
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notificaciones filtradas", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                if (items.isNotEmpty()) TextButton(onClick = { Detox.clearFiltered() }) { Text("Borrar todas") }
            }
            if (items.isEmpty()) Text("No hay nada nuevo.", color = scheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            groups.forEach { (pkg, list) ->
                val app = byPkg[pkg]?.firstOrNull()
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (app?.label ?: pkg) + "  ·  ${list.size}",
                        style = MaterialTheme.typography.titleMedium, color = scheme.primary, modifier = Modifier.weight(1f),
                    )
                    if (app != null) TextButton(onClick = { if (vm.launch(app)) { Detox.clearFiltered(pkg); onDismiss() } }) { Text("Abrir") }
                    IconButton(onClick = { Detox.clearFiltered(pkg) }) { Icon(Icons.Rounded.Close, "Borrar", tint = scheme.onSurfaceVariant) }
                }
                list.take(8).forEach { n ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(n.title + "  " + hhmm(n.time), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (n.text.isNotBlank()) Text(n.text, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ---------- Carpetas ----------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FolderSheet(vm: LauncherViewModel, folderId: String, onDismiss: () -> Unit) {
    val folders by vm.folders.collectAsState()
    val apps by vm.apps.collectAsState()
    val folder = folders.firstOrNull { it.id == folderId } ?: run { onDismiss(); return }
    val members = remember(apps, folder) { val m = apps.associateBy { it.key }; folder.keys.mapNotNull { m[it] } }
    var renaming by remember { mutableStateOf(false) }
    var blocking by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val favs by vm.favorites.collectAsState()
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()
        ) {
            Text(folder.name, style = MaterialTheme.typography.headlineMedium)
            Row {
                TextButton(onClick = { renaming = true }) { Text("Renombrar") }
                TextButton(onClick = { vm.toggleFavorite(folder.key) }) { Text(if (folder.key in favs) "Quitar de inicio" else "Fijar en inicio") }
                TextButton(onClick = { blocking = true }) { Text("Bloquear") }
            }
            if (members.isEmpty()) Text(
                "Vacía. Mantén presionada una app de la lista y elige \"Agregar a carpeta\".",
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
            )
            members.forEach { app ->
                var menu by remember { mutableStateOf(false) }
                Box {
                    Text(
                        app.label,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .combinedClickable(onClick = { if (vm.launch(app)) onDismiss() }, onLongClick = { menu = true })
                            .padding(vertical = 11.dp),
                    )
                    AppMenu(vm, app, menu, { menu = false }, folder = folder)
                }
            }
            TextButton(onClick = { confirmDelete = true }) { Text("Borrar carpeta", color = scheme.onSurfaceVariant) }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(folder.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Nombre de la carpeta") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.renameFolder(folder.id, name); renaming = false }) { Text("Guardar") } },
        )
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Borrar ${folder.name}?") },
        text = { Text("Las apps no se desinstalan; solo se quita la carpeta.") },
        confirmButton = { TextButton(onClick = { vm.deleteFolder(folder.id); confirmDelete = false; onDismiss() }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
    if (blocking) BlockSheet(vm, folder.name, members.map { it.component.packageName }.distinct()) { blocking = false }
}

// ---------- Ajustes de bienestar ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WellbeingSection(vm: LauncherViewModel, onUsage: () -> Unit) {
    val ctx = LocalContext.current
    val tick by vm.resumeTick.collectAsState()
    val guardOn = remember(tick) { vm.guardEnabled() }
    val notifOn = remember(tick) { vm.notifAccess() }
    val grayOk = remember(tick) { vm.grayAllowed() }
    val shorts by Detox.blockShorts.collectAsState()
    val grayAll by Detox.grayAll.collectAsState()
    val sites by Detox.sites.collectAsState()
    var newSite by remember { mutableStateOf("") }
    val scheme = MaterialTheme.colorScheme

    SectionTitle("Bienestar")
    StatusRow("Servicio de bloqueo", guardOn, "Bloqueos, límites, tiempo de uso y recordatorios") {
        ctx.safeStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
    if (!guardOn && vm.needsRestrictedHint) Text(
        "Si Android dice \"Configuración restringida\": abre Información de Inicio, toca ⋮ arriba a la derecha y elige \"Permitir configuración restringida\". Luego vuelve a intentarlo.",
        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
    )
    if (!guardOn && vm.needsRestrictedHint) TextButton(onClick = {
        ctx.safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }) { Text("Abrir información de Inicio") }
    val usageOn = remember(tick) { vm.usageAccess() }
    StatusRow("Acceso al uso de apps", usageOn, "Para tu tiempo de pantalla de los últimos 30 días") {
        ctx.safeStart(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }
    StatusRow("Filtro de notificaciones", notifOn, "Para ocultar las notificaciones de las apps que elijas") {
        ctx.safeStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
    val pauseAll by vm.pauseAll.collectAsState()
    Toggle("Pausa de 15 segundos", "Antes de abrir cualquier app desde Inicio. También se puede elegir app por app", pauseAll, onChange = vm::setPauseAll)
    Text(
        "Tiempo de pantalla",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().clickable { onUsage() }.padding(vertical = 12.dp),
    )

    Toggle("Bloquear videos cortos", "Shorts de YouTube y Reels de Instagram y Facebook", shorts) { Detox.setBlockShorts(it) }

    if (grayOk) {
        Toggle("Todo el teléfono en gris", "El monocromo por app se elige en Bloqueo y límites", grayAll) { vm.setGrayAll(it) }
    } else {
        Text("Escala de grises", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
        Text(
            "Android solo deja que una app ponga la pantalla en gris si le das permiso una vez desde una PC con el cable USB (depuración USB activada). Escribe en la PC:",
            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
        )
        Text(
            Gray.ADB,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            modifier = Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(8.dp)).background(scheme.surfaceVariant).padding(8.dp),
        )
        TextButton(onClick = {
            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", Gray.ADB))
        }) { Text("Copiar comando") }
    }

    Text("Sitios bloqueados", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
    Text(
        "Se cierran en Chrome, Samsung Internet, Firefox, Edge, Brave, Opera y DuckDuckGo.",
        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
    )
    sites.forEach { s ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = { Detox.removeSite(s) }) { Icon(Icons.Rounded.Close, "Quitar", tint = scheme.onSurfaceVariant) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            newSite, { newSite = it }, singleLine = true,
            placeholder = { Text("ejemplo.com") },
            modifier = Modifier.weight(1f),
        )
        TextButton(enabled = newSite.isNotBlank(), onClick = { Detox.addSite(newSite); newSite = "" }) { Text("Agregar") }
    }
}

@Composable
private fun StatusRow(title: String, on: Boolean, subtitle: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Text(
            if (on) "Activado" else "Activar",
            style = MaterialTheme.typography.labelLarge,
            color = if (on) scheme.onSurfaceVariant else scheme.primary,
        )
    }
}
