package com.vault.app

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

class Palette(val name: String, val strong: Color, val accent: Color, val second: Color, val secondLight: Color,
    val bg: Color, val card: Color, val input: Color, val line: Color, val glow: Color,
    val lightBg: Color, val tint: Color, val lightInput: Color)

private fun c(v: Long) = Color(0xFF000000 or v)

val palettes = listOf(
    Palette("Cybernetic Galaxy", c(0x6425E8), c(0xA855F7), c(0x13D9E8), c(0x00707A), c(0x080812), c(0x141421), c(0x1C1C2B), c(0x29293B), c(0x253B80), c(0xF8F7FD), c(0xE9DEFF), c(0xECEAF6)),
    Palette("Emerald Forest", c(0x047857), c(0x34D399), c(0xFBBF24), c(0x8A5A00), c(0x07120E), c(0x10211A), c(0x172C23), c(0x244034), c(0x0F3D2E), c(0xF5FBF8), c(0xD1FAE5), c(0xE3F2EB)),
    Palette("Deep Ocean", c(0x0B63CE), c(0x60A5FA), c(0x2DD4BF), c(0x0F766E), c(0x07101D), c(0x0F1B2E), c(0x16253D), c(0x243756), c(0x123A6B), c(0xF5F9FF), c(0xDBEAFE), c(0xE6EEF9)),
    Palette("Sunset Ember", c(0xC2410C), c(0xFB923C), c(0xF472B6), c(0x9D174D), c(0x140B08), c(0x22140F), c(0x2E1C15), c(0x452A1E), c(0x5C2410), c(0xFFF8F4), c(0xFFE4D1), c(0xF8E9E0)),
    Palette("Rose Quartz", c(0xBE185D), c(0xF472B6), c(0xA78BFA), c(0x5B21B6), c(0x130810), c(0x21101C), c(0x2D1727), c(0x43223A), c(0x5B123D), c(0xFFF6FA), c(0xFCE7F3), c(0xF7E6EE)))

private fun modern(p: Palette, dark: Boolean) = if (dark) darkColorScheme(
    primary = p.accent, onPrimary = Color.White, tertiary = p.strong, onTertiary = Color.White, primaryContainer = p.input,
    secondary = p.second, secondaryContainer = p.input, onSecondaryContainer = c(0xD8DCEB), tertiaryContainer = p.glow,
    background = p.bg, surface = p.bg, onBackground = c(0xF5F5FF), onSurface = c(0xF5F5FF), onSurfaceVariant = c(0xB9B9CD),
    surfaceContainerLow = p.card, surfaceContainerHigh = p.card, surfaceContainerHighest = p.card,
    outline = c(0x9999B5), outlineVariant = p.line, error = c(0xFF5370))
else lightColorScheme(
    primary = p.strong, onPrimary = Color.White, tertiary = p.strong, onTertiary = Color.White, primaryContainer = p.tint,
    secondary = p.secondLight, secondaryContainer = p.lightInput, onSecondaryContainer = c(0x1A1A2A), tertiaryContainer = p.tint,
    background = p.lightBg, surface = p.lightBg, onBackground = c(0x16161F), onSurface = c(0x16161F), onSurfaceVariant = c(0x4A4A5A),
    surfaceContainerLow = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color.White,
    outline = c(0x767688), outlineVariant = c(0xD8D6E2), error = c(0xC4213F))

private fun brutalColors(dark: Boolean) = if (dark) darkColorScheme(
    primary = c(0xFFD23F), onPrimary = c(0x111111), tertiary = c(0xFF6B9D), onTertiary = c(0x111111), primaryContainer = c(0x3A3A46),
    secondary = c(0x7CF29C), secondaryContainer = c(0x2C2C35), onSecondaryContainer = c(0xFFF8E7), tertiaryContainer = c(0x17171C),
    background = c(0x17171C), surface = c(0x17171C), onBackground = c(0xFFF8E7), onSurface = c(0xFFF8E7), onSurfaceVariant = c(0xE8E2D2),
    surfaceContainerLow = c(0x24242B), surfaceContainerHigh = c(0x24242B), surfaceContainerHighest = c(0x24242B),
    outline = c(0xFFF8E7), outlineVariant = c(0xFFF8E7), error = c(0xFF6B6B))
else lightColorScheme(
    primary = c(0x111111), onPrimary = Color.White, tertiary = c(0xFFD23F), onTertiary = c(0x111111), primaryContainer = c(0x7CF29C),
    secondary = c(0x1D4ED8), secondaryContainer = Color.White, onSecondaryContainer = c(0x111111), tertiaryContainer = c(0xFFF4E0),
    background = c(0xFFF4E0), surface = c(0xFFF4E0), onBackground = c(0x111111), onSurface = c(0x111111), onSurfaceVariant = c(0x2B2B2B),
    surfaceContainerLow = Color.White, surfaceContainerHigh = c(0xFFFDF7), surfaceContainerHighest = Color.White,
    outline = c(0x111111), outlineVariant = c(0x111111), error = c(0xC40000))

val LocalBrutal = staticCompositionLocalOf { false }

@Composable
fun KeyoraTheme(palette: Int, dark: Boolean, brutal: Boolean, content: @Composable () -> Unit) {
    val colors = if (brutal) brutalColors(dark) else modern(palettes.getOrElse(palette) { palettes[0] }, dark)
    val t = Typography()
    val type = if (!brutal) t else t.copy(
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Black),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Black),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Black),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.Bold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.Bold),
        bodyLarge = t.bodyLarge.copy(fontWeight = FontWeight.Medium))
    val shapes = if (!brutal) Shapes() else Shapes(RoundedCornerShape(2.dp), RoundedCornerShape(4.dp),
        RoundedCornerShape(6.dp), RoundedCornerShape(8.dp), RoundedCornerShape(10.dp))
    CompositionLocalProvider(LocalBrutal provides brutal) { MaterialTheme(colors, shapes, type, content) }
}

// Thick outline with a hard offset shadow; does nothing in the modern theme
@Composable
fun Modifier.brutal(radius: Dp = 6.dp): Modifier {
    if (!LocalBrutal.current) return this
    val line = MaterialTheme.colorScheme.outline
    return drawBehind { drawRoundRect(line, Offset(4.dp.toPx(), 4.dp.toPx()), size, CornerRadius(radius.toPx())) }
        .border(2.5.dp, line, RoundedCornerShape(radius))
}

// Same-named wrappers take priority over the Material ones, so every screen follows the theme
@Composable
private fun Modifier.solid(): Modifier = if (LocalBrutal.current) brutal(8.dp).heightIn(min = 48.dp) else this

@Composable
private fun shapeOr(normal: Shape): Shape = if (LocalBrutal.current) RoundedCornerShape(8.dp) else normal

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    androidx.compose.material3.Card(modifier.brutal(), content = content)

@Composable
fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(), content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.Button(onClick, modifier.solid(), enabled, shapeOr(ButtonDefaults.shape), colors, content = content)

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(onClick, modifier.solid(), enabled, shapeOr(ButtonDefaults.outlinedShape), content = content)

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = ButtonDefaults.filledTonalShape, contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.FilledTonalButton(onClick, modifier.solid(), enabled, shapeOr(shape),
        contentPadding = contentPadding, content = content)

@Composable
fun ExtendedFloatingActionButton(text: @Composable () -> Unit, icon: @Composable () -> Unit, onClick: () -> Unit,
    containerColor: Color, contentColor: Color) =
    androidx.compose.material3.ExtendedFloatingActionButton(text, icon, onClick, Modifier.brutal(8.dp),
        containerColor = containerColor, contentColor = contentColor)
