package io.github.deedtm.omniterm.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class SemanticColors(
    val critical: Color,
    val criticalContainer: Color,
    val behind: Color,
    val behindContainer: Color,
    val onTrack: Color,
    val onTrackContainer: Color,
    val ahead: Color,
    val aheadContainer: Color,
    val completed: Color,
    val completedContainer: Color,
)

private val LightSemanticColors = SemanticColors(
    critical = Color(0xFFB33A2E),
    criticalContainer = Color(0xFFFFE1DD),
    behind = Color(0xFF946200),
    behindContainer = Color(0xFFFFEFC9),
    onTrack = Color(0xFF0E6F73),
    onTrackContainer = Color(0xFFD5F2F0),
    ahead = Color(0xFF1F6E52),
    aheadContainer = Color(0xFFD4F4E5),
    completed = Color(0xFF535D6B),
    completedContainer = Color(0xFFE7EBF0),
)

private val DarkSemanticColors = SemanticColors(
    critical = Color(0xFFFFB4AB),
    criticalContainer = Color(0xFF57211C),
    behind = Color(0xFFFFD18A),
    behindContainer = Color(0xFF473108),
    onTrack = Color(0xFF83D7D9),
    onTrackContainer = Color(0xFF103E40),
    ahead = Color(0xFF8BDAB4),
    aheadContainer = Color(0xFF13402F),
    completed = Color(0xFFB9C2CE),
    completedContainer = Color(0xFF282F3A),
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFC4C0FF),
    onPrimary = Color(0xFF1F1A70),
    primaryContainer = Color(0xFF37338C),
    onPrimaryContainer = Color(0xFFE4E1FF),
    secondary = Color(0xFF7AD8EB),
    onSecondary = Color(0xFF003641),
    secondaryContainer = Color(0xFF004E5D),
    onSecondaryContainer = Color(0xFFB5F0FF),
    tertiary = Color(0xFFFFB0CC),
    onTertiary = Color(0xFF5A1134),
    tertiaryContainer = Color(0xFF78284B),
    onTertiaryContainer = Color(0xFFFFD8E5),
    background = Color(0xFF0D0F16),
    surface = Color(0xFF0D0F16),
    surfaceContainerLowest = Color(0xFF080A0F),
    surfaceContainerLow = Color(0xFF181C28),
    surfaceContainer = Color(0xFF202535),
    surfaceContainerHigh = Color(0xFF2A3044),
    surfaceVariant = Color(0xFF252B3C),
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF4B47C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E0FF),
    onPrimaryContainer = Color(0xFF140D66),
    secondary = Color(0xFF00697B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB7EEFF),
    onSecondaryContainer = Color(0xFF001F26),
    tertiary = Color(0xFF9C3D63),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD9E5),
    onTertiaryContainer = Color(0xFF3D001E),
    background = Color(0xFFF3F4FA),
    surface = Color(0xFFF3F4FA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFE9ECF6),
    surfaceContainerHigh = Color(0xFFDFE3F2),
    surfaceVariant = Color(0xFFE3E7F4),
)

private val OmniTermTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 23.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
)

private val OmniTermShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun OmniTermTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val semantics = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSemanticColors provides semantics) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OmniTermTypography,
            shapes = OmniTermShapes,
            content = content,
        )
    }
}
