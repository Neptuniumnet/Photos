package com.neptunium.photos

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ContentAlignment
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.LinearGradient
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.layer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import android.graphics.RenderEffect
import android.os.Build

/** Material You-style album shape options. */
object AlbumShape {
    val Rounded = "rounded"
    val Pill = "pill"
    val Square = "square"
    val Squircle = "squircle"
    val all = listOf(Rounded to "Rounded", Pill to "Pill", Square to "Square", Squircle to "Squircle")

    fun shapeFor(key: String): Shape = when (key) {
        Pill -> CircleShape
        Square -> RoundedCornerShape(0.dp)
        Squircle -> RoundedCornerShape(12.dp)
        else -> RoundedCornerShape(PhotosSpacing.Radius) // Rounded
    }
}

/**
 * Nothing-inspired design system.
 *
 * Colours: AMOLED black background, frosted-glass dark surfaces, high-contrast white text.
 * Fonts:   Ntype 82 Mono (UI / body), Ntype 82 (headlines), NDot (dot-matrix display headings).
 *
 * The "Google" Material look is replaced by Nothing's glass cards, pill controls and dot-matrix
 * typography. Frosted glass is simulated with translucent layers + a thin border (works on every
 * API); on API 31+ a real RenderEffect blur is layered underneath.
 */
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
        background = if (pureBlack) Color.Black else Color(0xFF0A0A0A),
        surface = if (pureBlack) Color(0xFF121212) else Color(0xFF171717),
        raised = if (pureBlack) Color(0xFF1C1C1C) else Color(0xFF222222),
        foreground = Color.White,
        secondary = Color(0xFFA1A1AA),
        muted = Color(0xFF686868),
        border = Color(0x33FFFFFF),
        accent = Color(settings.accent),
    ) else PhotosColors(
        background = Color(0xFFF5F5F0),
        surface = Color(0xFFEAEAE6),
        raised = Color(0xFFDDDDDA),
        foreground = Color(0xFF111111),
        secondary = Color(0xFF5D5D63),
        muted = Color(0xFF85858A),
        border = Color(0x99000000),
        accent = Color(settings.accent),
    )
}

private fun Color.luminanceValue(): Float = (red * .2126f) + (green * .7152f) + (blue * .0722f)

object PhotosSpacing {
    val Screen = 16.dp
    val Section = 20.dp
    val Card = 20.dp
    val CardPadding = 14.dp
    val Control = 10.dp
    val Radius = 24.dp
    val Pill = 28.dp
}

object NothingTypography {
    val Ntype82Mono: FontFamily = NothingFonts.Ntype82Mono
    val Ntype82: FontFamily = NothingFonts.Ntype82
    val NDot: FontFamily = NothingFonts.NDot
    val NDot57: FontFamily = NothingFonts.NDot57
    val LetteraMono: FontFamily = NothingFonts.LetteraMono

    val Display = TextStyle(
        fontFamily = NDot,
        fontSize = 30.sp, letterSpacing = (-1.2).sp, fontWeight = FontWeight.Medium,
    )
    val SectionLabel = TextStyle(
        fontFamily = Ntype82Mono,
        fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 2.0.sp, fontWeight = FontWeight.Medium,
    )
    val Body = TextStyle(
        fontFamily = Ntype82Mono,
        fontSize = 13.sp, lineHeight = 19.sp,
    )
    val BodySmall = TextStyle(
        fontFamily = Ntype82Mono,
        fontSize = 11.sp, lineHeight = 15.sp,
    )
    val Caption = TextStyle(
        fontFamily = Ntype82Mono,
        fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 1.2.sp,
    )
    val Button = TextStyle(
        fontFamily = Ntype82Mono,
        fontSize = 11.sp, letterSpacing = 1.0.sp, fontWeight = FontWeight.Medium,
    )
}

/** Real NDot dot-matrix text (falls back to the canvas glyphs if NDot isn't loaded). */
@Composable
fun NDotText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontSize: Dp = 28.dp,
    letterSpacing: Dp = (-1.0).dp,
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            fontFamily = NothingTypography.NDot57,
            fontSize = fontSize,
            letterSpacing = letterSpacing,
            fontWeight = FontWeight.Medium,
        ),
        color = color,
    )
}

/** Frosted-glass card. Uses a real blur on API 31+, translucent glass otherwise. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    colors: PhotosColors,
    blur: Boolean = true,
    content: @Composable () -> Unit,
) {
    val blurModifier = if (blur && Build.VERSION.SDK_INT >= 31) {
        Modifier.layer {
            if (Build.VERSION.SDK_INT >= 31) {
                renderEffect = RenderEffect.createBlur(14f, 14f, android.graphics.Shader.TileMode.CLAMP)
            }
        }
    } else Modifier
    Box(
        modifier = modifier
            .then(blurModifier)
            .clip(RoundedCornerShape(PhotosSpacing.Radius))
            .background(colors.surface.copy(alpha = 0.42f), shape = RoundedCornerShape(PhotosSpacing.Radius))
            .border(
                1.dp,
                colors.border,
                RoundedCornerShape(PhotosSpacing.Radius),
            )
            .layer(filterQuality = FilterQuality.High),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Simpler glass surface (no clip) for full-screen chrome. */
@Composable
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    colors: PhotosColors,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(PhotosSpacing.Radius))
            .background(colors.surface.copy(alpha = 0.35f), shape = RoundedCornerShape(PhotosSpacing.Radius))
            .border(1.dp, colors.border, RoundedCornerShape(PhotosSpacing.Radius)),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun SurfaceCard(modifier: Modifier = Modifier, colors: PhotosColors, content: @Composable () -> Unit) {
    GlassCard(modifier = modifier, colors = colors, content = content)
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

/** Monospace body text (Ntype 82 Mono). */
@Composable
fun MonoText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = NothingTypography.Body,
    color: Color = MaterialTheme.colorScheme.onSurface,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    maxLines: Int = 1,
    fontWeight: FontWeight? = null,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null,
) {
    var effectiveStyle = style
    if (fontWeight != null) effectiveStyle = effectiveStyle.copy(fontWeight = fontWeight)
    if (textAlign != null) effectiveStyle = effectiveStyle.copy(textAlign = textAlign)
    Text(
        text = text,
        modifier = modifier,
        style = effectiveStyle,
        color = color,
        overflow = overflow,
        maxLines = maxLines,
    )
}

/** Nothing-style pill button (outlined glass pill). */
@Composable
fun NothingPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: PhotosColors,
    selected: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(PhotosSpacing.Pill))
            .background(
                if (selected) colors.accent else Color.Transparent,
                shape = RoundedCornerShape(PhotosSpacing.Pill),
            )
            .border(
                if (selected) 0.dp else 1.dp,
                if (selected) colors.accent else colors.border,
                RoundedCornerShape(PhotosSpacing.Pill),
            ),
        contentAlignment = Alignment.Center,
    ) {
        TextButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            colors = TextButtonDefaults.textButtonColors(
                foregroundColor = if (selected) Color(0xFF000000) else colors.accent,
            ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

/** Nothing-style icon button (glass circle). */
@Composable
fun NothingIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: PhotosColors,
    content: @Composable () -> Unit,
    size: Dp = 44.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) colors.surface.copy(alpha = 0.35f) else colors.surface.copy(alpha = 0.15f))
            .border(1.dp, colors.border, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) {
        TextButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxSize(),
            colors = TextButtonDefaults.textButtonColors(foregroundColor = if (enabled) colors.foreground else colors.muted),
        ) {
            Box(contentAlignment = Alignment.Center, content = content)
        }
    }
}

/** Section heading with Nothing monospace styling. */
@Composable
fun SectionHeading(title: String, colors: PhotosColors) {
    MonoText(
        title,
        color = colors.secondary,
        style = NothingTypography.SectionLabel,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
    )
}
