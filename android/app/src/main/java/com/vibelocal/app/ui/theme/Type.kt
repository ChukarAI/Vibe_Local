package com.vibelocal.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vibelocal.app.R

/**
 * Typography (parity spec §3.3): body = Inter, display = a commercial
 * display font that is not bundled (see below).
 *
 * DEVIATION — the reference's display font is commercial and not
 * freely available, so it is NOT bundled and must not be pirated.
 * Display headings use Inter SemiBold/Bold from the same variable
 * file instead. If the user ever licenses that display font, swap
 * [InterDisplay] for it and keep the scale.
 *
 * Inter is the variable font from google/fonts (`ofl/inter`,
 * `Inter[opsz,wght].ttf`, SIL OFL 1.1 — see THIRD_PARTY_NOTICES.md),
 * registered once per weight with explicit variation settings (wght +
 * opsz). Body uses opsz 14, display opsz 32. No italic file is bundled;
 * italic spans render as Android's synthesized oblique, as before.
 * Scale is 1:1 px→sp from the reference (xs 12, sm 14, base 16, lg 18,
 * xl 20, 2xl 24, 3xl 30); line heights are 1.5 for body text, ~1.3 for
 * headings.
 */
@OptIn(ExperimentalTextApi::class)
private fun interFont(weight: FontWeight, opsz: Float) = Font(
    resId = R.font.inter_variable,
    weight = weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight.weight),
        FontVariation.Setting("opsz", opsz),
    ),
)

val InterBody = FontFamily(
    interFont(FontWeight.Normal, 14f),
    interFont(FontWeight.Medium, 14f),
    interFont(FontWeight.SemiBold, 14f),
    interFont(FontWeight.Bold, 14f),
)

val InterDisplay = FontFamily(
    interFont(FontWeight.SemiBold, 32f),
    interFont(FontWeight.Bold, 32f),
)

val VibeTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = InterDisplay,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 38.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InterDisplay,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = InterDisplay,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InterBody,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)
