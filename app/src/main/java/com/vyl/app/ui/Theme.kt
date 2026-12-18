package com.vyl.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object VylColors {
    val Teal = Color(0xFF00BFA6)
    val DeepTeal = Color(0xFF0798B8)
    val Violet = Color(0xFF6D5DF6)
    val Ink = Color(0xFF0B0D10)
    val Paper = Color(0xFFFAFAF7)

    val BrandBrush: Brush
        get() = Brush.linearGradient(listOf(Teal, DeepTeal, Violet))

    val AvatarBrushes: List<Brush> = listOf(
        Brush.linearGradient(listOf(Color(0xFF00BFA6), Color(0xFF0798B8))),
        Brush.linearGradient(listOf(Color(0xFF6D5DF6), Color(0xFF9B5DE5))),
        Brush.linearGradient(listOf(Color(0xFFF15BB5), Color(0xFF9B5DE5))),
        Brush.linearGradient(listOf(Color(0xFFF4A950), Color(0xFFF15BB5))),
        Brush.linearGradient(listOf(Color(0xFF00C2A8), Color(0xFF0E7C86))),
        Brush.linearGradient(listOf(Color(0xFF5E60CE), Color(0xFF0798B8))),
    )

    fun avatarBrushFor(seed: String): Brush =
        AvatarBrushes[(seed.hashCode() and Int.MAX_VALUE) % AvatarBrushes.size]
}

private val LightScheme = lightColorScheme(
    primary = Color(0xFF008074),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8F5EF),
    onPrimaryContainer = Color(0xFF00332C),
    secondary = Color(0xFF6558D3),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6E2FF),
    onSecondaryContainer = Color(0xFF241B63),
    background = VylColors.Paper,
    onBackground = Color(0xFF14181D),
    surface = Color.White,
    onSurface = Color(0xFF14181D),
    surfaceVariant = Color(0xFFEDF2EF),
    onSurfaceVariant = Color(0xFF5B6670),
    outline = Color(0xFFC9D2CC),
    error = Color(0xFFD64541),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF3DDCC4),
    onPrimary = Color(0xFF00312A),
    primaryContainer = Color(0xFF0B3D36),
    onPrimaryContainer = Color(0xFFA7F3E6),
    secondary = Color(0xFFB7AFFF),
    onSecondary = Color(0xFF241B63),
    secondaryContainer = Color(0xFF332C66),
    onSecondaryContainer = Color(0xFFE4DFFF),
    background = VylColors.Ink,
    onBackground = Color(0xFFF2F4F3),
    surface = Color(0xFF15181D),
    onSurface = Color(0xFFF2F4F3),
    surfaceVariant = Color(0xFF20252C),
    onSurfaceVariant = Color(0xFFA7B0B8),
    outline = Color(0xFF39414A),
    error = Color(0xFFFF8A80),
)

private val VylTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

private val VylShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun VylTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = VylTypography,
        shapes = VylShapes,
        content = content,
    )
}
