package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ArenaCatalog
import com.example.model.ArenaModel
import com.example.model.ChatMode
import com.example.model.ModelCapability
import com.example.model.ModelFilterTab
import com.example.ui.theme.EmeraldConnected
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalBeeAiColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentOptionsBottomSheet(
  onDismiss: () -> Unit,
  onCameraClick: () -> Unit,
  onPhotosClick: () -> Unit,
  onFilesClick: () -> Unit,
) {
  val colors = LocalBeeAiColors.current
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.glassElevated,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "Add to prompt",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = colors.textPrimary,
      )

      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        AttachmentOptionTile(
          title = "Camera",
          subtitle = "Take photo",
          icon = Icons.Rounded.CameraAlt,
          onClick = onCameraClick,
          modifier = Modifier.weight(1f).testTag("sheet_option_camera"),
        )
        AttachmentOptionTile(
          title = "Photos",
          subtitle = "Gallery & Cloud",
          icon = Icons.Rounded.PhotoLibrary,
          onClick = onPhotosClick,
          modifier = Modifier.weight(1f).testTag("sheet_option_photos"),
        )
        AttachmentOptionTile(
          title = "Files",
          subtitle = "Docs & PDFs",
          icon = Icons.Rounded.FolderOpen,
          onClick = onFilesClick,
          modifier = Modifier.weight(1f).testTag("sheet_option_files"),
        )
      }
    }
  }
}

@Composable
private fun AttachmentOptionTile(
  title: String,
  subtitle: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LocalBeeAiColors.current
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(22.dp),
    color = colors.glassSurface,
    border = BorderStroke(1.dp, colors.glassBorder),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(vertical = 18.dp, horizontal = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = colors.primaryAccent.copy(alpha = 0.14f),
        modifier = Modifier.size(46.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = title,
            tint = colors.primaryAccent,
            modifier = Modifier.size(22.dp),
          )
        }
      }
      Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = colors.textPrimary,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelMedium,
        color = colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSearchBottomSheet(
  models: List<ArenaModel>,
  selectedChatMode: ChatMode,
  primaryModelId: String,
  secondaryModelId: String,
  activeFilterTab: ModelFilterTab,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  onFilterTabChange: (ModelFilterTab) -> Unit,
  onChatModeChange: (ChatMode) -> Unit,
  onModelSelect: (ArenaModel, Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = LocalBeeAiColors.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  val tabModels = ArenaCatalog.modelsForTab(activeFilterTab, models)
  val q = searchQuery.trim().lowercase()
  val filteredModels =
    if (q.isEmpty()) {
      tabModels
    } else {
      tabModels.filter { model ->
        model.name.lowercase().contains(q) ||
          model.provider.lowercase().contains(q) ||
          model.badge.lowercase().contains(q) ||
          model.capabilities.any { it.label.lowercase().contains(q) }
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.glassElevated,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 18.dp)
          .padding(bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Search models",
          style = MaterialTheme.typography.titleLarge,
          color = colors.textPrimary,
        )
        IconButton(onClick = onDismiss) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Close model selector",
            tint = colors.textSecondary,
          )
        }
      }

      // Tip Banner
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.primaryAccent.copy(alpha = 0.11f),
        border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.25f)),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = colors.primaryAccent,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = "Tip: Type \"@\" to add up to 2 models and compare them side by side.",
            style = MaterialTheme.typography.labelMedium,
            color = colors.textPrimary,
          )
        }
      }

      // Mode Switcher: Direct Chat, Arena Battle, Side-by-Side
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ChatMode.entries.forEach { mode ->
          val active = mode == selectedChatMode
          Surface(
            onClick = { onChatModeChange(mode) },
            shape = RoundedCornerShape(14.dp),
            color = if (active) colors.primaryAccent else colors.glassSurface,
            border =
              BorderStroke(
                1.dp,
                if (active) colors.primaryAccent else colors.glassBorder,
              ),
            modifier = Modifier.weight(1f).testTag("mode_${mode.name.lowercase()}"),
          ) {
            Text(
              text =
                when (mode) {
                  ChatMode.DIRECT -> "Direct Chat"
                  ChatMode.BATTLE -> "Arena Battle"
                  ChatMode.SIDE_BY_SIDE -> "Side-by-Side"
                },
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = if (active) Color.White else colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            )
          }
        }
      }

      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = { Text("Search models") },
        leadingIcon = {
          Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.primaryAccent,
            unfocusedBorderColor = colors.glassBorder,
          ),
        modifier = Modifier.fillMaxWidth().testTag("model_search_input"),
      )

      // 4 Modality Filter Tabs: T Text, </> Code, Image, Web
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ModelFilterTab.entries.forEach { tab ->
          val active = tab == activeFilterTab
          val tabIcon =
            when (tab) {
              ModelFilterTab.TEXT -> Icons.Rounded.TextFields
              ModelFilterTab.CODE -> Icons.Rounded.Code
              ModelFilterTab.IMAGE -> Icons.Rounded.Image
              ModelFilterTab.WEB -> Icons.Rounded.Public
            }
          Surface(
            onClick = { onFilterTabChange(tab) },
            shape = RoundedCornerShape(999.dp),
            color = if (active) colors.primaryAccent.copy(alpha = 0.16f) else colors.glassSurface,
            border =
              BorderStroke(
                1.dp,
                if (active) colors.primaryAccent else colors.glassBorder,
              ),
            modifier = Modifier.testTag("filter_tab_${tab.name.lowercase()}"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = tabIcon,
                contentDescription = tab.label,
                tint = if (active) colors.primaryAccent else colors.textSecondary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = tab.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (active) colors.primaryAccent else colors.textPrimary,
              )
            }
          }
        }
      }

      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 360.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(filteredModels, key = { "${activeFilterTab.name}_${it.id}" }) { model ->
          val isPrimary = model.id == primaryModelId
          val isSecondary =
            selectedChatMode == ChatMode.SIDE_BY_SIDE && model.id == secondaryModelId
          val isSelected = isPrimary || isSecondary
          val isRouter = model.id == ArenaCatalog.MAX_ROUTER_ID

          Surface(
            onClick = {
              val assignSecondary =
                selectedChatMode == ChatMode.SIDE_BY_SIDE &&
                  !isPrimary &&
                  primaryModelId.isNotEmpty()
              onModelSelect(model, assignSecondary)
              if (selectedChatMode != ChatMode.SIDE_BY_SIDE) {
                onDismiss()
              }
            },
            shape = RoundedCornerShape(16.dp),
            color =
              if (isSelected) EmeraldConnected.copy(alpha = 0.08f) else colors.glassSurface,
            border =
              BorderStroke(
                1.dp,
                if (isSelected) EmeraldConnected.copy(alpha = 0.65f) else colors.glassBorder,
              ),
            modifier = Modifier.fillMaxWidth().testTag("model_row_${model.id}"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              ModelBrandIcon(brand = model.brand, size = 24.dp)

              Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = model.name,
                  style =
                    if (isRouter) {
                      MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    } else {
                      MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Medium,
                      )
                    },
                  color = colors.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )

                if (isRouter) {
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.primaryAccent.copy(alpha = 0.14f),
                  ) {
                    Text(
                      text = "Router",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = colors.primaryAccent,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
              }

              // Subtle capability icons on the right
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                if (ModelCapability.ROUTER in model.capabilities) {
                  Icon(
                    imageVector = Icons.Rounded.AltRoute,
                    contentDescription = "Auto-Router",
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(16.dp),
                  )
                }
                if (ModelCapability.BATTLE in model.capabilities) {
                  Icon(
                    imageVector = Icons.Rounded.CompareArrows,
                    contentDescription = "Battle",
                    tint = colors.textSecondary.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp),
                  )
                }
                if (ModelCapability.WEB_SEARCH in model.capabilities) {
                  Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = "Web Search",
                    tint = colors.textSecondary.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp),
                  )
                }
                if (ModelCapability.IMAGE_EDIT in model.capabilities) {
                  Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = "Image Edit",
                    tint = colors.textSecondary.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp),
                  )
                }
                if (ModelCapability.IMAGE_GEN in model.capabilities) {
                  Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = "Image Gen",
                    tint = colors.textSecondary.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp),
                  )
                }

                if (isSelected) {
                  Surface(
                    shape = CircleShape,
                    color = EmeraldConnected,
                    modifier = Modifier.size(22.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      if (selectedChatMode == ChatMode.SIDE_BY_SIDE) {
                        Text(
                          text = if (isPrimary) "A" else "B",
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                          color = Color.White,
                        )
                      } else {
                        Icon(
                          imageVector = Icons.Rounded.Check,
                          contentDescription = "Active model",
                          tint = Color.White,
                          modifier = Modifier.size(14.dp),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArenaLeaderboardSheet(
  onSelectModel: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = LocalBeeAiColors.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.glassElevated,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 18.dp)
          .padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.EmojiEvents,
            contentDescription = null,
            tint = colors.primaryAccent,
          )
          Text(
            text = "Arena Leaderboard",
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
          )
        }
        IconButton(onClick = onDismiss) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Close leaderboard",
            tint = colors.textSecondary,
          )
        }
      }

      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 390.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(ArenaCatalog.leaderboard, key = { it.rank }) { entry ->
          Surface(
            onClick = {
              onSelectModel(entry.modelName)
              onDismiss()
            },
            shape = RoundedCornerShape(16.dp),
            color = colors.glassSurface,
            border = BorderStroke(1.dp, colors.glassBorder),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
              ) {
                Surface(
                  shape = CircleShape,
                  color = colors.primaryAccent.copy(alpha = 0.16f),
                  modifier = Modifier.size(30.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = "#${entry.rank}",
                      style = MaterialTheme.typography.labelLarge,
                      color = colors.primaryAccent,
                    )
                  }
                }
                ModelBrandIcon(
                  brand = ArenaCatalog.inferBrandForId(entry.modelName),
                  size = 24.dp,
                )
                Column {
                  Text(
                    text = entry.modelName,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                  )
                  Text(
                    text = "${entry.organization} · ${entry.category} · ${entry.votes} votes",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                  )
                }
              }
              Column(horizontalAlignment = Alignment.End) {
                Text(
                  text = "${entry.elo}",
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  color = colors.primaryAccent,
                )
                Text(
                  text = "Elo",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.textSecondary,
                )
              }
            }
          }
        }
      }
    }
  }
}
