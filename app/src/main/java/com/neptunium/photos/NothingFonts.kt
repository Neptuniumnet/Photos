package com.neptunium.photos

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/** Nothing OS fonts bundled in res/font (from github.com/xeji01/nothingfont). */
object NothingFonts {
    /** Ntype 82 Mono - Nothing's UI/monospace font. */
    val Ntype82Mono: FontFamily = FontFamily(
        Font(R.font.ntype82_mono, weight = FontWeight.Normal),
    )

    /** Ntype 82 - Nothing's display/headline font. */
    val Ntype82: FontFamily = FontFamily(
        Font(R.font.ntype82, weight = FontWeight.Normal),
    )

    /** NDot 55 - Nothing's dot-matrix display font. */
    val NDot: FontFamily = FontFamily(
        Font(R.font.ndot, weight = FontWeight.Normal),
    )

    /** NDot 57 variant. */
    val NDot57: FontFamily = FontFamily(
        Font(R.font.ndot57, weight = FontWeight.Normal),
    )

    /** Lettera Mono LL - Nothing's secondary monospace. */
    val LetteraMono: FontFamily = FontFamily(
        Font(R.font.lettera_mono, weight = FontWeight.Normal),
    )

    /** Inter - used when the user picks it for headlines. */
    val Inter: FontFamily = FontFamily(
        Font(R.font.inter, weight = FontWeight.Normal),
        Font(R.font.inter, weight = FontWeight.Medium),
        Font(R.font.inter, weight = FontWeight.SemiBold),
    )
}
