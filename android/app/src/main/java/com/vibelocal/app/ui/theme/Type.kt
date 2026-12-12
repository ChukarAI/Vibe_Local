package com.vibelocal.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vibelocal.app.R

/**
 * Typography: body = Poppins, display = Poppins Medium/SemiBold.
 * Weight round (2026-12-12, user: everything reads thick/bulky):
 * every style above body drops one step — display/headline/title
 * SemiBold -> Medium, titleSmall/labels Medium -> Normal. Poppins
 * renders heavier than the Kimi reference font at the same nominal
 * weight, so hierarchy now rides on size/colour, not weight. Body
 * stays Regular (legibility floor at 14-16 sp).
 *
 * Poppins is the static font from google/fonts (`ofl/poppins`,
 * `Poppins-<Weight>.ttf`, SIL OFL 1.1 — see THIRD_PARTY_NOTICES.md),
 * bundled in all nine weights (Thin 100 … Black 900). It has no
 * optical-size axis, so the families register plain static faces;
 * the type scale is unchanged (xs 12, sm 14, base 16, lg 18,
 * base 16, lg 18, xl 20, 2xl 24, 3xl 30); line heights are 1.5 for
 * body text, ~1.3 for headings. No italic file is bundled; italic
 * spans render as Android's synthesized oblique, as before.
 *
 * Poppins is wider and rounder than the previous font, so long
 * labels (model pill, drawer rows, Settings rows) must be re-checked
 * for wrapping at 390 dp after any type change.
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

val PoppinsDisplay = FontFamily(
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

val VibeTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = PoppinsDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 30.sp,
        lineHeight = 38.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = PoppinsDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = PoppinsDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = PoppinsBody,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)
