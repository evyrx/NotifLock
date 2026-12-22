@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.evyrx.NotifLock

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Composable
fun isDarkTheme(settings: UiSettings): Boolean = when (settings.mode) {
    UiSettings.MODE_LIGHT -> false
    UiSettings.MODE_DARK -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun NotifLockTheme(settings: UiSettings, content: @Composable () -> Unit) {
    val dark = isDarkTheme(settings)
    val context = LocalContext.current
    val base = when {
        settings.dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        settings.palette == Palettes.CUSTOM -> Palettes.scheme(Palettes.fromColor(settings.customColor), dark)
        else -> Palettes.scheme(Palettes.list[settings.palette.coerceIn(0, Palettes.list.lastIndex)], dark)
    }
    val scheme = if (dark && settings.pureBlack) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceDim = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF121212),
            surfaceContainerHigh = Color(0xFF1A1A1A),
            surfaceContainerHighest = Color(0xFF222222),
        )
    } else {
        base
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
