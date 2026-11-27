package ao.ceramica.ocorrencias.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ao.ceramica.ocorrencias.R

/** Brand colours from ceramicapreferivel.com, as in the prototype. */
object Palette {
    val primary = Color(0xFF9A5200)
    val primaryContainer = Color(0xFFF7941E)
    val selected = Color(0xFFFDE3C2)
    val surface = Color(0xFFFBF9F6)
    val surface1 = Color(0xFFF4F0EA)
    val surface2 = Color(0xFFECE6DD)
    val ink = Color(0xFF1D1E21)
    val inkVariant = Color(0xFF57554F)
    val outline = Color(0xFFD6CEC2)
    val fieldOutline = Color(0xFFB9B0A3)
    val open = Color(0xFFA8231B)
    val openContainer = Color(0xFFFBE3DF)
    val openBorder = Color(0xFFF1C3BC)
    val done = Color(0xFF1D6A39)
    val doneContainer = Color(0xFFDCEFE2)
    val card = Color.White
}

/** Archivo, condensed and bold, for headings. */
@OptIn(ExperimentalTextApi::class)
val Display = FontFamily(
    Font(
        R.font.archivo, FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700), FontVariation.width(84f)),
    ),
)

private val colors = lightColorScheme(
    primary = Palette.primary,
    onPrimary = Color.White,
    primaryContainer = Palette.primaryContainer,
    onPrimaryContainer = Palette.ink,
    secondaryContainer = Palette.selected,
    onSecondaryContainer = Palette.ink,
    background = Palette.surface,
    onBackground = Palette.ink,
    surface = Palette.surface,
    onSurface = Palette.ink,
    onSurfaceVariant = Palette.inkVariant,
    surfaceContainer = Palette.surface1,
    surfaceContainerHigh = Palette.surface2,
    surfaceContainerHighest = Palette.surface2,
    surfaceContainerLow = Palette.surface1,
    outline = Palette.fieldOutline,
    outlineVariant = Palette.outline,
    error = Palette.open,
    errorContainer = Palette.openContainer,
    inverseSurface = Color(0xFF35363A),
    inverseOnSurface = Color(0xFFF5F2ED),
)

private val type = Typography().run {
    copy(
        headlineSmall = TextStyle(fontFamily = Display, fontSize = 28.sp, lineHeight = 31.sp),
        titleLarge = TextStyle(fontFamily = Display, fontSize = 22.sp, lineHeight = 26.sp),
    )
}

@Composable
fun OcorrenciasTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
