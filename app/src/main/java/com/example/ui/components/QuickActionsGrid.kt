package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalBeeAiColors
import com.example.viewmodel.QuickActionType

@Composable
fun QuickActionsGrid(
  isExpanded: Boolean,
  onActionClick: (QuickActionType) -> Unit,
  onToggleExpand: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      QuickActionPill(
        label = "Build a website",
        icon = Icons.Rounded.Web,
        onClick = { onActionClick(QuickActionType.BUILD_WEBSITE) },
        modifier = Modifier.weight(1f).testTag("quick_build_website"),
      )
      QuickActionPill(
        label = "Generate images",
        icon = Icons.Rounded.Image,
        onClick = { onActionClick(QuickActionType.GENERATE_IMAGES) },
        modifier = Modifier.weight(1f).testTag("quick_generate_images"),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      QuickActionPill(
        label = "Search the Web",
        icon = Icons.Rounded.Public,
        onClick = { onActionClick(QuickActionType.SEARCH_WEB) },
        modifier = Modifier.weight(1f).testTag("quick_search_web"),
      )
      QuickActionPill(
        label = if (isExpanded) "Show less" else "View more",
        icon = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.GridView,
        trailingIcon = if (isExpanded) null else Icons.Rounded.KeyboardArrowDown,
        onClick = onToggleExpand,
        modifier = Modifier.weight(1f).testTag("quick_view_more"),
      )
    }

    AnimatedVisibility(
      visible = isExpanded,
      enter = fadeIn() + expandVertically(),
      exit = fadeOut() + shrinkVertically(),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          QuickActionPill(
            label = "Video",
            icon = Icons.Rounded.Videocam,
            onClick = { onActionClick(QuickActionType.VIDEO) },
            modifier = Modifier.weight(1f).testTag("quick_video"),
          )
          QuickActionPill(
            label = "Coding",
            icon = Icons.Rounded.Code,
            onClick = { onActionClick(QuickActionType.CODING) },
            modifier = Modifier.weight(1f).testTag("quick_coding"),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          QuickActionPill(
            label = "Hard Prompts",
            icon = Icons.Rounded.AutoAwesome,
            onClick = { onActionClick(QuickActionType.HARD_PROMPTS) },
            modifier = Modifier.weight(1f).testTag("quick_hard_prompts"),
          )
          QuickActionPill(
            label = "Arena Battle",
            icon = Icons.Rounded.CompareArrows,
            onClick = { onActionClick(QuickActionType.ARENA_BATTLE) },
            modifier = Modifier.weight(1f).testTag("quick_arena_battle"),
          )
        }
      }
    }
  }
}

@Composable
private fun QuickActionPill(
  label: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  trailingIcon: ImageVector? = null,
) {
  val colors = LocalBeeAiColors.current
  FrostedGlassCard(
    onClick = onClick,
    shape = RoundedCornerShape(18.dp),
    elevation = 4.dp,
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = colors.primaryAccent,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (trailingIcon != null) {
        Spacer(modifier = Modifier.width(2.dp))
        Icon(
          imageVector = trailingIcon,
          contentDescription = null,
          tint = colors.textSecondary,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}
