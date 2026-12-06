package com.example.data.repository

import com.example.data.local.BeeAiDao
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.model.BattleVote
import com.example.model.ChatMode
import com.example.model.MessageRole
import com.example.model.Modality
import kotlinx.coroutines.flow.Flow

class ChatRepository(private val dao: BeeAiDao) {
  val conversations: Flow<List<ConversationEntity>> = dao.observeConversations()

  fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
    dao.observeMessages(conversationId)

  suspend fun saveConversation(
    id: String,
    title: String,
    chatMode: ChatMode,
    modality: Modality,
    primaryModelId: String,
    secondaryModelId: String,
  ) {
    dao.upsertConversation(
      ConversationEntity(
        id = id,
        title = title.take(80),
        chatMode = chatMode.name,
        modality = modality.name,
        primaryModelId = primaryModelId,
        secondaryModelId = secondaryModelId,
        updatedAt = System.currentTimeMillis(),
      )
    )
  }

  suspend fun deleteConversation(conversationId: String) {
    dao.deleteMessagesForConversation(conversationId)
    dao.deleteConversation(conversationId)
  }

  suspend fun insertMessage(
    id: String,
    conversationId: String,
    turnGroupId: String,
    role: MessageRole,
    modelId: String,
    revealedModelName: String = "",
    content: String = "",
    attachmentUri: String = "",
    attachmentName: String = "",
    mediaUrl: String = "",
    mediaType: String = "",
    isStreaming: Boolean = false,
  ) {
    dao.insertMessage(
      MessageEntity(
        id = id,
        conversationId = conversationId,
        turnGroupId = turnGroupId,
        role = role.name,
        modelId = modelId,
        revealedModelName = revealedModelName,
        content = content,
        attachmentUri = attachmentUri,
        attachmentName = attachmentName,
        mediaUrl = mediaUrl,
        mediaType = mediaType,
        isStreaming = isStreaming,
      )
    )
  }

  /**
   * mediaUrl ও mediaType ইচ্ছাকৃতভাবে ডিফল্ট ছাড়া রাখা হয়েছে।
   * কোনো আপডেটে এগুলো খালি পাঠালে ডেটাবেসে তৈরি ইমেজ মুছে যেতে পারে,
   * তাই প্রতিটি কলার বর্তমান মিডিয়া স্পষ্টভাবে পাঠাবে।
   */
  suspend fun updateStreamingMessage(
    id: String,
    content: String,
    mediaUrl: String,
    mediaType: String,
    isStreaming: Boolean,
  ) {
    dao.updateStreamingMessage(id, content, mediaUrl, mediaType, isStreaming)
  }

  suspend fun submitBattleVote(
    conversationId: String,
    turnGroupId: String,
    vote: BattleVote,
    revealedNameA: String,
    revealedNameB: String,
  ) {
    dao.updateBattleVoteForRole(
      conversationId = conversationId,
      turnGroupId = turnGroupId,
      role = MessageRole.ASSISTANT_A.name,
      voteResult = vote.wireValue,
      revealedName = revealedNameA,
    )
    dao.updateBattleVoteForRole(
      conversationId = conversationId,
      turnGroupId = turnGroupId,
      role = MessageRole.ASSISTANT_B.name,
      voteResult = vote.wireValue,
      revealedName = revealedNameB,
    )
  }
}
