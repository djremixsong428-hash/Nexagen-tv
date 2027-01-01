package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme

private val NextGenM3Scheme = darkColorScheme(
    primary = BrandCoralRed,
    onPrimary = TextPrimary,
    secondary = EpgProgressBlue,
    onSecondary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = CardSlate,
    onSurface = TextPrimary,
    surfaceVariant = PillSecondaryBg,
    onSurfaceVariant = TextSecondary,
    outline = CardBorderSubtle
)

private val NextGenTvScheme = tvDarkColorScheme(
    primary = BrandCoralRed,
    onPrimary = TextPrimary,
    secondary = EpgProgressBlue,
    onSecondary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = CardSlate,
    onSurface = TextPrimary,
    surfaceVariant = PillSecondaryBg,
    onSurfaceVariant = TextSecondary,
    border = CardBorderSubtle
)

@Composable
fun NextGenTVTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NextGenM3Scheme,
        typography = NextGenTypography
    ) {
        TvMaterialTheme(
            colorScheme = NextGenTvScheme,
            content = content
        )
    }
}
