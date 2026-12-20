package com.bloomcode.ide.forge.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.bloomcode.ide.R
import com.bloomcode.ide.forge.data.AppSettings

/**
 * BotForge's own look: a near-black workshop canvas with an ember accent, flat hairline-bordered panels, small 8-16dp radii,
 * Inter for reading and monospace for labels, paths and tags, and a flat labelled tab bar with spring-driven press feedback.
 */
class Accent(val name: String, val dark: Color, val light: Color)

val Accents = listOf(
    Accent("Ember", Color(0xFFFF7A3D), Color(0xFFD4470F)),
    Accent("Mono", Color(0xFFE0E0E0), Color(0xFF111111)),
    Accent("Cobalt", Color(0xFF8FB4FF), Color(0xFF315FCB)),
    Accent("Moss", Color(0xFF9BD67A), Color(0xFF3F7D26)),
    Accent("Amber", Color(0xFFF2B35C), Color(0xFFA8620A)),
    Accent("Coral", Color(0xFFFF8A78), Color(0xFFC0432F)),
    Accent("Violet", Color(0xFFB79CFF), Color(0xFF6A47D6)),
    Accent("Teal", Color(0xFF5FD3C4), Color(0xFF0E7C70)),
    Accent("Pink", Color(0xFFFF9EC4), Color(0xFFC2255C)),
    Accent("Sky", Color(0xFF7CD4FF), Color(0xFF0B7BB5)),
)

val Inter = FontFamily(
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

val LocalSettings = staticCompositionLocalOf { AppSettings() }
val LocalIsDark = staticCompositionLocalOf { true }

@Immutable
data class ForgeColors(
    val field: Color, val fieldFocused: Color, val tile: Color, val tileHigh: Color, val divider: Color,
    val muted: Color, val placeholder: Color, val chrome: Color, val chromeOutline: Color, val chromeHighlight: Color,
    val scrim: Color, val success: Color, val warning: Color,
)

private val DarkForge = ForgeColors(
    field = Color(0xFF111112), fieldFocused = Color(0xFF161618), tile = Color(0xFF0F0F10), tileHigh = Color(0xFF18181A),
    divider = Color(0xFF262628), muted = Color(0xFF8E8E95), placeholder = Color(0xFF6C6C72),
    chrome = Color(0xF2131313), chromeOutline = Color.White.copy(alpha = 0.06f), chromeHighlight = Color.White.copy(alpha = 0.10f),
    scrim = Color.Black.copy(alpha = 0.55f), success = Color(0xFF7FD68A), warning = Color(0xFFF2B35C),
)
private val SoftDarkForge = DarkForge.copy(
    field = Color(0xFF1A1A1D), fieldFocused = Color(0xFF242428), tile = Color(0xFF18181B), tileHigh = Color(0xFF242428),
    divider = Color(0xFF2C2C30), chrome = Color(0xF21C1C1F),
)
private val LightForge = ForgeColors(
    field = Color(0xFFF1F1F3), fieldFocused = Color(0xFFE8E8EB), tile = Color(0xFFEDEDEF), tileHigh = Color(0xFFE3E3E6),
    divider = Color(0xFFE2E2E5), muted = Color(0xFF66666C), placeholder = Color(0xFF8E8E94),
    chrome = Color(0xF2FAFAFA), chromeOutline = Color.Black.copy(alpha = 0.07f), chromeHighlight = Color.Black.copy(alpha = 0.07f),
    scrim = Color.Black.copy(alpha = 0.40f), success = Color(0xFF2E7D32), warning = Color(0xFFA8620A),
)
val LocalForgeColors = staticCompositionLocalOf { DarkForge }

object Forge {
    val colors: ForgeColors @Composable @ReadOnlyComposable get() = LocalForgeColors.current
}

object ForgeShape {
    val tile = RoundedCornerShape(12.dp)
    val control = RoundedCornerShape(12.dp)
    val card = RoundedCornerShape(20.dp)
    val cardLarge = RoundedCornerShape(28.dp)
    val pill = RoundedCornerShape(50)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}

private val ForgeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp), extraLarge = RoundedCornerShape(16.dp),
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) =
    TextStyle(fontFamily = Inter, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.em)

private val ForgeType = Typography(
    displayLarge = style(54, 60, FontWeight.SemiBold, -0.03), displayMedium = style(44, 50, FontWeight.SemiBold, -0.03), displaySmall = style(34, 40, FontWeight.SemiBold, -0.025),
    headlineLarge = style(30, 36, FontWeight.SemiBold, -0.025), headlineMedium = style(26, 32, FontWeight.SemiBold, -0.02), headlineSmall = style(24, 30, FontWeight.SemiBold, -0.02),
    titleLarge = style(19, 26, FontWeight.SemiBold, -0.01), titleMedium = style(16, 22, FontWeight.SemiBold, -0.005), titleSmall = style(14, 20, FontWeight.Medium),
    bodyLarge = style(16, 24), bodyMedium = style(14, 21), bodySmall = style(12, 17),
    labelLarge = style(14, 20, FontWeight.Medium), labelMedium = style(12, 16, FontWeight.Medium), labelSmall = style(11, 16, FontWeight.Medium),
)

/** Labels, paths, tags and counters use monospace: it is what makes BotForge read like a tool rather than a template. */
val MonoFamily = FontFamily.Monospace

@Composable
private fun animate(target: Color, spec: AnimationSpec<Color>): Color = animateColorAsState(target, spec, label = "theme").value

@Composable
private fun ColorScheme.animated(enabled: Boolean): ColorScheme {
    if (!enabled) return this
    val s = tween<Color>(380)
    return copy(
        primary = animate(primary, s), onPrimary = animate(onPrimary, s),
        primaryContainer = animate(primaryContainer, s), onPrimaryContainer = animate(onPrimaryContainer, s),
        secondaryContainer = animate(secondaryContainer, s), onSecondaryContainer = animate(onSecondaryContainer, s),
        background = animate(background, s), onBackground = animate(onBackground, s),
        surface = animate(surface, s), onSurface = animate(onSurface, s),
        surfaceVariant = animate(surfaceVariant, s), onSurfaceVariant = animate(onSurfaceVariant, s),
        surfaceContainer = animate(surfaceContainer, s), surfaceContainerHigh = animate(surfaceContainerHigh, s),
        surfaceContainerHighest = animate(surfaceContainerHighest, s), surfaceContainerLow = animate(surfaceContainerLow, s),
    )
}

@Composable
fun BotForgeTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) { 1 -> false; 2 -> isSystemInDarkTheme(); else -> true }
    val accent = Accents.getOrElse(settings.accent) { Accents[0] }.let { if (dark) it.dark else it.light }
    val fc = if (!dark) LightForge else if (settings.blackBackground) DarkForge else SoftDarkForge
    val canvas = if (!dark) Color(0xFFFFFFFF) else if (settings.blackBackground) Color(0xFF000000) else Color(0xFF111113)
    val onCanvas = if (dark) Color(0xFFEDEDED) else Color(0xFF111111)
    val base = if (dark) darkColorScheme(
        primary = accent, onPrimary = Color(0xFF0A0A0A), primaryContainer = accent.copy(alpha = 0.18f), onPrimaryContainer = accent,
        secondaryContainer = fc.tileHigh, onSecondaryContainer = onCanvas,
        background = canvas, onBackground = onCanvas, surface = canvas, onSurface = onCanvas,
        surfaceVariant = fc.field, onSurfaceVariant = fc.muted, outline = fc.divider, outlineVariant = fc.divider,
        surfaceContainer = fc.tile, surfaceContainerLow = fc.tile, surfaceContainerHigh = fc.tileHigh, surfaceContainerHighest = fc.tileHigh,
        error = Color(0xFFFF8A78),
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, primaryContainer = accent.copy(alpha = 0.14f), onPrimaryContainer = accent,
        secondaryContainer = fc.tileHigh, onSecondaryContainer = onCanvas,
        background = canvas, onBackground = onCanvas, surface = canvas, onSurface = onCanvas,
        surfaceVariant = fc.field, onSurfaceVariant = fc.muted, outline = fc.divider, outlineVariant = fc.divider,
        surfaceContainer = fc.tile, surfaceContainerLow = fc.tile, surfaceContainerHigh = fc.tileHigh, surfaceContainerHighest = fc.tileHigh,
        error = Color(0xFFC0432F),
    )
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val w = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val c = WindowCompat.getInsetsController(w, view)
        c.isAppearanceLightStatusBars = !dark; c.isAppearanceLightNavigationBars = !dark
    }
    CompositionLocalProvider(LocalSettings provides settings, LocalForgeColors provides fc, LocalIsDark provides dark) {
        MaterialTheme(colorScheme = base.animated(settings.animations), typography = ForgeType, shapes = ForgeShapes) {
            // Without a Surface at the root, Text falls back to black. Provide the content colour and a default text style.
            CompositionLocalProvider(LocalContentColor provides base.onBackground) { ProvideTextStyle(ForgeType.bodyMedium, content) }
        }
    }
}
