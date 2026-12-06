package vn.nongquangvinh.nqvshare.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NQVColors = darkColorScheme(
    primary = Color(0xFFB9C8FF),
    onPrimary = Color(0xFF172449),
    secondary = Color(0xFFD0B8FF),
    tertiary = Color(0xFF8DE4E5),
    background = Color(0xFF0A1022),
    surface = Color(0xFF18213B),
    onBackground = Color(0xFFF5F6FF),
    onSurface = Color(0xFFF5F6FF)
)

@Composable
fun NQVShareTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = NQVColors, content = content)
}
