package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.bridge.ArenaWebViewBridge
import com.example.bridge.StreamUpdate
import com.example.data.local.BeeAiDatabase
import com.example.data.local.BeeAiPreferences
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.data.local.PreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.model.ArenaCatalog
import com.example.model.ArenaModel
import com.example.model.AttachmentItem
import com.example.model.BattleVote
import com.example.model.ChatMode
import com.example.model.ConnectionStatus
import com.example.model.MessageRole
import com.example.model.Modality
import com.example.model.ModelCapability
import com.example.model.ModelFilterTab
import com.example.utils.AttachmentHelper
import com.example.utils.VoiceRecognizerHelper
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BeeAiUiState(
  val isDarkTheme: Boolean = false,
  val chatMode: ChatMode = ChatMode.DIRECT,
  val modality: Modality = Modality.AUTO,
  val primaryModelId: String = ArenaCatalog.MAX_ROUTER_ID,
  val secondaryModelId: String = "gemini-3.8-flash-high",
  val arenaAccountConnected: Boolean = false,
  val connectionStatus: ConnectionStatus = ConnectionStatus.CONNECTED,
  val availableModels: List<ArenaModel> = ArenaCatalog.defaultModels,
  val conversations: List<ConversationEntity> = emptyList(),
  val activeConversationId: String? = null,
  val messages: List<MessageEntity> = emptyList(),
  val promptText: String = "",
  val pendingAttachment: AttachmentItem? = null,
  val pendingAttachments: List<AttachmentItem> = emptyList(),
  val isListeningVoice: Boolean = false,
  val voiceRmsAmplitude: Float = 0f,
  val isStreaming: Boolean = false,
  val isViewMoreExpanded: Boolean = false,
  val mentionQuery: String? = null,
  val modelFilterTab: ModelFilterTab = ModelFilterTab.TEXT,
  val modelSearchQuery: String = "",
  val isAttachSheetOpen: Boolean = false,
  val isModalityMenuOpen: Boolean = false,
  val isModelSheetOpen: Boolean = false,
  val isLeaderboardOpen: Boolean = false,
  val isSettingsOpen: Boolean = false,
  val isArenaLoginOpen: Boolean = false,
  val challengeReason: String? = null,
  val isIconPreviewOpen: Boolean = false,
  val zoomedMediaUrl: String? = null,
  val previewHtmlCode: String? = null,
  val snackbarMessage: String? = null,
) {
  val primaryModel: ArenaModel
    get() = availableModels.firstOrNull { it.id == primaryModelId } ?: availableModels.first()

  val secondaryModel: ArenaModel
    get() =
      availableModels.firstOrNull { it.id == secondaryModelId }
        ?: availableModels.getOrElse(1) { availableModels.first() }

  val currentModelPillLabel: String
    get() =
      when (chatMode) {
        ChatMode.BATTLE -> "Arena Battle"
        ChatMode.SIDE_BY_SIDE -> "${primaryModel.name.substringBefore(" ")} vs ${secondaryModel.name.substringBefore(" ")}"
        ChatMode.DIRECT -> primaryModel.name
      }
}

class BeeAiViewModel(application: Application) : AndroidViewModel(application) {
  private val prefsRepo = PreferencesRepository(application)
  private val chatRepo = ChatRepository(BeeAiDatabase.getInstance(application).beeAiDao())
  val bridge = ArenaWebViewBridge(application, viewModelScope)

  private val activeConversationId = MutableStateFlow<String?>(null)
  private val draftState = MutableStateFlow(DraftOverlayState())

  private var activeMessageAId: String? = null
  private var activeMessageBId: String? = null
  private var activeTurnConversationId: String? = null

  // প্রতি টার্নের জন্য শেষ পাওয়া মিডিয়া ও সমাপ্তির অবস্থা।
  // নতুন আপডেটে মিডিয়া খালি এলে আগেরটা ধরে রাখা হয়, যাতে ইমেজ মুছে না যায়।
  private var lastMediaA = ""
  private var lastMediaB = ""
  private var doneA = false
  private var doneB = false

  private val voiceHelper =
    VoiceRecognizerHelper(
      context = application,
      onPartial = { partial -> updatePromptText(partial) },
      onFinal = { finalText -> updatePromptText(finalText) },
      onRms = { rms -> draftState.value = draftState.value.copy(voiceRmsAmplitude = rms) },
      onError = { err -> draftState.value = draftState.value.copy(snackbarMessage = err) },
      onFinished = {
        draftState.value = draftState.value.copy(isListeningVoice = false, voiceRmsAmplitude = 0f)
      },
    )

  init {
    bridge.registerCallbacks(
      onChunk = { update -> handleStreamUpdate(update) },
      onOpenLogin = { openArenaLogin() },
      onAutoCloseLogin = {
        if (draftState.value.isArenaLoginOpen) {
          closeArenaLogin(connected = true)
        }
      },
    )
    bridge.initializeHiddenBridge()
  }

  private val activeMessagesFlow =
    activeConversationId.flatMapLatest { convId ->
      if (convId == null) flowOf(emptyList()) else chatRepo.observeMessages(convId)
    }

  val uiState: StateFlow<BeeAiUiState> =
    combine(
        prefsRepo.preferences,
        bridge.connectionStatus,
        bridge.availableModels,
        chatRepo.conversations,
        activeMessagesFlow,
        activeConversationId,
        draftState,
        bridge.challengeReason,
      ) { values ->
        @Suppress("UNCHECKED_CAST")
        val prefs = values[0] as BeeAiPreferences
        val conn = values[1] as ConnectionStatus
        @Suppress("UNCHECKED_CAST")
        val models = values[2] as List<ArenaModel>
        @Suppress("UNCHECKED_CAST")
        val convs = values[3] as List<ConversationEntity>
        @Suppress("UNCHECKED_CAST")
        val msgs = values[4] as List<MessageEntity>
        val convId = values[5] as String?
        val draft = values[6] as DraftOverlayState
        val challenge = values[7] as String?

        BeeAiUiState(
          isDarkTheme = prefs.isDarkTheme,
          chatMode = prefs.chatMode,
          modality = prefs.modality,
          primaryModelId = prefs.primaryModelId,
          secondaryModelId = prefs.secondaryModelId,
          arenaAccountConnected = prefs.arenaAccountConnected,
          connectionStatus = conn,
          availableModels = models,
          conversations = convs,
          activeConversationId = convId,
          messages = msgs,
          promptText = draft.promptText,
          pendingAttachment = draft.pendingAttachments.firstOrNull(),
          pendingAttachments = draft.pendingAttachments,
          isListeningVoice = draft.isListeningVoice,
          voiceRmsAmplitude = draft.voiceRmsAmplitude,
          isStreaming = draft.isStreaming,
          isViewMoreExpanded = draft.isViewMoreExpanded,
          mentionQuery = draft.mentionQuery,
          modelFilterTab = draft.modelFilterTab,
          modelSearchQuery = draft.modelSearchQuery,
          isAttachSheetOpen = draft.isAttachSheetOpen,
          isModalityMenuOpen = draft.isModalityMenuOpen,
          isModelSheetOpen = draft.isModelSheetOpen,
          isLeaderboardOpen = draft.isLeaderboardOpen,
          isSettingsOpen = draft.isSettingsOpen,
          isArenaLoginOpen = draft.isArenaLoginOpen,
          challengeReason = challenge,
          isIconPreviewOpen = draft.isIconPreviewOpen,
          zoomedMediaUrl = draft.zoomedMediaUrl,
          previewHtmlCode = draft.previewHtmlCode,
          snackbarMessage = draft.snackbarMessage,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BeeAiUiState(),
      )

  fun updatePromptText(text: String) {
    val atIndex = text.lastIndexOf('@')
    val mention =
      if (atIndex >= 0 && (atIndex == 0 || text[atIndex - 1].isWhitespace())) {
        val tail = text.substring(atIndex + 1)
        if (!tail.contains(' ')) tail else null
      } else {
        null
      }
    draftState.value = draftState.value.copy(promptText = text, mentionQuery = mention)
  }

  fun insertMentionModel(model: ArenaModel) {
    val current = draftState.value.promptText
    val atIndex = current.lastIndexOf('@')
    val updatedPrompt = if (atIndex >= 0) current.substring(0, atIndex).trimEnd() else current
    val state = uiState.value
    viewModelScope.launch {
      if (state.primaryModelId != model.id) {
        prefsRepo.setSelectedModels(state.primaryModelId, model.id)
        prefsRepo.setChatMode(ChatMode.SIDE_BY_SIDE)
      }
    }
    draftState.value =
      draftState.value.copy(
        promptText = updatedPrompt,
        mentionQuery = null,
        snackbarMessage = "Comparing ${state.primaryModel.name} + ${model.name}",
      )
  }

  fun toggleTheme(dark: Boolean) {
    viewModelScope.launch { prefsRepo.setDarkTheme(dark) }
  }

  fun selectChatMode(mode: ChatMode) {
    viewModelScope.launch { prefsRepo.setChatMode(mode) }
  }

  fun selectModality(modality: Modality) {
    viewModelScope.launch { prefsRepo.setModality(modality) }
    draftState.value = draftState.value.copy(isModalityMenuOpen = false)
    bridge.syncSelectionToWeb(modality, uiState.value.primaryModel)
    bridge.getAvailableModels(modality)
  }

  fun selectModel(model: ArenaModel, asSecondary: Boolean = false) {
    val state = uiState.value
    viewModelScope.launch {
      if (asSecondary) {
        prefsRepo.setSelectedModels(state.primaryModelId, model.id)
        prefsRepo.setChatMode(ChatMode.SIDE_BY_SIDE)
      } else {
        prefsRepo.setSelectedModels(model.id, state.secondaryModelId)
        if (state.chatMode == ChatMode.BATTLE) {
          prefsRepo.setChatMode(ChatMode.DIRECT)
        }
      }
    }
    // ওয়েবে সবসময় প্রাইমারি মডেল সিঙ্ক হবে, যাতে অ্যাপ ও ওয়েব একই মডেল দেখায়।
    // সেকেন্ডারি সিঙ্ক bridge-এ মাল্টি-মডেল সাপোর্ট যোগ হওয়ার পর করা হবে।
    val primaryAfter = if (asSecondary) state.primaryModel else model
    bridge.syncSelectionToWeb(state.modality, primaryAfter)
  }

  fun toggleViewMore() {
    draftState.value = draftState.value.copy(isViewMoreExpanded = !draftState.value.isViewMoreExpanded)
  }

  fun applyQuickAction(action: QuickActionType) {
    viewModelScope.launch {
      when (action) {
        QuickActionType.BUILD_WEBSITE -> {
          prefsRepo.setModality(Modality.CODE)
          bridge.syncSelectionToWeb(Modality.CODE, uiState.value.primaryModel)
          updatePromptText("Build a modern frosted-glass landing page website for a design studio")
        }
        QuickActionType.GENERATE_IMAGES -> {
          prefsRepo.setModality(Modality.IMAGE)
          bridge.syncSelectionToWeb(Modality.IMAGE, uiState.value.primaryModel)
          updatePromptText("Generate an iridescent violet and cyan 3D glass sculpture in soft studio light")
        }
        QuickActionType.SEARCH_WEB -> {
          prefsRepo.setModality(Modality.WEB_SEARCH)
          bridge.syncSelectionToWeb(Modality.WEB_SEARCH, uiState.value.primaryModel)
          updatePromptText("Search the web for the latest top-ranked AI models on Arena.ai")
        }
        QuickActionType.VIDEO -> {
          prefsRepo.setModality(Modality.VIDEO)
          bridge.syncSelectionToWeb(Modality.VIDEO, uiState.value.primaryModel)
          updatePromptText("Generate a smooth orbital video of glowing crystal ribbons in lavender mist")
        }
        QuickActionType.CODING -> {
          prefsRepo.setModality(Modality.CODE)
          bridge.syncSelectionToWeb(Modality.CODE, uiState.value.primaryModel)
          updatePromptText("Write a clean Jetpack Compose animated glass card component")
        }
        QuickActionType.HARD_PROMPTS -> {
          prefsRepo.setModality(Modality.TEXT)
          bridge.syncSelectionToWeb(Modality.TEXT, uiState.value.primaryModel)
          updatePromptText("Explain how Elo ratings adapt to non-transitive model strengths in Arena battles")
        }
        QuickActionType.ARENA_BATTLE -> {
          prefsRepo.setChatMode(ChatMode.BATTLE)
          prefsRepo.setModality(Modality.AUTO)
          updatePromptText("Compare two creative solutions for an ultra-responsive mobile AI workflow")
        }
      }
    }
  }

  fun startNewChat() {
    bridge.startNewChatOnWeb()
    activeConversationId.value = null
    activeTurnConversationId = null
    activeMessageAId = null
    activeMessageBId = null
    resetTurnFlags()
    draftState.value =
      draftState.value.copy(
        promptText = "",
        pendingAttachments = emptyList(),
        isStreaming = false,
        mentionQuery = null,
      )
  }

  fun openConversation(conversationId: String) {
    bridge.stopGeneration()
    activeConversationId.value = conversationId
    draftState.value = draftState.value.copy(isStreaming = false, mentionQuery = null)
  }

  fun deleteConversation(conversationId: String) {
    val targetTitle =
      uiState.value.conversations.firstOrNull { it.id == conversationId }?.title.orEmpty()
    if (targetTitle.isNotBlank()) {
      bridge.deleteChatOnWeb(targetTitle)
    }
    viewModelScope.launch {
      chatRepo.deleteConversation(conversationId)
      if (activeConversationId.value == conversationId) {
        activeConversationId.value = null
      }
    }
  }

  fun attachUri(uri: Uri, defaultName: String = "Attachment") {
    viewModelScope.launch {
      val item = AttachmentHelper.readAttachment(getApplication(), uri, defaultName)
      val updated = (draftState.value.pendingAttachments + item).distinctBy { it.uriString }
      draftState.value =
        draftState.value.copy(
          pendingAttachments = updated,
          isAttachSheetOpen = false,
        )
    }
  }

  fun attachUris(uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val loaded =
        uris.mapIndexed { idx, uri ->
          AttachmentHelper.readAttachment(getApplication(), uri, "Attachment_${idx + 1}")
        }
      val updated = (draftState.value.pendingAttachments + loaded).distinctBy { it.uriString }
      draftState.value =
        draftState.value.copy(
          pendingAttachments = updated,
          isAttachSheetOpen = false,
        )
    }
  }

  fun removeAttachment(uriString: String) {
    draftState.value =
      draftState.value.copy(
        pendingAttachments = draftState.value.pendingAttachments.filterNot { it.uriString == uriString }
      )
  }

  fun clearAttachment() {
    draftState.value = draftState.value.copy(pendingAttachments = emptyList())
  }

  fun startVoiceListening() {
    draftState.value = draftState.value.copy(isListeningVoice = true)
    voiceHelper.startListening()
  }

  fun stopVoiceListening() {
    voiceHelper.stopListening()
    draftState.value = draftState.value.copy(isListeningVoice = false, voiceRmsAmplitude = 0f)
  }

  fun sendPrompt() {
    val state = uiState.value
    val prompt = state.promptText.trim()
    val attachments = state.pendingAttachments
    if (prompt.isEmpty() && attachments.isEmpty()) return

    val finalPrompt =
      prompt.ifEmpty {
        if (attachments.size == 1) {
          "Analyze attached ${attachments.first().displayName}"
        } else {
          "Analyze attached ${attachments.size} files: ${attachments.joinToString(", ") { it.displayName }}"
        }
      }
    val combinedBase64 = attachments.joinToString("\n") { it.base64Payload }
    val combinedNames = attachments.joinToString(", ") { it.displayName }
    val firstAttachment = attachments.firstOrNull()

    val convId = state.activeConversationId ?: UUID.randomUUID().toString()
    activeConversationId.value = convId
    activeTurnConversationId = convId

    val turnGroupId = UUID.randomUUID().toString()
    val userMsgId = UUID.randomUUID().toString()
    val msgAId = UUID.randomUUID().toString()
    val msgBId =
      if (state.chatMode == ChatMode.BATTLE || state.chatMode == ChatMode.SIDE_BY_SIDE) {
        UUID.randomUUID().toString()
      } else {
        null
      }

    activeMessageAId = msgAId
    activeMessageBId = msgBId
    resetTurnFlags()

    val modelsForTurn =
      when (state.chatMode) {
        ChatMode.DIRECT -> listOf(state.primaryModel)
        ChatMode.SIDE_BY_SIDE -> listOf(state.primaryModel, state.secondaryModel)
        ChatMode.BATTLE -> {
          val pool =
            state.availableModels
              .filter {
                it.id != ArenaCatalog.MAX_ROUTER_ID &&
                  ModelCapability.BATTLE in it.capabilities
              }
              .shuffled()
          if (pool.isEmpty()) {
            listOf(state.primaryModel)
          } else {
            listOf(pool.first(), pool.getOrElse(1) { pool.first() })
          }
        }
      }

    draftState.value =
      draftState.value.copy(
        promptText = "",
        pendingAttachments = emptyList(),
        mentionQuery = null,
        isStreaming = true,
        isViewMoreExpanded = false,
      )

    viewModelScope.launch {
      chatRepo.saveConversation(
        id = convId,
        title = finalPrompt,
        chatMode = state.chatMode,
        modality = state.modality,
        primaryModelId = modelsForTurn.first().id,
        secondaryModelId = modelsForTurn.getOrElse(1) { modelsForTurn.first() }.id,
      )
      chatRepo.insertMessage(
        id = userMsgId,
        conversationId = convId,
        turnGroupId = turnGroupId,
        role = MessageRole.USER,
        modelId = "user",
        content = finalPrompt,
        attachmentUri = firstAttachment?.uriString.orEmpty(),
        attachmentName = combinedNames,
      )

      val modelA = modelsForTurn.first()
      val routedA =
        if (modelA.id == ArenaCatalog.MAX_ROUTER_ID) {
          ArenaCatalog.resolveMaxRouteTarget(state.modality, finalPrompt)
        } else {
          modelA
        }
      chatRepo.insertMessage(
        id = msgAId,
        conversationId = convId,
        turnGroupId = turnGroupId,
        role = MessageRole.ASSISTANT_A,
        modelId = routedA.id,
        revealedModelName =
          when {
            state.chatMode == ChatMode.BATTLE -> "Model A (Anonymous)"
            modelA.id == ArenaCatalog.MAX_ROUTER_ID -> "Max → ${routedA.name}"
            else -> modelA.name
          },
        content = "",
        isStreaming = true,
      )

      if (msgBId != null) {
        val modelB = modelsForTurn.getOrElse(1) { modelA }
        val routedB =
          if (modelB.id == ArenaCatalog.MAX_ROUTER_ID) {
            ArenaCatalog.resolveMaxRouteTarget(state.modality, finalPrompt)
          } else {
            modelB
          }
        chatRepo.insertMessage(
          id = msgBId,
          conversationId = convId,
          turnGroupId = turnGroupId,
          role = MessageRole.ASSISTANT_B,
          modelId = routedB.id,
          revealedModelName =
            when {
              state.chatMode == ChatMode.BATTLE -> "Model B (Anonymous)"
              modelB.id == ArenaCatalog.MAX_ROUTER_ID -> "Max → ${routedB.name}"
              else -> modelB.name
            },
          content = "",
          isStreaming = true,
        )
      }

      bridge.sendPrompt(
        chatMode = state.chatMode,
        modality = state.modality,
        prompt = finalPrompt,
        selectedModels = modelsForTurn,
        attachmentBase64 = combinedBase64,
        attachmentName = combinedNames,
      )
    }
  }

  fun stopStreaming() {
    bridge.stopGeneration()
    draftState.value = draftState.value.copy(isStreaming = false)
    viewModelScope.launch {
      activeMessageAId?.let { id ->
        val existing = uiState.value.messages.firstOrNull { it.id == id }
        if (existing != null) {
          chatRepo.updateStreamingMessage(id, existing.content, isStreaming = false)
        }
      }
      activeMessageBId?.let { id ->
        val existing = uiState.value.messages.firstOrNull { it.id == id }
        if (existing != null) {
          chatRepo.updateStreamingMessage(id, existing.content, isStreaming = false)
        }
      }
    }
  }

  private fun resetTurnFlags() {
    lastMediaA = ""
    lastMediaB = ""
    doneA = false
    doneB = false
  }

  private fun handleStreamUpdate(update: StreamUpdate) {
    val isB = update.target == "B"
    val targetMsgId = if (isB) activeMessageBId else activeMessageAId
    if (targetMsgId == null) return

    // নতুন মিডিয়া এলে সেটা নেওয়া হয়; খালি এলে আগের মিডিয়া ধরে রাখা হয়।
    val media =
      if (update.mediaUrl.isNotEmpty()) {
        if (isB) lastMediaB = update.mediaUrl else lastMediaA = update.mediaUrl
        update.mediaUrl
      } else {
        if (isB) lastMediaB else lastMediaA
      }
    val mediaType = if (media.isNotEmpty()) "image" else update.mediaType

    viewModelScope.launch {
      chatRepo.updateStreamingMessage(
        id = targetMsgId,
        content = update.text,
        mediaUrl = media,
        mediaType = mediaType,
        isStreaming = !update.isDone,
      )
      if (update.isDone) {
        if (isB) doneB = true else doneA = true
        finishTurnIfComplete()
      }
    }
  }

  private suspend fun finishTurnIfComplete() {
    val bId = activeMessageBId
    // বর্তমান bridge শুধু প্রথম মডেলের উত্তর পাঠায়। B-এর উত্তর না এলে সেটা স্পষ্ট বার্তা দিয়ে বন্ধ করা হয়,
    // যাতে লোডিং অবস্থা আটকে না থাকে।
    if (doneA && bId != null && !doneB) {
      chatRepo.updateStreamingMessage(
        id = bId,
        content = "এই মডেলের উত্তর এখনো আসেনি। মডেল সিলেকশন ও আউটপুট সিঙ্ক যাচাই করুন।",
        mediaUrl = "",
        mediaType = "",
        isStreaming = false,
      )
      doneB = true
    }
    if (doneA && (bId == null || doneB)) {
      draftState.value = draftState.value.copy(isStreaming = false)
    }
  }

  fun submitBattleVote(turnGroupId: String, vote: BattleVote) {
    val convId = uiState.value.activeConversationId ?: return
    val turnMessages = uiState.value.messages.filter { it.turnGroupId == turnGroupId }
    val msgA = turnMessages.firstOrNull { it.role == MessageRole.ASSISTANT_A.name }
    val msgB = turnMessages.firstOrNull { it.role == MessageRole.ASSISTANT_B.name }
    val nameA =
      uiState.value.availableModels.firstOrNull { it.id == msgA?.modelId }?.name
        ?: msgA?.modelId
        ?: "Model A"
    val nameB =
      uiState.value.availableModels.firstOrNull { it.id == msgB?.modelId }?.name
        ?: msgB?.modelId
        ?: "Model B"

    bridge.submitVote(vote)
    viewModelScope.launch {
      chatRepo.submitBattleVote(convId, turnGroupId, vote, nameA, nameB)
      draftState.value =
        draftState.value.copy(snackbarMessage = "Vote recorded: $nameA vs $nameB revealed!")
    }
  }

  fun saveGeneratedMedia(mediaPathOrUrl: String) {
    viewModelScope.launch {
      val result = AttachmentHelper.saveMediaToGallery(getApplication(), mediaPathOrUrl)
      draftState.value =
        draftState.value.copy(
          snackbarMessage =
            result.fold(
              onSuccess = { it },
              onFailure = { "Could not save media: ${it.message}" },
            )
        )
    }
  }

  fun setAttachSheetOpen(open: Boolean) {
    draftState.value = draftState.value.copy(isAttachSheetOpen = open)
  }

  fun setModalityMenuOpen(open: Boolean) {
    draftState.value = draftState.value.copy(isModalityMenuOpen = open)
  }

  fun setModelSheetOpen(open: Boolean) {
    draftState.value = draftState.value.copy(isModelSheetOpen = open)
    if (open) bridge.getAvailableModels(uiState.value.modality)
  }

  fun setModelFilterTab(tab: ModelFilterTab) {
    draftState.value = draftState.value.copy(modelFilterTab = tab)
  }

  fun setModelSearchQuery(query: String) {
    draftState.value = draftState.value.copy(modelSearchQuery = query)
  }

  fun setLeaderboardOpen(open: Boolean) {
    draftState.value = draftState.value.copy(isLeaderboardOpen = open)
  }

  fun setSettingsOpen(open: Boolean) {
    draftState.value = draftState.value.copy(isSettingsOpen = open)
  }

  fun openArenaLogin() {
    draftState.value = draftState.value.copy(isArenaLoginOpen = true)
  }

  fun closeArenaLogin(connected: Boolean) {
    draftState.value = draftState.value.copy(isArenaLoginOpen = false)
    if (connected) {
      viewModelScope.launch { prefsRepo.setArenaAccountConnected(true) }
    }
  }

  fun setIconPreviewOpen(open: Boolean) {
    draftState.value = draftState.value.copy(isIconPreviewOpen = open)
  }

  fun setZoomedMediaUrl(url: String?) {
    draftState.value = draftState.value.copy(zoomedMediaUrl = url)
  }

  fun setPreviewHtmlCode(html: String?) {
    draftState.value = draftState.value.copy(previewHtmlCode = html)
  }

  fun showMessage(msg: String) {
    draftState.value = draftState.value.copy(snackbarMessage = msg)
  }

  fun clearSnackbar() {
    draftState.value = draftState.value.copy(snackbarMessage = null)
  }

  override fun onCleared() {
    super.onCleared()
    voiceHelper.stopListening()
    bridge.destroy()
  }
}

enum class QuickActionType {
  BUILD_WEBSITE,
  GENERATE_IMAGES,
  SEARCH_WEB,
  VIDEO,
  CODING,
  HARD_PROMPTS,
  ARENA_BATTLE,
}

private data class DraftOverlayState(
  val promptText: String = "",
  val pendingAttachments: List<AttachmentItem> = emptyList(),
  val isListeningVoice: Boolean = false,
  val voiceRmsAmplitude: Float = 0f,
  val isStreaming: Boolean = false,
  val isViewMoreExpanded: Boolean = false,
  val mentionQuery: String? = null,
  val modelFilterTab: ModelFilterTab = ModelFilterTab.TEXT,
  val modelSearchQuery: String = "",
  val isAttachSheetOpen: Boolean = false,
  val isModalityMenuOpen: Boolean = false,
  val isModelSheetOpen: Boolean = false,
  val isLeaderboardOpen: Boolean = false,
  val isSettingsOpen: Boolean = false,
  val isArenaLoginOpen: Boolean = false,
  val isIconPreviewOpen: Boolean = false,
  val zoomedMediaUrl: String? = null,
  val previewHtmlCode: String? = null,
  val snackbarMessage: String? = null,
)
