package com.mindful.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ColorOnDark = Color(0xFFF5F5F7)

private val MindfulDarkColorScheme = darkColorScheme(
    primary = Purple80,
    onPrimary = IOSBackground,
    secondary = Pink80,
    onSecondary = IOSBackground,
    tertiary = PurpleGrey80,
    background = IOSBackground,
    onBackground = ColorOnDark,
    surface = IOSSurface,
    onSurface = ColorOnDark,
    surfaceVariant = IOSSurfaceElevated,
    onSurfaceVariant = PurpleGrey80,
    outline = IOSSeparator
)

@Composable
fun MINDFULTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MindfulDarkColorScheme,
        typography = Typography,
        content = content
    )
}
