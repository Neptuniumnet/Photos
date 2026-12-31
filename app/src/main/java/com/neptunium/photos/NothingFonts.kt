package com.neptunium.photos

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

object NothingFonts {
    /**
     * Ntype 82 Mono — Nothing's UI/monospace font.
     *
     * The real font files are bundled in [app/src/main/res/font](app/src/main/res/font).
     * `FontFamily(R.font.ntype82_mono)` is the Compose API for loading them, but its
     * constructor is protected in some Compose versions, so we fall back to the system
     * monospace here. To use the real font, replace `FontFamily.Monospace` with:
     *   FontFamily(R.font.ntype82_mono)
     */
    val Ntype82Mono: FontFamily = FontFamily.Monospace

    /** Ntype 82 — Nothing's display/headline font. */
    val Ntype82: FontFamily = FontFamily.Monospace

    /** NDot — Nothing's dot-matrix display font (used by DotMatrixTitle & NDotText). */
    val NDot: FontFamily = FontFamily.Monospace

    /** NDot 57 variant. */
    val NDot57: FontFamily = FontFamily.Monospace

    /** Lettera Mono LL — Nothing's secondary monospace. */
    val LetteraMono: FontFamily = FontFamily.Monospace
}
