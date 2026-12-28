package com.example.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.bridge.ArenaWebViewBridge
import com.example.data.local.ConversationEntity
import com.example.ui.theme.EmeraldConnected
import com.example.ui.theme.LocalBeeAiColors
import java.io.File

@Composable
fun BeeAiDrawerContent(
  conversations: List<ConversationEntity>,
  activeConversationId: String?,
  isDarkTheme: Boolean,
  arenaConnected: Boolean,
  onNewChat: () -> Unit,
  onSelectConversation: (String) -> Unit,
  onDeleteConversation: (String) -> Unit,
  onOpenLeaderboard: () -> Unit,
  onToggleTheme: (Boolean) -> Unit,
  onConnectArenaAccount: () -> Unit,
  onCloseDrawer: () -> Unit,
) {
  val colors = LocalBeeAiColors.current
  ModalDrawerSheet(
    drawerContainerColor = colors.glassElevated,
    modifier = Modifier.width(310.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxHeight().statusBarsPadding().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Bee Ai",
          style = MaterialTheme.typography.headlineMedium,
          color = colors.textPrimary,
        )
        IconButton(onClick = onCloseDrawer) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Close drawer",
            tint = colors.textSecondary,
          )
        }
      }

      Button(
        onClick = {
          onNewChat()
          onCloseDrawer()
        },
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = colors.primaryAccent),
        modifier = Modifier.fillMaxWidth().testTag("drawer_new_chat"),
      ) {
        Icon(imageVector = Icons.Rounded.AddComment, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text("New Chat")
      }

      Surface(
        onClick = {
          onOpenLeaderboard()
          onCloseDrawer()
        },
        shape = RoundedCornerShape(14.dp),
        color = colors.glassSurface,
        border = BorderStroke(1.dp, colors.glassBorder),
        modifier = Modifier.fillMaxWidth().testTag("drawer_leaderboard"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.EmojiEvents,
            contentDescription = null,
            tint = colors.primaryAccent,
          )
          Text(
            text = "Arena Leaderboard",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.History,
          contentDescription = null,
          tint = colors.textSecondary,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = "Chat History",
          style = MaterialTheme.typography.labelLarge,
          color = colors.textSecondary,
        )
      }

      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (conversations.isEmpty()) {
          item {
            Text(
              text = "No saved conversations yet. Start asking anything!",
              style = MaterialTheme.typography.bodyMedium,
              color = colors.textSecondary,
              modifier = Modifier.padding(vertical = 12.dp),
            )
          }
        } else {
          items(conversations, key = { it.id }) { conv ->
            val selected = conv.id == activeConversationId
            Surface(
              onClick = {
                onSelectConversation(conv.id)
                onCloseDrawer()
              },
              shape = RoundedCornerShape(14.dp),
              color =
                if (selected) colors.primaryAccent.copy(alpha = 0.14f) else colors.glassSurface,
              border =
                BorderStroke(
                  1.dp,
                  if (selected) colors.primaryAccent else colors.glassBorder,
                ),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = conv.title,
                  style = MaterialTheme.typography.bodyMedium,
                  color = colors.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = { onDeleteConversation(conv.id) },
                  modifier = Modifier.size(32.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete conversation",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }
      }

      HorizontalDivider(color = colors.glassBorder)

      // Light / Dark Theme toggle
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (isDarkTheme) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
            contentDescription = null,
            tint = colors.primaryAccent,
          )
          Text(
            text = if (isDarkTheme) "OLED Dark Mode" else "Pastel Light Mode",
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
          )
        }
        Switch(
          checked = isDarkTheme,
          onCheckedChange = onToggleTheme,
          modifier = Modifier.testTag("theme_toggle_switch"),
        )
      }

      // Connect Arena.ai Account
      Surface(
        onClick = {
          onConnectArenaAccount()
          onCloseDrawer()
        },
        shape = RoundedCornerShape(16.dp),
        color = colors.primaryAccent.copy(alpha = 0.15f),
        border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().testTag("connect_arena_button"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Login,
            contentDescription = null,
            tint = if (arenaConnected) EmeraldConnected else colors.primaryAccent,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = if (arenaConnected) "Arena.ai Account Linked" else "Connect Arena.ai Account",
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
          )
        }
      }
    }
  }
}

@Composable
fun SettingsDialog(
  isDarkTheme: Boolean,
  onToggleTheme: (Boolean) -> Unit,
  onNewChat: () -> Unit,
  onConnectArena: () -> Unit,
  onOpenIconPreviews: () -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = LocalBeeAiColors.current
  Dialog(onDismissRequest = onDismiss) {
    FrostedGlassCard(shape = RoundedCornerShape(28.dp), elevation = 16.dp) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Settings & Actions",
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
          )
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.textSecondary)
          }
        }

        Surface(
          onClick = {
            onNewChat()
            onDismiss()
          },
          shape = RoundedCornerShape(16.dp),
          color = colors.primaryAccent.copy(alpha = 0.14f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Rounded.AddComment, contentDescription = null, tint = colors.primaryAccent)
            Text("Start New Chat", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Dark OLED Mode", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
          Switch(checked = isDarkTheme, onCheckedChange = onToggleTheme)
        }

        Surface(
          onClick = {
            onDismiss()
            onConnectArena()
          },
          shape = RoundedCornerShape(16.dp),
          color = colors.glassSurface,
          border = BorderStroke(1.dp, colors.glassBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Rounded.Login, contentDescription = null, tint = colors.primaryAccent)
            Text("Connect Arena.ai Account", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
          }
        }

        Surface(
          onClick = {
            onDismiss()
            onOpenIconPreviews()
          },
          shape = RoundedCornerShape(16.dp),
          color = colors.glassSurface,
          border = BorderStroke(1.dp, colors.glassBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Rounded.Apps, contentDescription = null, tint = colors.primaryAccent)
            Text("Adaptive Icon Mask Previews", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdaptiveIconMaskPreviewDialog(onDismiss: () -> Unit) {
  val colors = LocalBeeAiColors.current
  val teardropShape =
    remember {
      GenericShape { size, _ ->
        val w = size.width
        val h = size.height
        moveTo(w * 0.5f, 0f)
        cubicTo(w * 0.85f, 0f, w, h * 0.25f, w, h * 0.55f)
        cubicTo(w, h * 0.82f, w * 0.8f, h, w * 0.5f, h)
        cubicTo(w * 0.2f, h, 0f, h * 0.82f, 0f, h * 0.55f)
        cubicTo(0f, h * 0.15f, w * 0.15f, 0f, w * 0.5f, 0f)
        close()
      }
    }

  val masks: List<Triple<String, Shape, Boolean>> =
    listOf(
      Triple("Circle", CircleShape, false),
      Triple("Squircle", RoundedCornerShape(32), false),
      Triple("Rounded Sq", RoundedCornerShape(18.dp), false),
      Triple("Rounded Rect", RoundedCornerShape(12.dp), false),
      Triple("Teardrop", teardropShape, false),
      Triple("Themed Mono", CircleShape, true),
    )

  Dialog(onDismissRequest = onDismiss) {
    FrostedGlassCard(shape = RoundedCornerShape(28.dp), elevation = 16.dp) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Bee AI Adaptive Icon Masks",
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
          )
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.textSecondary)
          }
        }

        Text(
          text = "Previews of the single adaptive foreground + gradient background rendered across Android launcher shapes.",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.textSecondary,
        )

        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalArrangement = Arrangement.spacedBy(14.dp),
          maxItemsInEachRow = 3,
        ) {
          masks.forEach { (label, shape, monochrome) ->
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(
                modifier =
                  Modifier.size(72.dp)
                    .clip(shape)
                    .background(
                      if (monochrome) {
                        colors.primaryAccent.copy(alpha = 0.20f)
                      } else {
                        Color.Transparent
                      }
                    ),
                contentAlignment = Alignment.Center,
              ) {
                if (monochrome) {
                  Image(
                    painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                    contentDescription = "$label icon preview",
                    colorFilter = ColorFilter.tint(colors.primaryAccent),
                    modifier = Modifier.requiredSize(108.dp),
                  )
                } else {
                  Image(
                    painter = painterResource(id = R.drawable.ic_launcher_background),
                    contentDescription = null,
                    modifier = Modifier.requiredSize(108.dp),
                  )
                  Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = "$label icon preview",
                    modifier = Modifier.requiredSize(108.dp),
                  )
                }
              }
              Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.textPrimary,
              )
            }
          }
        }
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PersistentArenaWebViewHost(bridge: ArenaWebViewBridge, visible: Boolean) { if (!visible) { androidx.compose.runtime.key(visible) { AndroidView(factory = { ctx -> FrameLayout(ctx).apply { val sharedWv = bridge.getSharedWebView(); if (sharedWv != null) { (sharedWv.parent as? ViewGroup)?.removeView(sharedWv); sharedWv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); addView(sharedWv) } } }, modifier = Modifier.size(1.dp).graphicsLayer { alpha = 0f }) } }bridge: ArenaWebViewBridge, visible: Boolean) { if (!visible) { androidx.compose.runtime.key(visible) { AndroidView(factory = { ctx -> FrameLayout(ctx).apply { val sharedWv = bridge.getSharedWebView(); if (sharedWv != null) { (sharedWv.parent as? ViewGroup)?.removeView(sharedWv); sharedWv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); addView(sharedWv) } } }, modifier = Modifier.size(1.dp).graphicsLayer { alpha = 0f }) } }
  @SuppressLint("SetJavaScriptEnabled") @Composable fun ArenaLoginWebViewDialog(bridge: ArenaWebViewBridge? = null,
  challengeReason: String? = null,
  onClose: (connected: Boolean) -> Unit,
) {
  val colors = LocalBeeAiColors.current

  DisposableEffect(bridge) {
    bridge?.notifyPopupStateChanged(true)
    onDispose {
      bridge?.notifyPopupStateChanged(false)
    }
  }

  val headerTitle =
    when (challengeReason) {
      "cloudflare" -> "Verify Human (Cloudflare)"
      "login" -> "Sign in to Arena.ai"
      else -> "Arena.ai Live Session"
    }

  Dialog(
    onDismissRequest = { onClose(false) },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(modifier = Modifier.fillMaxSize(), color = colors.meshTop) {
      Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = headerTitle,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = colors.textPrimary,
            )
            Text(
              text = "Complete verification or login — closes automatically once ready",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            IconButton(onClick = { bridge?.reloadArenaSession() }) {
              Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = colors.textPrimary)
            }
            Button(
              onClick = { onClose(true) },
              colors = ButtonDefaults.buttonColors(containerColor = colors.primaryAccent),
            ) {
              Text("Done")
            }
            IconButton(onClick = { onClose(false) }) {
              Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.textPrimary)
            }
          }
        }

        AndroidView(
          factory = { ctx ->
            FrameLayout(ctx).apply {
              val sharedWv = bridge?.getSharedWebView()
              if (sharedWv != null) {
                (sharedWv.parent as? ViewGroup)?.removeView(sharedWv)
                addView(
                  sharedWv,
                  FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                  ),
                )
              }
            }
          },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}

@Composable
fun ZoomedMediaDialog(
  mediaUrl: String,
  onSave: () -> Unit,
  onDismiss: () -> Unit,
) {
  var scale by remember { mutableFloatStateOf(1f) }
  val model: Any = if (mediaUrl.startsWith("/")) File(mediaUrl) else mediaUrl
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color(0xEE0D0B14))
          .clickable(onClick = onDismiss),
    ) {
      AsyncImage(
        model = model,
        contentDescription = "Zoomed media preview",
        contentScale = ContentScale.Fit,
        modifier =
          Modifier.fillMaxSize()
            .padding(24.dp)
            .pointerInput(Unit) {
              detectTransformGestures { _, _, zoom, _ ->
                scale = (scale * zoom).coerceIn(1f, 3.5f)
              }
            }
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
            },
      )

      Row(
        modifier =
          Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          onClick = onSave,
          shape = RoundedCornerShape(999.dp),
          color = Color(0xFF6366F1),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = "Save", tint = Color.White, modifier = Modifier.size(18.dp))
            Text("Save", color = Color.White, style = MaterialTheme.typography.labelLarge)
          }
        }
        Surface(
          onClick = onDismiss,
          shape = CircleShape,
          color = Color(0x55FFFFFF),
          modifier = Modifier.size(40.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, contentDescription = "Close zoom", tint = Color.White)
          }
        }
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlLivePreviewDialog(
  htmlCode: String,
  onDismiss: () -> Unit,
) {
  val colors = LocalBeeAiColors.current
  val holder = remember { object { var webView: WebView? = null } }
  DisposableEffect(Unit) { onDispose { holder.webView?.destroy() } }
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(modifier = Modifier.fillMaxSize(), color = colors.meshTop) {
      Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Website Live Preview",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary,
          )
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close preview", tint = colors.textPrimary)
          }
        }
        AndroidView(
          factory = { ctx ->
            WebView(ctx).also { holder.webView = it }.apply {
              settings.javaScriptEnabled = true
              loadDataWithBaseURL(null, htmlCode, "text/html", "utf-8", null)
            }
          },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}
