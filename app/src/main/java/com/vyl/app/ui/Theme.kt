package com.vyl.app.ui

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
import com.vyl.app.R

enum class ThemeMode { SYSTEM, LIGHT, DARK }

object VylColors {
    /** One accent used for brand, outgoing bubbles and primary actions. */
    val Accent = Color(0xFF0F766E)
    val AccentDark = Color(0xFF6FDBC8)
    val Online = Color(0xFF22A06B)
    val Offline = Color(0xFF98A2A8)
    val Danger = Color(0xFFC8403A)
    val Success = Color(0xFF22A06B)

    /** Muted, even avatars: flat colour beats a rainbow gradient for a calm UI. */
    val AvatarPalette = listOf(
        Color(0xFF3D6B8C), Color(0xFF6B5B95), Color(0xFF8C5A3D),
        Color(0xFF3D8C6B), Color(0xFF8C3D5A), Color(0xFF5A6B8C),
    )

    fun avatarColorFor(seed: String): Color =
        AvatarPalette[(seed.hashCode() and Int.MAX_VALUE) % AvatarPalette.size]
}

val InterFamily = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
)

private val LightScheme = lightColorScheme(
    primary = VylColors.Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F1EC),
    onPrimaryContainer = Color(0xFF04352F),
    secondary = Color(0xFF516267),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E9EA),
    onSecondaryContainer = Color(0xFF14181A),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF111618),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111618),
    surfaceVariant = Color(0xFFF3F5F5),
    onSurfaceVariant = Color(0xFF5C696E),
    outline = Color(0xFFE1E5E7),
    outlineVariant = Color(0xFFEDF0F1),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

private val DarkScheme = darkColorScheme(
    primary = VylColors.AccentDark,
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF0C4A41),
    onPrimaryContainer = Color(0xFFA9F2E4),
    secondary = Color(0xFFB4C4C8),
    onSecondary = Color(0xFF1E2A2D),
    secondaryContainer = Color(0xFF2A3639),
    onSecondaryContainer = Color(0xFFE1E9EA),
    background = Color(0xFF0C0F10),
    onBackground = Color(0xFFE9EDEE),
    surface = Color(0xFF121617),
    onSurface = Color(0xFFE9EDEE),
    surfaceVariant = Color(0xFF1B2123),
    onSurfaceVariant = Color(0xFF9AA6AB),
    outline = Color(0xFF2A3235),
    outlineVariant = Color(0xFF1F2628),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

private val VylTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = InterFamily, fontSize = 32.sp, lineHeight = 38.sp,
        fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFamily, fontSize = 26.sp, lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = InterFamily, fontSize = 21.sp, lineHeight = 27.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InterFamily, fontSize = 19.sp, lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(
        fontFamily = InterFamily, fontSize = 15.sp, lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontFamily = InterFamily, fontSize = 11.sp, lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

private val VylShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun VylTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = VylTypography,
        shapes = VylShapes,
        content = content,
    )
}
