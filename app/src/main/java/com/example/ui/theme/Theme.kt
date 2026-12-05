package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class BeeAiColors(
  val isDark: Boolean,
  val meshTop: Color,
  val meshMid: Color,
  val meshBottom: Color,
  val glassSurface: Color,
  val glassElevated: Color,
  val glassBorder: Color,
  val accentGlowBorder: Color,
  val primaryAccent: Color,
  val secondaryAccent: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val userBubbleBg: Color,
  val codeBg: Color,
)

private val LightBeeColors =
  BeeAiColors(
    isDark = false,
    meshTop = LightMeshTop,
    meshMid = LightMeshMid,
    meshBottom = LightMeshBottom,
    glassSurface = LightGlassSurface,
    glassElevated = LightGlassElevated,
    glassBorder = LightGlassBorder,
    accentGlowBorder = LightVioletBorder,
    primaryAccent = LightPrimaryIndigo,
    secondaryAccent = LightPrimaryViolet,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    userBubbleBg = Color(0x306366F1),
    codeBg = CodeBlockBgLight,
  )

private val DarkBeeColors =
  BeeAiColors(
    isDark = true,
    meshTop = DarkOledBackground,
    meshMid = DarkMeshAccent1,
    meshBottom = DarkMeshAccent2,
    glassSurface = DarkGlassSurface,
    glassElevated = DarkGlassElevated,
    glassBorder = DarkGlassBorder,
    accentGlowBorder = Color(0x66A78BFA),
    primaryAccent = DarkPrimaryViolet,
    secondaryAccent = DarkPrimaryIndigo,
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary,
    userBubbleBg = Color(0x387C3AED),
    codeBg = CodeBlockBgDark,
  )

val LocalBeeAiColors = staticCompositionLocalOf { LightBeeColors }

private val LightMaterialScheme =
  lightColorScheme(
    primary = LightPrimaryIndigo,
    secondary = LightPrimaryViolet,
    tertiary = OrbCyan,
    background = LightMeshTop,
    surface = LightGlassElevated,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = LightTextPrimary,
    onSurface = LightTextPrimary,
    onSurfaceVariant = LightTextSecondary,
  )

private val DarkMaterialScheme =
  darkColorScheme(
    primary = DarkPrimaryViolet,
    secondary = DarkPrimaryIndigo,
    tertiary = OrbCyan,
    background = DarkOledBackground,
    surface = DarkGlassElevated,
    onPrimary = Color(0xFF140D26),
    onSecondary = Color.White,
    onBackground = DarkTextPrimary,
    onSurface = DarkTextPrimary,
    onSurfaceVariant = DarkTextSecondary,
  )

@Composable
fun BeeAiTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val beeColors = if (darkTheme) DarkBeeColors else LightBeeColors
  val colorScheme = if (darkTheme) DarkMaterialScheme else LightMaterialScheme

  CompositionLocalProvider(LocalBeeAiColors provides beeColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      content = content,
    )
  }
}
