package com.local.reproductor

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Reproductor a pantalla completa que aparece sobre la pantalla de bloqueo. */
class LockScreenActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels()

    // Si el usuario desbloquea con huella/cara, cerramos esta pantalla.
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        ContextCompat.registerReceiver(
            this, unlocked, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        setContent {
            val mode by vm.theme.collectAsStateWithLifecycle()
            val gray by vm.grayCovers.collectAsStateWithLifecycle()
            ReproductorTheme(mode, gray) { LockPlayer(vm, onUnlock = ::unlock) }
        }
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = finish()
            })
        } else finish()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlocked) }
        super.onDestroy()
    }
}

@Composable
private fun LockPlayer(vm: PlayerViewModel, onUnlock: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val wave by vm.waveform.collectAsStateWithLifecycle()
    val levels by vm.spectrum.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) { now = Date(); delay(5_000) }
    }
    var dragged by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.fillMaxSize().background(cs.background)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (dragged < -160f) onUnlock(); dragged = 0f },
                    onDragCancel = { dragged = 0f },
                ) { _, dy -> dragged += dy }
            }
    ) {
        BlurredBackdrop(st.artUri, Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(16.dp))
            Icon(Icons.Filled.Lock, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
            Text(
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(now),
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp, letterSpacing = (-3).sp),
                color = Color.White,
            )
            Text(
                SimpleDateFormat("EEEE, d 'de' MMMM", Locale("es")).format(now),
                color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp,
            )
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier.weight(1f, fill = false).aspectRatio(1f)
                    .shadow(36.dp, RoundedCornerShape(24.dp), ambientColor = cs.primary, spotColor = cs.primary)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                Artwork(st.artUri, 1000.dp, radius = 24.dp, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(22.dp))
            Text(st.title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center)
            Text(st.artist, color = cs.onSurfaceVariant, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(18.dp))
            val progress = if (st.durationMs > 0) st.positionMs.toFloat() / st.durationMs else 0f
            WaveformBar(
                wave?.bars, progress, Modifier.fillMaxWidth().height(48.dp),
                live = if (st.isPlaying) levels else null,
                onSeek = vm::seekToFraction,
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(formatTime(st.positionMs), fontSize = 12.sp, color = cs.onSurface)
                Spacer(Modifier.weight(1f))
                Text(formatTime(st.durationMs), fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            PlayerControls(st, vm, playSize = 72.dp)
            Spacer(Modifier.height(20.dp))
            Box(Modifier.size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.5f)))
            Text("Desliza hacia arriba para desbloquear", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
        }
    }
}
