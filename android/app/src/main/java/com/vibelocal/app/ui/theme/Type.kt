package com.vibelocal.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vibelocal.app.R

/**
 * Typography: Poppins everywhere, one family with all nine weights.
 *
 * Size+weight round (2026-12-12, user, third time: "fonts are too
 * big, and thick"): the base drops 16 -> 14.5 sp and every weight
 * drops a step. Poppins has a large x-height and wide letterforms,
 * so sp-for-sp it reads visibly bigger and heavier than the Kimi
 * reference face; matching Kimi's VISUAL size means running Poppins
 * ~10-15% smaller and one weight lighter than the nominal match.
 * Titles keep Regular at the reduced size; body/labels run Light;
 * hierarchy rides on size and colour, not weight. Floors: body
 * 14.5 sp, muted/detail 12 sp, nothing below 11 sp (the quant tail
 * and the ring labels sit at that floor).
 *
 * The old separate display family registered only SemiBold/Bold, so
 * a Medium request on display/headline styles silently rendered the
 * SemiBold face — part of why headings read thick. There is now one
 * family, so every requested weight is the real face.
 *
 * Poppins is the static font from google/fonts (`ofl/poppins`,
 * `Poppins-<Weight>.ttf`, SIL OFL 1.1 — see THIRD_PARTY_NOTICES.md),
 * bundled in all nine weights (Thin 100 … Black 900). No italic file
 * is bundled; italic spans render as Android's synthesized oblique,
 * as before.
 */
val PoppinsBody = FontFamily(
    Font(R.font.poppins_thin, FontWeight.Thin),
    Font(R.font.poppins_extralight, FontWeight.ExtraLight),
    Font(R.font.poppins_light, FontWeight.Light),
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
    Font(R.font.poppins_extrabold, FontWeight.ExtraBold),
    Font(R.font.poppins_black, FontWeight.Black),
)

val VibeTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 25.sp,
        lineHeight = 32.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 20.sp,
        lineHeight = 27.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 23.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Light,
        fontSize = 14.5.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Light,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Light,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Light,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Light,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)
