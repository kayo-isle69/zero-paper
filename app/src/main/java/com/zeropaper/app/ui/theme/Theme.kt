package com.zeropaper.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B4D89),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF001B3E),
    secondary = Color(0xFF4A5D78),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE3F1),
    onSecondaryContainer = Color(0xFF14243B),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE6EAF0),
    onSurfaceVariant = Color(0xFF434852)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF003063),
    primaryContainer = Color(0xFF0E396D),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFFB5C4DB),
    onSecondary = Color(0xFF1F3047),
    secondaryContainer = Color(0xFF35465F),
    onSecondaryContainer = Color(0xFFDCE3F1),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF282C34),
    onSurfaceVariant = Color(0xFFC3C7D0)
)

@Composable
fun ZeroPaperTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
