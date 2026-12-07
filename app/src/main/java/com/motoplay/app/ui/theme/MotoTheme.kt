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
import androidx.compose.ui.graphics.toArgb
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
    /** 0 Rajdhani, 1 klasik (serif), 2 mono, 3 Barlow */
    val digitStyle: Int = 0,
    val carbon: Boolean = false,
    val glow: Boolean = false,
    val defaultGauge: GaugeStyle = GaugeStyle.ANALOG,
    val radius: Int = 26,
    val custom: Boolean = false,
) {
    val digitFont: FontFamily get() = when (digitStyle) {
        1 -> FontFamily.Serif
        2 -> FontFamily.Monospace
        3 -> MotoFonts.ui
        else -> MotoFonts.digits
    }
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
        track = Color(0xFF433223), danger = Color(0xFFE8553B), good = Color(0xFF9CCB5A), digitStyle = 1,
    )
    private fun mk(id: String, name: String, bg: Long, s1: Long, s2: Long, acc: Long, acc2: Long, text: Long, muted: Long, track: Long,
                   light: Boolean = false, glow: Boolean = false, carbon: Boolean = false, digits: Int = 0, gauge: GaugeStyle = GaugeStyle.ANALOG,
                   danger: Long = 0xFFFF3B30, good: Long = 0xFF30D158, warn: Long = 0xFFFFB020) = MotoPalette(
        id, name, Color(bg), Color(s1), Color(s2), Color(acc), Color(acc2), Color(text), Color(muted), Color(track),
        Color(danger), Color(good), Color(warn), isLight = light, digitStyle = digits, carbon = carbon, glow = glow, defaultGauge = gauge,
    )

    val extra = listOf(
        mk("ocean", "Okyanus", 0xFF021014, 0xFF0A1C22, 0xFF10272F, 0xFF00C2D1, 0xFF7FF3FF, 0xFFE6FBFF, 0xFF7FA3AB, 0xFF173640, glow = true),
        mk("forest", "Orman", 0xFF050B06, 0xFF0F1A11, 0xFF162518, 0xFF3DDC84, 0xFFB7F5C9, 0xFFF0FFF3, 0xFF88A08D, 0xFF1E3022),
        mk("sunset", "Gün Batımı", 0xFF120708, 0xFF1F0E12, 0xFF2A141A, 0xFFFF7A3D, 0xFFFF3D8B, 0xFFFFF1EA, 0xFFB39A93, 0xFF3A1E24, glow = true),
        mk("gold", "Altın", 0xFF0A0906, 0xFF15130E, 0xFF201C14, 0xFFE8B84A, 0xFFFFF1C9, 0xFFF8F1E2, 0xFFA69C86, 0xFF2E2A20, digits = 1),
        mk("purple", "Mor Gece", 0xFF07040D, 0xFF120B1E, 0xFF1B1230, 0xFFA45CFF, 0xFFE0C7FF, 0xFFF3EDFF, 0xFF9286AD, 0xFF2A1F45, glow = true),
        mk("orange", "Turuncu Yarış", 0xFF0A0603, 0xFF17100A, 0xFF22170E, 0xFFFF6A00, 0xFFFFFFFF, 0xFFFFF4EA, 0xFFA89584, 0xFF33241A, glow = true),
        mk("cobalt", "Kobalt", 0xFF020617, 0xFF0B1430, 0xFF101C42, 0xFF2F6BFF, 0xFFFFC400, 0xFFEEF2FF, 0xFF8792B5, 0xFF1A2550, gauge = GaugeStyle.DIGITAL),
        mk("emerald", "Zümrüt", 0xFF03100C, 0xFF08201A, 0xFF0D2B23, 0xFF00D68F, 0xFFFFD54F, 0xFFE8FFF6, 0xFF7FA898, 0xFF12382E),
        mk("lava", "Lav", 0xFF0B0503, 0xFF1A0C07, 0xFF25110A, 0xFFFF4500, 0xFFFFC107, 0xFFFFF0E6, 0xFFAE8F80, 0xFF3A1A10, glow = true, carbon = true),
        mk("pink", "Pembe Neon", 0xFF0B0208, 0xFF1A0714, 0xFF260B1E, 0xFFFF2E9A, 0xFF00E5FF, 0xFFFFEAF6, 0xFFA884A0, 0xFF3A1230, glow = true, digits = 2, gauge = GaugeStyle.BAR),
        mk("yellow", "Pist Sarısı", 0xFF0B0A02, 0xFF18170A, 0xFF22200F, 0xFFFFE600, 0xFFFFFFFF, 0xFFFFFDE7, 0xFFA9A47E, 0xFF34321A, digits = 2),
        mk("military", "Askeri", 0xFF0B0C08, 0xFF171A12, 0xFF20241A, 0xFF9DB04A, 0xFFE2D9A8, 0xFFEDEFE2, 0xFF9A9F86, 0xFF2D3223, carbon = true),
        mk("mono", "Monokrom", 0xFF000000, 0xFF0E0E0E, 0xFF171717, 0xFFFFFFFF, 0xFFBDBDBD, 0xFFFFFFFF, 0xFF8A8A8A, 0xFF262626, gauge = GaugeStyle.DIGITAL),
        mk("nightred", "Gece Görüşü", 0xFF000000, 0xFF0D0303, 0xFF140505, 0xFFD01818, 0xFF8A1010, 0xFFE04040, 0xFF8A2A2A, 0xFF2A0A0A,
            danger = 0xFFFF3030, good = 0xFFB03030, warn = 0xFFC04020, gauge = GaugeStyle.DIGITAL),
        mk("ice", "Buz", 0xFFEAF4FA, 0xFFFFFFFF, 0xFFF3F8FB, 0xFF0077C8, 0xFF00B3D6, 0xFF0B1B26, 0xFF5B7080, 0xFFD3E3EE, light = true,
            danger = 0xFFD70015, good = 0xFF1F8A3A),
        mk("desert", "Kum", 0xFFF3EDE2, 0xFFFFFBF4, 0xFFF8F1E6, 0xFFC2581B, 0xFF6B4A2E, 0xFF2A1E14, 0xFF7E6B58, 0xFFE5D8C5, light = true, digits = 1,
            danger = 0xFFC62828, good = 0xFF2E7D32),
    )

    val all = listOf(sport, dark, light, neon, carbon, retro) + extra
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: sport

    fun fromCustom(t: com.motoplay.app.data.CustomTheme) = MotoPalette(
        t.id, t.name, Color(t.bg), Color(t.surface), Color(t.surface2), Color(t.accent), Color(t.accent2), Color(t.text), Color(t.muted),
        Color(t.track), Color(t.danger), Color(t.good), Color(t.warn), isLight = t.isLight, digitStyle = t.digitFont, carbon = t.carbon,
        glow = t.glow, radius = t.radius, custom = true,
        defaultGauge = runCatching { GaugeStyle.valueOf(t.gauge) }.getOrDefault(GaugeStyle.ANALOG),
    )

    fun find(id: String, customs: List<com.motoplay.app.data.CustomTheme>): MotoPalette =
        customs.firstOrNull { it.id == id }?.let { fromCustom(it) } ?: byId(id)

    /** Hazır temayı düzenlenebilir özel temaya çevirir. */
    fun toCustom(p: MotoPalette, name: String) = com.motoplay.app.data.CustomTheme(
        name = name, isLight = p.isLight, bg = p.bg.toArgbLong(), surface = p.surface.toArgbLong(), surface2 = p.surface2.toArgbLong(),
        accent = p.accent.toArgbLong(), accent2 = p.accent2.toArgbLong(), text = p.text.toArgbLong(), muted = p.muted.toArgbLong(),
        track = p.track.toArgbLong(), danger = p.danger.toArgbLong(), good = p.good.toArgbLong(), warn = p.warn.toArgbLong(),
        glow = p.glow, carbon = p.carbon, digitFont = p.digitStyle, radius = p.radius, gauge = p.defaultGauge.name,
    )

    val accents = listOf(
        0xFFFF2B2B, 0xFFFF6A00, 0xFFFFB300, 0xFFFFE600, 0xFF30D158, 0xFF00C7BE,
        0xFF00E5FF, 0xFF3B8BFF, 0xFF7A5CFF, 0xFFFF2BD6, 0xFFFFFFFF, 0xFFB0BEC5,
    )
}

val LocalPalette = staticCompositionLocalOf { Palettes.sport }
val LocalGauge = staticCompositionLocalOf { GaugeStyle.ANALOG }

fun resolvePalette(s: AppSettings, night: Boolean): MotoPalette {
    val dayActive = s.autoDayNight && !night
    val base = if (dayActive) Palettes.find(s.dayThemeId, s.customThemes) else Palettes.find(s.themeId, s.customThemes)
    return if (s.accentArgb != 0L && !dayActive && !base.custom) base.copy(accent = Color(s.accentArgb.toInt())) else base
}

fun Color.toArgbLong(): Long = (this.toArgb().toLong() and 0xFFFFFFFFL)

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
