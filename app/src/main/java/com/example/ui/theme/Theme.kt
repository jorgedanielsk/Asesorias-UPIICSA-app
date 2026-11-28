package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalIsDarkTheme = staticCompositionLocalOf { false }

private val UpiicsaLightColorScheme = lightColorScheme(
    primary = VinoIpn,
    onPrimary = Color.White,
    primaryContainer = VinoIpnContainer,
    onPrimaryContainer = OnVinoIpnContainer,
    secondary = VerdeUpiicsa,
    onSecondary = Color.White,
    secondaryContainer = VerdeUpiicsaContainer,
    onSecondaryContainer = OnVerdeUpiicsaContainer,
    tertiary = VinoIpnLight,
    onTertiary = Color.White,
    background = CleanSurfaceLight,
    onBackground = GraphiteText,
    surface = CardWhite,
    onSurface = GraphiteText,
    surfaceVariant = Color(0xFFEDF0F5),
    onSurfaceVariant = SlateSecondary,
    outline = BorderLight,
    error = SlotOccupiedRed,
    onError = Color.White,
    errorContainer = SlotOccupiedRedSoft,
    onErrorContainer = SlotOccupiedRed
)

private val UpiicsaDarkColorScheme = darkColorScheme(
    primary = Color(0xFFD94C68),
    onPrimary = Color.White,
    primaryContainer = VinoIpnDark,
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFF28B46B),
    onSecondary = Color(0xFF002410),
    secondaryContainer = Color(0xFF083D22),
    onSecondaryContainer = Color(0xFFA7F3C9),
    tertiary = VinoIpn,
    onTertiary = Color.White,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3B0909),
    errorContainer = SlotOccupiedRedDarkBg,
    onErrorContainer = Color(0xFFFFB4B4)
)

val UpiicsaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun UpiicsaAsesoriasTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) UpiicsaDarkColorScheme else UpiicsaLightColorScheme

    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = UpiicsaShapes,
            content = content
        )
    }
}
