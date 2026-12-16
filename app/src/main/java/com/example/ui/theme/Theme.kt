package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

val CairoFontFamily = FontFamily(
    Font(R.font.cairo, FontWeight.Normal),
    Font(R.font.cairo, FontWeight.Medium),
    Font(R.font.cairo, FontWeight.SemiBold),
    Font(R.font.cairo, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

// Exact warm industrial palette preserved from the original application
val PtwLightBg = Color(0xFFF3F1EC)
val PtwLightSurface = Color(0xFFFFFFFF)
val PtwLightSurfaceVariant = Color(0xFFEBE8E1)
val PtwLightText = Color(0xFF1D2A33)
val PtwLightMuted = Color(0xFF5D6B75)
val PtwLightAccent = Color(0xFFC2410C)
val PtwLightBorder = Color(0xFFD6D2C8)

val PtwDarkBg = Color(0xFF141A1F)
val PtwDarkSurface = Color(0xFF1E272E)
val PtwDarkSurfaceVariant = Color(0xFF26323B)
val PtwDarkText = Color(0xFFE8ECEE)
val PtwDarkMuted = Color(0xFF9AA7B0)
val PtwDarkAccent = Color(0xFFFB923C)
val PtwDarkBorder = Color(0xFF33414B)

val PtwOkGreen = Color(0xFF15803D)
val PtwBadRed = Color(0xFFB91C1C)
val PtwWarnAmber = Color(0xFFB45309)

private val LightColors = lightColorScheme(
    primary = PtwLightAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFEDD5),
    onPrimaryContainer = Color(0xFF7C2D12),
    secondary = Color(0xFF315B80),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0ECF6),
    onSecondaryContainer = Color(0xFF182D40),
    background = PtwLightBg,
    onBackground = PtwLightText,
    surface = PtwLightSurface,
    onSurface = PtwLightText,
    surfaceVariant = PtwLightSurfaceVariant,
    onSurfaceVariant = PtwLightMuted,
    outline = PtwLightBorder,
    outlineVariant = Color(0xFFE4E0D8),
    error = PtwBadRed,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = PtwDarkAccent,
    onPrimary = Color(0xFF281002),
    primaryContainer = Color(0xFF5A2207),
    onPrimaryContainer = Color(0xFFFFDDB8),
    secondary = Color(0xFF7CB4E3),
    onSecondary = Color(0xFF0E2336),
    secondaryContainer = Color(0xFF223C54),
    onSecondaryContainer = Color(0xFFD5E9FA),
    background = PtwDarkBg,
    onBackground = PtwDarkText,
    surface = PtwDarkSurface,
    onSurface = PtwDarkText,
    surfaceVariant = PtwDarkSurfaceVariant,
    onSurfaceVariant = PtwDarkMuted,
    outline = PtwDarkBorder,
    outlineVariant = Color(0xFF2A363F),
    error = Color(0xFFEF4444),
    onError = Color.White
)

val PtwTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = CairoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

val PtwShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

@Composable
fun PtwTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = PtwTypography,
        shapes = PtwShapes,
        content = content
    )
}
