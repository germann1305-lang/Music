package com.local.inicio

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Paso del recorrido guiado. [event] es lo que hay que hacer para pasar al siguiente. */
data class TutorialStep(val text: String, val event: String, val gesture: String? = null, val inDrawer: Boolean = false)

object Tutorial {
    val steps = listOf(
        TutorialStep("El arco alrededor de la hora es tu batería: mientras más lleno, más carga te queda.", "siguiente"),
        TutorialStep("Toca la hora para ir a tus alarmas y cronómetros.", "reloj"),
        TutorialStep("Desliza hacia abajo para ver tus notificaciones.", "abajo", gesture = "abajo"),
        TutorialStep("Desliza hacia arriba para buscar una app escribiendo su nombre.", "arriba", gesture = "arriba"),
        TutorialStep(
            "Antes de escribir, detente un segundo: ¿qué app necesitas de verdad? Así evitas abrir una que no tenías planeada.",
            "siguiente", inDrawer = true,
        ),
        TutorialStep("Desliza hacia la izquierda para ver todas tus apps en una lista.", "izquierda", gesture = "izquierda"),
        TutorialStep(
            "Fija tu primera app en el inicio: mantén presionada una de la lista. Elige solo las que te ayudan, no las que te roban tiempo.",
            "fijar", inDrawer = true,
        ),
        TutorialStep("Desliza hacia la derecha para ver tu tiempo de pantalla.", "derecha", gesture = "derecha"),
        TutorialStep("Mantén presionado el fondo para abrir los ajustes, los bloqueos y los permisos.", "ajustes"),
    )
}

@Composable
fun TutorialCard(step: Int, onNext: () -> Unit, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    val s = Tutorial.steps.getOrNull(step) ?: return
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainer)
            .border(1.dp, scheme.outline, RoundedCornerShape(20.dp))
            .padding(8.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(scheme.surfaceContainerHigh)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(s.text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (s.gesture != null) {
                Spacer(Modifier.height(12.dp))
                GestureHint(s.gesture)
            }
        }
        Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${step + 1}/${Tutorial.steps.size}", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Tutorial.steps.indices.forEach { i ->
                    Box(
                        Modifier.width(if (i == step) 16.dp else 8.dp).height(2.dp)
                            .background(if (i <= step) scheme.primary else scheme.outline)
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Saltar", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSkip).padding(8.dp),
            )
            if (s.event == "siguiente") Text(
                "Siguiente ›", style = MaterialTheme.typography.labelLarge, color = scheme.primary,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onNext).padding(8.dp),
            )
        }
    }
}

@Composable
private fun GestureHint(dir: String) {
    val t = rememberInfiniteTransition(label = "gesto")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Restart), label = "p")
    val d = (p * 36f - 18f).dp
    val (x, y) = when (dir) {
        "abajo" -> 0.dp to d
        "arriba" -> 0.dp to -d
        "izquierda" -> -d to 0.dp
        else -> d to 0.dp
    }
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Rounded.TouchApp, null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 1f - p * 0.6f),
            modifier = Modifier.offset(x, y).size(28.dp),
        )
    }
}
