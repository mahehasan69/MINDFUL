package com.mindful.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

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

private val ColorOnDark = androidx.compose.ui.graphics.Color(0xFFF5F5F7)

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
