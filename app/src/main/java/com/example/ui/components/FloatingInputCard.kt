package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.ArenaModel
import com.example.model.AttachmentItem
import com.example.model.Modality
import com.example.model.ModelBrand
import com.example.ui.theme.LocalBeeAiColors
import com.example.ui.theme.OrbPink
import com.example.ui.theme.OrbViolet

@Composable
fun FloatingInputCard(
  promptText: String,
  pendingAttachment: AttachmentItem?,
  modality: Modality,
  modelPillLabel: String,
  primaryModelBrand: ModelBrand,
  isListeningVoice: Boolean,
  isStreaming: Boolean,
  mentionQuery: String?,
  availableModels: List<ArenaModel>,
  isModalityMenuOpen: Boolean,
  onPromptChange: (String) -> Unit,
  onMentionSelect: (ArenaModel) -> Unit,
  onClearAttachment: () -> Unit,
  onOpenAttachSheet: () -> Unit,
  onCameraShortcut: () -> Unit,
  onVoiceClick: () -> Unit,
  onSendClick: () -> Unit,
  onStopClick: () -> Unit,
  onToggleModalityMenu: (Boolean) -> Unit,
  onSelectModality: (Modality) -> Unit,
  onOpenModelSheet: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LocalBeeAiColors.current
  val pulseTransition = rememberInfiniteTransition(label = "mic_pulse")
  val micScale by
    pulseTransition.animateFloat(
      initialValue = 1f,
      targetValue = if (isListeningVoice) 1.14f else 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(600),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "mic_scale",
    )

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .imePadding()
        .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Inline '@' mention autocomplete card
    AnimatedVisibility(visible = mentionQuery != null) {
      val query = mentionQuery.orEmpty().lowercase()
      val matches =
        availableModels.filter {
          query.isEmpty() ||
            it.name.lowercase().contains(query) ||
            it.provider.lowercase().contains(query)
        }
      FrostedGlassCard(
        shape = RoundedCornerShape(20.dp),
        elevation = 10.dp,
        modifier = Modifier.fillMaxWidth().heightIn(max = 190.dp),
      ) {
        LazyColumn(modifier = Modifier.padding(vertical = 6.dp)) {
          items(matches.take(5), key = { it.id }) { model ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable { onMentionSelect(model) }
                  .padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
              ) {
                ModelBrandIcon(brand = model.brand, size = 24.dp)
                Column {
                  Text(
                    text = "@${model.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                  )
                  Text(
                    text = "${model.provider} · Elo ${model.eloScore}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                  )
                }
              }
              Text(
                text = "Compare",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.primaryAccent,
              )
            }
          }
        }
      }
    }

    // Main floating glass input card
    Surface(
      modifier =
        Modifier.fillMaxWidth()
          .shadow(
            elevation = 14.dp,
            shape = RoundedCornerShape(28.dp),
            ambientColor = if (colors.isDark) Color(0x88000000) else Color(0x2B7C3AED),
            spotColor = if (colors.isDark) Color(0x88000000) else Color(0x2B7C3AED),
          ),
      shape = RoundedCornerShape(28.dp),
      color = colors.glassElevated,
      border =
        BorderStroke(
          1.2.dp,
          Brush.linearGradient(
            colors =
              listOf(
                colors.glassBorder,
                colors.accentGlowBorder,
                OrbPink.copy(alpha = if (colors.isDark) 0.3f else 0.45f),
              )
          ),
        ),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Attachment preview chip
        AnimatedVisibility(visible = pendingAttachment != null) {
          pendingAttachment?.let { att ->
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = colors.primaryAccent.copy(alpha = 0.12f),
              border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.28f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (att.isImage || att.isVideo) {
                  AsyncImage(
                    model = att.uriString,
                    contentDescription = att.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)),
                  )
                } else {
                  Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = att.displayName,
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(22.dp),
                  )
                }
                Column(modifier = Modifier.weight(1f, fill = false)) {
                  Text(
                    text = att.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = att.sizeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                  )
                }
                IconButton(
                  onClick = onClearAttachment,
                  modifier = Modifier.size(28.dp).testTag("clear_attachment_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove attachment",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
          }
        }

        // Top row: Auto-expanding text field + Voice Mic / Send / Stop button
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.Bottom,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier = Modifier.weight(1f).padding(start = 6.dp, top = 8.dp, bottom = 8.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            if (promptText.isEmpty()) {
              Text(
                text = if (isListeningVoice) "Listening..." else "Ask anything...",
                style = MaterialTheme.typography.bodyLarge,
                color = if (isListeningVoice) colors.primaryAccent else colors.textSecondary,
              )
            }
            BasicTextField(
              value = promptText,
              onValueChange = onPromptChange,
              textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
              cursorBrush = SolidColor(colors.primaryAccent),
              maxLines = 5,
              modifier = Modifier.fillMaxWidth().testTag("prompt_input_field"),
            )
          }

          val hasPayload = promptText.isNotBlank() || pendingAttachment != null
          val buttonBrush =
            Brush.linearGradient(
              colors = listOf(colors.primaryAccent, OrbViolet)
            )

          Surface(
            onClick = {
              when {
                isStreaming -> onStopClick()
                hasPayload -> onSendClick()
                else -> onVoiceClick()
              }
            },
            shape = CircleShape,
            color = Color.Transparent,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .size(44.dp)
                .graphicsLayer {
                  scaleX = micScale
                  scaleY = micScale
                }
                .background(buttonBrush, CircleShape)
                .testTag("voice_send_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              AnimatedContent(
                targetState =
                  when {
                    isStreaming -> 0
                    hasPayload -> 1
                    else -> 2
                  },
                label = "action_icon",
              ) { mode ->
                when (mode) {
                  0 ->
                    Icon(
                      imageVector = Icons.Rounded.Stop,
                      contentDescription = "Stop response",
                      tint = Color.White,
                      modifier = Modifier.size(20.dp),
                    )
                  1 ->
                    Icon(
                      imageVector = Icons.AutoMirrored.Rounded.Send,
                      contentDescription = "Send prompt",
                      tint = Color.White,
                      modifier = Modifier.size(20.dp),
                    )
                  else ->
                    Icon(
                      imageVector = Icons.Rounded.Mic,
                      contentDescription =
                        if (isListeningVoice) "Stop voice input" else "Voice input",
                      tint = Color.White,
                      modifier = Modifier.size(21.dp),
                    )
                }
              }
            }
          }
        }

        // Bottom control row: +, Camera, ⚡ A ⌄ Modality, Model ⌄
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            // '+' Button
            Surface(
              onClick = onOpenAttachSheet,
              shape = CircleShape,
              color = colors.glassSurface,
              border = BorderStroke(1.dp, colors.glassBorder),
              modifier = Modifier.size(38.dp).testTag("attach_plus_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.Add,
                  contentDescription = "Open attachments",
                  tint = colors.textPrimary,
                  modifier = Modifier.size(20.dp),
                )
              }
            }

            // Direct Camera Icon shortcut
            Surface(
              onClick = onCameraShortcut,
              shape = CircleShape,
              color = colors.glassSurface,
              border = BorderStroke(1.dp, colors.glassBorder),
              modifier = Modifier.size(38.dp).testTag("camera_shortcut_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.CameraAlt,
                  contentDescription = "Capture photo with camera",
                  tint = colors.textPrimary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            // Modality / Task Selector (⚡ A ⌄)
            Box {
              Surface(
                onClick = { onToggleModalityMenu(!isModalityMenuOpen) },
                shape = RoundedCornerShape(999.dp),
                color = colors.glassSurface,
                border = BorderStroke(1.dp, colors.glassBorder),
                modifier = Modifier.testTag("modality_selector"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = "Modality",
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(3.dp))
                  Text(
                    text = modality.shortTag,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                  )
                  Spacer(modifier = Modifier.width(2.dp))
                  Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Choose modality",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }

              DropdownMenu(
                expanded = isModalityMenuOpen,
                onDismissRequest = { onToggleModalityMenu(false) },
                modifier = Modifier.background(colors.glassElevated),
              ) {
                Modality.entries.forEach { item ->
                  val selected = item == modality
                  DropdownMenuItem(
                    leadingIcon = {
                      Icon(
                        imageVector =
                          when (item) {
                            Modality.AUTO -> Icons.Rounded.Bolt
                            Modality.TEXT -> Icons.Rounded.TextFields
                            Modality.CODE -> Icons.Rounded.Code
                            Modality.WEB_SEARCH -> Icons.Rounded.Public
                            Modality.IMAGE -> Icons.Rounded.Image
                            Modality.VIDEO -> Icons.Rounded.Videocam
                          },
                        contentDescription = null,
                        tint = if (selected) colors.primaryAccent else colors.textSecondary,
                      )
                    },
                    trailingIcon = {
                      if (selected) {
                        Icon(
                          imageVector = Icons.Rounded.Check,
                          contentDescription = "Selected",
                          tint = colors.primaryAccent,
                          modifier = Modifier.size(18.dp),
                        )
                      }
                    },
                    text = {
                      Column {
                        Text(
                          text = item.label,
                          style = MaterialTheme.typography.labelLarge,
                          color = colors.textPrimary,
                        )
                        Text(
                          text = item.description,
                          style = MaterialTheme.typography.labelMedium,
                          color = colors.textSecondary,
                        )
                      }
                    },
                    onClick = { onSelectModality(item) },
                  )
                }
              }
            }

            // Model Selector Pill (Model ⌄)
            Surface(
              onClick = onOpenModelSheet,
              shape = RoundedCornerShape(999.dp),
              color = colors.primaryAccent.copy(alpha = 0.13f),
              border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.28f)),
              modifier = Modifier.testTag("model_selector"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                ModelBrandIcon(
                  brand = primaryModelBrand,
                  size = 18.dp,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = modelPillLabel,
                  style = MaterialTheme.typography.labelLarge,
                  color = colors.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.widthIn(max = 104.dp),
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                  imageVector = Icons.Rounded.KeyboardArrowDown,
                  contentDescription = "Select model",
                  tint = colors.primaryAccent,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}
