package com.local.reproductor

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil.compose.AsyncImage

/** Portada: acepta Uri o File; los GIF se animan. */
@Composable
fun Artwork(model: Any?, size: Dp, radius: Dp = 12.dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        // La nota musical solo se ve mientras no hay portada (así un GIF transparente no queda encima de ella).
        var loaded by remember(model) { mutableStateOf(false) }
        if (!loaded) Icon(
            Icons.Filled.MusicNote, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(size / 2.6f)
        )
        if (model != null) {
            AsyncImage(
                model = model, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                colorFilter = coverFilter(),
                onSuccess = { loaded = true },
                onError = { loaded = false },
            )
        }
    }
}

/** Filtro de grises para portadas en Full Black (si está activado). */
@Composable
fun coverFilter(): ColorFilter? =
    if (LocalGrayCovers.current) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null

/** Fondo difuminado con la portada actual (como un resplandor de color). */
@Composable
fun BlurredBackdrop(model: Any?, modifier: Modifier = Modifier, strength: Float = 0.55f) {
    val bg = MaterialTheme.colorScheme.background
    if (LocalFullBlack.current) return // Full Black: fondo negro puro
    Box(modifier) {
        if (model != null) {
            val m = if (Build.VERSION.SDK_INT >= 31) Modifier.blur(64.dp).alpha(strength) else Modifier.alpha(strength * 0.5f)
            AsyncImage(
                model = model, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.3f; scaleY = 1.3f }.then(m)
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to bg.copy(alpha = 0.35f),
                    0.55f to bg.copy(alpha = 0.78f),
                    1f to bg,
                )
            )
        )
    }
}

/**
 * Barra de onda de la canción. Lo ya reproducido se pinta con el color de la portada;
 * tocar o arrastrar sobre la onda mueve la canción.
 */
@Composable
fun WaveformBar(
    bars: FloatArray?,
    progress: Float,
    modifier: Modifier = Modifier,
    barCount: Int? = null,
    gap: Dp = 3.dp,
    restColor: Color = Color.White.copy(alpha = 0.18f),
    interactive: Boolean = true,
    showHead: Boolean = true,
    live: FloatArray? = null,     // niveles del audio en vivo: la onda "respira" con la música
    onScrub: (Float?) -> Unit = {},
    onSeek: (Float) -> Unit = {},
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    var drag by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val scrub by rememberUpdatedState(onScrub)
    val shown = (drag ?: progress).coerceIn(0f, 1f)
    val pulse = remember { FloatArray(160) }
    var frame by remember { mutableLongStateOf(0L) }
    val animating = live != null || pulse.any { it > 0.01f }
    LaunchedEffect(animating) {
        while (animating) withFrameNanos { frame = it }
    }

    val gestures = if (!interactive) Modifier else Modifier
        .pointerInput(Unit) {
            detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) }
        }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f); scrub(drag) },
                onDragEnd = { drag?.let(seek); drag = null; scrub(null) },
                onDragCancel = { drag = null; scrub(null) },
            ) { change, _ ->
                drag = (change.position.x / size.width).coerceIn(0f, 1f)
                scrub(drag)
            }
        }

    Canvas(modifier.then(gestures).semantics { contentDescription = "Posición en la canción" }) {
        frame // redibuja en cada cuadro mientras suena
        val n = (barCount ?: bars?.size ?: NowState.BARS).coerceAtMost(pulse.size)
        val g = gap.toPx()
        val w = ((size.width - g * (n - 1)) / n).coerceAtLeast(1f)
        val played = n * shown
        for (i in 0 until n) {
            val target = live?.let { it.getOrElse(i * it.size / n) { 0f } } ?: 0f
            pulse[i] = if (target > pulse[i]) pulse[i] + (target - pulse[i]) * 0.5f else pulse[i] * 0.9f
            val v = (bars?.let { it[i * it.size / n] } ?: 0.14f) * (0.72f + 0.5f * pulse[i])
            val h = (v * size.height).coerceIn(w.coerceAtMost(6f), size.height)
            val x = i * (w + g)
            val color = if (i < played) lerp(primary, secondary, i / n.toFloat()) else restColor
            drawRoundRect(
                color = color,
                topLeft = Offset(x, (size.height - h) / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
        if (showHead && shown > 0f) {
            val x = size.width * shown
            drawRoundRect(
                Color.White, topLeft = Offset(x - 1.5f, -4f), size = Size(3f, size.height + 8f),
                cornerRadius = CornerRadius(1.5f, 1.5f)
            )
        }
    }
}

/** Botón redondo con el degradado de la portada. */
@Composable
fun GradientPlayButton(playing: Boolean, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .shadow(if (LocalFullBlack.current) 0.dp else 18.dp, CircleShape, ambientColor = MaterialTheme.colorScheme.primary, spotColor = MaterialTheme.colorScheme.primary)
            .clip(CircleShape)
            .background(accentBrush()),
        contentAlignment = Alignment.Center
    ) {
        IconButton(onClick = onClick, modifier = Modifier.fillMaxSize()) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (playing) "Pausar" else "Reproducir",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(size / 2)
            )
        }
    }
}

/** Fila de controles: aleatorio, anterior, reproducir/pausar, siguiente, repetir. */
@Composable
fun PlayerControls(st: PlayerUiState, vm: PlayerViewModel, playSize: Dp = 76.dp) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = vm::toggleShuffle) {
            Icon(Icons.Filled.Shuffle, "Aleatorio", tint = if (st.shuffle) on else off)
        }
        IconButton(onClick = vm::previous, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(36.dp))
        }
        GradientPlayButton(st.isPlaying, playSize, vm::togglePlay)
        IconButton(onClick = vm::next, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(36.dp))
        }
        IconButton(onClick = vm::cycleRepeat) {
            Icon(
                if (st.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                "Repetir",
                tint = if (st.repeatMode == Player.REPEAT_MODE_OFF) off else on
            )
        }
    }
}

/** Pequeño ecualizador animado para marcar la canción que suena. */
@Composable
fun PlayingIndicator(playing: Boolean, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playing) {
        while (playing) withFrameNanos { t = it }
    }
    Canvas(modifier.size(16.dp, 14.dp)) {
        val w = size.width / 5f
        for (i in 0 until 3) {
            val phase = (t / 1_000_000L) / 140.0 + i * 1.9
            val v = if (playing) (0.35f + 0.65f * ((kotlin.math.sin(phase) + 1) / 2).toFloat()) else 0.35f
            val h = size.height * v
            drawRoundRect(color, Offset(i * 2 * w, size.height - h), Size(w, h), CornerRadius(w / 2, w / 2))
        }
    }
}
