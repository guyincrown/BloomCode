package com.bloomcode.ide.ui.theme

import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import com.bloomcode.ide.data.AppSettings
import com.bloomcode.ide.data.AppUiStyle
import com.bloomcode.ide.editor.Tok

/**
 * BloomCode follows Folio's design language (itself taken from Mochy-Music): pure black canvas, neutral grey surfaces,
 * Inter SemiBold at -0.05em on every role, 20-28dp rounded cards, a floating stadium navigation bar and spring-driven
 * press feedback. Folio's tokens are kept; the screens built on them are IDE-specific.
 */
class Accent(val name: String, val dark: Color, val light: Color)

val Accents = listOf(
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
val LocalMessage = staticCompositionLocalOf<(String) -> Unit> { {} }
val LocalUiStyle = staticCompositionLocalOf { AppUiStyle.OLD }
val LocalIsDark = staticCompositionLocalOf { true }

@Immutable
data class BloomColors(
    val field: Color, val fieldFocused: Color, val tile: Color, val tileHigh: Color, val divider: Color,
    val muted: Color, val placeholder: Color, val chrome: Color, val chromeOutline: Color, val chromeHighlight: Color,
    val scrim: Color, val success: Color, val warning: Color,
    val editorBg: Color, val gutter: Color, val currentLine: Color, val selection: Color, val match: Color, val matchCurrent: Color, val bracket: Color,
)

private val DarkBloom = BloomColors(
    field = Color(0xFF141416), fieldFocused = Color(0xFF1E1E21), tile = Color(0xFF121214), tileHigh = Color(0xFF1C1C1F),
    divider = Color(0xFF232326), muted = Color(0xFF9A9AA0), placeholder = Color(0xFF77777D),
    chrome = Color(0xF2131313), chromeOutline = Color.White.copy(alpha = 0.06f), chromeHighlight = Color.White.copy(alpha = 0.10f),
    scrim = Color.Black.copy(alpha = 0.55f), success = Color(0xFF7FD68A), warning = Color(0xFFF2B35C),
    editorBg = Color(0xFF000000), gutter = Color(0xFF55555B), currentLine = Color.White.copy(alpha = 0.05f),
    selection = Color(0xFF3A4A6B), match = Color(0x66F2B35C), matchCurrent = Color(0xCCF2B35C), bracket = Color(0x558FB4FF),
)
/** Dark theme with a dark grey canvas instead of pure black (Settings > Black background off). */
private val SoftDarkBloom = DarkBloom.copy(
    field = Color(0xFF1A1A1D), fieldFocused = Color(0xFF242428), tile = Color(0xFF18181B), tileHigh = Color(0xFF242428),
    divider = Color(0xFF2C2C30), chrome = Color(0xF21C1C1F), editorBg = Color(0xFF111113),
)
private val LightBloom = BloomColors(
    // Light mode is frosted glass: translucent white surfaces over a soft gradient canvas (see canvasBackdrop), a bright hairline edge and
    // high-alpha chrome. Nothing here blurs live content, so it costs nothing to draw and runs the same on every phone.
    field = Color(0xCCFFFFFF), fieldFocused = Color(0xEBFFFFFF), tile = Color(0xB8FFFFFF), tileHigh = Color(0xD9FFFFFF),
    divider = Color(0x1A1B1B2F), muted = Color(0xFF5E5E68), placeholder = Color(0xFF8A8A94),
    chrome = Color(0xE6FFFFFF), chromeOutline = Color.White.copy(alpha = 0.95f), chromeHighlight = Color(0x141B1B2F),
    scrim = Color.Black.copy(alpha = 0.40f), success = Color(0xFF2E7D32), warning = Color(0xFFA8620A),
    editorBg = Color(0xFFFFFFFF), gutter = Color(0xFF9A9AA0), currentLine = Color.Black.copy(alpha = 0.045f),
    selection = Color(0xFFC6D6FA), match = Color(0x66F2B35C), matchCurrent = Color(0xCCF2B35C), bracket = Color(0x44315FCB),
)
val LocalBloomColors = staticCompositionLocalOf { DarkBloom }

/**
 * The app canvas. Dark themes keep the plain background. Light mode gets a soft, static colour wash (tinted by the accent) so the translucent
 * glass surfaces on top of it read as frosted. One cheap gradient draw per frame, no blur, no offscreen layers.
 */
fun Modifier.canvasBackdrop(): Modifier = composed {
    val dark = LocalIsDark.current
    val flat = LocalUiStyle.current == AppUiStyle.NEW
    val plain = MaterialTheme.colorScheme.background
    val accent = MaterialTheme.colorScheme.primary
    if (dark || flat) this.background(plain)
    else this.background(Color(0xFFF3F4FA)).drawBehind {
        val w = size.width; val h = size.height; val r = maxOf(w, h)
        drawRect(Brush.radialGradient(listOf(accent.copy(alpha = 0.24f), Color.Transparent), Offset(w * 0.05f, h * 0.02f), r * 0.75f))
        drawRect(Brush.radialGradient(listOf(Color(0xFF7CD3F2).copy(alpha = 0.22f), Color.Transparent), Offset(w * 0.98f, h * 0.30f), r * 0.60f))
        drawRect(Brush.radialGradient(listOf(Color(0xFFF2A6D4).copy(alpha = 0.20f), Color.Transparent), Offset(w * 0.20f, h * 1.00f), r * 0.70f))
    }
}

object Bloom {
    val colors: BloomColors @Composable @ReadOnlyComposable get() = LocalBloomColors.current
}

object BloomShape {
    /** True for the New UI: tighter, iOS-like corner radii. */
    var ios by androidx.compose.runtime.mutableStateOf(true)
    val tile get() = RoundedCornerShape(if (ios) 14.dp else 12.dp)
    val card get() = RoundedCornerShape(if (ios) 24.dp else 20.dp)
    val cardLarge get() = RoundedCornerShape(if (ios) 28.dp else 28.dp)
    val pill = RoundedCornerShape(50)
    val sheet get() = 28.dp.let { RoundedCornerShape(topStart = it, topEnd = it) }
}

private val BloomShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp), small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
)

private val Spacing = (-0.05).em
private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.SemiBold) =
    TextStyle(fontFamily = Inter, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = Spacing)

private val BloomType = Typography(
    displayLarge = style(57, 64), displayMedium = style(45, 52), displaySmall = style(36, 44),
    headlineLarge = style(32, 40), headlineMedium = style(28, 36), headlineSmall = style(24, 32),
    titleLarge = style(22, 28), titleMedium = style(16, 24), titleSmall = style(14, 20),
    bodyLarge = style(16, 24), bodyMedium = style(14, 20), bodySmall = style(12, 16),
    labelLarge = style(14, 20), labelMedium = style(12, 16), labelSmall = style(11, 16),
)

/** New UI: the app's own type (Inter SemiBold, tight tracking), 10% larger. */
private fun TextStyle.big() = copy(fontSize = fontSize * 1.1f, lineHeight = lineHeight * 1.1f)
private val BigType = BloomType.run {
    Typography(
        displayLarge = displayLarge, displayMedium = displayMedium, displaySmall = displaySmall,
        headlineLarge = headlineLarge.big(), headlineMedium = headlineMedium.big(), headlineSmall = headlineSmall.big(),
        titleLarge = titleLarge.big(), titleMedium = titleMedium.big(), titleSmall = titleSmall.big(),
        bodyLarge = bodyLarge.big(), bodyMedium = bodyMedium.big(), bodySmall = bodySmall.big(),
        labelLarge = labelLarge.big(), labelMedium = labelMedium.big(), labelSmall = labelSmall.big(),
    )
}

/** Syntax colours for the editor, one set per theme. */
fun syntaxColor(kind: Tok, dark: Boolean): Color = if (dark) when (kind) {
    Tok.Keyword -> Color(0xFFC4A1FF); Tok.Type -> Color(0xFF7FD6C6); Tok.String -> Color(0xFFA5D68A); Tok.Number -> Color(0xFFF2B35C)
    Tok.Comment -> Color(0xFF6E6E76); Tok.Function -> Color(0xFF8FB4FF); Tok.Constant -> Color(0xFFFF8A78); Tok.Annotation -> Color(0xFFE5C07B)
    Tok.Tag -> Color(0xFFFF8A78); Tok.Attribute -> Color(0xFFF2B35C); Tok.Property -> Color(0xFF8FB4FF); Tok.Operator -> Color(0xFF9A9AA0); Tok.Heading -> Color(0xFF8FB4FF)
} else when (kind) {
    Tok.Keyword -> Color(0xFF7B3FD6); Tok.Type -> Color(0xFF0E7C70); Tok.String -> Color(0xFF3F7D26); Tok.Number -> Color(0xFFA8620A)
    Tok.Comment -> Color(0xFF8E8E94); Tok.Function -> Color(0xFF315FCB); Tok.Constant -> Color(0xFFC0432F); Tok.Annotation -> Color(0xFF8A6A00)
    Tok.Tag -> Color(0xFFC0432F); Tok.Attribute -> Color(0xFFA8620A); Tok.Property -> Color(0xFF315FCB); Tok.Operator -> Color(0xFF66666C); Tok.Heading -> Color(0xFF315FCB)
}

/** Editor font: system monospace, the serif monospace face, or a font file the user imported. */
fun editorFontFamily(s: AppSettings): FontFamily = when (s.editorFont) {
    1 -> FontFamily(Typeface.create("serif-monospace", Typeface.NORMAL))
    2 -> try { FontFamily(Typeface.createFromFile(s.customFontPath)) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { FontFamily.Monospace }
    else -> FontFamily.Monospace
}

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
        outline = animate(outline, s), outlineVariant = animate(outlineVariant, s),
    )
}

@Composable
fun BloomTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) { 0 -> isSystemInDarkTheme(); 2 -> false; else -> true }
    val accent = Accents[settings.accent.coerceIn(0, Accents.lastIndex)]
    val black = settings.amoled
    // During the Christmas event the accent turns red; the saved accent comes back afterwards.
    val festive = settings.christmas && com.bloomcode.ide.ui.components.Festive.inSeason()
    val accentDarkTone = if (festive) Color(0xFFFF6B6B) else accent.dark
    val accentLightTone = if (festive) Color(0xFFC1121F) else accent.light
    val canvas = if (black) Color.Black else Color(0xFF111113)
    val target = if (dark) darkColorScheme(
        primary = accentDarkTone, onPrimary = Color.Black,
        primaryContainer = Color(0xFF2A2A2D), onPrimaryContainer = Color.White,
        secondary = Color(0xFFB0B0B0), onSecondary = Color.Black,
        secondaryContainer = Color(0xFF2C2C2C), onSecondaryContainer = Color.White,
        background = canvas, onBackground = Color.White, surface = canvas, onSurface = Color.White,
        surfaceVariant = Color(0xFF1A1A1A), onSurfaceVariant = Color(0xFF9A9AA0),
        surfaceContainerLowest = canvas, surfaceContainerLow = if (black) Color(0xFF0E0E10) else Color(0xFF161619),
        surfaceContainer = if (black) Color(0xFF141416) else Color(0xFF1A1A1D),
        surfaceContainerHigh = if (black) Color(0xFF1C1C1F) else Color(0xFF222226),
        surfaceContainerHighest = if (black) Color(0xFF26262A) else Color(0xFF2A2A2F),
        outline = Color(0xFF3A3A3E), outlineVariant = Color(0xFF232326), surfaceTint = canvas, error = Color(0xFFFF7A70),
    ) else lightColorScheme(
        primary = accentLightTone, onPrimary = Color.White,
        primaryContainer = Color(0xFFE4E4E7), onPrimaryContainer = Color.Black,
        secondary = Color(0xFF333333), onSecondary = Color.White,
        secondaryContainer = Color(0xFFDADADD), onSecondaryContainer = Color.Black,
        background = Color.White, onBackground = Color.Black, surface = Color.White, onSurface = Color.Black,
        surfaceVariant = Color(0xFFF0F0F0), onSurfaceVariant = Color(0xFF66666C),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F7F8), surfaceContainer = Color(0xFFF1F1F3),
        surfaceContainerHigh = Color(0xFFEAEAED), surfaceContainerHighest = Color(0xFFE0E0E3),
        outline = Color(0xFFBDBDC2), outlineVariant = Color(0xFFE2E2E5), surfaceTint = Color.White, error = Color(0xFFB3261E),
    )
    val new = settings.uiStyle == AppUiStyle.NEW
    // New UI: flat solid surfaces. Accent colours and error stay the same as Old UI.
    val bg = if (!dark) Color(0xFFF2F2F7) else if (black) Color(0xFF0F0F0F) else Color(0xFF131314)
    val card = if (!dark) Color.White else if (black) Color(0xFF161618) else Color(0xFF1C1C1E)
    val raised = if (!dark) Color(0xFFEBEBEF) else if (black) Color(0xFF1E1E22) else Color(0xFF2C2C2E)
    val line = (if (dark) Color.White else Color.Black).copy(alpha = 0.08f)
    val styled = if (!new) target else target.copy(
        background = bg, surface = bg, surfaceTint = bg, surfaceContainerLowest = bg,
        surfaceVariant = card, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = raised, surfaceContainerHighest = raised,
        primaryContainer = raised, secondaryContainer = raised, outline = line, outlineVariant = line,
    )
    SideEffect { BloomShape.ios = new }
    val scheme = styled.animated(settings.animations)
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val c = WindowCompat.getInsetsController(window, view)
        c.isAppearanceLightStatusBars = !dark
        c.isAppearanceLightNavigationBars = !dark
    }
    val accentColor = if (dark) accentDarkTone else accentLightTone
    val base = if (dark) (if (black) DarkBloom else SoftDarkBloom) else LightBloom
    val flat = if (!new) base else base.copy(
        field = card, fieldFocused = raised, tile = card, tileHigh = raised, divider = line,
        chrome = card, chromeOutline = line, chromeHighlight = line, editorBg = if (dark) bg else Color.White,
    )
    val bloom = flat.copy(selection = accentColor.copy(alpha = 0.32f), bracket = accentColor.copy(alpha = 0.30f))
    CompositionLocalProvider(LocalSettings provides settings, LocalUiStyle provides settings.uiStyle, LocalIsDark provides dark, LocalBloomColors provides bloom) {
        val type = if (new) BigType else BloomType
        MaterialTheme(colorScheme = scheme, typography = type, shapes = BloomShapes) {
            // Screens are drawn directly on the app canvas (not inside Surface), so provide
            // the correct foreground explicitly. This prevents default black text/icons in dark mode.
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground) {
                ProvideTextStyle(type.bodyLarge, content)
            }
        }
    }
}
