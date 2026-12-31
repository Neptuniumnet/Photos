package com.neptunium.photos

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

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
    /** Foreground colour that stays readable on top of [accent]. */
    val onAccent: Color get() = if (accent.luminanceValue() > .45f) Color.Black else Color.White

    fun material(): ColorScheme = if (background.red > 0.5f) {
        lightColorScheme(primary = accent, onPrimary = onAccent,
            background = background, onBackground = foreground, surface = surface, onSurface = foreground,
            surfaceVariant = raised, onSurfaceVariant = secondary, outline = border, error = Color(0xFFFF453A))
    } else {
        darkColorScheme(primary = accent, onPrimary = onAccent,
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
    val rawAccent = Color(settings.accent)
    // The default white accent would disappear on the light theme, so map it to ink.
    val accent = if (!dark && rawAccent.luminanceValue() > .9f) Color(0xFF111111) else rawAccent
    return if (dark) PhotosColors(
        background = if (pureBlack) Color.Black else Color(0xFF0B0B0B),
        surface = if (pureBlack) Color(0xFF141414) else Color(0xFF191919),
        raised = if (pureBlack) Color(0xFF1F1F1F) else Color(0xFF242424),
        foreground = Color.White,
        secondary = Color(0xFFAAAAB2),
        muted = Color(0xFF72727A),
        border = Color(0x2EFFFFFF),
        accent = accent,
    ) else PhotosColors(
        background = Color(0xFFF4F4F0),
        surface = Color(0xFFFFFFFF),
        raised = Color(0xFFE6E6E1),
        foreground = Color(0xFF101010),
        secondary = Color(0xFF5C5C62),
        muted = Color(0xFF8A8A90),
        border = Color(0x1F000000),
        accent = accent,
    )
}

private fun Color.luminanceValue(): Float = (red * .2126f) + (green * .7152f) + (blue * .0722f)

object PhotosSpacing {
    val Screen = 16.dp
    val Section = 20.dp
    val Card = 20.dp
    val CardPadding = 16.dp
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
    fontSize: TextUnit = 28.sp,
    letterSpacing: TextUnit = (-1.0).sp,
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

/** Page headline using the user's chosen font: Ntype, Ndot (dot-matrix) or Inter. */
@Composable
fun HeadlineTitle(
    text: String,
    font: HeadlineFont,
    color: Color,
    modifier: Modifier = Modifier,
    dotSize: Dp = 2.2.dp,
) {
    when (font) {
        HeadlineFont.NDOT -> DotMatrixTitle(text, color, modifier, dotSize = dotSize)
        HeadlineFont.NTYPE -> Text(
            text = text,
            modifier = modifier,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = NothingTypography.Ntype82,
                fontSize = 27.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.4).sp,
                fontWeight = FontWeight.Normal,
            ),
        )
        HeadlineFont.INTER -> Text(
            text = text,
            modifier = modifier,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = NothingFonts.Inter,
                fontSize = 26.sp,
                lineHeight = 31.sp,
                letterSpacing = (-0.4).sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}

/** Frosted-glass card. Simulated blur via translucent surface + thin border (Nothing look, all APIs). */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    colors: PhotosColors,
    shape: RoundedCornerShape = RoundedCornerShape(PhotosSpacing.Radius),
    blur: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.surface.copy(alpha = 0.88f), shape)
            .border(1.dp, colors.border, shape)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Simpler glass surface for full-screen chrome. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    colors: PhotosColors,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(PhotosSpacing.Radius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.surface.copy(alpha = 0.86f), shape)
            .border(1.dp, colors.border, shape)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun SurfaceCard(modifier: Modifier = Modifier, colors: PhotosColors, content: @Composable BoxScope.() -> Unit) {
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
        'J' to listOf("00111", "00010", "00010", "00010", "10010", "10010", "01100"),
        'K' to listOf("10001", "10010", "10100", "11000", "10100", "10010", "10001"),
        'L' to listOf("10000", "10000", "10000", "10000", "10000", "10000", "11111"),
        'M' to listOf("10001", "11011", "10101", "10101", "10001", "10001", "10001"),
        'N' to listOf("10001", "11001", "11001", "10101", "10011", "10011", "10001"),
        'O' to listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
        'P' to listOf("11110", "10001", "10001", "11110", "10000", "10000", "10000"),
        'Q' to listOf("01110", "10001", "10001", "10001", "10101", "10010", "01101"),
        'R' to listOf("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
        'S' to listOf("01111", "10000", "10000", "01110", "00001", "00001", "11110"),
        'T' to listOf("11111", "00100", "00100", "00100", "00100", "00100", "00100"),
        'U' to listOf("10001", "10001", "10001", "10001", "10001", "10001", "01110"),
        'V' to listOf("10001", "10001", "10001", "10001", "10001", "01010", "00100"),
        'W' to listOf("10001", "10001", "10001", "10101", "10101", "10101", "01010"),
        'X' to listOf("10001", "10001", "01010", "00100", "01010", "10001", "10001"),
        'Y' to listOf("10001", "10001", "01010", "00100", "00100", "00100", "00100"),
        'Z' to listOf("11111", "00001", "00010", "00100", "01000", "10000", "11111"),
        '0' to listOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
        '1' to listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
        '2' to listOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
        '3' to listOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
        '4' to listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
        '5' to listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
        '6' to listOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
        '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
        '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
        '9' to listOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
        '-' to listOf("00000", "00000", "00000", "11111", "00000", "00000", "00000"),
        '.' to listOf("00000", "00000", "00000", "00000", "00000", "00110", "00110"),
        '\'' to listOf("00100", "00100", "00000", "00000", "00000", "00000", "00000"),
        '/' to listOf("00001", "00001", "00010", "00100", "01000", "10000", "10000"),
        '&' to listOf("01100", "10010", "10100", "01000", "10101", "10010", "01101"),
        ' ' to List(7) { "00000" },
    )
    Canvas(modifier.defaultMinSize(minHeight = pitch * 7).semantics { heading(); this.contentDescription = text }) {
        val symbols = text.uppercase()
        val p = min(pitch.toPx(), size.width / (symbols.length.coerceAtLeast(1) * 6f))
        val radius = min(dotSize.toPx() / 2f, p * 0.27f).coerceAtLeast(0.5f)
        symbols.forEachIndexed { index, character ->
            val glyph = patterns[character] ?: patterns.getValue(' ')
            glyph.forEachIndexed { row, bits ->
                bits.forEachIndexed { column, bit ->
                    if (bit == '1') drawCircle(color, radius, Offset((index * 6 + column) * p + p / 2f, row * p + p / 2f))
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
    content: @Composable RowScope.() -> Unit = {},
) {
    val shape = RoundedCornerShape(PhotosSpacing.Pill)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                when {
                    selected -> colors.accent
                    else -> colors.surface.copy(alpha = 0.5f)
                },
                shape = shape,
            )
            .border(
                1.dp,
                if (selected) colors.accent else colors.border,
                shape,
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .defaultMinSize(minHeight = 34.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        content = content,
    )
}

/** Nothing-style icon button (glass circle). */
@Composable
fun NothingIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: PhotosColors,
    size: Dp = 44.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (enabled) colors.surface.copy(alpha = 0.55f) else colors.surface.copy(alpha = 0.2f))
            .border(1.dp, colors.border, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Section heading with Nothing monospace styling. */
@Composable
fun SectionHeading(title: String, colors: PhotosColors) {
    MonoText(
        title,
        color = colors.secondary,
        style = NothingTypography.SectionLabel,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

/** Material You-style album shape options. */
object AlbumShape {
    val Rounded = "rounded"
    val Pill = "pill"
    val Square = "square"
    val Squircle = "squircle"
    val all = listOf(Rounded to "Rounded", Pill to "Pill", Square to "Square", Squircle to "Squircle")

    fun shapeFor(key: String): RoundedCornerShape = when (key) {
        Pill -> RoundedCornerShape(50.0f)
        Square -> RoundedCornerShape(0.dp)
        Squircle -> RoundedCornerShape(12.dp)
        else -> RoundedCornerShape(PhotosSpacing.Radius) // Rounded
    }
}
