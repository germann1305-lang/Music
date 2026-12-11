package com.local.inicio

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class Feature(val title: String, val body: String)

private val FEATURES = listOf(
    Feature("Solo texto", "Tus apps aparecen como palabras, sin íconos de colores que te jalen a abrirlas."),
    Feature("Bloqueos", "Bloquea una app o una carpeta por un rato, hasta mañana o para siempre que quieras."),
    Feature("Horarios", "Arma tu rutina: bloquea redes en la noche, al estudiar o al trabajar, día por día."),
    Feature("Tiempo con aviso", "Elige cuántos minutos quieres usar una app; una barra te avisa y al final te saca."),
    Feature("Pausa antes de abrir", "15 segundos para respirar antes de abrir una app. Basta para romper el impulso."),
    Feature("Apps ocultas", "Esconde las apps que te distraen para que cueste más encontrarlas."),
    Feature("Notificaciones en espera", "Las de las apps que elijas no suenan; se juntan en Inicio para cuando quieras verlas."),
    Feature("Gris por app", "Pon en blanco y negro solo las apps que más te atrapan."),
    Feature("Videos cortos y sitios", "Cierra Shorts y Reels y bloquea las páginas que elijas."),
    Feature("Tu música a la mano", "La canción del Reproductor con sus colores, en tu pantalla de inicio."),
)

/** Bienvenida: dos páginas de idea, la lista de funciones y los permisos. */
@Composable
fun Onboarding(vm: LauncherViewModel) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val pages = 4
    BackHandler(enabled = page > 0) { page-- }
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .systemBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        AnimatedContent(
            page, modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pagina",
        ) { p ->
            when (p) {
                0 -> IdeaPage(
                    title = "Menos íconos,\nmás intención",
                    body = "Una pantalla limpia, solo con palabras. Sin colores que llamen tu atención, abres lo que de verdad ibas a abrir.",
                ) { TextListArt() }
                1 -> IdeaPage(
                    title = "Sal del bucle",
                    body = "Las redes están hechas para que sigas deslizando. Inicio pone pausas, límites y bloqueos justo donde se pierde el tiempo.",
                ) { FeedArt() }
                2 -> FeaturesPage()
                else -> PermissionsPage(vm)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(pages) { i ->
                Box(
                    Modifier.padding(horizontal = 3.dp).width(if (i == page) 28.dp else 12.dp).height(2.dp)
                        .background(if (i <= page) scheme.onBackground else scheme.outline)
                )
            }
        }
        Text(
            if (page < pages - 1) "Siguiente" else "Empezar",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = scheme.onPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(accentBrush())
                .clickable { if (page < pages - 1) page++ else vm.finishOnboarding() }
                .padding(vertical = 16.dp),
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun IdeaPage(title: String, body: String, art: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(40.dp))
        Box(Modifier.weight(1f).fillMaxWidth(0.7f), contentAlignment = Alignment.Center) { art() }
        Text(title, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 36.sp, lineHeight = 40.sp), textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
    }
}

/** Dibujo: un teléfono con renglones de texto en lugar de íconos. */
@Composable
private fun TextListArt() {
    val line = MaterialTheme.colorScheme.outline
    val fg = MaterialTheme.colorScheme.onBackground
    val a1 = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        drawRoundRect(line, Offset(w * 0.1f, h * 0.02f), Size(w * 0.8f, h * 1.1f), CornerRadius(48f), style = Stroke(6f))
        val widths = listOf(0.35f, 0.5f, 0.42f, 0.6f, 0.3f, 0.48f)
        widths.forEachIndexed { i, f ->
            val y = h * (0.12f + i * 0.13f)
            drawRoundRect(if (i == 3) a1 else fg.copy(alpha = 0.9f - i * 0.12f), Offset(w * 0.2f, y), Size(w * f, h * 0.045f), CornerRadius(8f))
        }
    }
}

/** Dibujo: un feed infinito que se desvanece. */
@Composable
private fun FeedArt() {
    val line = MaterialTheme.colorScheme.outline
    val c1 = MaterialTheme.colorScheme.primary
    val c2 = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.background
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        drawRoundRect(line, Offset(w * 0.1f, h * 0.02f), Size(w * 0.8f, h * 1.1f), CornerRadius(48f), style = Stroke(6f))
        for (i in 0 until 3) {
            val y = h * (0.08f + i * 0.34f)
            drawRoundRect(
                Brush.linearGradient(listOf(c1.copy(alpha = 0.55f), c2.copy(alpha = 0.25f))),
                Offset(w * 0.18f, y), Size(w * 0.64f, h * 0.2f), CornerRadius(20f),
            )
            drawRoundRect(line, Offset(w * 0.18f, y + h * 0.23f), Size(w * 0.4f, h * 0.03f), CornerRadius(6f))
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, bg), startY = h * 0.35f, endY = h))
    }
}

@Composable
private fun FeaturesPage() {
    var open by remember { mutableIntStateOf(-1) }
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(24.dp))
        Text("Lo que puedes hacer", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 14.dp))
        FEATURES.forEachIndexed { i, f ->
            val isOpen = open == i
            Column(
                Modifier
                    .padding(vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainer)
                    .border(1.dp, if (isOpen) scheme.primary else scheme.outline, RoundedCornerShape(16.dp))
                    .clickable { open = if (isOpen) -1 else i }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Icon(if (isOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = scheme.onSurfaceVariant)
                }
                AnimatedVisibility(isOpen) {
                    Text(f.body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun PermissionsPage(vm: LauncherViewModel) {
    val ctx = LocalContext.current
    val tick by vm.resumeTick.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    val isHome = remember(tick, refresh) { isDefaultHome(ctx) }
    val guard = remember(tick, refresh) { vm.guardEnabled() }
    val usage = remember(tick, refresh) { vm.usageAccess() }
    val notif = remember(tick, refresh) { vm.notifAccess() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(24.dp))
        Text("Últimos pasos", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Puedes hacerlos después en Ajustes. Todo se queda en tu teléfono: Inicio no tiene internet ni rastreadores.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        PermStep("Usar Inicio como pantalla de inicio", "Para que aparezca al tocar el botón de inicio.", isHome) {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = ctx.getSystemService(RoleManager::class.java)
                if (rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    runCatching { roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
                        .onFailure { ctx.safeStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
                    return@PermStep
                }
            }
            ctx.safeStart(Intent(Settings.ACTION_HOME_SETTINGS))
        }
        PermStep(
            "Servicio de bloqueo",
            "Para bloquear apps, poner límites, la barra de tiempo y cerrar videos cortos." +
                if (vm.needsRestrictedHint) " Si sale \"Configuración restringida\": Información de Inicio › ⋮ › Permitir configuración restringida." else "",
            guard,
        ) { ctx.safeStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        PermStep("Acceso al uso de apps", "Para tu tiempo de pantalla de los últimos 30 días.", usage) {
            ctx.safeStart(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        PermStep("Acceso a notificaciones", "Para dejar en espera las notificaciones que elijas.", notif) {
            ctx.safeStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }
}

@Composable
private fun PermStep(title: String, body: String, done: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainer)
            .clickable(enabled = !done, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        if (done) Icon(Icons.Rounded.CheckCircle, "Listo", tint = scheme.primary, modifier = Modifier.size(26.dp))
        else Text("Activar", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
    }
}

fun isDefaultHome(ctx: android.content.Context): Boolean = runCatching {
    val r = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
    r?.activityInfo?.packageName == ctx.packageName
}.getOrDefault(false)
