package com.local.inicio

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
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

/** Misma paleta "Noche" que el Reproductor, para que las dos apps combinen. */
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

/** Colores de acento (los manda el Reproductor según la portada). */
data class Accent(val primary: Int, val secondary: Int) {
    companion object {
        val Default = Accent(0xFFFF5C7A.toInt(), 0xFFFFB547.toInt())
    }
}

@OptIn(ExperimentalTextApi::class)
val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Light, variationSettings = FontVariation.Settings(FontVariation.weight(300))),
    Font(R.font.space_grotesk, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.space_grotesk, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.space_grotesk, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

private val base = Typography()

/** Fuentes a elegir en Ajustes. */
val FontChoices = listOf("Space Grotesk", "Sans", "Serif", "Mono")

private fun familyFor(choice: Int): FontFamily = when (choice) {
    1 -> FontFamily.SansSerif
    2 -> FontFamily.Serif
    3 -> FontFamily.Monospace
    else -> SpaceGrotesk
}

private fun typographyFor(choice: Int): Typography {
    val f = familyFor(choice)
    return Typography(
        displayLarge = TextStyle(fontFamily = f, fontWeight = FontWeight.Light, fontSize = 88.sp, letterSpacing = (-3).sp, lineHeight = 92.sp),
        headlineMedium = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.6).sp),
        headlineSmall = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.4).sp),
        titleLarge = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 21.sp),
        titleMedium = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 16.sp),
        titleSmall = base.titleSmall.copy(fontFamily = f),
        bodyLarge = base.bodyLarge,
        bodyMedium = base.bodyMedium,
        bodySmall = base.bodySmall,
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium,
        labelSmall = base.labelSmall,
    )
}

/** Colores fijos a elegir en Ajustes (0 = el de la portada del Reproductor). */
val AccentChoices = listOf(
    0,
    0xFFFF5C7A.toInt(), 0xFFFFB547.toInt(), 0xFF4ADE80.toInt(),
    0xFF5EEAD4.toInt(), 0xFF60A5FA.toInt(), 0xFFA78BFA.toInt(),
)

/** Mismo cálculo que el Reproductor: el segundo color es el mismo tono un poco corrido. */
fun accentFromColor(c: Int): Accent {
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(c, hsl)
    val h2 = hsl.copyOf()
    h2[0] = (h2[0] + 24f) % 360f
    h2[2] = minOf(0.8f, h2[2] + 0.08f)
    return Accent(c, androidx.core.graphics.ColorUtils.HSLToColor(h2))
}

@Composable
fun accentBrush(): Brush = Brush.horizontalGradient(
    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
)

@Composable
fun InicioTheme(black: Boolean, accent: Accent, font: Int = 0, scale: Float = 1f, content: @Composable () -> Unit) {
    val a1 by animateColorAsState(if (black) Color.White else Color(accent.primary), tween(600), label = "a1")
    val a2 by animateColorAsState(if (black) Color(0xFFB5B5B5) else Color(accent.secondary), tween(600), label = "a2")
    val bg = if (black) Color.Black else Noche.Bg
    val s1 = if (black) Color(0xFF0E0E0E) else Noche.S1
    val s2 = if (black) Color(0xFF181818) else Noche.S2
    val line = if (black) Color(0xFF2A2A2A) else Noche.Line
    val text = if (black) Color.White else Noche.Text
    val muted = if (black) Color(0xFFA3A3A3) else Noche.Muted
    val onA = if (black) Color.Black else Noche.OnAccent

    val colors = darkColorScheme(
        primary = a1, onPrimary = onA,
        secondary = a2, onSecondary = onA,
        tertiary = a2,
        primaryContainer = lerp(s2, a1, 0.25f), onPrimaryContainer = text,
        background = bg, onBackground = text,
        surface = bg, onSurface = text,
        surfaceVariant = s2, onSurfaceVariant = muted,
        surfaceContainerLowest = bg, surfaceContainerLow = s1,
        surfaceContainer = s1, surfaceContainerHigh = s2, surfaceContainerHighest = s2,
        surfaceTint = Color.Transparent,
        outline = line, outlineVariant = line,
    )

    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
    val typography = remember(font) { typographyFor(font) }
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * scale)) {
        MaterialTheme(colorScheme = colors, typography = typography) {
            // Sin esto el texto sin color propio sale negro sobre el fondo negro.
            CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
        }
    }
}
