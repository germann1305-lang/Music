package com.local.reproductor

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

object Noche {
    val Bg = Color(0xFF0A0A0F)
    val S1 = Color(0xFF14141C)
    val S2 = Color(0xFF1C1C27)
    val Line = Color(0xFF262633)
    val Text = Color(0xFFF4F3F8)
    val Muted = Color(0xFF9A98AE)
    val Dim = Color(0xFF3A3A4A)
    val OnAccent = Color(0xFF1A0B10)
}

@OptIn(ExperimentalTextApi::class)
val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.space_grotesk, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.space_grotesk, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

private val base = Typography()
private val AppTypography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium),
    displayMedium = base.displayMedium.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium),
    headlineLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-1).sp),
    headlineMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 16.sp),
    titleSmall = base.titleSmall,
    bodyLarge = base.bodyLarge,
    bodyMedium = base.bodyMedium,
    bodySmall = base.bodySmall,
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium,
    labelSmall = base.labelSmall,
)

/** Degradado del acento (portada actual) para botones y la onda. */
@Composable
fun accentBrush(): Brush = Brush.horizontalGradient(
    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
)

@Composable
fun ReproductorTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val accent by NowState.accent.collectAsState()
    val a1 by animateColorAsState(Color(accent.primary), tween(600), label = "acento1")
    val a2 by animateColorAsState(Color(accent.secondary), tween(600), label = "acento2")

    val colors = if (dark) darkColorScheme(
        primary = a1, onPrimary = Noche.OnAccent,
        secondary = a2, onSecondary = Noche.OnAccent,
        tertiary = a2,
        primaryContainer = lerp(Noche.S2, a1, 0.25f), onPrimaryContainer = Noche.Text,
        background = Noche.Bg, onBackground = Noche.Text,
        surface = Noche.Bg, onSurface = Noche.Text,
        surfaceVariant = Noche.S2, onSurfaceVariant = Noche.Muted,
        surfaceContainerLowest = Noche.Bg, surfaceContainerLow = Noche.S1,
        surfaceContainer = Noche.S1, surfaceContainerHigh = Noche.S2, surfaceContainerHighest = Noche.S2,
        surfaceTint = Color.Transparent,
        outline = Noche.Line, outlineVariant = Noche.Line,
    ) else lightColorScheme(
        primary = lerp(a1, Color.Black, 0.3f), onPrimary = Color.White,
        secondary = lerp(a2, Color.Black, 0.3f), onSecondary = Color.White,
        primaryContainer = lerp(Color.White, a1, 0.2f),
        background = Color(0xFFFBFAFD), surface = Color(0xFFFBFAFD),
        surfaceVariant = Color(0xFFEDEBF2), onSurfaceVariant = Color(0xFF5D5B6E),
        surfaceContainer = Color(0xFFF3F1F7), surfaceContainerHigh = Color(0xFFEDEBF2),
        surfaceTint = Color.Transparent,
        outline = Color(0xFFDAD7E2), outlineVariant = Color(0xFFDAD7E2),
    )

    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = colors, typography = AppTypography, content = content)
}
