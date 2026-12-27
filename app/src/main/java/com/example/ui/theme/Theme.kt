package com.example.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Immutable
data class StatusColors(
    val on: Color = StatusEmerald,
    val onContainer: Color = StatusEmeraldContainer,
    val off: Color = StatusSlate,
    val offContainer: Color = StatusSlateContainer,
    val warning: Color = StatusAmber,
    val warningContainer: Color = StatusAmberContainer,
    val danger: Color = StatusCoral,
    val dangerContainer: Color = StatusCoralContainer,
    val secondaryAccent: Color = MutedIndigo,
    val secondaryAccentContainer: Color = MutedIndigoContainer,
    val mutedText: Color = TextMuted,
    val cardBorder: Color = HairlineBorder,
    val subtleBorder: Color = HairlineBorder,
    val overlaySurface: Color = OverlaySurface,
    val overlayBorder: Color = OverlayBorder,
)

val LocalStatusColors = staticCompositionLocalOf { StatusColors() }

/**
 * True when the user enabled Android's "Remove animations" setting
 * (ANIMATOR_DURATION_SCALE == 0). Decorative animations should pause when true.
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

private val DarkUtilityColorScheme = darkColorScheme(
    primary = CyanTeal,
    onPrimary = OnCyanTeal,
    primaryContainer = CyanTealContainer,
    onPrimaryContainer = CyanTealBright,
    secondary = MutedIndigo,
    onSecondary = ObsidianCanvas,
    secondaryContainer = MutedIndigoContainer,
    onSecondaryContainer = MutedIndigo,
    tertiary = StatusAmber,
    onTertiary = ObsidianCanvas,
    tertiaryContainer = StatusAmberContainer,
    onTertiaryContainer = StatusAmber,
    background = ObsidianCanvas,
    onBackground = TextPrimary,
    surface = ObsidianCanvas,
    onSurface = TextPrimary,
    surfaceVariant = SoftCharcoal,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = ElevatedSlate,
    surfaceContainer = ElevatedSlate,
    surfaceContainerHigh = SoftCharcoal,
    surfaceContainerHighest = HairlineBorder,
    outline = HairlineBorder,
    outlineVariant = HairlineBorder,
    error = StatusCoral,
    onError = ObsidianCanvas,
    errorContainer = StatusCoralContainer,
    onErrorContainer = StatusCoral,
)

// Radii: Card 20dp, inner controls/buttons 14dp, pills 50%
private val MyGoodLockShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun MyGoodLockTheme(
    followWallpaperAccent: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = if (followWallpaperAccent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context).copy(
            background = ObsidianCanvas,
            surface = ObsidianCanvas,
            surfaceContainerLowest = ObsidianCanvas,
            surfaceContainerLow = ElevatedSlate,
            surfaceContainer = ElevatedSlate,
            surfaceContainerHigh = SoftCharcoal,
            outline = HairlineBorder,
        )
    } else {
        DarkUtilityColorScheme
    }

    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    CompositionLocalProvider(
        LocalStatusColors provides StatusColors(),
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MyGoodLockTypography,
            shapes = MyGoodLockShapes,
            content = content,
        )
    }
}
