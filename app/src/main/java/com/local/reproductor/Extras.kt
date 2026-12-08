package com.local.reproductor

import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

fun phonesIcon(p: Phones?): ImageVector = when (p?.kind) {
    PhonesKind.BLUETOOTH -> Icons.Filled.Headphones
    PhonesKind.WIRED, PhonesKind.USB -> Icons.Filled.HeadsetMic
    null -> Icons.Filled.HeadsetOff
}

private fun fmtDuration(secs: Long): String {
    val m = secs / 60
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}

/** Anillo de batería que se llena al aparecer. */
@Composable
private fun BatteryRing(level: Int?, size: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val anim = remember { Animatable(0f) }
    LaunchedEffect(level) { anim.animateTo((level ?: 0) / 100f, tween(1200, easing = FastOutSlowInEasing)) }
    val low = (level ?: 100) <= 20
    val brush = if (low) Brush.linearGradient(listOf(Color(0xFFFF5252), Color(0xFFFF8A65))) else accentBrush()
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            drawArc(cs.surfaceContainerHigh, -90f, 360f, false, Offset(inset, inset),
                Size(this.size.width - stroke, this.size.height - stroke), style = Stroke(stroke))
            if (level != null) drawArc(brush, -90f, 360f * anim.value, false, Offset(inset, inset),
                Size(this.size.width - stroke, this.size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        content()
    }
}

/** Ventana de los audífonos conectados: batería, volumen y cuánto los has usado. */
@Composable
fun HeadphonesScreen(onBack: () -> Unit, onEq: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val phones by rememberHeadphones(refresh)
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val am = remember { ctx.getSystemService(AudioManager::class.java) }
    val maxVol = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var vol by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()) }
    val usage = remember(phones?.name, refresh) { phones?.let { Headphones.usage(ctx, it.name) } }
    LaunchedEffect(Unit) { while (true) { delay(1500); vol = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() } }

    // Pequeño "flotar" del ícono, como una caja de audífonos sobre la mesa.
    val float = rememberInfiniteTransition(label = "flotar")
    val dy by float.animateFloat(0f, -8f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dy")

    Surface(Modifier.fillMaxSize(), color = cs.background) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
                Text("Audífonos", style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.height(12.dp))
            val p = phones
            BatteryRing(p?.battery, 220.dp) {
                Box(
                    Modifier.size(150.dp).offset(y = dy.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(cs.primary.copy(alpha = if (LocalFullBlack.current) 0.12f else 0.35f), Color.Transparent))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(phonesIcon(p), null, tint = cs.onBackground, modifier = Modifier.size(92.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(p?.name ?: "No hay audífonos conectados", style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp).rise())
            Text(
                when {
                    p == null -> "Conecta unos audífonos y aparecerán aquí."
                    p.battery != null -> "${p.kind.label} · Batería ${p.battery}%"
                    else -> p.kind.label
                },
                color = cs.onSurfaceVariant, modifier = Modifier.rise(1)
            )
            if (p?.kind == PhonesKind.BLUETOOTH && p.battery == null) {
                Spacer(Modifier.height(10.dp))
                if (!Headphones.canReadBattery(ctx) && Build.VERSION.SDK_INT >= 31) {
                    OutlinedButton(onClick = { perm.launch(android.Manifest.permission.BLUETOOTH_CONNECT) }) {
                        Text("Permitir ver la batería")
                    }
                } else Text(
                    "Estos audífonos no le informan la batería al teléfono.",
                    fontSize = 12.sp, color = cs.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(24.dp))
            Column(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(cs.surfaceContainerHigh).padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.VolumeUp, null, tint = cs.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("Volumen", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${(vol / maxVol * 100).toInt()}%", color = cs.onSurfaceVariant)
                }
                Slider(
                    value = vol, valueRange = 0f..maxVol.toFloat(),
                    onValueChange = { vol = it; am.setStreamVolume(AudioManager.STREAM_MUSIC, it.toInt(), 0) },
                )
            }
            if (p != null) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile("Hoy con ellos", fmtDuration(usage?.todaySecs ?: 0), Icons.Filled.Today, Modifier.weight(1f).rise(2))
                    StatTile("En total", fmtDuration(usage?.totalSecs ?: 0), Icons.Filled.Timer, Modifier.weight(1f).rise(3))
                }
                p.maxSampleRate?.let { hz ->
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatTile("Calidad máxima", "${hz / 1000} kHz", Icons.Filled.GraphicEq, Modifier.weight(1f).rise(4))
                        StatTile("Conexión", p.kind.label, phonesIcon(p), Modifier.weight(1f).rise(5))
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onEq, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.GraphicEq, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Ecualizador")
                }
                OutlinedButton(
                    onClick = { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Bluetooth, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Bluetooth")
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, icon: ImageVector, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh).padding(16.dp)) {
        Icon(icon, null, tint = cs.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, fontSize = 12.sp, color = cs.onSurfaceVariant)
    }
}

/** Tarjeta que sube desde abajo al conectar audífonos (como la de los AirPods en el iPhone). */
@Composable
fun HeadphonesPopup(p: Phones, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    LaunchedEffect(p.name) { delay(7000); onDismiss() }
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) }
    Column(
        Modifier
            .padding(12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(cs.surfaceContainerHigh)
            .border(1.dp, cs.outline, RoundedCornerShape(28.dp))
            .navigationBarsPadding()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Close, "Cerrar", Modifier.size(18.dp)) }
        }
        BatteryRing(p.battery, 120.dp) {
            Icon(phonesIcon(p), null, tint = cs.onSurface, modifier = Modifier.size(56.dp).scale(pop.value))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (p.battery != null) "Conectados · ${p.battery}%" else "Conectados",
            color = cs.onSurfaceVariant, fontSize = 13.sp
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("Ver audífonos") }
    }
}

// ───────────────────────── Modo dormir ─────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepSheet(onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val st by SleepTimer.state.collectAsState()
    var custom by remember { mutableFloatStateOf(40f) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = cs.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bedtime, null, tint = cs.primary)
                Spacer(Modifier.width(10.dp))
                Text("Modo dormir", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(6.dp))
            SleepCountdown(st, big = true)
            Spacer(Modifier.height(14.dp))
            Text("Detener la música en", fontWeight = FontWeight.SemiBold)
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(5, 10, 15, 30, 45, 60, 90).forEach { m ->
                    Pill(if (m < 60) "$m min" else if (m == 60) "1 h" else "1 h 30", false) { SleepTimer.start(m); onDismiss() }
                }
            }
            Pill(if (st.endOfSong) "✓ Al terminar esta canción" else "Al terminar esta canción", st.endOfSong) {
                SleepTimer.endOfSong(); onDismiss()
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Otro tiempo: ${custom.toInt()} min", modifier = Modifier.weight(1f))
                TextButton(onClick = { SleepTimer.start(custom.toInt()); onDismiss() }) { Text("Iniciar") }
            }
            Slider(value = custom, onValueChange = { custom = it }, valueRange = 5f..240f, steps = 46)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Bajar el volumen poco a poco", fontWeight = FontWeight.SemiBold)
                    Text("En los últimos 45 segundos, para que no te despierte el corte.", fontSize = 12.sp, color = cs.onSurfaceVariant)
                }
                Switch(checked = st.fade, onCheckedChange = { SleepTimer.setFade(it) })
            }
            if (st.active) {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (st.endsAt != null) OutlinedButton(onClick = { SleepTimer.extend(10) }, modifier = Modifier.weight(1f)) { Text("+10 min") }
                    Button(onClick = { SleepTimer.cancel(); onDismiss() }, modifier = Modifier.weight(1f)) { Text("Desactivar") }
                }
            }
        }
    }
}

/** "Se detiene en 23 min" con cuenta regresiva. */
@Composable
fun SleepCountdown(st: SleepTimer.State, big: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(st.endsAt) { while (st.endsAt != null) { now = System.currentTimeMillis(); delay(1000) } }
    val text = when {
        st.endOfSong -> "Se detiene al terminar esta canción"
        st.endsAt != null -> {
            val left = ((st.endsAt - now) / 1000).coerceAtLeast(0)
            "Se detiene en " + if (left >= 3600) "%d:%02d:%02d".format(left / 3600, left / 60 % 60, left % 60) else "%d:%02d".format(left / 60, left % 60)
        }
        else -> if (big) "Apagado. Elige cuándo quieres que se detenga la música." else ""
    }
    if (text.isNotEmpty()) Text(text, color = if (st.active) cs.primary else cs.onSurfaceVariant,
        fontSize = if (big) 15.sp else 12.sp, fontWeight = if (st.active) FontWeight.SemiBold else FontWeight.Normal)
}
