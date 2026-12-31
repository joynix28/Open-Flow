package com.botillon.flowscribe.ui.theme

import android.os.Build
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.MotionLevel
import com.botillon.flowscribe.data.Palette
import com.botillon.flowscribe.data.ThemeMode
import kotlin.math.cbrt

/**
 * Couleur d'une clarté perçue donnée, de 0 (noir) à 100 (blanc). Comme dans Material, l'écart de ton
 * fixe le contraste quelle que soit la teinte : 40 sur 100 dépasse toujours 4,5:1.
 */
internal fun tone(hue: Float, chroma: Float, tone: Int): Color {
    var low = 0f
    var high = 1f
    repeat(14) {
        val mid = (low + high) / 2
        if (lightness(Color.hsl(hue, chroma, mid)) < tone) low = mid else high = mid
    }
    return Color.hsl(hue, chroma, (low + high) / 2)
}

private fun lightness(c: Color): Float {
    val y = c.luminance()
    return if (y <= 0.008856f) 903.3f * y else 116f * cbrt(y) - 16f
}

internal fun scheme(p: Palette, dark: Boolean): ColorScheme {
    val h = p.hue
    val c = p.chroma
    fun main(t: Int) = tone(h, c, t)
    fun second(t: Int) = tone((h + 24) % 360, c * 0.42f, t)
    fun third(t: Int) = tone((h + 165) % 360, c * 0.6f, t)
    fun plain(t: Int) = tone(h, 0.10f.coerceAtMost(c), t)
    return if (dark) darkColorScheme(
        primary = main(78), onPrimary = main(16), primaryContainer = main(30), onPrimaryContainer = main(92), inversePrimary = main(42),
        secondary = second(80), onSecondary = second(18), secondaryContainer = second(26), onSecondaryContainer = second(92),
        tertiary = third(80), onTertiary = third(18), tertiaryContainer = third(28), onTertiaryContainer = third(92),
        background = plain(5), onBackground = plain(92), surface = plain(5), onSurface = plain(92), surfaceVariant = plain(20), onSurfaceVariant = plain(76),
        surfaceTint = main(78), inverseSurface = plain(90), inverseOnSurface = plain(15), outline = plain(58), outlineVariant = plain(24),
        surfaceBright = plain(24), surfaceDim = plain(5), surfaceContainerLowest = plain(3), surfaceContainerLow = plain(9), surfaceContainer = plain(12), surfaceContainerHigh = plain(16), surfaceContainerHighest = plain(21),
    ) else lightColorScheme(
        primary = main(42), onPrimary = Color.White, primaryContainer = main(90), onPrimaryContainer = main(16), inversePrimary = main(80),
        secondary = second(40), onSecondary = Color.White, secondaryContainer = second(91), onSecondaryContainer = second(16),
        tertiary = third(38), onTertiary = Color.White, tertiaryContainer = third(90), onTertiaryContainer = third(14),
        background = plain(97), onBackground = plain(10), surface = plain(97), onSurface = plain(10), surfaceVariant = plain(90), onSurfaceVariant = plain(34),
        surfaceTint = main(42), inverseSurface = plain(18), inverseOnSurface = plain(95), outline = plain(50), outlineVariant = plain(84),
        surfaceBright = plain(99), surfaceDim = plain(88), surfaceContainerLowest = Color.White, surfaceContainerLow = plain(99), surfaceContainer = plain(94), surfaceContainerHigh = plain(92), surfaceContainerHighest = plain(89),
    )
}

/** Ressorts de Material 3 Expressive : rebond pour ce qui bouge, aucun pour les couleurs et l'opacité. */
class Motion(private val level: MotionLevel) {
    val still get() = level == MotionLevel.NONE
    private val damping get() = if (level == MotionLevel.EXPRESSIVE) 0.62f else 0.95f
    fun <T> spatial(): FiniteAnimationSpec<T> = if (still) snap() else spring(damping, 380f)
    fun <T> fast(): FiniteAnimationSpec<T> = if (still) snap() else spring(damping, 800f)
    fun <T> effects(): FiniteAnimationSpec<T> = if (still) snap() else spring(1f, 1600f)
}

val LocalMotion = staticCompositionLocalOf { Motion(MotionLevel.EXPRESSIVE) }
val LocalDark = staticCompositionLocalOf { false }

private val FlowTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 27.sp,
        lineHeight = 33.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.4.sp,
    ),
)

private val FlowShapes = Shapes(RoundedCornerShape(10.dp), RoundedCornerShape(16.dp), RoundedCornerShape(22.dp), RoundedCornerShape(28.dp), RoundedCornerShape(36.dp))

@Composable
fun isDark(s: AppSettings): Boolean = when (s.theme) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> isSystemInDarkTheme() }

@Composable
fun OpenFlowTheme(settings: AppSettings, dark: Boolean = isDark(settings), content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dynamic = settings.palette == Palette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colors = remember(settings.palette, dark, dynamic) {
        when { dynamic && dark -> dynamicDarkColorScheme(ctx); dynamic -> dynamicLightColorScheme(ctx); else -> scheme(settings.palette, dark) }
    }
    val motion = remember(settings.motion) { Motion(settings.motion) }
    CompositionLocalProvider(LocalDark provides dark, LocalMotion provides motion) {
        MaterialTheme(colorScheme = colors, typography = FlowTypography, shapes = FlowShapes, content = content)
    }
}
