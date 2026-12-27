package com.neptunium.photos

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class PhotosColors(
    val background: Color,
    val surface: Color,
    val raised: Color,
    val foreground: Color,
    val secondary: Color,
    val muted: Color,
    val border: Color,
    val accent: Color,
) {
    fun material(): ColorScheme = if (background.red > 0.5f) {
        lightColorScheme(primary = accent, onPrimary = if (accent.luminanceValue() > .75f) Color.Black else Color.White,
            background = background, onBackground = foreground, surface = surface, onSurface = foreground,
            surfaceVariant = raised, onSurfaceVariant = secondary, outline = border, error = Color(0xFFFF453A))
    } else {
        darkColorScheme(primary = accent, onPrimary = if (accent.luminanceValue() > .75f) Color.Black else Color.White,
            background = background, onBackground = foreground, surface = surface, onSurface = foreground,
            surfaceVariant = raised, onSurfaceVariant = secondary, outline = border, error = Color(0xFFFF453A))
    }
}

fun colorsFor(settings: AppSettings, systemDark: Boolean): PhotosColors {
    val dark = when (settings.theme) {
        AppTheme.SYSTEM -> systemDark
        AppTheme.LIGHT -> false
        AppTheme.DARK, AppTheme.AMOLED -> true
    }
    val pureBlack = settings.theme == AppTheme.AMOLED
    return if (dark) PhotosColors(
        background = if (pureBlack) Color.Black else Color(0xFF101010),
        surface = if (pureBlack) Color(0xFF141414) else Color(0xFF191919),
        raised = if (pureBlack) Color(0xFF1C1C1C) else Color(0xFF222222),
        foreground = Color.White,
        secondary = Color(0xFFA1A1AA),
        muted = Color(0xFF686868),
        border = Color(0xFF292929),
        accent = Color(settings.accent),
    ) else PhotosColors(
        background = Color(0xFFF6F6F4),
        surface = Color.White,
        raised = Color(0xFFEDEDEB),
        foreground = Color(0xFF111111),
        secondary = Color(0xFF5D5D63),
        muted = Color(0xFF85858A),
        border = Color(0xFFDDDDDA),
        accent = Color(settings.accent),
    )
}

private fun Color.luminanceValue(): Float = (red * .2126f) + (green * .7152f) + (blue * .0722f)

object PhotosSpacing {
    val Screen = 18.dp
    val Section = 22.dp
    val Card = 22.dp
    val CardPadding = 16.dp
    val Control = 12.dp
}

object PhotosTypography {
    val SectionLabel = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
    val Body = TextStyle(fontSize = 13.sp, lineHeight = 19.sp)
}

@Composable
fun SurfaceCard(modifier: Modifier = Modifier, colors: PhotosColors, content: @Composable () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(PhotosSpacing.Card)).background(colors.surface).padding(PhotosSpacing.CardPadding), content = { content() })
}

@Composable
fun DotMatrixTitle(text: String, color: Color, modifier: Modifier = Modifier, dotSize: Dp = 2.2.dp) {
    val pitch = dotSize * 1.85f
    val patterns = mapOf(
        'A' to listOf("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
        'B' to listOf("11110", "10001", "10001", "11110", "10001", "10001", "11110"),
        'C' to listOf("01111", "10000", "10000", "10000", "10000", "10000", "01111"),
        'D' to listOf("11110", "10001", "10001", "10001", "10001", "10001", "11110"),
        'E' to listOf("11111", "10000", "10000", "11110", "10000", "10000", "11111"),
        'F' to listOf("11111", "10000", "10000", "11110", "10000", "10000", "10000"),
        'G' to listOf("01111", "10000", "10000", "10111", "10001", "10001", "01111"),
        'H' to listOf("10001", "10001", "10001", "11111", "10001", "10001", "10001"),
        'I' to listOf("11111", "00100", "00100", "00100", "00100", "00100", "11111"),
        'L' to listOf("10000", "10000", "10000", "10000", "10000", "10000", "11111"),
        'M' to listOf("10001", "11011", "10101", "10101", "10001", "10001", "10001"),
        'N' to listOf("10001", "11001", "11001", "10101", "10011", "10011", "10001"),
        'O' to listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
        'P' to listOf("11110", "10001", "10001", "11110", "10000", "10000", "10000"),
        'R' to listOf("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
        'S' to listOf("01111", "10000", "10000", "01110", "00001", "00001", "11110"),
        'T' to listOf("11111", "00100", "00100", "00100", "00100", "00100", "00100"),
        'U' to listOf("10001", "10001", "10001", "10001", "10001", "10001", "01110"),
        'X' to listOf("10001", "10001", "01010", "00100", "01010", "10001", "10001"),
        ' ' to List(7) { "00000" },
    )
    Canvas(modifier.defaultMinSize(minHeight = pitch * 7).semantics { heading(); this.contentDescription = text }) {
        val p = pitch.toPx()
        val radius = dotSize.toPx() / 2f
        text.uppercase().forEachIndexed { index, character ->
            val glyph = patterns[character] ?: patterns.getValue(' ')
            glyph.forEachIndexed { row, bits ->
                bits.forEachIndexed { column, bit ->
                    if (bit == '1') drawCircle(color, radius, Offset((index * 6 + column) * p + radius, row * p + radius))
                }
            }
        }
    }
}
