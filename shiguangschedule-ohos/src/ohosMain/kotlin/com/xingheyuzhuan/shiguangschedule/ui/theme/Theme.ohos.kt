package com.xingheyuzhuan.shiguangschedule.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.xingheyuzhuan.shiguangschedule.data.model.AppThemeMode
import androidx.compose.ui.window.SystemBarProperties
import androidx.compose.ui.window.setWindowLayoutFullScreen
import androidx.compose.ui.window.setWindowSystemBarProperties

@Composable
actual fun rememberSystemDark(): Boolean {
    return isSystemInDarkTheme()
}

@Composable
actual fun rememberColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    customLightPrimary: Color,
    customDarkPrimary: Color
): ColorScheme {
    val seedColor = if (darkTheme) customDarkPrimary else customLightPrimary
    return rememberMaterialKolorScheme(
        darkTheme = darkTheme,
        seedColor = seedColor
    )
}

@Composable
actual fun SetupPlatformThemeEffects(
    colorScheme: ColorScheme,
    darkTheme: Boolean,
    themeMode: AppThemeMode
) {
    val context = LocalContext.current
    LaunchedEffect(darkTheme) {
        setWindowLayoutFullScreen(context, true)
        setWindowSystemBarProperties(
            context,
            SystemBarProperties(
                statusBarColor = "#00000000",
                statusBarContentColor = if (darkTheme) "#FFFFFFFF" else "#FF000000",
            )
        )
    }
}
