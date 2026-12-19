package cc.sypianski.sfornatore.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import cc.sypianski.sfornatore.data.ThemeMode

/** Wystawiony przez [SfornatoreTheme] — komponenty czytają, żeby wyłączyć gradienty/cienie. */
val LocalIsEink = staticCompositionLocalOf { false }

private val OvenDark = darkColorScheme(
    primary            = Ember,
    onPrimary          = CharredWood,
    primaryContainer   = EmberDeep,
    onPrimaryContainer = Dough,

    secondary            = CrustGold,
    onSecondary          = CharredWood,
    secondaryContainer   = Caramel,
    onSecondaryContainer = Dough,

    tertiary            = Terracotta,
    onTertiary          = Dough,
    tertiaryContainer   = Brick,
    onTertiaryContainer = Dough,

    background     = CharredWood,
    onBackground   = Dough,
    surface        = Soot,
    onSurface      = Dough,
    surfaceVariant = Ash,
    onSurfaceVariant = DoughDim,
    surfaceTint    = Ember,
    // Menu ⋮ i dialogi czytają surfaceContainer*; domyślne tony M3 są fioletowawe.
    surfaceContainerLowest  = CharredWood,
    surfaceContainerLow     = Soot,
    surfaceContainer        = Soot,
    surfaceContainerHigh    = Ash,
    surfaceContainerHighest = Ash,

    outline        = Brick,
    outlineVariant = AshLight,

    error       = ErrorEmber,
    onError     = CharredWood,
)

private val OvenLight = lightColorScheme(
    primary            = Terracotta,
    onPrimary          = ParchmentSurface,
    primaryContainer   = Color(0xFFFFD9C2),
    onPrimaryContainer = EmberDeep,

    secondary            = Caramel,
    onSecondary          = ParchmentSurface,
    secondaryContainer   = Color(0xFFF3DBB6),
    onSecondaryContainer = InkDark,

    tertiary            = CrustGold,
    onTertiary          = InkDark,
    tertiaryContainer   = Color(0xFFF6E4C1),
    onTertiaryContainer = InkDark,

    background     = ParchmentBg,
    onBackground   = InkDark,
    surface        = ParchmentSurface,
    onSurface      = InkDark,
    surfaceVariant = Color(0xFFEEDFC8),
    onSurfaceVariant = Color(0xFF6B4A2E),
    surfaceTint    = Terracotta,
    surfaceContainerLowest  = ParchmentSurface,
    surfaceContainerLow     = ParchmentSurface,
    surfaceContainer        = ParchmentSurface,
    surfaceContainerHigh    = Color(0xFFF6EBD8),
    surfaceContainerHighest = Color(0xFFEEDFC8),

    outline        = Color(0xFFB89A78),
    outlineVariant = Color(0xFFDCC5A5),

    error       = Color(0xFFB03A20),
    onError     = ParchmentSurface,
)

/** E-Ink: czysta biel i czerń, żadnych półtonów w warstwie primary/secondary. */
private val EinkMono = lightColorScheme(
    primary            = Color.Black,
    onPrimary          = Color.White,
    primaryContainer   = Color.White,
    onPrimaryContainer = Color.Black,

    secondary            = Color.Black,
    onSecondary          = Color.White,
    secondaryContainer   = Color.White,
    onSecondaryContainer = Color.Black,

    tertiary            = Color.Black,
    onTertiary          = Color.White,

    background     = Color.White,
    onBackground   = Color.Black,
    surface        = Color.White,
    onSurface      = Color.Black,
    surfaceVariant = Color.White,
    onSurfaceVariant = Color.Black,
    surfaceTint    = Color.Transparent,
    surfaceContainerLowest  = Color.White,
    surfaceContainerLow     = Color.White,
    surfaceContainer        = Color.White,
    surfaceContainerHigh    = Color.White,
    surfaceContainerHighest = Color.White,

    outline        = Color.Black,
    outlineVariant = Color.Black,

    error       = Color.Black,
    onError     = Color.White,
)

@Composable
fun SfornatoreTheme(
    themeMode: ThemeMode = ThemeMode.COLOR,
    fontScale: Float = 1.0f,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val isEink = themeMode == ThemeMode.EINK
    val colors = when {
        isEink -> EinkMono
        darkTheme -> OvenDark
        else -> OvenLight
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            val lightBars = isEink || !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = lightBars
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = lightBars
        }
    }
    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density,
        fontScale = baseDensity.fontScale * fontScale,
    )
    CompositionLocalProvider(
        LocalIsEink provides isEink,
        LocalDensity provides scaledDensity,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = if (isEink) EinkTypography else SfornatoreTypography,
            content = content,
        )
    }
}
