package com.local.inicio

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val ES = Locale("es", "MX")

fun shortDur(ms: Long): String {
    val m = (ms / 60_000L).toInt()
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

/** Pantalla completa de tiempo de pantalla: tendencias, lo más usado, productividad y consejos. */
@Composable
fun ScreenTimeScreen(vm: LauncherViewModel, onClose: () -> Unit, onSettings: () -> Unit) {
    BackHandler { onClose() }
    val ctx = LocalContext.current
    val tick by vm.resumeTick.collectAsState()
    LaunchedEffect(tick) { vm.loadUsage() }
    val data by vm.usageData.collectAsState()
    val apps by vm.apps.collectAsState()
    val labels = remember(apps) { apps.associate { it.component.packageName to it.label } }
    var blocking by remember { mutableStateOf<String?>(null) }
    val scheme = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().background(scheme.background).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
            Text("Tiempo de pantalla", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp))
        }
        HorizontalDivider(color = scheme.outline)
        val d = data
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (d == null) {
                Text("Cargando…", color = scheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
                return@Column
            }
            if (!d.fromSystem) WarnCard(
                "Para ver tus tendencias de los últimos 30 días, dale a Inicio acceso al uso de apps. Mientras, ves solo lo que contó hoy el servicio de bloqueo.",
                "Dar acceso",
            ) { ctx.safeStart(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }

            Trends(d, vm)
            HorizontalDivider(color = scheme.outline, modifier = Modifier.padding(vertical = 8.dp))
            MostUsed(d, labels) { blocking = it }
            HorizontalDivider(color = scheme.outline, modifier = Modifier.padding(vertical = 8.dp))
            Productivity(d, vm)
            HorizontalDivider(color = scheme.outline, modifier = Modifier.padding(vertical = 8.dp))
            Recommendations(vm, d, labels, onBlock = { blocking = it }, onSettings = onSettings)
            Spacer(Modifier.height(32.dp))
        }
    }
    blocking?.let { pkg -> BlockSheet(vm, labels[pkg] ?: pkg, listOf(pkg)) { blocking = null } }
}

@Composable
private fun Tabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.padding(vertical = 10.dp)) {
        options.forEachIndexed { i, o ->
            Column(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { onSelect(i) }.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(o, style = MaterialTheme.typography.bodyMedium, color = if (i == selected) scheme.onSurface else scheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.width(28.dp).height(2.dp).background(if (i == selected) scheme.primary else Color.Transparent))
            }
        }
    }
}

@Composable
private fun Trends(d: UsageData, vm: LauncherViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    val scheme = MaterialTheme.colorScheme
    val days = 7
    val values = remember(d, tab) {
        (days - 1 downTo 0).map { i ->
            val m = d.days.getOrNull(i) ?: emptyMap()
            when (tab) {
                1 -> m.filterKeys { vm.isProductive(it) }.values.sum()
                2 -> m.filterKeys { !vm.isProductive(it) }.values.sum()
                else -> m.values.sum()
            }
        }
    }
    val today = values.last()
    val yesterday = values.getOrElse(values.size - 2) { 0L }
    Text("Tendencia", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
    Text("Tiempo de pantalla por día", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
    if (d.days.size > 1 && yesterday > 0) {
        val pct = ((today - yesterday) * 100.0 / yesterday).roundToInt()
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Icon(
                if (pct >= 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown, null,
                tint = if (pct >= 0) scheme.primary else scheme.onSurface, modifier = Modifier.size(18.dp),
            )
            Text(
                "  ${if (pct >= 0) "+" else ""}$pct% frente a ayer a esta hora del día",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            )
        }
    }
    Tabs(listOf("Total", "Productivas", "Otras"), tab) { tab = it }
    LineChart(values)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        (days - 1 downTo 0).forEach { i ->
            val label = if (i == 0) "hoy" else LocalDate.now().minusDays(i.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, ES).trimEnd('.')
            Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun LineChart(values: List<Long>) {
    val c1 = MaterialTheme.colorScheme.primary
    val c2 = MaterialTheme.colorScheme.secondary
    val grid = MaterialTheme.colorScheme.outline
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val max = (values.maxOrNull() ?: 0L).coerceAtLeast(3_600_000L)
    Box(Modifier.fillMaxWidth().height(170.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            for (k in 1..3) {
                val y = h - h * k / 3f * 0.9f
                drawLine(grid, Offset(0f, y), Offset(w, y), 1.5f, pathEffect = dash)
            }
            val step = w / values.size
            val pts = values.mapIndexed { i, v -> Offset(step * (i + 0.5f), h - h * 0.9f * v / max) }
            fun smooth(p: List<Offset>): Path = Path().apply {
                moveTo(p.first().x, p.first().y)
                for (i in 1 until p.size) {
                    val a = p[i - 1]; val b = p[i]; val mx = (a.x + b.x) / 2
                    cubicTo(mx, a.y, mx, b.y, b.x, b.y)
                }
            }
            val solid = pts.dropLast(1)
            if (solid.size >= 2) {
                val line = smooth(solid)
                val fill = Path().apply { addPath(line); lineTo(solid.last().x, h); lineTo(solid.first().x, h); close() }
                drawPath(fill, Brush.verticalGradient(listOf(c1.copy(alpha = 0.35f), Color.Transparent)))
                drawPath(line, Brush.horizontalGradient(listOf(c1, c2)), style = Stroke(5f, cap = StrokeCap.Round))
            }
            // Hoy todavía no termina: línea punteada.
            if (pts.size >= 2) drawPath(
                smooth(pts.takeLast(2)), c2,
                style = Stroke(5f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))),
            )
            drawCircle(c2, 7f, pts.last())
        }
        Column(Modifier.fillMaxSize()) {
            (3 downTo 1).forEach { k ->
                Box(Modifier.weight(1f)) {
                    Text(shortDur(max * k / 3), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = label)
                }
            }
        }
    }
}

@Composable
private fun MostUsed(d: UsageData, labels: Map<String, String>, onApp: (String) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val ranges = listOf(1, 7, 30)
    val scheme = MaterialTheme.colorScheme
    val totals = remember(d, tab) { d.range(ranges[tab]).filter { it.value >= 60_000L } }
    val sorted = totals.entries.sortedByDescending { it.value }
    val top = sorted.take(4)
    val others = sorted.drop(4).sumOf { it.value }
    val total = totals.values.sum()
    val colors = listOf(scheme.primary, scheme.secondary, scheme.onSurface.copy(alpha = 0.7f), scheme.onSurface.copy(alpha = 0.4f), scheme.onSurface.copy(alpha = 0.18f))

    Text("Lo más usado", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text("A dónde se fue tu tiempo", style = MaterialTheme.typography.bodyMedium)
            Text(listOf("Total de hoy", "Últimos 7 días", "Últimos 30 días")[tab], style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Text(shortDur(total), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp))
    }
    Tabs(listOf("Hoy", "7 días", "30 días"), tab) { tab = it }
    if (total == 0L) {
        Text("Aún no hay datos para este periodo.", color = scheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val parts = top.map { it.value } + listOfNotNull(others.takeIf { it > 0 })
        Canvas(Modifier.size(140.dp)) {
            val sw = size.minDimension * 0.22f
            var start = -90f
            parts.forEachIndexed { i, v ->
                val sweep = 360f * v / total
                drawArc(
                    colors[i.coerceAtMost(4)], start + 1f, (sweep - 2f).coerceAtLeast(0.5f), false,
                    Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw),
                )
                start += sweep
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            top.forEachIndexed { i, (pkg, ms) ->
                LegendRow(colors[i], labels[pkg] ?: pkg, ms) { onApp(pkg) }
            }
            if (others > 0) LegendRow(colors[4], "Otras", others, null)
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, ms: Long, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(shortDur(ms), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Productivity(d: UsageData, vm: LauncherViewModel) {
    var tab by remember { mutableIntStateOf(1) }
    val ranges = listOf(1, 7, 30)
    val scheme = MaterialTheme.colorScheme
    val (prod, other) = remember(d, tab) {
        val m = d.range(ranges[tab])
        val p = m.filterKeys { vm.isProductive(it) }.values.sum()
        p to (m.values.sum() - p)
    }
    val total = prod + other
    val pct = if (total > 0) (prod * 100 / total).toInt() else 0
    Text("Productivas vs. otras", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
    Tabs(listOf("Hoy", "7 días", "30 días"), tab) { tab = it }
    Box(Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.BottomCenter) {
        val c1 = scheme.primary; val c2 = scheme.secondary; val track = scheme.outline
        Canvas(Modifier.size(220.dp, 120.dp)) {
            val sw = 26.dp.toPx()
            val box = Size(size.width - sw, (size.width - sw))
            val tl = Offset(sw / 2, sw / 2)
            drawArc(track, 180f, 180f, false, tl, box, style = Stroke(sw))
            if (pct > 0) drawArc(Brush.horizontalGradient(listOf(c1, c2)), 180f, 180f * pct / 100f, false, tl, box, style = Stroke(sw))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$pct%", style = MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp))
            Text("en apps productivas", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        StatCell("Productivas", shortDur(prod), scheme.primary, Modifier.weight(1f))
        StatCell("Otras apps", shortDur(other), scheme.outline, Modifier.weight(1f))
    }
    Text(
        "Las productivas son las que Android marca así o las que tú elijas en \"Bloqueo y límites\".",
        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun StatCell(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(color))
            Text("  $label", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

private data class Tip(val title: String, val body: String, val action: () -> Unit)

@Composable
private fun Recommendations(
    vm: LauncherViewModel, d: UsageData, labels: Map<String, String>,
    onBlock: (String) -> Unit, onSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val tick by vm.resumeTick.collectAsState()
    val rules by Detox.rules.collectAsState()
    val shorts by Detox.blockShorts.collectAsState()
    val pauseAll by vm.pauseAll.collectAsState()
    val guard = remember(tick) { vm.guardEnabled() }
    val notif = remember(tick) { vm.notifAccess() }
    val topPkg = d.range(7).filterKeys { it in labels }.maxByOrNull { it.value }?.key
    val topName = topPkg?.let { labels[it] }
    val tips = buildList {
        if (!guard) add(Tip("Activa el servicio de bloqueo", "Sin él no funcionan los bloqueos, los límites ni la barra de tiempo.") {
            ctx.safeStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        if (topPkg != null && (rules[topPkg]?.dailyLimitMin ?: 0) == 0) add(
            Tip("Ponle un límite a $topName", "Es la app que más usaste esta semana. Un límite diario te avisa y la bloquea al llegar.") { onBlock(topPkg) }
        )
        if (rules.values.none { it.schedule != null }) add(
            Tip("Programa horarios de bloqueo", "Bloquea solas las apps que te distraen a ciertas horas, como al despertar o antes de dormir.") {
                topPkg?.let(onBlock) ?: onSettings()
            }
        )
        if (!notif) add(Tip("Activa el filtro de notificaciones", "Deja en espera las notificaciones que te invitan a abrir apps y revísalas cuando quieras.") {
            ctx.safeStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        if (!pauseAll && rules.values.none { it.pause }) add(
            Tip("Activa la pausa de 15 segundos", "Antes de abrir cualquier app tendrás unos segundos para decidir. Toca para activarla.") { vm.setPauseAll(true) }
        )
        if (!shorts) add(Tip("Bloquea los videos cortos", "Shorts y Reels están hechos para no soltarte. Toca para cerrarlos al instante.") { Detox.setBlockShorts(true) })
    }
    Text("Para usar menos el teléfono", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
    if (tips.isEmpty()) {
        Text("Ya tienes todo activado. ¡Bien hecho!", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
        return
    }
    Text("Ajustes que te ayudan a bajar tu tiempo", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tips.forEach { t ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable(onClick = t.action).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.titleMedium)
                    Text(t.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
            }
        }
    }
}
