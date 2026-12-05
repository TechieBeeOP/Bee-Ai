package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AiOrbView(
  isListening: Boolean,
  isStreaming: Boolean,
  rmsAmplitude: Float,
  modifier: Modifier = Modifier,
  orbSize: Dp = 196.dp,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "orb_transition")

  val floatY by
    infiniteTransition.animateFloat(
      initialValue = -7f,
      targetValue = 7f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "orb_float",
    )

  val phase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = (2f * PI).toFloat(),
      animationSpec =
        infiniteRepeatable(
          animation =
            tween(
              durationMillis = if (isStreaming || isListening) 2600 else 6500,
              easing = LinearEasing,
            ),
          repeatMode = RepeatMode.Restart,
        ),
      label = "orb_phase",
    )

  val breathe by
    infiniteTransition.animateFloat(
      initialValue = 0.96f,
      targetValue = 1.04f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "orb_breathe",
    )

  val activePulse by
    animateFloatAsState(
      targetValue =
        when {
          isListening -> 1.06f + rmsAmplitude * 0.14f
          isStreaming -> 1.05f
          else -> 1f
        },
      animationSpec = spring(dampingRatio = 0.6f),
      label = "orb_active_scale",
    )

  val scale = breathe * activePulse

  Box(
    modifier =
      modifier
        .size(orbSize)
        .offset(y = floatY.dp)
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .semantics {
          contentDescription =
            if (isListening) "Bee Ai orb listening to voice input" else "Bee Ai animated orb"
        },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val center = Offset(size.width / 2f, size.height / 2f)
      val r = size.minDimension * 0.37f

      // Outer atmospheric iridescent aura
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                Color(0x66A78BFA),
                Color(0x4022D3EE),
                Color(0x30F472B6),
                Color.Transparent,
              ),
            center = center,
            radius = r * 1.48f,
          ),
        radius = r * 1.48f,
        center = center,
      )

      // Base glowing sphere gradient
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                Color(0xFFFDF4FF),
                Color(0xFFC4B5FD),
                Color(0xFF818CF8),
                Color(0xFF6366F1),
              ),
            center = Offset(center.x - r * 0.25f, center.y - r * 0.28f),
            radius = r * 1.25f,
          ),
        radius = r,
        center = center,
      )

      // Animated swirling cyan plasma lobe
      val cyanOffset =
        Offset(
          center.x + cos(phase) * r * 0.28f,
          center.y + sin(phase) * r * 0.24f,
        )
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(Color(0xB822D3EE), Color(0x4438BDF8), Color.Transparent),
            center = cyanOffset,
            radius = r * 0.85f,
          ),
        radius = r * 0.94f,
        center = center,
      )

      // Animated swirling rose-magenta lobe
      val pinkOffset =
        Offset(
          center.x + cos(phase + 2.2f) * r * 0.30f,
          center.y + sin(phase + 2.2f) * r * 0.26f,
        )
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(Color(0xB0F472B6), Color(0x40C084FC), Color.Transparent),
            center = pinkOffset,
            radius = r * 0.82f,
          ),
        radius = r * 0.94f,
        center = center,
      )

      // Deep violet core depth shadow on bottom-right
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(Color.Transparent, Color(0x554338CA)),
            center = Offset(center.x - r * 0.15f, center.y - r * 0.15f),
            radius = r * 1.15f,
          ),
        radius = r,
        center = center,
      )

      // Glassy top-left specular highlight
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(Color(0xCCFFFFFF), Color(0x33FFFFFF), Color.Transparent),
            center = Offset(center.x - r * 0.34f, center.y - r * 0.36f),
            radius = r * 0.56f,
          ),
        radius = r * 0.56f,
        center = Offset(center.x - r * 0.34f, center.y - r * 0.36f),
      )

      // Crisp iridescent rim ring
      drawCircle(
        brush =
          Brush.linearGradient(
            colors =
              listOf(
                Color(0xDDFFFFFF),
                Color(0x8822D3EE),
                Color(0x88F472B6),
                Color(0xAAFFFFFF),
              )
          ),
        radius = r,
        center = center,
        style = Stroke(width = 2.2f),
      )
    }
  }
}
