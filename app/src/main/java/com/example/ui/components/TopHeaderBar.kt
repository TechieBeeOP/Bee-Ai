package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ConnectionStatus
import com.example.ui.theme.EmeraldConnected
import com.example.ui.theme.LocalBeeAiColors

@Composable
fun TopHeaderBar(
  connectionStatus: ConnectionStatus,
  onOpenDrawer: () -> Unit,
  onOpenSettings: () -> Unit,
  onStatusClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LocalBeeAiColors.current
  val pulseTransition = rememberInfiniteTransition(label = "status_dot")
  val dotAlpha by
    pulseTransition.animateFloat(
      initialValue = 0.55f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1200),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "dot_alpha",
    )

  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    FrostedGlassCircleButton(
      onClick = onOpenDrawer,
      modifier = Modifier.testTag("drawer_menu_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Menu,
        contentDescription = "Open menu",
        tint = colors.textPrimary,
        modifier = Modifier.size(22.dp),
      )
    }

    Text(
      text = "Bee Ai",
      style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
      color = colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 8.dp),
    )

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        onClick = onStatusClick,
        shape = RoundedCornerShape(999.dp),
        color = colors.glassSurface,
        border = BorderStroke(1.dp, colors.glassBorder),
        modifier = Modifier.testTag("status_pill"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(8.dp)
                .alpha(dotAlpha)
                .background(EmeraldConnected, CircleShape)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text =
              when (connectionStatus) {
                ConnectionStatus.ARENA_LIVE -> "Arena Live"
                ConnectionStatus.CONNECTING -> "Connecting"
                ConnectionStatus.CONNECTED -> "Connected"
              },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
          )
        }
      }

      FrostedGlassCircleButton(
        onClick = onOpenSettings,
        modifier = Modifier.testTag("settings_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Settings,
          contentDescription = "Settings and new chat",
          tint = colors.textPrimary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}
