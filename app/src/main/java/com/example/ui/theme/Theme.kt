package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VybeDarkColorScheme = darkColorScheme(
    primary = VybeNeonViolet,
    onPrimary = VybeTextPrimary,
    primaryContainer = VybeIndigoContainer,
    onPrimaryContainer = VybeBrightLavender,
    secondary = VybeCyanHighlight,
    onSecondary = VybeVoidBlack,
    secondaryContainer = ColorTokens.CyanContainer,
    onSecondaryContainer = VybeCyanSoft,
    tertiary = VybeElectricPurple,
    onTertiary = VybeTextPrimary,
    background = VybeVoidBlack,
    onBackground = VybeTextPrimary,
    surface = VybeObsidian,
    onSurface = VybeTextPrimary,
    surfaceVariant = VybeSurfaceElevated,
    onSurfaceVariant = VybeTextSecondary,
    surfaceContainerLowest = VybeVoidBlack,
    surfaceContainerLow = VybeObsidian,
    surfaceContainer = VybeMidnight,
    surfaceContainerHigh = VybeSurfaceElevated,
    surfaceContainerHighest = VybeSurfaceHigh,
    outline = VybeGlassBorder,
    outlineVariant = ColorTokens.SubtleDivider,
    error = VybeErrorRose,
    onError = VybeTextPrimary
)

private object ColorTokens {
    val CyanContainer = androidx.compose.ui.graphics.Color(0xFF0B3542)
    val SubtleDivider = androidx.compose.ui.graphics.Color(0x18FFFFFF)
}

val VybeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VYBETheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VybeDarkColorScheme,
        typography = VybeTypography,
        shapes = VybeShapes,
        content = content
    )
}
