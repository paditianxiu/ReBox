package me.padi.rebox.ui.theme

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

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFB7C8FF),
    onPrimary = Color(0xFF112E5B),
    primaryContainer = Color(0xFF30466F),
    onPrimaryContainer = Color(0xFFDCE2FF),
    secondary = Color(0xFFBFC6DC),
    tertiary = Color(0xFFE4BAD8),
    surface = Color(0xFF111318),
    surfaceVariant = Color(0xFF44474F)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF49618C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E2FF),
    onPrimaryContainer = Color(0xFF001A41),
    secondary = Color(0xFF5A6070),
    tertiary = Color(0xFF77536E),
    surface = Color(0xFFF9F9FF),
    surfaceVariant = Color(0xFFE1E2EC)
)

@Composable
fun ReBoxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
