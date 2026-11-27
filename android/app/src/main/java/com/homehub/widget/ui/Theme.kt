package com.homehub.widget.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

private fun flex(weight: FontWeight) = Font(DeviceFontFamilyName("google-sans-flex"), weight)

val GoogleSansFlex = FontFamily(
    flex(FontWeight.W400),
    flex(FontWeight.W500),
    flex(FontWeight.W600),
    flex(FontWeight.W700),
)

/** Rounded Google Sans Flex (ROND 100), as used by Material 3 Expressive headlines. */
val GoogleSansRounded = FontFamily(Font(DeviceFontFamilyName("variable-display-small-emphasized")))

private fun TextStyle.flex() = copy(fontFamily = GoogleSansFlex)

private val base = Typography()

private val AppTypography = Typography(
    displayLarge = base.displayLarge.flex(),
    displayMedium = base.displayMedium.flex(),
    displaySmall = base.displaySmall.flex(),
    headlineLarge = base.headlineLarge.flex(),
    headlineMedium = base.headlineMedium.flex(),
    headlineSmall = base.headlineSmall.flex(),
    titleLarge = base.titleLarge.flex(),
    titleMedium = base.titleMedium.flex(),
    titleSmall = base.titleSmall.flex(),
    bodyLarge = base.bodyLarge.flex(),
    bodyMedium = base.bodyMedium.flex(),
    bodySmall = base.bodySmall.flex(),
    labelLarge = base.labelLarge.flex(),
    labelMedium = base.labelMedium.flex(),
    labelSmall = base.labelSmall.flex(),
)

@Composable
fun HomeHubTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
