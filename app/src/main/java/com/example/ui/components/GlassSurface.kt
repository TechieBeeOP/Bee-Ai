package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalBeeAiColors

@Composable
fun PastelMeshBackground(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val colors = LocalBeeAiColors.current
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(colors.meshTop, colors.meshMid, colors.meshBottom)
          )
        )
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      if (!colors.isDark) {
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0x80C4B5FD), Color.Transparent),
              center = Offset(w * 0.15f, h * 0.16f),
              radius = w * 0.72f,
            ),
          radius = w * 0.72f,
          center = Offset(w * 0.15f, h * 0.16f),
        )
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0x70A5F3FC), Color.Transparent),
              center = Offset(w * 0.88f, h * 0.36f),
              radius = w * 0.62f,
            ),
          radius = w * 0.62f,
          center = Offset(w * 0.88f, h * 0.36f),
        )
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0x75FBCFE8), Color.Transparent),
              center = Offset(w * 0.52f, h * 0.85f),
              radius = w * 0.78f,
            ),
          radius = w * 0.78f,
          center = Offset(w * 0.52f, h * 0.85f),
        )
      } else {
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0x387C3AED), Color.Transparent),
              center = Offset(w * 0.2f, h * 0.2f),
              radius = w * 0.7f,
            ),
          radius = w * 0.7f,
          center = Offset(w * 0.2f, h * 0.2f),
        )
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0x2822D3EE), Color.Transparent),
              center = Offset(w * 0.82f, h * 0.65f),
              radius = w * 0.6f,
            ),
          radius = w * 0.6f,
          center = Offset(w * 0.82f, h * 0.65f),
        )
      }
    }
    content()
  }
}

@Composable
fun FrostedGlassCard(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(24.dp),
  onClick: (() -> Unit)? = null,
  borderColor: Color? = null,
  elevation: Dp = 8.dp,
  content: @Composable () -> Unit,
) {
  val colors = LocalBeeAiColors.current
  val border = BorderStroke(1.dp, borderColor ?: colors.glassBorder)
  val shadowColor =
    if (colors.isDark) Color(0x66000000) else Color(0x1E6366F1)

  if (onClick != null) {
    Surface(
      onClick = onClick,
      modifier =
        modifier.shadow(
          elevation = elevation,
          shape = shape,
          ambientColor = shadowColor,
          spotColor = shadowColor,
        ),
      shape = shape,
      color = colors.glassSurface,
      border = border,
      content = content,
    )
  } else {
    Surface(
      modifier =
        modifier.shadow(
          elevation = elevation,
          shape = shape,
          ambientColor = shadowColor,
          spotColor = shadowColor,
        ),
      shape = shape,
      color = colors.glassSurface,
      border = border,
      content = content,
    )
  }
}

@Composable
fun FrostedGlassCircleButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = 44.dp,
  content: @Composable BoxScope.() -> Unit,
) {
  val colors = LocalBeeAiColors.current
  val shadowColor =
    if (colors.isDark) Color(0x66000000) else Color(0x1E6366F1)

  Surface(
    onClick = onClick,
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .size(size)
        .shadow(
          elevation = 6.dp,
          shape = CircleShape,
          ambientColor = shadowColor,
          spotColor = shadowColor,
        ),
    shape = CircleShape,
    color = colors.glassSurface,
    border = BorderStroke(1.dp, colors.glassBorder),
  ) {
    Box(contentAlignment = Alignment.Center, content = content)
  }
}
