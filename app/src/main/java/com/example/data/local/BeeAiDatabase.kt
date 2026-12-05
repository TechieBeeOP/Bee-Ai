package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "conversations")
data class ConversationEntity(
  @PrimaryKey val id: String,
  val title: String,
  val chatMode: String,
  val modality: String,
  val primaryModelId: String,
  val secondaryModelId: String,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "messages")
data class MessageEntity(
  @PrimaryKey val id: String,
  val conversationId: String,
  val turnGroupId: String,
  val role: String,
  val modelId: String,
  val revealedModelName: String = "",
  val content: String = "",
  val attachmentUri: String = "",
  val attachmentName: String = "",
  val mediaUrl: String = "",
  val mediaType: String = "",
  val isStreaming: Boolean = false,
  val voteResult: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface BeeAiDao {
  @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
  fun observeConversations(): Flow<List<ConversationEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConversation(conversation: ConversationEntity)

  @Query("DELETE FROM conversations WHERE id = :conversationId")
  suspend fun deleteConversation(conversationId: String)

  @Query("DELETE FROM messages WHERE conversationId = :conversationId")
  suspend fun deleteMessagesForConversation(conversationId: String)

  @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
  fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMessage(message: MessageEntity)

  @Query(
    "UPDATE messages SET content = :content, mediaUrl = CASE WHEN :mediaUrl != '' THEN :mediaUrl ELSE mediaUrl END, mediaType = CASE WHEN :mediaType != '' THEN :mediaType ELSE mediaType END, isStreaming = :isStreaming WHERE id = :id"
  )
  suspend fun updateStreamingMessage(
    id: String,
    content: String,
    mediaUrl: String,
    mediaType: String,
    isStreaming: Boolean,
  )

  @Query(
    "UPDATE messages SET voteResult = :voteResult, revealedModelName = :revealedName WHERE conversationId = :conversationId AND turnGroupId = :turnGroupId AND role = :role"
  )
  suspend fun updateBattleVoteForRole(
    conversationId: String,
    turnGroupId: String,
    role: String,
    voteResult: String,
    revealedName: String,
  )
}

@Database(
  entities = [ConversationEntity::class, MessageEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class BeeAiDatabase : RoomDatabase() {
  abstract fun beeAiDao(): BeeAiDao

  companion object {
    @Volatile private var INSTANCE: BeeAiDatabase? = null

    fun getInstance(context: Context): BeeAiDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                BeeAiDatabase::class.java,
                "bee_ai.db",
              )
              .fallbackToDestructiveMigration(true)
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
