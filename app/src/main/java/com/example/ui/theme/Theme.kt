package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColorScheme = lightColorScheme(
    primary = BelottoBluePrimary,
    onPrimary = SurfaceLight,
    primaryContainer = BelottoCyanLight,
    onPrimaryContainer = BelottoBlueDark,
    secondary = BelottoCyanAccent,
    onSecondary = SurfaceLight,
    secondaryContainer = BelottoCyanLight,
    onSecondaryContainer = BelottoBlueDark,
    tertiary = BelottoSlateDark,
    onTertiary = SurfaceLight,
    background = BackgroundLight,
    onBackground = BelottoSlateDark,
    surface = SurfaceLight,
    onSurface = BelottoSlateDark,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = BelottoSlateDark,
    outline = OutlineLight
)

@Composable
fun BelottoTechTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = LightColorScheme // Dedicated light brand theme per user request

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = true
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
