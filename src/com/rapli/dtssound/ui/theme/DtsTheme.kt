/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.rapli.dtssound.ui.theme

import android.app.Activity
import android.content.Context
import android.view.WindowInsetsController
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.rapli.dtssound.ui.util.getHeaderImage

enum class ColorMode(val value: Int) {
    SYSTEM(3),
    LIGHT(4),
    DARK(5),
    DARKAMOLED(6);

    companion object {
        fun fromValue(value: Int) = when (value) {
            3 -> SYSTEM
            4 -> LIGHT
            5 -> DARK
            6 -> DARKAMOLED
            else -> SYSTEM
        }
    }

    fun getDarkThemeValue(systemDarkTheme: Boolean) = when (this) {
        SYSTEM -> systemDarkTheme
        LIGHT -> false
        DARK -> true
        DARKAMOLED -> true
    }
}

data class AppSettings(
    val colorMode: ColorMode = ColorMode.SYSTEM,
    val keyColor: Int = 0,
    val dpiScale: Float = 1.0f,
    val isFloatingNavbar: Boolean = true,
    val isFloatingNavbarGesture: Boolean = true,
    val isClassicBanner: Boolean = false,
    val customHeaderUri: String? = null,
)

object ThemeController {
    const val PREFS_NAME = "dts_ui_settings"

    fun getAppSettings(context: Context): AppSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val colorMode = ColorMode.fromValue(
            prefs.getInt("color_mode", ColorMode.SYSTEM.value),
        )
        val keyColor = prefs.getInt("key_color", 0)
        val dpiScale = prefs.getFloat("app_dpi", 1.0f).let {
            if (it.isFinite()) it.coerceIn(0.75f, 1.25f) else 1.0f
        }
        val isFloatingNavbar = prefs.getBoolean("floating_navbar", true)
        val isFloatingNavbarGesture = prefs.getBoolean("floating_navbar_gesture", true)
        val isClassicBanner = prefs.getBoolean("classic_banner", false)
        val customHeaderUri = context.getHeaderImage()
        return AppSettings(
            colorMode = colorMode,
            keyColor = keyColor,
            dpiScale = dpiScale,
            isFloatingNavbar = isFloatingNavbar,
            isFloatingNavbarGesture = isFloatingNavbarGesture,
            isClassicBanner = isClassicBanner,
            customHeaderUri = customHeaderUri,
        )
    }
}

fun resolveDtsColorScheme(
    context: Context,
    keyColor: Int,
    isDark: Boolean,
    isAmoled: Boolean,
): ColorScheme {
    val base = if (keyColor == 0) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        buildSeedColorScheme(seedColor = Color(keyColor), isDark = isDark)
    }
    return if (isDark && isAmoled) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceDim = Color.Black,
            surfaceBright = Color(0xFF1A1A1E),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0C0C0F),
            surfaceContainer = Color(0xFF121216),
            surfaceContainerHigh = Color(0xFF19191E),
            surfaceContainerHighest = Color(0xFF222228),
        )
    } else {
        base
    }
}

private fun buildSeedColorScheme(seedColor: Color, isDark: Boolean): ColorScheme {
    val hsl = FloatArray(3)
    android.graphics.Color.colorToHSV(seedColor.toArgb(), hsl)
    val hue = hsl[0]
    val sat = hsl[1].coerceIn(0.20f, 0.88f)
    val secHue = (hue + 24f) % 360f
    val terHue = (hue + 56f) % 360f

    fun hsv(h: Float, s: Float, v: Float): Color =
        Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))

    return if (isDark) {
        darkColorScheme(
            primary = hsv(hue, sat * 0.52f, 0.92f),
            onPrimary = hsv(hue, sat * 0.85f, 0.22f),
            primaryContainer = hsv(hue, sat * 0.72f, 0.34f),
            onPrimaryContainer = hsv(hue, sat * 0.30f, 0.96f),
            secondary = hsv(secHue, sat * 0.35f, 0.84f),
            onSecondary = hsv(secHue, sat * 0.55f, 0.22f),
            secondaryContainer = hsv(secHue, sat * 0.45f, 0.32f),
            onSecondaryContainer = hsv(secHue, sat * 0.25f, 0.94f),
            tertiary = hsv(terHue, sat * 0.42f, 0.86f),
            onTertiary = hsv(terHue, sat * 0.65f, 0.22f),
            tertiaryContainer = hsv(terHue, sat * 0.52f, 0.34f),
            onTertiaryContainer = hsv(terHue, sat * 0.25f, 0.94f),
            background = hsv(hue, 0.10f, 0.08f),
            onBackground = hsv(hue, 0.06f, 0.92f),
            surface = hsv(hue, 0.10f, 0.08f),
            onSurface = hsv(hue, 0.06f, 0.92f),
            surfaceVariant = hsv(hue, 0.14f, 0.18f),
            onSurfaceVariant = hsv(hue, 0.08f, 0.78f),
            surfaceContainerLowest = hsv(hue, 0.10f, 0.05f),
            surfaceContainerLow = hsv(hue, 0.11f, 0.11f),
            surfaceContainer = hsv(hue, 0.12f, 0.13f),
            surfaceContainerHigh = hsv(hue, 0.13f, 0.17f),
            surfaceContainerHighest = hsv(hue, 0.14f, 0.21f),
            outline = hsv(hue, 0.10f, 0.56f),
            outlineVariant = hsv(hue, 0.14f, 0.28f),
        )
    } else {
        lightColorScheme(
            primary = hsv(hue, sat * 0.82f, 0.56f),
            onPrimary = Color.White,
            primaryContainer = hsv(hue, sat * 0.28f, 0.95f),
            onPrimaryContainer = hsv(hue, sat * 0.85f, 0.22f),
            secondary = hsv(secHue, sat * 0.45f, 0.52f),
            onSecondary = Color.White,
            secondaryContainer = hsv(secHue, sat * 0.26f, 0.92f),
            onSecondaryContainer = hsv(secHue, sat * 0.60f, 0.20f),
            tertiary = hsv(terHue, sat * 0.52f, 0.54f),
            onTertiary = Color.White,
            tertiaryContainer = hsv(terHue, sat * 0.28f, 0.93f),
            onTertiaryContainer = hsv(terHue, sat * 0.65f, 0.20f),
            background = hsv(hue, 0.05f, 0.98f),
            onBackground = hsv(hue, 0.12f, 0.12f),
            surface = hsv(hue, 0.05f, 0.98f),
            onSurface = hsv(hue, 0.12f, 0.12f),
            surfaceVariant = hsv(hue, 0.10f, 0.90f),
            onSurfaceVariant = hsv(hue, 0.12f, 0.32f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = hsv(hue, 0.06f, 0.96f),
            surfaceContainer = hsv(hue, 0.08f, 0.94f),
            surfaceContainerHigh = hsv(hue, 0.09f, 0.91f),
            surfaceContainerHighest = hsv(hue, 0.10f, 0.88f),
            outline = hsv(hue, 0.10f, 0.48f),
            outlineVariant = hsv(hue, 0.10f, 0.78f),
        )
    }
}

@Composable
private fun animateDtsColorScheme(
    target: ColorScheme,
    spec: AnimationSpec<Color>,
): ColorScheme {
    val primary by animateColorAsState(target.primary, spec, label = "primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "onPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "onPrimaryContainer")
    val secondary by animateColorAsState(target.secondary, spec, label = "secondary")
    val onSecondary by animateColorAsState(target.onSecondary, spec, label = "onSecondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "secondaryContainer")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "onSecondaryContainer")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "tertiary")
    val onTertiary by animateColorAsState(target.onTertiary, spec, label = "onTertiary")
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, spec, label = "tertiaryContainer")
    val onTertiaryContainer by animateColorAsState(target.onTertiaryContainer, spec, label = "onTertiaryContainer")
    val background by animateColorAsState(target.background, spec, label = "background")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "onBackground")
    val surface by animateColorAsState(target.surface, spec, label = "surface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "onSurface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "surfaceVariant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "onSurfaceVariant")
    val surfaceContainerLowest by animateColorAsState(target.surfaceContainerLowest, spec, label = "scl")
    val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, spec, label = "sclw")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "sc")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "sch")
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "schh")
    val outline by animateColorAsState(target.outline, spec, label = "outline")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "outlineVariant")

    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant,
    )
}

@Composable
fun DtsTheme(
    appSettings: AppSettings? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val currentSettings = appSettings ?: remember { ThemeController.getAppSettings(context) }
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = currentSettings.colorMode.getDarkThemeValue(systemDarkTheme)
    val amoledMode = currentSettings.colorMode == ColorMode.DARKAMOLED

    val targetColorScheme = resolveDtsColorScheme(
        context = context,
        keyColor = currentSettings.keyColor,
        isDark = darkTheme,
        isAmoled = amoledMode,
    )

    val motionScheme = MotionScheme.expressive()
    val animatedColorScheme = animateDtsColorScheme(
        target = targetColorScheme,
        spec = motionScheme.slowEffectsSpec(),
    )

    val useDarkSystemIcons = animatedColorScheme.surface.luminance() > 0.5f
    LaunchedEffect(useDarkSystemIcons) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val controller = window.insetsController ?: return@LaunchedEffect
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        controller.setSystemBarsAppearance(if (useDarkSystemIcons) mask else 0, mask)
    }

    MaterialExpressiveTheme(
        colorScheme = animatedColorScheme,
        motionScheme = motionScheme,
        content = content,
    )
}
