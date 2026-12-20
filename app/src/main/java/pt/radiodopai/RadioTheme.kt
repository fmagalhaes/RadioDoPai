package pt.radiodopai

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

private val lightRadioColors = lightColorScheme(
    primary = Color(0xFF245E50),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9EDDC),
    onPrimaryContainer = Color(0xFF103C36),
    secondary = Color(0xFF46625A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDAE8DA),
    onSecondaryContainer = Color(0xFF103C36),
    tertiary = Color(0xFF83531F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDCB6),
    onTertiaryContainer = Color(0xFF422B0D),
    background = Color(0xFFFAF5E9),
    onBackground = Color(0xFF19201C),
    surface = Color(0xFFFAF5E9),
    onSurface = Color(0xFF19201C),
    onSurfaceVariant = Color(0xFF46625A),
    surfaceVariant = Color(0xFFDAE4D9),
    surfaceTint = Color(0xFF245E50),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5EFE3),
    surfaceContainer = Color(0xFFF0EADD),
    surfaceContainerHigh = Color(0xFFE9E3D7),
    surfaceContainerHighest = Color(0xFFE3DDD1),
    surfaceDim = Color(0xFFDED8CC),
    surfaceBright = Color(0xFFFAF5E9),
    outline = Color(0xFF687D73),
    outlineVariant = Color(0xFFBBCDBF),
    inverseSurface = Color(0xFF2D3630),
    inverseOnSurface = Color(0xFFEFF3ED),
    inversePrimary = Color(0xFFA8D6C1),
    error = Color(0xFF97391D),
    onError = Color.White,
    errorContainer = Color(0xFFF9E2D2),
    onErrorContainer = Color(0xFF72280F)
)

private val darkRadioColors = darkColorScheme(
    primary = Color(0xFFA8D6C1),
    onPrimary = Color(0xFF103C36),
    primaryContainer = Color(0xFF245E50),
    onPrimaryContainer = Color(0xFFC9EDDC),
    secondary = Color(0xFFB7CDBF),
    onSecondary = Color(0xFF233F35),
    secondaryContainer = Color(0xFF364D42),
    onSecondaryContainer = Color(0xFFDAE8DA),
    tertiary = Color(0xFFF4C181),
    onTertiary = Color(0xFF422B0D),
    tertiaryContainer = Color(0xFF644019),
    onTertiaryContainer = Color(0xFFFFDCB6),
    background = Color(0xFF141A16),
    onBackground = Color(0xFFE0E7DF),
    surface = Color(0xFF141A16),
    onSurface = Color(0xFFE0E7DF),
    surfaceVariant = Color(0xFF414D45),
    onSurfaceVariant = Color(0xFFC1CEC2),
    surfaceTint = Color(0xFFA8D6C1),
    surfaceContainerLowest = Color(0xFF0F1511),
    surfaceContainerLow = Color(0xFF1C241E),
    surfaceContainer = Color(0xFF202923),
    surfaceContainerHigh = Color(0xFF29322B),
    surfaceContainerHighest = Color(0xFF343E35),
    surfaceDim = Color(0xFF141A16),
    surfaceBright = Color(0xFF3B453D),
    outline = Color(0xFF8A9B8F),
    outlineVariant = Color(0xFF414D45),
    inverseSurface = Color(0xFFE0E7DF),
    inverseOnSurface = Color(0xFF2D3630),
    inversePrimary = Color(0xFF245E50),
    error = Color(0xFFFFB59A),
    onError = Color(0xFF58200D),
    errorContainer = Color(0xFF742C12),
    onErrorContainer = Color(0xFFFFDBC9)
)

@Composable
fun RadioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkRadioColors
        else -> lightRadioColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
