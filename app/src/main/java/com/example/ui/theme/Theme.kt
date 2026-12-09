package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = SlateInk,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE5F1),
    onPrimaryContainer = SlateInkDeep,
    secondary = BurnishedBrass,
    onSecondary = Color.White,
    secondaryContainer = BurnishedBrassSoft,
    onSecondaryContainer = BurnishedBrassDarkText,
    tertiary = EmeraldConfirm,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldSoft,
    onTertiaryContainer = Color(0xFF0B3D2A),
    background = AlabasterCanvas,
    onBackground = CharcoalText,
    surface = PaperElevated,
    onSurface = CharcoalText,
    surfaceVariant = WarmStone,
    onSurfaceVariant = MutedSlateText,
    surfaceContainerLowest = PaperElevated,
    surfaceContainerLow = Color(0xFFFAF8F4),
    surfaceContainer = WarmStone,
    surfaceContainerHigh = WarmStoneHigh,
    surfaceContainerHighest = Color(0xFFDDD6C9),
    outline = WarmHairline,
    outlineVariant = Color(0xFFE7E2D8),
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonSoft,
    onErrorContainer = Color(0xFF7A271A)
)

private val DarkColorScheme = darkColorScheme(
    primary = ChampagneGold,
    onPrimary = Color(0xFF211402),
    primaryContainer = DarkNavyPrimaryContainer,
    onPrimaryContainer = DarkNavyOnPrimaryContainer,
    secondary = Color(0xFFCBB89D),
    onSecondary = Color(0xFF292013),
    secondaryContainer = ChampagneGoldContainer,
    onSecondaryContainer = ChampagneGoldOnContainer,
    tertiary = Color(0xFF6CE9A6),
    onTertiary = Color(0xFF043820),
    tertiaryContainer = Color(0xFF10452E),
    onTertiaryContainer = Color(0xFFD1FADF),
    background = ObsidianCanvas,
    onBackground = IvoryText,
    surface = ObsidianSurface,
    onSurface = IvoryText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = SilverSlateText,
    surfaceContainerLowest = Color(0xFF090D13),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = Color(0xFF192230),
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = Color(0xFF253143),
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF1F2A3B),
    error = DarkError,
    onError = Color(0xFF470C07),
    errorContainer = DarkErrorContainer,
    onErrorContainer = Color(0xFFFECDCA)
)

val MdShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MdAssistantTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = MdShapes,
        content = content
    )
}
