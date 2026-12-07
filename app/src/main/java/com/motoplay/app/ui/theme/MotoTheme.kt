package com.motoplay.app.ui.theme

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.motoplay.app.data.AppSettings
import com.motoplay.app.data.GaugeStyle

/** Uygulama yazı tipleri: Barlow (arayüz) + Rajdhani (göstergeler). Yoksa sistem yazı tipi. */
object MotoFonts {
    var ui: FontFamily = FontFamily.SansSerif
        private set
    var digits: FontFamily = FontFamily.SansSerif
        private set

    fun load(ctx: Context) {
        val names = runCatching { ctx.assets.list("fonts")?.toSet() }.getOrNull() ?: emptySet()
        fun f(n: String, w: FontWeight) = if (n in names) runCatching { Font("fonts/$n", ctx.assets, w) }.getOrNull() else null
        val u = listOfNotNull(
            f("Barlow-Regular.ttf", FontWeight.Normal), f("Barlow-Medium.ttf", FontWeight.Medium),
            f("Barlow-SemiBold.ttf", FontWeight.SemiBold), f("Barlow-Bold.ttf", FontWeight.Bold),
            f("Barlow-ExtraBold.ttf", FontWeight.ExtraBold), f("Barlow-ExtraBold.ttf", FontWeight.Black),
        )
        if (u.isNotEmpty()) ui = FontFamily(u)
        val d = listOfNotNull(
            f("Rajdhani-Medium.ttf", FontWeight.Medium), f("Rajdhani-SemiBold.ttf", FontWeight.SemiBold),
            f("Rajdhani-Bold.ttf", FontWeight.Bold), f("Rajdhani-Bold.ttf", FontWeight.ExtraBold), f("Rajdhani-Bold.ttf", FontWeight.Black),
            f("Rajdhani-Medium.ttf", FontWeight.Normal),
        )
        if (d.isNotEmpty()) digits = FontFamily(d)
    }
}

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
    val warn: Color = Color(0xFFFFB020),
    val isLight: Boolean = false,
    val retroDigits: Boolean = false,
    val carbon: Boolean = false,
    val glow: Boolean = false,
    val defaultGauge: GaugeStyle = GaugeStyle.ANALOG,
) {
    val digitFont: FontFamily get() = if (retroDigits) FontFamily.Serif else MotoFonts.digits
    val stroke: Color get() = if (isLight) Color(0x14000000) else Color(0x14FFFFFF)
    val onAccent: Color get() = if (accent.luminanceApprox() > 0.6f) Color.Black else Color.White
}

object Palettes {
    val sport = MotoPalette(
        "sport", "Sport", bg = Color(0xFF050607), surface = Color(0xFF101214), surface2 = Color(0xFF181B1F),
        accent = Color(0xFFFF2B2B), accent2 = Color(0xFFFFFFFF), text = Color(0xFFF4F5F7), muted = Color(0xFF8E949C),
        track = Color(0xFF22262B), danger = Color(0xFFFF3B30), good = Color(0xFF30D158), glow = true,
    )
    val dark = MotoPalette(
        "dark", "Gece Mavisi", bg = Color(0xFF020306), surface = Color(0xFF0E1218), surface2 = Color(0xFF161B24),
        accent = Color(0xFF3B8BFF), accent2 = Color(0xFF9CC3FF), text = Color(0xFFEDF1F7), muted = Color(0xFF8590A2),
        track = Color(0xFF1F2632), danger = Color(0xFFFF453A), good = Color(0xFF32D74B), glow = true, defaultGauge = GaugeStyle.DIGITAL,
    )
    val light = MotoPalette(
        "light", "Gündüz", bg = Color(0xFFEDEFF2), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFF7F8FA),
        accent = Color(0xFFE0001B), accent2 = Color(0xFF15171A), text = Color(0xFF0E1012), muted = Color(0xFF5E6670),
        track = Color(0xFFDDE1E6), danger = Color(0xFFD70015), good = Color(0xFF1F8A3A), isLight = true,
    )
    val neon = MotoPalette(
        "neon", "Neon", bg = Color(0xFF04010B), surface = Color(0xFF0E0820), surface2 = Color(0xFF170F2E),
        accent = Color(0xFF00E5FF), accent2 = Color(0xFFFF2BD6), text = Color(0xFFEAF6FF), muted = Color(0xFF8C82B3),
        track = Color(0xFF241A44), danger = Color(0xFFFF2B6A), good = Color(0xFF3DFFB0), glow = true, defaultGauge = GaugeStyle.BAR,
    )
    val carbon = MotoPalette(
        "carbon", "Karbon", bg = Color(0xFF0B0C0E), surface = Color(0xFF16181B), surface2 = Color(0xFF202327),
        accent = Color(0xFFFFB300), accent2 = Color(0xFFE6E6E6), text = Color(0xFFF0F0F0), muted = Color(0xFF8D9399),
        track = Color(0xFF2C3034), danger = Color(0xFFFF5A4F), good = Color(0xFF5BD67A), carbon = true,
    )
    val retro = MotoPalette(
        "retro", "Retro", bg = Color(0xFF15100A), surface = Color(0xFF241A10), surface2 = Color(0xFF302317),
        accent = Color(0xFFFFB347), accent2 = Color(0xFFF3E1C0), text = Color(0xFFF7E7CB), muted = Color(0xFFB39B7A),
        track = Color(0xFF433223), danger = Color(0xFFE8553B), good = Color(0xFF9CCB5A), retroDigits = true,
    )
    val all = listOf(sport, dark, light, neon, carbon, retro)
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: sport

    val accents = listOf(
        0xFFFF2B2B, 0xFFFF6A00, 0xFFFFB300, 0xFFFFE600, 0xFF30D158, 0xFF00C7BE,
        0xFF00E5FF, 0xFF3B8BFF, 0xFF7A5CFF, 0xFFFF2BD6, 0xFFFFFFFF, 0xFFB0BEC5,
    )
}

val LocalPalette = staticCompositionLocalOf { Palettes.sport }
val LocalGauge = staticCompositionLocalOf { GaugeStyle.ANALOG }

fun resolvePalette(s: AppSettings, night: Boolean): MotoPalette {
    val dayActive = s.autoDayNight && !night
    val base = if (dayActive) Palettes.byId(s.dayThemeId) else Palettes.byId(s.themeId)
    return if (s.accentArgb != 0L && !dayActive) base.copy(accent = Color(s.accentArgb.toInt())) else base
}

private fun TextStyle.ui() = copy(fontFamily = MotoFonts.ui)

@Composable
fun MotoTheme(palette: MotoPalette, gauge: GaugeStyle, content: @Composable () -> Unit) {
    val scheme = if (palette.isLight) lightColorScheme(
        primary = palette.accent, background = palette.bg, surface = palette.surface, onSurface = palette.text,
        onBackground = palette.text, surfaceVariant = palette.surface2, onSurfaceVariant = palette.muted, error = palette.danger,
        onPrimary = palette.onAccent, outline = palette.track, surfaceContainerHigh = palette.surface, surfaceContainer = palette.surface,
    ) else darkColorScheme(
        primary = palette.accent, background = palette.bg, surface = palette.surface, onSurface = palette.text,
        onBackground = palette.text, surfaceVariant = palette.surface2, onSurfaceVariant = palette.muted, error = palette.danger,
        onPrimary = palette.onAccent, outline = palette.track, surfaceContainerHigh = palette.surface2, surfaceContainer = palette.surface,
    )
    val b = Typography()
    val typo = Typography(
        displayLarge = b.displayLarge.ui(), displayMedium = b.displayMedium.ui(), displaySmall = b.displaySmall.ui(),
        headlineLarge = b.headlineLarge.ui(), headlineMedium = b.headlineMedium.ui(), headlineSmall = b.headlineSmall.ui(),
        titleLarge = b.titleLarge.ui(), titleMedium = b.titleMedium.ui(), titleSmall = b.titleSmall.ui(),
        bodyLarge = b.bodyLarge.ui(), bodyMedium = b.bodyMedium.ui(), bodySmall = b.bodySmall.ui(),
        labelLarge = b.labelLarge.ui(), labelMedium = b.labelMedium.ui(), labelSmall = b.labelSmall.ui(),
    )
    CompositionLocalProvider(LocalPalette provides palette, LocalGauge provides gauge) {
        MaterialTheme(colorScheme = scheme, typography = typo, content = content)
    }
}

fun Color.luminanceApprox(): Float = 0.299f * red + 0.587f * green + 0.114f * blue
