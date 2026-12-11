package com.local.inicio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

const val PAUSE_SECONDS = 15

/** Pausa consciente: 15 segundos respirando antes de poder abrir la app. */
@Composable
fun PauseScreen(app: AppEntry, onOpen: () -> Unit, onCancel: () -> Unit) {
    BackHandler { onCancel() }
    var left by remember(app.key) { mutableIntStateOf(PAUSE_SECONDS) }
    LaunchedEffect(app.key) {
        while (left > 0) { delay(1000); left-- }
    }
    val breath = rememberInfiniteTransition(label = "respira")
    // 4 s inhalar, 4 s exhalar.
    val scale by breath.animateFloat(0.55f, 1f, infiniteRepeatable(tween(4000), RepeatMode.Reverse), label = "escala")
    val scheme = MaterialTheme.colorScheme
    val c1 = scheme.primary
    val c2 = scheme.secondary
    val track = scheme.outline
    val progress = 1f - left / PAUSE_SECONDS.toFloat()

    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .clickable(interactionSource = null, indication = null) {}
            .systemBarsPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(app.label, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(
            if (left > 0) "Respira. ¿La necesitas ahora o es costumbre?" else "Ya puedes decidir.",
            style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(36.dp))
        Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                drawCircle(
                    Brush.radialGradient(listOf(c1.copy(alpha = 0.45f), c2.copy(alpha = 0.08f)), center, r * scale),
                    radius = r * scale * 0.92f,
                )
                val sw = 4.dp.toPx()
                drawArc(track, 0f, 360f, false, Offset(sw, sw), Size(size.width - 2 * sw, size.height - 2 * sw), style = Stroke(sw))
                drawArc(
                    Brush.sweepGradient(listOf(c1, c2, c1)), -90f, 360f * progress, false,
                    Offset(sw, sw), Size(size.width - 2 * sw, size.height - 2 * sw), style = Stroke(sw, cap = StrokeCap.Round),
                )
            }
            Text(if (left > 0) "$left" else "✓", style = MaterialTheme.typography.displayLarge)
        }
        Text(
            if (left > 0) (if (scale > 0.78f) "Suelta el aire" else "Toma aire") else "",
            style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 18.dp).height(24.dp),
        )
        Spacer(Modifier.height(36.dp))
        Text(
            "Mejor no",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = scheme.onPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(accentBrush())
                .clickable(onClick = onCancel)
                .padding(vertical = 16.dp),
        )
        Text(
            if (left > 0) "Abrir en $left s" else "Abrir ${app.label}",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = if (left > 0) scheme.outline else scheme.onSurface,
            modifier = Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(enabled = left == 0, onClick = onOpen)
                .padding(vertical = 16.dp),
        )
    }
}
