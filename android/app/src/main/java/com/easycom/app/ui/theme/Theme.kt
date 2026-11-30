package com.easycom.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val EasyComLightColors = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color.White,
    secondary = Color(0xFF00897B),
    onSecondary = Color.White,
    error = Color(0xFFD32F2F),
    onError = Color.White,
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF111827),
    surface = Color.White,
    onSurface = Color(0xFF111827)
)

@Composable
fun EasyComTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = EasyComLightColors,
        content = content
    )
}
