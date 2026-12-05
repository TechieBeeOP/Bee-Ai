package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ModelBrand
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ModelBrandIcon(
  brand: ModelBrand,
  modifier: Modifier = Modifier,
  size: Dp = 24.dp,
) {
  val shape = RoundedCornerShape(size * 0.28f)
  val containerColor =
    when (brand) {
      ModelBrand.MAX -> Color(0xFF1E293B)
      ModelBrand.GLM -> Color(0xFF09090B)
      ModelBrand.MIMO -> Color(0xFFFF6900)
      ModelBrand.MAI -> Color(0xFF8B5A2B)
      ModelBrand.GROK -> Color(0xFF111827)
      ModelBrand.KIMI -> Color(0xFF171717)
      ModelBrand.ANTHROPIC -> Color(0xFFF5EFE6)
      else -> Color.White
    }

  val borderColor =
    when (brand) {
      ModelBrand.MAX,
      ModelBrand.GLM,
      ModelBrand.MIMO,
      ModelBrand.MAI,
      ModelBrand.GROK,
      ModelBrand.KIMI -> Color(0x26FFFFFF)
      else -> Color(0x226366F1)
    }

  Surface(
    shape = shape,
    color = containerColor,
    border = BorderStroke(0.75.dp, borderColor),
    modifier = modifier.size(size),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
      when (brand) {
        ModelBrand.MAX ->
          Text(
            text = "M",
            color = Color.White,
            fontSize = (size.value * 0.56f).sp,
            fontWeight = FontWeight.ExtraBold,
          )
        ModelBrand.GLM ->
          Text(
            text = "Z",
            color = Color.White,
            fontSize = (size.value * 0.56f).sp,
            fontWeight = FontWeight.ExtraBold,
          )
        ModelBrand.MIMO ->
          Text(
            text = "MI",
            color = Color.White,
            fontSize = (size.value * 0.43f).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.4).sp,
          )
        ModelBrand.MAI ->
          Text(
            text = "MAI",
            color = Color.White,
            fontSize = (size.value * 0.34f).sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
          )
        ModelBrand.KIMI ->
          Text(
            text = "K",
            color = Color.White,
            fontFamily = FontFamily.Serif,
            fontSize = (size.value * 0.58f).sp,
            fontWeight = FontWeight.Bold,
          )
        ModelBrand.ANTHROPIC ->
          Text(
            text = "A\\",
            color = Color(0xFF18181B),
            fontSize = (size.value * 0.45f).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.6).sp,
          )
        ModelBrand.GOOGLE -> GoogleGEmblem(Modifier.fillMaxSize().padding(size * 0.18f))
        ModelBrand.OPENAI -> OpenAISpiralEmblem(Modifier.fillMaxSize().padding(size * 0.16f))
        ModelBrand.DEEPSEEK -> DeepSeekWhaleEmblem(Modifier.fillMaxSize().padding(size * 0.14f))
        ModelBrand.QWEN_WAN -> QwenSparkleEmblem(Modifier.fillMaxSize().padding(size * 0.15f))
        ModelBrand.MUSE -> MuseInfinityEmblem(Modifier.fillMaxSize().padding(size * 0.15f))
        ModelBrand.GROK -> GrokSlashXEmblem(Modifier.fillMaxSize().padding(size * 0.22f))
        ModelBrand.SEEDREAM -> SeedreamBarsEmblem(Modifier.fillMaxSize().padding(size * 0.18f))
        ModelBrand.UNI -> UniIsometricCubeEmblem(Modifier.fillMaxSize().padding(size * 0.16f))
        ModelBrand.KREA -> KreaApertureEmblem(Modifier.fillMaxSize().padding(size * 0.17f))
      }
    }
  }
}

@Composable
private fun GoogleGEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val stroke = size.minDimension * 0.24f
    val inset = stroke / 2f
    val arcSize = Size(size.width - stroke, size.height - stroke)
    val topLeft = Offset(inset, inset)

    // Red top-left arc
    drawArc(
      color = Color(0xFFEA4335),
      startAngle = 210f,
      sweepAngle = 105f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(stroke, cap = StrokeCap.Butt),
    )
    // Yellow left arc
    drawArc(
      color = Color(0xFFFBBC05),
      startAngle = 140f,
      sweepAngle = 72f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(stroke, cap = StrokeCap.Butt),
    )
    // Green bottom arc
    drawArc(
      color = Color(0xFF34A853),
      startAngle = 45f,
      sweepAngle = 98f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(stroke, cap = StrokeCap.Butt),
    )
    // Blue right arc + horizontal bar
    drawArc(
      color = Color(0xFF4285F4),
      startAngle = -5f,
      sweepAngle = 52f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(stroke, cap = StrokeCap.Butt),
    )
    drawLine(
      color = Color(0xFF4285F4),
      start = Offset(size.width * 0.52f, size.height * 0.50f),
      end = Offset(size.width - inset * 0.6f, size.height * 0.50f),
      strokeWidth = stroke * 0.92f,
      cap = StrokeCap.Round,
    )
  }
}

@Composable
private fun OpenAISpiralEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = size.minDimension * 0.28f
    val stroke = size.minDimension * 0.11f
    for (i in 0 until 6) {
      val angle = (i * 60.0) * PI / 180.0
      val petalCenter =
        Offset(
          c.x + (cos(angle) * r * 0.72f).toFloat(),
          c.y + (sin(angle) * r * 0.72f).toFloat(),
        )
      drawCircle(
        color = Color(0xFF111827),
        radius = r * 0.85f,
        center = petalCenter,
        style = Stroke(width = stroke),
      )
    }
  }
}

@Composable
private fun DeepSeekWhaleEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val whale =
      Path().apply {
        // Tail fin
        moveTo(w * 0.14f, h * 0.44f)
        lineTo(w * 0.04f, h * 0.24f)
        lineTo(w * 0.24f, h * 0.34f)
        // Body back
        cubicTo(w * 0.42f, h * 0.14f, w * 0.86f, h * 0.20f, w * 0.92f, h * 0.56f)
        // Belly curve
        cubicTo(w * 0.92f, h * 0.82f, w * 0.44f, h * 0.88f, w * 0.24f, h * 0.64f)
        // Lower tail
        lineTo(w * 0.06f, h * 0.68f)
        close()
      }
    drawPath(whale, color = Color(0xFF2563EB))
    drawCircle(
      color = Color.White,
      radius = w * 0.07f,
      center = Offset(w * 0.74f, h * 0.48f),
    )
  }
}

@Composable
private fun QwenSparkleEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    val star =
      Path().apply {
        moveTo(cx, 0f)
        quadraticTo(cx, cy, w, cy)
        quadraticTo(cx, cy, cx, h)
        quadraticTo(cx, cy, 0f, cy)
        quadraticTo(cx, cy, cx, 0f)
        close()
      }
    drawPath(
      path = star,
      brush = Brush.linearGradient(listOf(Color(0xFF6366F1), Color(0xFF2563EB))),
    )
  }
}

@Composable
private fun MuseInfinityEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val stroke = size.minDimension * 0.19f
    val path =
      Path().apply {
        moveTo(w * 0.50f, h * 0.50f)
        cubicTo(w * 0.34f, h * 0.18f, w * 0.06f, h * 0.24f, w * 0.08f, h * 0.50f)
        cubicTo(w * 0.08f, h * 0.76f, w * 0.34f, h * 0.82f, w * 0.50f, h * 0.50f)
        cubicTo(w * 0.66f, h * 0.18f, w * 0.92f, h * 0.24f, w * 0.92f, h * 0.50f)
        cubicTo(w * 0.92f, h * 0.76f, w * 0.66f, h * 0.82f, w * 0.50f, h * 0.50f)
      }
    drawPath(
      path = path,
      brush = Brush.horizontalGradient(listOf(Color(0xFF06B6D4), Color(0xFF2563EB))),
      style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
  }
}

@Composable
private fun GrokSlashXEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val stroke = size.minDimension * 0.18f
    drawLine(
      color = Color.White,
      start = Offset(w * 0.12f, h * 0.12f),
      end = Offset(w * 0.88f, h * 0.88f),
      strokeWidth = stroke,
      cap = StrokeCap.Round,
    )
    drawLine(
      color = Color.White,
      start = Offset(w * 0.88f, h * 0.12f),
      end = Offset(w * 0.12f, h * 0.88f),
      strokeWidth = stroke * 0.82f,
      cap = StrokeCap.Round,
    )
  }
}

@Composable
private fun SeedreamBarsEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val barWidth = w * 0.17f
    val heights = listOf(0.42f, 0.86f, 0.62f, 0.95f)
    val xs = listOf(0.06f, 0.31f, 0.56f, 0.80f)
    for (i in heights.indices) {
      val bh = h * heights[i]
      drawRoundRect(
        color = Color(0xFF06B6D4),
        topLeft = Offset(w * xs[i], (h - bh) / 2f),
        size = Size(barWidth, bh),
        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
      )
    }
  }
}

@Composable
private fun UniIsometricCubeEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val topFace =
      Path().apply {
        moveTo(w * 0.5f, h * 0.06f)
        lineTo(w * 0.92f, h * 0.30f)
        lineTo(w * 0.5f, h * 0.54f)
        lineTo(w * 0.08f, h * 0.30f)
        close()
      }
    val leftFace =
      Path().apply {
        moveTo(w * 0.08f, h * 0.30f)
        lineTo(w * 0.5f, h * 0.54f)
        lineTo(w * 0.5f, h * 0.94f)
        lineTo(w * 0.08f, h * 0.70f)
        close()
      }
    val rightFace =
      Path().apply {
        moveTo(w * 0.92f, h * 0.30f)
        lineTo(w * 0.5f, h * 0.54f)
        lineTo(w * 0.5f, h * 0.94f)
        lineTo(w * 0.92f, h * 0.70f)
        close()
      }
    drawPath(topFace, Color(0xFF475569))
    drawPath(leftFace, Color(0xFF1E293B))
    drawPath(rightFace, Color(0xFF0F172A))
  }
}

@Composable
private fun KreaApertureEmblem(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val stroke = size.minDimension * 0.16f
    drawLine(Color(0xFF111827), Offset(w * 0.14f, h * 0.12f), Offset(w * 0.14f, h * 0.88f), stroke, StrokeCap.Round)
    drawLine(Color(0xFF111827), Offset(w * 0.48f, h * 0.14f), Offset(w * 0.18f, h * 0.50f), stroke, StrokeCap.Round)
    drawLine(Color(0xFF111827), Offset(w * 0.18f, h * 0.50f), Offset(w * 0.48f, h * 0.86f), stroke, StrokeCap.Round)
    drawLine(Color(0xFF6366F1), Offset(w * 0.86f, h * 0.14f), Offset(w * 0.52f, h * 0.50f), stroke, StrokeCap.Round)
    drawLine(Color(0xFF6366F1), Offset(w * 0.52f, h * 0.50f), Offset(w * 0.86f, h * 0.86f), stroke, StrokeCap.Round)
  }
}
