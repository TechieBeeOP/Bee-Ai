package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.AdaptiveIconMaskPreviewDialog
import com.example.ui.components.AiOrbView
import com.example.ui.components.ArenaLeaderboardSheet
import com.example.ui.components.ArenaLoginWebViewDialog
import com.example.ui.components.AttachmentOptionsBottomSheet
import com.example.ui.components.BeeAiDrawerContent
import com.example.ui.components.ChatMessageList
import com.example.ui.components.FloatingInputCard
import com.example.ui.components.HtmlLivePreviewDialog
import com.example.ui.components.ModelSearchBottomSheet
import com.example.ui.components.PastelMeshBackground
import com.example.ui.components.PersistentArenaWebViewHost
import com.example.ui.components.QuickActionsGrid
import com.example.ui.components.SettingsDialog
import com.example.ui.components.TopHeaderBar
import com.example.ui.components.ZoomedMediaDialog
import com.example.ui.theme.BeeAiTheme
import com.example.ui.theme.LocalBeeAiColors
import com.example.utils.AttachmentHelper
import com.example.viewmodel.BeeAiViewModel
import kotlinx.coroutines.launch

@Composable
private fun DeleteConversationDialog(
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Delete conversation?") },
    text = { Text("This conversation will be permanently deleted.") },
    confirmButton = {
      TextButton(onClick = onConfirm) {
        Text("Delete")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun BeeAiAppScreen(viewModel: BeeAiViewModel) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
  val snackbarHostState = remember { SnackbarHostState() }

  var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
  var pendingDeleteId by remember { mutableStateOf<String?>(null) }

  val cameraLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
      if (success) {
        pendingCameraUri?.let { uri ->
          viewModel.attachUri(uri, defaultName = "Camera Photo")
        }
      }
      pendingCameraUri = null
    }

  val launchCamera = {
    val tempUri = AttachmentHelper.createCameraTempUri(context)
    pendingCameraUri = tempUri
    cameraLauncher.launch(tempUri)
  }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        launchCamera()
      } else {
        viewModel.showMessage("Camera permission is needed to take photos.")
      }
    }

  val requestAndLaunchCamera = {
    viewModel.setAttachSheetOpen(false)
    val hasCam =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    if (hasCam) {
      launchCamera()
    } else {
      cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  val photoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
      if (uris.isNotEmpty()) {
        viewModel.attachUris(uris)
      }
    }

  val filePickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        viewModel.attachUri(uri, defaultName = "Document")
      }
    }

  val audioPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        viewModel.startVoiceListening()
      } else {
        viewModel.showMessage("Microphone permission is needed for voice input.")
      }
    }

  val toggleVoice = {
    if (uiState.isListeningVoice) {
      viewModel.stopVoiceListening()
    } else {
      val hasAudio =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
      if (hasAudio) {
        viewModel.startVoiceListening()
      } else {
        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
      }
    }
  }

  LaunchedEffect(uiState.snackbarMessage) {
    uiState.snackbarMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearSnackbar()
    }
  }

  val hasOverlayOpen =
    drawerState.isOpen ||
      uiState.isStreaming ||
      uiState.isAttachSheetOpen ||
      uiState.isModelSheetOpen ||
      uiState.isSettingsOpen ||
      uiState.isLeaderboardOpen ||
      uiState.isArenaLoginOpen ||
      uiState.isIconPreviewOpen

  BackHandler(enabled = hasOverlayOpen) {
    when {
      drawerState.isOpen -> scope.launch { drawerState.close() }
      uiState.isArenaLoginOpen -> viewModel.closeArenaLogin(false)
      uiState.isAttachSheetOpen -> viewModel.setAttachSheetOpen(false)
      uiState.isModelSheetOpen -> viewModel.setModelSheetOpen(false)
      uiState.isSettingsOpen -> viewModel.setSettingsOpen(false)
      uiState.isLeaderboardOpen -> viewModel.setLeaderboardOpen(false)
      uiState.isIconPreviewOpen -> viewModel.setIconPreviewOpen(false)
      uiState.isStreaming -> viewModel.stopStreaming()
    }
  }

  BeeAiTheme(darkTheme = uiState.isDarkTheme) {
    val colors = LocalBeeAiColors.current
    ModalNavigationDrawer(
      drawerState = drawerState,
      drawerContent = {
        BeeAiDrawerContent(
          conversations = uiState.conversations,
          activeConversationId = uiState.activeConversationId,
          isDarkTheme = uiState.isDarkTheme,
          arenaConnected = uiState.arenaAccountConnected,
          onNewChat = {
            viewModel.startNewChat()
            scope.launch { drawerState.close() }
          },
          onSelectConversation = {
            viewModel.openConversation(it)
            scope.launch { drawerState.close() }
          },
          onDeleteConversation = { pendingDeleteId = it },
          onOpenLeaderboard = {
            scope.launch { drawerState.close() }
            viewModel.setLeaderboardOpen(true)
          },
          onToggleTheme = { viewModel.toggleTheme(it) },
          onConnectArenaAccount = {
            scope.launch { drawerState.close() }
            viewModel.openArenaLogin()
          },
          onCloseDrawer = { scope.launch { drawerState.close() } },
        )
      },
    ) {
      PastelMeshBackground {
        Scaffold(
          containerColor = Color.Transparent,
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
          topBar = {
            TopHeaderBar(
              connectionStatus = uiState.connectionStatus,
              onOpenDrawer = { scope.launch { drawerState.open() } },
              onOpenSettings = { viewModel.setSettingsOpen(true) },
              onStatusClick = { viewModel.openArenaLogin() },
            )
          },
          bottomBar = {
            Box(
              modifier = Modifier.fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              FloatingInputCard(
                promptText = uiState.promptText,
                pendingAttachment = uiState.pendingAttachment,
                modality = uiState.modality,
                modelPillLabel = uiState.currentModelPillLabel,
                primaryModelBrand = uiState.primaryModel.brand,
                isListeningVoice = uiState.isListeningVoice,
                isStreaming = uiState.isStreaming,
                mentionQuery = uiState.mentionQuery,
                availableModels = uiState.availableModels,
                isModalityMenuOpen = uiState.isModalityMenuOpen,
                onPromptChange = { viewModel.updatePromptText(it) },
                onMentionSelect = { viewModel.insertMentionModel(it) },
                onClearAttachment = { viewModel.clearAttachment() },
                onOpenAttachSheet = { viewModel.setAttachSheetOpen(true) },
                onCameraShortcut = requestAndLaunchCamera,
                onVoiceClick = toggleVoice,
                onSendClick = { viewModel.sendPrompt() },
                onStopClick = { viewModel.stopStreaming() },
                onToggleModalityMenu = { viewModel.setModalityMenuOpen(it) },
                onSelectModality = { viewModel.selectModality(it) },
                onOpenModelSheet = { viewModel.setModelSheetOpen(true) },
                modifier = Modifier.widthIn(max = 760.dp),
              )
            }
          },
        ) { innerPadding ->
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(innerPadding),
            contentAlignment = Alignment.Center,
          ) {
            AnimatedContent(
              targetState = uiState.messages.isEmpty(),
              transitionSpec = {
                fadeIn(tween(260)) togetherWith fadeOut(tween(200))
              },
              label = "home_chat_transition",
              modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            ) { isEmptyState ->
              if (isEmptyState) {
                Column(
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.SpaceBetween,
                ) {
                  Spacer(modifier = Modifier.height(6.dp))

                  Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                  ) {
                    Text(
                      text = "What would you like to do?",
                      style = MaterialTheme.typography.headlineMedium,
                      color = colors.primaryAccent,
                      textAlign = TextAlign.Center,
                      modifier = Modifier.padding(horizontal = 16.dp),
                    )

                    AiOrbView(
                      isListening = uiState.isListeningVoice,
                      isStreaming = uiState.isStreaming,
                      rmsAmplitude = uiState.voiceRmsAmplitude,
                    )
                  }

                  QuickActionsGrid(
                    isExpanded = uiState.isViewMoreExpanded,
                    onActionClick = { viewModel.applyQuickAction(it) },
                    onToggleExpand = { viewModel.toggleViewMore() },
                    modifier = Modifier.padding(bottom = 8.dp),
                  )
                }
              } else {
                ChatMessageList(
                  messages = uiState.messages,
                  onVote = { turnGroupId, vote ->
                    viewModel.submitBattleVote(turnGroupId, vote)
                  },
                  onZoomMedia = { viewModel.setZoomedMediaUrl(it) },
                  onSaveMedia = { viewModel.saveGeneratedMedia(it) },
                  onPreviewHtml = { viewModel.setPreviewHtmlCode(it) },
                  onShowCopied = { viewModel.showMessage(it) },
                )
              }
            }
          }
        }
      }
    }

    if (uiState.isAttachSheetOpen) {
      AttachmentOptionsBottomSheet(
        onDismiss = { viewModel.setAttachSheetOpen(false) },
        onCameraClick = requestAndLaunchCamera,
        onPhotosClick = {
          viewModel.setAttachSheetOpen(false)
          photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
          )
        },
        onFilesClick = {
          viewModel.setAttachSheetOpen(false)
          filePickerLauncher.launch(arrayOf("*/*"))
        },
      )
    }

    if (uiState.isModelSheetOpen) {
      ModelSearchBottomSheet(
        models = uiState.availableModels,
        selectedChatMode = uiState.chatMode,
        primaryModelId = uiState.primaryModelId,
        secondaryModelId = uiState.secondaryModelId,
        activeFilterTab = uiState.modelFilterTab,
        searchQuery = uiState.modelSearchQuery,
        onSearchQueryChange = { viewModel.setModelSearchQuery(it) },
        onFilterTabChange = { viewModel.setModelFilterTab(it) },
        onChatModeChange = { viewModel.selectChatMode(it) },
        onModelSelect = { model, secondary -> viewModel.selectModel(model, secondary) },
        onDismiss = { viewModel.setModelSheetOpen(false) },
      )
    }

    if (uiState.isLeaderboardOpen) {
      ArenaLeaderboardSheet(
        onSelectModel = { modelName ->
          val matched =
            uiState.availableModels.firstOrNull {
              it.name.equals(modelName, ignoreCase = true)
            }
          if (matched != null) {
            viewModel.selectModel(matched, false)
            viewModel.showMessage("Selected ${matched.name}")
          }
        },
        onDismiss = { viewModel.setLeaderboardOpen(false) },
      )
    }

    if (uiState.isSettingsOpen) {
      SettingsDialog(
        isDarkTheme = uiState.isDarkTheme,
        onToggleTheme = { viewModel.toggleTheme(it) },
        onNewChat = { viewModel.startNewChat() },
        onConnectArena = { viewModel.openArenaLogin() },
        onOpenIconPreviews = { viewModel.setIconPreviewOpen(true) },
        onDismiss = { viewModel.setSettingsOpen(false) },
      )
    }

    if (uiState.isIconPreviewOpen) {
      AdaptiveIconMaskPreviewDialog(
        onDismiss = { viewModel.setIconPreviewOpen(false) }
      )
    }

    pendingDeleteId?.let { deleteId ->
      DeleteConversationDialog(
        onConfirm = {
          viewModel.deleteConversation(deleteId)
          pendingDeleteId = null
          scope.launch { drawerState.close() }
        },
        onDismiss = { pendingDeleteId = null },
      )
    }

    PersistentArenaWebViewHost(
      bridge = viewModel.bridge,
      visible = uiState.isArenaLoginOpen,
    )

    if (uiState.isArenaLoginOpen) {
      ArenaLoginWebViewDialog(
        bridge = viewModel.bridge,
        challengeReason = uiState.challengeReason,
        onClose = { connected -> viewModel.closeArenaLogin(connected) },
      )
    }

    uiState.zoomedMediaUrl?.let { url ->
      ZoomedMediaDialog(
        mediaUrl = url,
        onSave = { viewModel.saveGeneratedMedia(url) },
        onDismiss = { viewModel.setZoomedMediaUrl(null) },
      )
    }

    uiState.previewHtmlCode?.let { html ->
      HtmlLivePreviewDialog(
        htmlCode = html,
        onDismiss = { viewModel.setPreviewHtmlCode(null) },
      )
    }
  }
}
