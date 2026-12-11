package com.local.inicio

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(vm: LauncherViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val black by vm.fullBlack.collectAsState()
    val music by vm.showMusic.collectAsState()
    val kb by vm.autoKeyboard.collectAsState()
    val secs by vm.showSeconds.collectAsState()
    val hidden by vm.hidden.collectAsState()
    val apps by vm.apps.collectAsState()
    val hiddenApps = apps.filter { it.key in hidden }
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
            Spacer(Modifier.height(12.dp))
            Toggle("Full Black", "Solo blanco, negro y grises, como en el Reproductor", black, vm::setFullBlack)
            Toggle("Tarjeta de música", "Canción actual del Reproductor con sus controles", music, vm::setShowMusic)
            Toggle("Abrir el teclado", "Al abrir la lista de apps, para buscar de inmediato", kb, vm::setAutoKeyboard)
            Toggle("Mostrar segundos", "En el reloj", secs, vm::setShowSeconds)

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = scheme.outline)
            Text(
                "Elegir pantalla de inicio",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { ctx.safeStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
                    .padding(vertical = 12.dp),
            )

            if (hiddenApps.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = scheme.outline)
                Text("Apps ocultas", style = MaterialTheme.typography.titleMedium)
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

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = scheme.outline)
            Text(
                "Desliza hacia arriba: todas las apps\nDesliza hacia abajo: notificaciones\nToca la hora: alarmas · toca la fecha: calendario\nMantén presionado el fondo: estos ajustes",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Toggle(title: String, subtitle: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!value) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Switch(
            checked = value,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = scheme.primary, checkedThumbColor = scheme.onPrimary),
        )
    }
}
