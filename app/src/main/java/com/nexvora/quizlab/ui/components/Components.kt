package com.nexvora.quizlab.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import com.nexvora.quizlab.R
import com.nexvora.quizlab.ui.theme.Brand
import com.nexvora.quizlab.ui.theme.Qz

/** Full-screen gradient backdrop used by every screen. */
@Composable
fun QzBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val c = Qz.colors
  Box(
    modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          if (c.isDark) listOf(Color(0xFF0A0C26), c.background, Color(0xFF070A1F))
          else listOf(Color(0xFFFFFFFF), c.background)
        )
      )
  ) {
    content()
  }
}

@Composable
fun GlassCard(
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  glow: Boolean = false,
  contentPadding: Dp = 16.dp,
  content: @Composable ColumnScope.() -> Unit,
) {
  val c = Qz.colors
  val shape = RoundedCornerShape(20.dp)
  val border = if (glow) Brush.linearGradient(listOf(Brand.Primary, c.accent)) else Brush.linearGradient(listOf(c.glassBorder, c.glassBorder))
  var m =
    modifier
      .clip(shape)
      .background(c.surface.copy(alpha = if (c.isDark) 0.85f else 1f))
      .border(BorderStroke(if (glow) 1.5.dp else 1.dp, border), shape)
  if (onClick != null) m = m.clickable(role = Role.Button, onClick = onClick)
  Column(m.padding(contentPadding), content = content)
}

@Composable
fun GradientButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: ImageVector? = null,
) {
  val c = Qz.colors
  val shape = RoundedCornerShape(16.dp)
  Row(
    modifier
      .alpha(if (enabled) 1f else 0.45f)
      .clip(shape)
      .background(c.gradient)
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
      .padding(horizontal = 20.dp, vertical = 14.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    if (icon != null) {
      Spacer(Modifier.size(8.dp))
      Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
  }
}

@Composable
fun OutlineButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: ImageVector? = null,
  danger: Boolean = false,
) {
  val c = Qz.colors
  val tint = if (danger) c.error else c.accent
  val shape = RoundedCornerShape(16.dp)
  Row(
    modifier
      .alpha(if (enabled) 1f else 0.45f)
      .clip(shape)
      .border(BorderStroke(1.dp, tint.copy(alpha = 0.7f)), shape)
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
      .padding(horizontal = 18.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (icon != null) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
      Spacer(Modifier.size(8.dp))
    }
    Text(text, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
  }
}

/** Selectable pill used for question type, difficulty and language pickers. */
@Composable
fun PillChoice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val c = Qz.colors
  val shape = RoundedCornerShape(50)
  Box(
    modifier
      .clip(shape)
      .background(if (selected) Brush.horizontalGradient(listOf(Brand.Primary, Brand.Secondary)) else Brush.linearGradient(listOf(c.surfaceHigh, c.surfaceHigh)))
      .border(BorderStroke(1.dp, if (selected) Color.Transparent else c.glassBorder), shape)
      .clickable(role = Role.RadioButton, onClick = onClick)
      .semantics { contentDescription = if (selected) "$text, selected" else text }
      .padding(horizontal = 18.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(text, color = if (selected) Color.White else c.textPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
  }
}

@Composable
fun QzBadge(text: String, color: Color, modifier: Modifier = Modifier) {
  Box(
    modifier
      .clip(RoundedCornerShape(8.dp))
      .background(color.copy(alpha = 0.18f))
      .padding(horizontal = 8.dp, vertical = 3.dp)
  ) {
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
  }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable RowScope.() -> Unit)? = null) {
  Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = Qz.colors.textPrimary)
    if (action != null) Row(verticalAlignment = Alignment.CenterVertically, content = action)
  }
}

@Composable
fun ScreenTopBar(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
  Row(
    modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (onBack != null) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Qz.colors.textPrimary)
      }
    } else {
      Spacer(Modifier.size(16.dp))
    }
    Text(title, style = MaterialTheme.typography.titleLarge, color = Qz.colors.textPrimary, modifier = Modifier.weight(1f))
    actions()
  }
}

@Composable
fun BrandLogo(size: Dp, modifier: Modifier = Modifier) {
  Image(
    painter = painterResource(R.drawable.ic_logo_foreground),
    contentDescription = "NexVora QuizLab logo",
    modifier = modifier.size(size),
  )
}

/** Circular progress with a centred label; used by the download manager. */
@Composable
fun ProgressRing(fraction: Float, label: String, size: Dp = 160.dp, modifier: Modifier = Modifier) {
  val c = Qz.colors
  Box(modifier.size(size), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(
      progress = { 1f },
      modifier = Modifier.fillMaxSize(),
      color = c.surfaceHigh,
      strokeWidth = 10.dp,
    )
    CircularProgressIndicator(
      progress = { fraction.coerceIn(0f, 1f) },
      modifier = Modifier.fillMaxSize(),
      color = c.accent,
      strokeWidth = 10.dp,
    )
    Text(label, color = c.textPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
  }
}

@Composable
fun QzLinearProgress(fraction: Float, modifier: Modifier = Modifier) {
  LinearProgressIndicator(
    progress = { fraction.coerceIn(0f, 1f) },
    modifier = modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
    color = Qz.colors.accent,
    trackColor = Qz.colors.surfaceHigh,
  )
}

@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
  Column(
    modifier.fillMaxWidth().padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    BrandLogo(72.dp)
    Text(title, style = MaterialTheme.typography.titleMedium, color = Qz.colors.textPrimary, textAlign = TextAlign.Center)
    Text(message, color = Qz.colors.textSecondary, textAlign = TextAlign.Center, fontSize = 14.sp)
    if (action != null) action()
  }
}

@Composable
fun ErrorBanner(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
  val c = Qz.colors
  GlassCard(modifier.fillMaxWidth()) {
    Text("Something went wrong", color = c.error, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
    Text(message, color = c.textSecondary, fontSize = 14.sp)
    if (onRetry != null) {
      Spacer(Modifier.height(10.dp))
      OutlineButton("Retry", onRetry)
    }
  }
}

@Composable
fun PulsingDot(color: Color, modifier: Modifier = Modifier) {
  val t = rememberInfiniteTransition(label = "pulse")
  val a by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
  Box(modifier.size(10.dp).alpha(a).clip(CircleShape).background(color))
}
