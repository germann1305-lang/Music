package com.local.inicio

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(vm: LauncherViewModel, onDismiss: () -> Unit, onScreenTime: () -> Unit) {
    val ctx = LocalContext.current
    val black by vm.fullBlack.collectAsState()
    val music by vm.showMusic.collectAsState()
    val kb by vm.autoKeyboard.collectAsState()
    val secs by vm.showSeconds.collectAsState()
    val fixed by vm.fixedAccent.collectAsState()
    val font by vm.font.collectAsState()
    val scale by vm.textScale.collectAsState()
    val hidden by vm.hidden.collectAsState()
    val apps by vm.apps.collectAsState()
    val hiddenApps = apps.filter { it.key in hidden }
    var usage by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surfaceContainer) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
        ) {
            Text("Ajustes de Inicio", style = MaterialTheme.typography.headlineMedium)

            WellbeingSection(vm) { onScreenTime() }

            SectionTitle("Apariencia")
            Toggle("Full Black", "Solo blanco, negro y grises, como en el Reproductor", black, onChange = vm::setFullBlack)
            if (!black) {
                Text("Color", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentChoices.forEach { c ->
                        val brush = if (c == 0) Brush.sweepGradient(listOf(Color(0xFFFF5C7A), Color(0xFFFFB547), Color(0xFF4ADE80), Color(0xFF60A5FA), Color(0xFFFF5C7A)))
                        else Brush.linearGradient(accentFromColor(c).let { listOf(Color(it.primary), Color(it.secondary)) })
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(brush)
                                .border(if (fixed == c) 3.dp else 0.dp, scheme.onSurface, CircleShape)
                                .clickable { vm.setFixedAccent(c) }
                        )
                    }
                }
                Text(
                    if (fixed == 0) "Automático: sale de la portada que suena en el Reproductor" else "Color fijo",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Text("Fuente", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FontChoices.forEachIndexed { i, name -> Choice(name, font == i) { vm.setFont(i) } }
            }
            Text("Tamaño del texto", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.9f to "Pequeño", 1f to "Normal", 1.15f to "Grande", 1.3f to "Muy grande").forEach { (v, l) ->
                    Choice(l, scale == v) { vm.setTextScale(v) }
                }
            }
            Toggle("Mostrar segundos", "En el reloj", secs, onChange = vm::setShowSeconds)
            Toggle("Tarjeta de música", "Canción actual del Reproductor con sus controles", music, onChange = vm::setShowMusic)
            Toggle("Abrir el teclado", "Al abrir la lista de apps, para buscar de inmediato", kb, onChange = vm::setAutoKeyboard)

            SectionTitle("Pantalla de inicio")
            Text(
                "Elegir pantalla de inicio",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { ctx.safeStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
                    .padding(vertical = 12.dp),
            )
            Text(
                "Los atajos de las apps (por ejemplo, pestaña de incógnito en Chrome o ir a casa en Maps) aparecen al mantener presionada la app cuando Inicio es tu pantalla de inicio.",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            )

            if (hiddenApps.isNotEmpty()) {
                SectionTitle("Apps ocultas")
                hiddenApps.forEach { app ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            app.label, style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { vm.setHidden(app.key, false) }) { Text("Mostrar") }
                    }
                }
            }

            SectionTitle("Ayuda")
            Text(
                "Repetir el recorrido guiado",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().clickable { vm.restartTutorial(); onDismiss() }.padding(vertical = 12.dp),
            )
            Text(
                "Ver la bienvenida otra vez",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().clickable { vm.restartOnboarding(); onDismiss() }.padding(vertical = 12.dp),
            )
            HorizontalDivider(Modifier.padding(vertical = 16.dp), color = scheme.outline)
            Text(
                "Desliza a la izquierda: todas las apps\nDesliza hacia arriba: buscar\nDesliza hacia abajo: notificaciones\nDesliza a la derecha: tiempo de pantalla\nToca la hora: alarmas · toca la fecha: calendario\nMantén presionada una app: fijar, carpeta, bloquear, atajos\nMantén presionado el fondo: estos ajustes",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
    if (usage) UsageSheet(vm) { usage = false }
}
