package com.northcorp.casereviewer.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF123B5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4E4F4),
    onPrimaryContainer = Color(0xFF061C2E),
    secondary = Color(0xFF226B66),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC9EBE7),
    onSecondaryContainer = Color(0xFF05201E),
    tertiary = Color(0xFF6A4E9A),
    onTertiary = Color.White,
    background = Color(0xFFF5F7FA),
    onBackground = Color(0xFF151C22),
    surface = Color.White,
    onSurface = Color(0xFF151C22),
    surfaceVariant = Color(0xFFE7EDF4),
    onSurfaceVariant = Color(0xFF46525E),
    outline = Color(0xFF8A97A5),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9FCCF2),
    onPrimary = Color(0xFF05233B),
    primaryContainer = Color(0xFF1B3F5C),
    onPrimaryContainer = Color(0xFFD4E4F4),
    secondary = Color(0xFF8FD4CE),
    onSecondary = Color(0xFF06201E),
    secondaryContainer = Color(0xFF1E4A47),
    onSecondaryContainer = Color(0xFFC9EBE7),
    tertiary = Color(0xFFCFBCF5),
    onTertiary = Color(0xFF33204F),
    background = Color(0xFF0D1319),
    onBackground = Color(0xFFE1E6EC),
    surface = Color(0xFF141C24),
    onSurface = Color(0xFFE1E6EC),
    surfaceVariant = Color(0xFF222F3C),
    onSurfaceVariant = Color(0xFFB8C4D0),
    outline = Color(0xFF8896A5),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

@Composable
fun CaseReviewerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = CaseReviewerTypography,
        content = content,
    )
}
