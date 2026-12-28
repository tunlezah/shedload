package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The smallest a main button may be, for dusty hands. */
val MainButtonHeight = 64.dp
val SmallestTarget = 56.dp

// One accent, safety orange. Everything else is neutral, so that photos supply the colour.
private val light = lightColorScheme(
    primary = Color(0xFFB03A00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB03A00),
    onPrimaryContainer = Color.White,
    inversePrimary = Color(0xFFFF8A4C),
    secondaryContainer = Color(0xFFE7E3DF),
    onSecondaryContainer = Color(0xFF1C1A18),
    background = Color(0xFFFBF9F7),
    onBackground = Color(0xFF1C1A18),
    surface = Color(0xFFFBF9F7),
    onSurface = Color(0xFF1C1A18),
    surfaceVariant = Color(0xFFE7E3DF),
    onSurfaceVariant = Color(0xFF4A4541),
    surfaceContainer = Color(0xFFF1EEEA),
    surfaceContainerHigh = Color(0xFFEBE7E3),
    surfaceContainerHighest = Color(0xFFE7E3DF),
    outline = Color(0xFF7A746E),
)

private val dark = darkColorScheme(
    primary = Color(0xFFFF8A4C),
    onPrimary = Color(0xFF2B0E00),
    primaryContainer = Color(0xFFFF8A4C),
    onPrimaryContainer = Color(0xFF2B0E00),
    inversePrimary = Color(0xFFB03A00),
    secondaryContainer = Color(0xFF3A3632),
    onSecondaryContainer = Color(0xFFF3EFEB),
    background = Color(0xFF141210),
    onBackground = Color(0xFFF3EFEB),
    surface = Color(0xFF141210),
    onSurface = Color(0xFFF3EFEB),
    surfaceVariant = Color(0xFF3A3632),
    onSurfaceVariant = Color(0xFFD3CCC5),
    surfaceContainer = Color(0xFF211E1B),
    surfaceContainerHigh = Color(0xFF2B2824),
    surfaceContainerHighest = Color(0xFF36322E),
    outline = Color(0xFF9D968F),
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

private val typography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontWeight = FontWeight.ExtraBold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Bold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.Bold),
    )
}

@Composable
fun ShedloadTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = if (darkTheme) dark else light,
        motionScheme = MotionScheme.expressive(),
        shapes = shapes,
        typography = typography,
        content = content,
    )
}
