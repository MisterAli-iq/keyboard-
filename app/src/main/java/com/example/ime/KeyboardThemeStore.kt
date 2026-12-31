package com.example.ime

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.data.preferences.KeyboardThemeId

@Immutable
data class KeyboardThemePalette(
    val id: KeyboardThemeId,
    val backgroundColor: Color,
    val topBarColor: Color,
    val normalKeyColor: Color,
    val specialKeyColor: Color,
    val enterKeyColor: Color,
    val enterContentColor: Color,
    val keyTextColor: Color,
    val hintTextColor: Color,
    val keyBorderColor: Color,
    val accentColor: Color,
    val panelSurfaceColor: Color
)

object KeyboardThemeStore {

    fun paletteFor(id: KeyboardThemeId): KeyboardThemePalette = when (id) {
        KeyboardThemeId.CHARCOAL_CLASSIC -> KeyboardThemePalette(
            id = id,
            backgroundColor = Color(0xFF212226),
            topBarColor = Color(0xFF1D1E22),
            normalKeyColor = Color(0xFF47494E),
            specialKeyColor = Color(0xFF333539),
            enterKeyColor = Color(0xFF333539),
            enterContentColor = Color(0xFFFFFFFF),
            keyTextColor = Color(0xFFFFFFFF),
            hintTextColor = Color(0xFFB4B8C0),
            keyBorderColor = Color(0x14FFFFFF),
            accentColor = Color(0xFF1A73E8),
            panelSurfaceColor = Color(0xFF282A2F)
        )

        KeyboardThemeId.AMOLED_PITCH -> KeyboardThemePalette(
            id = id,
            backgroundColor = Color(0xFF000000),
            topBarColor = Color(0xFF07080A),
            normalKeyColor = Color(0xFF1A1C21),
            specialKeyColor = Color(0xFF101216),
            enterKeyColor = Color(0xFF2A2F3A),
            enterContentColor = Color(0xFFFFFFFF),
            keyTextColor = Color(0xFFF8FAFC),
            hintTextColor = Color(0xFF94A3B8),
            keyBorderColor = Color(0x18FFFFFF),
            accentColor = Color(0xFF38BDF8),
            panelSurfaceColor = Color(0xFF101216)
        )

        KeyboardThemeId.MIDNIGHT_GOLD -> KeyboardThemePalette(
            id = id,
            backgroundColor = Color(0xFF0E1422),
            topBarColor = Color(0xFF0B101C),
            normalKeyColor = Color(0xFF1D273D),
            specialKeyColor = Color(0xFF151D2F),
            enterKeyColor = Color(0xFFE0B44C),
            enterContentColor = Color(0xFF121620),
            keyTextColor = Color(0xFFF8FAFC),
            hintTextColor = Color(0xFFD9C07F),
            keyBorderColor = Color(0x24E0B44C),
            accentColor = Color(0xFFE0B44C),
            panelSurfaceColor = Color(0xFF141C2E)
        )

        KeyboardThemeId.PEARL_LIGHT -> KeyboardThemePalette(
            id = id,
            backgroundColor = Color(0xFFEEF6FC),
            topBarColor = Color(0xFFE3F1FA),
            normalKeyColor = Color(0xFFFFFFFF),
            specialKeyColor = Color(0xFFD6EAF8),
            enterKeyColor = Color(0xFF0EA5E9),
            enterContentColor = Color(0xFFFFFFFF),
            keyTextColor = Color(0xFF0F2537),
            hintTextColor = Color(0xFF567794),
            keyBorderColor = Color(0x280EA5E9),
            accentColor = Color(0xFF0EA5E9),
            panelSurfaceColor = Color(0xFFF6FAFD)
        )

        KeyboardThemeId.SAND_OASIS -> KeyboardThemePalette(
            id = id,
            backgroundColor = Color(0xFFF2EAE0),
            topBarColor = Color(0xFFE9DFD1),
            normalKeyColor = Color(0xFFFFFCF7),
            specialKeyColor = Color(0xFFE2D5C4),
            enterKeyColor = Color(0xFFB47837),
            enterContentColor = Color(0xFFFFFFFF),
            keyTextColor = Color(0xFF2B2118),
            hintTextColor = Color(0xFF8C745D),
            keyBorderColor = Color(0x18000000),
            accentColor = Color(0xFFB47837),
            panelSurfaceColor = Color(0xFFFAF5EE)
        )

        KeyboardThemeId.OCEAN_SLATE -> KeyboardThemePalette(
            id = id,
            backgroundColor = Color(0xFF101929),
            topBarColor = Color(0xFF0C1421),
            normalKeyColor = Color(0xFF22334D),
            specialKeyColor = Color(0xFF172438),
            enterKeyColor = Color(0xFF38BDF8),
            enterContentColor = Color(0xFF071522),
            keyTextColor = Color(0xFFF0F9FF),
            hintTextColor = Color(0xFF93C5FD),
            keyBorderColor = Color(0x2038BDF8),
            accentColor = Color(0xFF38BDF8),
            panelSurfaceColor = Color(0xFF162235)
        )

        KeyboardThemeId.EMERALD_NIGHT -> KeyboardThemePalette(
            id = id,
            backgroundColor = Color(0xFF0E1E19),
            topBarColor = Color(0xFF0B1713),
            normalKeyColor = Color(0xFF1E3A31),
            specialKeyColor = Color(0xFF152A23),
            enterKeyColor = Color(0xFF10B981),
            enterContentColor = Color(0xFF052016),
            keyTextColor = Color(0xFFECFDF5),
            hintTextColor = Color(0xFF6EE7B7),
            keyBorderColor = Color(0x2010B981),
            accentColor = Color(0xFF10B981),
            panelSurfaceColor = Color(0xFF142821)
        )

        KeyboardThemeId.CRIMSON_VELVET -> KeyboardThemePalette(
            id = id,
            backgroundColor = Color(0xFF23141A),
            topBarColor = Color(0xFF1C0F14),
            normalKeyColor = Color(0xFF452732),
            specialKeyColor = Color(0xFF311B23),
            enterKeyColor = Color(0xFFE11D48),
            enterContentColor = Color(0xFFFFFFFF),
            keyTextColor = Color(0xFFFFF1F2),
            hintTextColor = Color(0xFFFDA4AF),
            keyBorderColor = Color(0x22FB7185),
            accentColor = Color(0xFFFB7185),
            panelSurfaceColor = Color(0xFF2B181F)
        )
    }

    /**
     * Derives a cohesive, high-contrast keyboard palette from the active Material 3 ColorScheme
     * (Android 12+ Material You dynamic wallpaper colors or theme color scheme).
     */
    fun paletteFromDynamicScheme(
        colorScheme: ColorScheme,
        fallbackId: KeyboardThemeId = KeyboardThemeId.PEARL_LIGHT
    ): KeyboardThemePalette {
        return KeyboardThemePalette(
            id = fallbackId,
            backgroundColor = colorScheme.surfaceContainerLow,
            topBarColor = colorScheme.surfaceContainer,
            normalKeyColor = colorScheme.surfaceContainerHighest,
            specialKeyColor = colorScheme.secondaryContainer,
            enterKeyColor = colorScheme.primary,
            enterContentColor = colorScheme.onPrimary,
            keyTextColor = colorScheme.onSurface,
            hintTextColor = colorScheme.onSurfaceVariant,
            keyBorderColor = colorScheme.outlineVariant.copy(alpha = 0.45f),
            accentColor = colorScheme.primary,
            panelSurfaceColor = colorScheme.surfaceContainerHigh
        )
    }
}
