package com.visualtasks.deck.ui

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.visualtasks.deck.R

/** Light / dark preference. Persisted through [storageKey] (never `name()`/`ordinal`). */
enum class ThemeMode(val storageKey: String, @param:StringRes val labelRes: Int) {
    SYSTEM("system", R.string.theme_mode_system),
    LIGHT("light", R.string.theme_mode_light),
    DARK("dark", R.string.theme_mode_dark);

    companion object {
        fun fromStorageKey(key: String?): ThemeMode = entries.firstOrNull { it.storageKey == key } ?: SYSTEM
    }
}

/** Colour palette. [DYNAMIC] follows the wallpaper (Material You) on Android 12+. */
enum class ThemePalette(val storageKey: String, @param:StringRes val labelRes: Int, val swatch: Color) {
    DYNAMIC("dynamic", R.string.palette_dynamic, Color(0xFF6E7B8B)),
    TEAL("teal", R.string.palette_teal, Color(0xFF1F6B57)),
    OCEAN("ocean", R.string.palette_ocean, Color(0xFF2A5EA8)),
    SUNSET("sunset", R.string.palette_sunset, Color(0xFFB4532A)),
    LAVENDER("lavender", R.string.palette_lavender, Color(0xFF6B4FA8)),
    ROSE("rose", R.string.palette_rose, Color(0xFFA83F63)),
    GRAPHITE("graphite", R.string.palette_graphite, Color(0xFF4A5058));

    companion object {
        val dynamicSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        /** Palettes offered on this device (no wallpaper colours before Android 12). */
        val available: List<ThemePalette> get() = if (dynamicSupported) entries else entries - DYNAMIC

        fun fromStorageKey(key: String?): ThemePalette {
            // Graphite is the default; wallpaper colours are opt-in (and need Android 12+).
            val stored = entries.firstOrNull { it.storageKey == key } ?: GRAPHITE
            return if (stored == DYNAMIC && !dynamicSupported) GRAPHITE else stored
        }
    }
}

@Immutable
data class AppearanceSettings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val palette: ThemePalette = ThemePalette.fromStorageKey(null),
    /** Pure black backgrounds in dark mode (saves power on OLED screens). */
    val pureBlack: Boolean = false,
)

/** Hand-tuned tonal values for one palette (Material 3 tone 40/90/10 light, 80/30/90 dark). */
private class PaletteTones(
    val primaryLight: Long, val primaryContainerLight: Long, val onPrimaryContainerLight: Long,
    val secondaryLight: Long, val secondaryContainerLight: Long, val onSecondaryContainerLight: Long,
    val tertiaryLight: Long, val tertiaryContainerLight: Long,
    val backgroundLight: Long, val surfaceVariantLight: Long, val onSurfaceVariantLight: Long,
    val primaryDark: Long, val onPrimaryDark: Long, val primaryContainerDark: Long,
    val secondaryDark: Long, val onSecondaryDark: Long, val secondaryContainerDark: Long,
    val tertiaryDark: Long, val tertiaryContainerDark: Long,
    val backgroundDark: Long, val surfaceVariantDark: Long, val onSurfaceVariantDark: Long,
) {
    fun light(): ColorScheme = lightColorScheme(
        primary = Color(primaryLight),
        onPrimary = Color.White,
        primaryContainer = Color(primaryContainerLight),
        onPrimaryContainer = Color(onPrimaryContainerLight),
        secondary = Color(secondaryLight),
        onSecondary = Color.White,
        secondaryContainer = Color(secondaryContainerLight),
        onSecondaryContainer = Color(onSecondaryContainerLight),
        tertiary = Color(tertiaryLight),
        tertiaryContainer = Color(tertiaryContainerLight),
        error = Color(0xFFBA1A1A),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(backgroundLight),
        surface = Color(backgroundLight),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(backgroundLight).blend(Color(surfaceVariantLight), 0.18f),
        surfaceContainer = Color(backgroundLight).blend(Color(surfaceVariantLight), 0.30f),
        surfaceContainerHigh = Color(backgroundLight).blend(Color(surfaceVariantLight), 0.45f),
        surfaceContainerHighest = Color(backgroundLight).blend(Color(surfaceVariantLight), 0.60f),
        surfaceVariant = Color(surfaceVariantLight),
        onSurfaceVariant = Color(onSurfaceVariantLight),
        outline = Color(onSurfaceVariantLight).blend(Color.White, 0.30f),
    )

    fun dark(pureBlack: Boolean): ColorScheme {
        val bg = if (pureBlack) Color.Black else Color(backgroundDark)
        return darkColorScheme(
            primary = Color(primaryDark),
            onPrimary = Color(onPrimaryDark),
            primaryContainer = Color(primaryContainerDark),
            onPrimaryContainer = Color(primaryContainerLight),
            secondary = Color(secondaryDark),
            onSecondary = Color(onSecondaryDark),
            secondaryContainer = Color(secondaryContainerDark),
            onSecondaryContainer = Color(secondaryContainerLight),
            tertiary = Color(tertiaryDark),
            tertiaryContainer = Color(tertiaryContainerDark),
            error = Color(0xFFFFB4AB),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            background = bg,
            surface = bg,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = bg.blend(Color(surfaceVariantDark), 0.25f),
            surfaceContainer = bg.blend(Color(surfaceVariantDark), 0.35f),
            surfaceContainerHigh = bg.blend(Color(surfaceVariantDark), 0.48f),
            surfaceContainerHighest = bg.blend(Color(surfaceVariantDark), 0.62f),
            surfaceVariant = Color(surfaceVariantDark),
            onSurfaceVariant = Color(onSurfaceVariantDark),
            outline = Color(onSurfaceVariantDark).blend(Color.Black, 0.30f),
        )
    }
}

private fun Color.blend(other: Color, fraction: Float) = Color(
    red = red + (other.red - red) * fraction,
    green = green + (other.green - green) * fraction,
    blue = blue + (other.blue - blue) * fraction,
    alpha = 1f,
)

private val Teal = PaletteTones(
    0xFF1F6B57, 0xFFA7F2D8, 0xFF002118, 0xFF4B635A, 0xFFCDE9DC, 0xFF072019, 0xFF406376, 0xFFC4E8FF,
    0xFFF6FBF8, 0xFFDBE5DF, 0xFF3F4944,
    0xFF8BD6BC, 0xFF00382B, 0xFF005140, 0xFFB2CCC0, 0xFF1D352D, 0xFF344C43, 0xFFA8CBE2, 0xFF274B5D,
    0xFF101513, 0xFF3F4944, 0xFFBFC9C3,
)
private val Ocean = PaletteTones(
    0xFF2A5EA8, 0xFFD6E3FF, 0xFF001B3E, 0xFF555F71, 0xFFD9E3F8, 0xFF121C2B, 0xFF6E5676, 0xFFF7D8FF,
    0xFFF9F9FF, 0xFFE0E2EC, 0xFF44474E,
    0xFFA9C7FF, 0xFF003064, 0xFF00468C, 0xFFBDC7DC, 0xFF273141, 0xFF3E4759, 0xFFDABDE2, 0xFF553F5D,
    0xFF111318, 0xFF44474E, 0xFFC4C6D0,
)
private val Sunset = PaletteTones(
    0xFFB4532A, 0xFFFFDBCF, 0xFF380D00, 0xFF77574B, 0xFFFFDBCF, 0xFF2C160C, 0xFF6A5E2F, 0xFFF3E2A7,
    0xFFFFF8F6, 0xFFF5DED6, 0xFF53433E,
    0xFFFFB59B, 0xFF5B1A00, 0xFF8A3510, 0xFFE7BEAE, 0xFF442A1F, 0xFF5D4034, 0xFFD6C68D, 0xFF514719,
    0xFF1A120F, 0xFF53433E, 0xFFD8C2BA,
)
private val Lavender = PaletteTones(
    0xFF6B4FA8, 0xFFEBDDFF, 0xFF250059, 0xFF635B70, 0xFFE9DEF8, 0xFF1F182B, 0xFF7E5260, 0xFFFFD9E3,
    0xFFFEF7FF, 0xFFE7E0EB, 0xFF49454E,
    0xFFD3BBFF, 0xFF3B1F77, 0xFF53378E, 0xFFCDC2DB, 0xFF342D40, 0xFF4B4358, 0xFFF0B8C8, 0xFF633B48,
    0xFF141218, 0xFF49454E, 0xFFCAC4CF,
)
private val Rose = PaletteTones(
    0xFFA83F63, 0xFFFFD9E1, 0xFF3F001C, 0xFF74565E, 0xFFFFD9E1, 0xFF2B151B, 0xFF7C5635, 0xFFFFDCC1,
    0xFFFFF8F8, 0xFFF3DDE1, 0xFF524346,
    0xFFFFB1C5, 0xFF650033, 0xFF87264B, 0xFFE2BDC5, 0xFF422930, 0xFF5B3F46, 0xFFEFBD94, 0xFF613F20,
    0xFF191113, 0xFF524346, 0xFFD6C2C5,
)
private val Graphite = PaletteTones(
    0xFF4A5058, 0xFFDDE3EC, 0xFF151C24, 0xFF5B5E64, 0xFFE0E2E8, 0xFF181C21, 0xFF5D5B70, 0xFFE3DFF8,
    0xFFF9F9FB, 0xFFE0E2E6, 0xFF44474B,
    0xFFC1C7D0, 0xFF2B3138, 0xFF41474F, 0xFFC4C6CC, 0xFF2D3136, 0xFF43474C, 0xFFC7C3DC, 0xFF464459,
    0xFF121315, 0xFF44474B, 0xFFC4C6CB,
)

private fun ThemePalette.tones(): PaletteTones = when (this) {
    ThemePalette.DYNAMIC, ThemePalette.TEAL -> Teal
    ThemePalette.OCEAN -> Ocean
    ThemePalette.SUNSET -> Sunset
    ThemePalette.LAVENDER -> Lavender
    ThemePalette.ROSE -> Rose
    ThemePalette.GRAPHITE -> Graphite
}

/** Material 3 theme driven by the user's [AppearanceSettings]. */
@Composable
fun TaskDeckTheme(
    settings: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit,
) {
    val dark = when (settings.mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (settings.palette == ThemePalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        if (dark) {
            dynamicDarkColorScheme(context).let {
                if (settings.pureBlack) it.copy(background = Color.Black, surface = Color.Black) else it
            }
        } else {
            dynamicLightColorScheme(context)
        }
    } else {
        val tones = settings.palette.tones()
        if (dark) tones.dark(settings.pureBlack) else tones.light()
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
