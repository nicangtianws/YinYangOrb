package top.himenosena.yinyangorb.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 配色取自 doc/img/reimu01.png（红白巫女服 + 暖白纸色 + 深墨）
private val ReimuRed = Color(0xFF9B1B1B)
private val ReimuRedContainer = Color(0xFFFFDAD6)
private val ReimuOnRedContainer = Color(0xFF410002)
private val WarmGold = Color(0xFF7A5A2E)
private val WarmGoldContainer = Color(0xFFFFDDB0)
private val PlumTertiary = Color(0xFF8C4A60)
private val PaperBackground = Color(0xFFFFF8F5)
private val InkText = Color(0xFF221A18)
private val InkVariant = Color(0xFF524341)
private val OutlineWarm = Color(0xFF857371)

private val LightColors = lightColorScheme(
    primary = ReimuRed,
    onPrimary = Color.White,
    primaryContainer = ReimuRedContainer,
    onPrimaryContainer = ReimuOnRedContainer,
    secondary = WarmGold,
    onSecondary = Color.White,
    secondaryContainer = WarmGoldContainer,
    onSecondaryContainer = Color(0xFF2A1800),
    tertiary = PlumTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD9E1),
    onTertiaryContainer = Color(0xFF3B071E),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = ReimuOnRedContainer,
    background = PaperBackground,
    onBackground = InkText,
    surface = PaperBackground,
    onSurface = InkText,
    surfaceVariant = Color(0xFFF5DDD9),
    onSurfaceVariant = InkVariant,
    outline = OutlineWarm,
    outlineVariant = Color(0xFFD8C2BE),
    scrim = Color.Black
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB3AC),
    onPrimary = Color(0xFF690005),
    primaryContainer = Color(0xFF8E1515),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFE6BE8A),
    onSecondary = Color(0xFF412D00),
    secondaryContainer = Color(0xFF5B4215),
    onSecondaryContainer = Color(0xFFFFDDB0),
    tertiary = Color(0xFFFFB0C8),
    onTertiary = Color(0xFF53172E),
    tertiaryContainer = Color(0xFF6E2F46),
    onTertiaryContainer = Color(0xFFFFD9E1),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF1A1110),
    onBackground = Color(0xFFF1DFDC),
    surface = Color(0xFF1A1110),
    onSurface = Color(0xFFF1DFDC),
    surfaceVariant = Color(0xFF524341),
    onSurfaceVariant = Color(0xFFD8C2BE),
    outline = Color(0xFFA08C89),
    outlineVariant = Color(0xFF524341),
    scrim = Color.Black
)

@Composable
fun YinYangOrbTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        content = content
    )
}
