package ie.setu.aircatcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Chelsea blue, sampled from the app icon background (also @color/brand_blue in XML). */
val BrandBlue = Color(0xFF044795)
val BrandBlueDark = Color(0xFF02305F)
val BrandBlueLight = Color(0xFFD6E3F5)

private val colors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = BrandBlueLight,
    onPrimaryContainer = BrandBlueDark,
    secondary = BrandBlueDark,
    onSecondary = Color.White,
    background = Color(0xFFF5F8FC),
    surface = Color.White,
)

@Composable
fun AirCatcherTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
