package com.nexvora.quizlab.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nexvora.quizlab.data.ThemeMode

/** Brand palette from the NexVora QuizLab design brief. */
object Brand {
  val Background = Color(0xFF050714)
  val Surface = Color(0xFF101329)
  val Primary = Color(0xFF702CFF)
  val Secondary = Color(0xFF8957FF)
  val Accent = Color(0xFF00D5FF)
  val TextPrimary = Color(0xFFFFFFFF)
  val TextSecondary = Color(0xFFA9B0C7)
  val Success = Color(0xFF20D99A)
  val Error = Color(0xFFFF526F)
}

/** Colors that Material's scheme has no slot for. */
data class QzColors(
  val background: Color,
  val surface: Color,
  val surfaceHigh: Color,
  val glassBorder: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val accent: Color,
  val success: Color,
  val error: Color,
  val gradient: Brush,
  val heroGradient: Brush,
  val isDark: Boolean,
)

private val darkQz =
  QzColors(
    background = Brand.Background,
    surface = Brand.Surface,
    surfaceHigh = Color(0xFF181C3A),
    glassBorder = Color(0x33A9B0C7),
    textPrimary = Brand.TextPrimary,
    textSecondary = Brand.TextSecondary,
    accent = Brand.Accent,
    success = Brand.Success,
    error = Brand.Error,
    gradient = Brush.horizontalGradient(listOf(Brand.Primary, Brand.Secondary)),
    heroGradient = Brush.linearGradient(listOf(Color(0xFF1B1560), Color(0xFF3A1FA8), Color(0xFF0B1A4A))),
    isDark = true,
  )

private val lightQz =
  QzColors(
    background = Color(0xFFF4F5FF),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE9EBFF),
    glassBorder = Color(0x33702CFF),
    textPrimary = Color(0xFF12142B),
    textSecondary = Color(0xFF55597A),
    accent = Color(0xFF0089A8),
    success = Color(0xFF0E9F6E),
    error = Color(0xFFD7263D),
    gradient = Brush.horizontalGradient(listOf(Brand.Primary, Brand.Secondary)),
    heroGradient = Brush.linearGradient(listOf(Color(0xFF702CFF), Color(0xFF8957FF), Color(0xFF3B6BFF))),
    isDark = false,
  )

val LocalQz = staticCompositionLocalOf { darkQz }

object Qz {
  val colors: QzColors
    @Composable get() = LocalQz.current
}

private val typography =
  Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
  )

@Composable
fun QuizLabTheme(mode: ThemeMode, content: @Composable () -> Unit) {
  val dark =
    when (mode) {
      ThemeMode.DARK -> true
      ThemeMode.LIGHT -> false
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
  val qz = if (dark) darkQz else lightQz
  val scheme =
    if (dark) {
      darkColorScheme(
        primary = Brand.Primary,
        secondary = Brand.Secondary,
        tertiary = Brand.Accent,
        background = qz.background,
        surface = qz.surface,
        surfaceVariant = qz.surfaceHigh,
        onPrimary = Color.White,
        onSecondary = Color.White,
        onBackground = qz.textPrimary,
        onSurface = qz.textPrimary,
        onSurfaceVariant = qz.textSecondary,
        error = qz.error,
        outline = qz.glassBorder,
      )
    } else {
      lightColorScheme(
        primary = Brand.Primary,
        secondary = Brand.Secondary,
        tertiary = qz.accent,
        background = qz.background,
        surface = qz.surface,
        surfaceVariant = qz.surfaceHigh,
        onPrimary = Color.White,
        onSecondary = Color.White,
        onBackground = qz.textPrimary,
        onSurface = qz.textPrimary,
        onSurfaceVariant = qz.textSecondary,
        error = qz.error,
        outline = qz.glassBorder,
      )
    }
  CompositionLocalProvider(LocalQz provides qz) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
  }
}
