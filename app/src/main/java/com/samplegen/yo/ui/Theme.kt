package com.samplegen.yo.ui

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

private val Dark = darkColorScheme(
    primary = Color(0xFF8BE9C0), onPrimary = Color(0xFF00382A),
    secondary = Color(0xFFB7A6FF), tertiary = Color(0xFFFFC98B),
    background = Color(0xFF121316), surface = Color(0xFF121316),
)
private val Light = lightColorScheme(primary = Color(0xFF006C51), secondary = Color(0xFF5B4BB7), tertiary = Color(0xFF8A5100))

@Composable
fun SampleGenTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
