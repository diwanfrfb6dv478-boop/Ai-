package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class AstraThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

private val AstraDarkColorScheme = darkColorScheme(
    primary = LuminousElectricBlue,
    onPrimary = Color.White,
    primaryContainer = DeepPrimaryContainer,
    onPrimaryContainer = CrispElectricContainer,
    secondary = SkyBlueAccent,
    onSecondary = MidnightNavyBackground,
    secondaryContainer = DeepSecondaryContainer,
    onSecondaryContainer = SoftIceContainer,
    tertiary = Color(0xFF38BDF8),
    onTertiary = MidnightNavyBackground,
    background = MidnightNavyBackground,
    onBackground = CrispOffWhiteText,
    surface = SlateNavySurface,
    onSurface = CrispOffWhiteText,
    surfaceVariant = ElevatedNavySurface,
    onSurfaceVariant = CoolSlateText,
    outline = DarkOutline,
    outlineVariant = DarkOutlineSubtle,
    error = CrimsonErrorDark,
    onError = MidnightNavyBackground
)

private val AstraLightColorScheme = lightColorScheme(
    primary = DeepNavy,
    onPrimary = Color.White,
    primaryContainer = CrispElectricContainer,
    onPrimaryContainer = DeepNavy,
    secondary = ElectricBlue,
    onSecondary = Color.White,
    secondaryContainer = SoftIceContainer,
    onSecondaryContainer = Color(0xFF0F2952),
    tertiary = PrecisionCyan,
    onTertiary = Color.White,
    background = CleanWhiteBackground,
    onBackground = CharcoalText,
    surface = PureWhiteSurface,
    onSurface = CharcoalText,
    surfaceVariant = SoftNavySurfaceVariant,
    onSurfaceVariant = SlateMutedText,
    outline = LightOutline,
    outlineVariant = LightOutlineSubtle,
    error = CrimsonError,
    onError = Color.White
)

val AstraShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ZoodoAstraTheme(
    themeMode: AstraThemeMode = AstraThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AstraThemeMode.SYSTEM -> isSystemInDarkTheme()
        AstraThemeMode.LIGHT -> false
        AstraThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) AstraDarkColorScheme else AstraLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AstraShapes,
        content = content
    )
}
