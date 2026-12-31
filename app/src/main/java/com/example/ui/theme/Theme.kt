package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val MrDarkColorScheme = darkColorScheme(
    primary = ChampagneGold,
    onPrimary = Color(0xFF1A1200),
    primaryContainer = ChampagneGoldMuted,
    onPrimaryContainer = Color(0xFFFFEAB5),
    secondary = ElectricSky,
    onSecondary = Color(0xFF001E2E),
    secondaryContainer = ElectricSkyDark,
    onSecondaryContainer = Color(0xFFD2F0FF),
    tertiary = EmeraldSuccess,
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = OutlineDark,
    error = CoralDanger,
    onError = Color.White
)

private val MrLightColorScheme = lightColorScheme(
    primary = RoyalGold,
    onPrimary = Color.White,
    primaryContainer = RoyalGoldContainer,
    onPrimaryContainer = Color(0xFF2D1E00),
    secondary = DeepAzure,
    onSecondary = Color.White,
    secondaryContainer = DeepAzureContainer,
    onSecondaryContainer = Color(0xFF00273D),
    tertiary = EmeraldSuccess,
    background = IvoryBg,
    onBackground = TextPrimaryLight,
    surface = IvorySurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = IvorySurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = OutlineLight,
    error = CoralDanger,
    onError = Color.White
)

val MrShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MrKeyboardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> MrDarkColorScheme
        else -> MrLightColorScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = MrShapes,
        content = content
    )
}
