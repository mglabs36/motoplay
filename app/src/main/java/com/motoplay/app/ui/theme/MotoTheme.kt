package com.motoplay.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.motoplay.app.data.AppSettings
import com.motoplay.app.data.GaugeStyle

data class MotoPalette(
    val id: String,
    val name: String,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val accent: Color,
    val accent2: Color,
    val text: Color,
    val muted: Color,
    val track: Color,
    val danger: Color,
    val good: Color,
    val isLight: Boolean = false,
    val digitFont: FontFamily = FontFamily.SansSerif,
    val carbon: Boolean = false,
    val glow: Boolean = false,
    val defaultGauge: GaugeStyle = GaugeStyle.ANALOG,
)

object Palettes {
    val sport = MotoPalette(
        "sport", "Sport (MotoPlay)", bg = Color(0xFF050505), surface = Color(0xFF141414), surface2 = Color(0xFF1F1F1F),
        accent = Color(0xFFFF1A1A), accent2 = Color(0xFFFFFFFF), text = Color(0xFFF5F5F5), muted = Color(0xFF9A9A9A),
        track = Color(0xFF2A2A2A), danger = Color(0xFFFF3B30), good = Color(0xFF34C759), glow = true,
    )
    val dark = MotoPalette(
        "dark", "Karanlık", bg = Color(0xFF000000), surface = Color(0xFF121418), surface2 = Color(0xFF1C1F26),
        accent = Color(0xFF3D8BFF), accent2 = Color(0xFF8AB4FF), text = Color(0xFFEDEFF3), muted = Color(0xFF8B93A1),
        track = Color(0xFF262A33), danger = Color(0xFFFF453A), good = Color(0xFF30D158), defaultGauge = GaugeStyle.DIGITAL,
    )
    val light = MotoPalette(
        "light", "Aydınlık", bg = Color(0xFFF2F3F5), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFE6E8EC),
        accent = Color(0xFFD70015), accent2 = Color(0xFF1C1C1E), text = Color(0xFF111111), muted = Color(0xFF5F6670),
        track = Color(0xFFD5D8DD), danger = Color(0xFFD70015), good = Color(0xFF248A3D), isLight = true,
    )
    val neon = MotoPalette(
        "neon", "Neon", bg = Color(0xFF05010D), surface = Color(0xFF110A22), surface2 = Color(0xFF1B1133),
        accent = Color(0xFF00F0FF), accent2 = Color(0xFFFF2BD6), text = Color(0xFFEAF6FF), muted = Color(0xFF8E83B5),
        track = Color(0xFF2A1F4A), danger = Color(0xFFFF2B6A), good = Color(0xFF3DFFB0), glow = true,
        digitFont = FontFamily.Monospace, defaultGauge = GaugeStyle.BAR,
    )
    val carbon = MotoPalette(
        "carbon", "Karbon", bg = Color(0xFF0D0E10), surface = Color(0xFF1A1C1F), surface2 = Color(0xFF26292D),
        accent = Color(0xFFE6E6E6), accent2 = Color(0xFFFFB300), text = Color(0xFFF0F0F0), muted = Color(0xFF8D9399),
        track = Color(0xFF303438), danger = Color(0xFFFF5A4F), good = Color(0xFF5BD67A), carbon = true,
    )
    val retro = MotoPalette(
        "retro", "Retro", bg = Color(0xFF1A120B), surface = Color(0xFF2A1E13), surface2 = Color(0xFF3A2A1B),
        accent = Color(0xFFFFB347), accent2 = Color(0xFFF3E1C0), text = Color(0xFFF7E7CB), muted = Color(0xFFB69D7C),
        track = Color(0xFF4A3826), danger = Color(0xFFE8553B), good = Color(0xFF9CCB5A), digitFont = FontFamily.Serif,
        defaultGauge = GaugeStyle.ANALOG,
    )
    val all = listOf(sport, dark, light, neon, carbon, retro)
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: sport

    val accents = listOf(
        0xFFFF1A1A, 0xFFFF6A00, 0xFFFFC400, 0xFF34C759, 0xFF00C7BE, 0xFF00F0FF,
        0xFF3D8BFF, 0xFF7A5CFF, 0xFFFF2BD6, 0xFFFFFFFF, 0xFF8BC34A, 0xFF00E676,
    )
}

val LocalPalette = staticCompositionLocalOf { Palettes.sport }
val LocalGauge = staticCompositionLocalOf { GaugeStyle.ANALOG }

fun resolvePalette(s: AppSettings, night: Boolean): MotoPalette {
    val base = if (s.autoDayNight && !night) Palettes.byId(s.dayThemeId) else Palettes.byId(s.themeId)
    return if (s.accentArgb != 0L && !(s.autoDayNight && !night)) base.copy(accent = Color(s.accentArgb.toInt())) else base
}

@Composable
fun MotoTheme(palette: MotoPalette, gauge: GaugeStyle, content: @Composable () -> Unit) {
    val scheme = if (palette.isLight) lightColorScheme(
        primary = palette.accent, background = palette.bg, surface = palette.surface, onSurface = palette.text,
        onBackground = palette.text, surfaceVariant = palette.surface2, onSurfaceVariant = palette.muted, error = palette.danger,
        onPrimary = Color.White,
    ) else darkColorScheme(
        primary = palette.accent, background = palette.bg, surface = palette.surface, onSurface = palette.text,
        onBackground = palette.text, surfaceVariant = palette.surface2, onSurfaceVariant = palette.muted, error = palette.danger,
        onPrimary = if (palette.accent.luminanceApprox() > 0.6f) Color.Black else Color.White,
    )
    CompositionLocalProvider(LocalPalette provides palette, LocalGauge provides gauge) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

fun Color.luminanceApprox(): Float = 0.299f * red + 0.587f * green + 0.114f * blue
