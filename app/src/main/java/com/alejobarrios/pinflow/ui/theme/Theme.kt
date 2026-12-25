package com.alejobarrios.pinflow.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.alejobarrios.pinflow.domain.model.ThemeMode

val PinFlowDarkColorScheme = darkColorScheme(
    primary = PinFlowDarkPrimary,
    onPrimary = PinFlowDarkOnPrimary,
    primaryContainer = PinFlowDarkPrimaryContainer,
    onPrimaryContainer = PinFlowDarkOnPrimaryContainer,
    secondary = PinFlowDarkSecondary,
    onSecondary = PinFlowDarkOnSecondary,
    secondaryContainer = PinFlowDarkSecondaryContainer,
    onSecondaryContainer = PinFlowDarkOnSecondaryContainer,
    tertiary = PinFlowDarkTertiary,
    onTertiary = PinFlowDarkOnTertiary,
    tertiaryContainer = PinFlowDarkTertiaryContainer,
    onTertiaryContainer = PinFlowDarkOnTertiaryContainer,
    error = PinFlowDarkError,
    onError = PinFlowDarkOnError,
    errorContainer = PinFlowDarkErrorContainer,
    onErrorContainer = PinFlowDarkOnErrorContainer,
    background = PinFlowDarkBackground,
    onBackground = PinFlowDarkOnBackground,
    surface = PinFlowDarkSurface,
    onSurface = PinFlowDarkOnSurface,
    surfaceVariant = PinFlowDarkSurfaceVariant,
    onSurfaceVariant = PinFlowDarkOnSurfaceVariant,
    surfaceDim = PinFlowDarkSurfaceDim,
    surfaceBright = PinFlowDarkSurfaceBright,
    surfaceContainerLowest = PinFlowDarkSurfaceContainerLowest,
    surfaceContainerLow = PinFlowDarkSurfaceContainerLow,
    surfaceContainer = PinFlowDarkSurfaceContainer,
    surfaceContainerHigh = PinFlowDarkSurfaceContainerHigh,
    surfaceContainerHighest = PinFlowDarkSurfaceContainerHighest,
    outline = PinFlowDarkOutline,
    outlineVariant = PinFlowDarkOutlineVariant,
    inverseSurface = PinFlowDarkInverseSurface,
    inverseOnSurface = PinFlowDarkInverseOnSurface,
    inversePrimary = PinFlowDarkInversePrimary,
    scrim = PinFlowDarkScrim,
)

val PinFlowLightColorScheme = lightColorScheme(
    primary = PinFlowLightPrimary,
    onPrimary = PinFlowLightOnPrimary,
    primaryContainer = PinFlowLightPrimaryContainer,
    onPrimaryContainer = PinFlowLightOnPrimaryContainer,
    secondary = PinFlowLightSecondary,
    onSecondary = PinFlowLightOnSecondary,
    secondaryContainer = PinFlowLightSecondaryContainer,
    onSecondaryContainer = PinFlowLightOnSecondaryContainer,
    tertiary = PinFlowLightTertiary,
    onTertiary = PinFlowLightOnTertiary,
    tertiaryContainer = PinFlowLightTertiaryContainer,
    onTertiaryContainer = PinFlowLightOnTertiaryContainer,
    error = PinFlowLightError,
    onError = PinFlowLightOnError,
    errorContainer = PinFlowLightErrorContainer,
    onErrorContainer = PinFlowLightOnErrorContainer,
    background = PinFlowLightBackground,
    onBackground = PinFlowLightOnBackground,
    surface = PinFlowLightSurface,
    onSurface = PinFlowLightOnSurface,
    surfaceVariant = PinFlowLightSurfaceVariant,
    onSurfaceVariant = PinFlowLightOnSurfaceVariant,
    surfaceDim = PinFlowLightSurfaceDim,
    surfaceBright = PinFlowLightSurfaceBright,
    surfaceContainerLowest = PinFlowLightSurfaceContainerLowest,
    surfaceContainerLow = PinFlowLightSurfaceContainerLow,
    surfaceContainer = PinFlowLightSurfaceContainer,
    surfaceContainerHigh = PinFlowLightSurfaceContainerHigh,
    surfaceContainerHighest = PinFlowLightSurfaceContainerHighest,
    outline = PinFlowLightOutline,
    outlineVariant = PinFlowLightOutlineVariant,
    inverseSurface = PinFlowLightInverseSurface,
    inverseOnSurface = PinFlowLightInverseOnSurface,
    inversePrimary = PinFlowLightInversePrimary,
    scrim = PinFlowLightScrim,
)

val PinFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PinFlowTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> PinFlowDarkColorScheme
        else -> PinFlowLightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PinFlowTypography,
        shapes = PinFlowShapes,
        content = content,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
