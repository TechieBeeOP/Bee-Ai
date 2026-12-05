package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ChatMode
import com.example.model.Modality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "bee_ai_preferences")

data class BeeAiPreferences(
  val isDarkTheme: Boolean = false,
  val chatMode: ChatMode = ChatMode.DIRECT,
  val modality: Modality = Modality.AUTO,
  val primaryModelId: String = "max",
  val secondaryModelId: String = "gemini-3.8-flash-high",
  val arenaAccountConnected: Boolean = false,
)

class PreferencesRepository(private val context: Context) {
  private object Keys {
    val DARK_THEME = booleanPreferencesKey("dark_theme")
    val CHAT_MODE = stringPreferencesKey("chat_mode")
    val MODALITY = stringPreferencesKey("modality")
    val PRIMARY_MODEL = stringPreferencesKey("primary_model")
    val SECONDARY_MODEL = stringPreferencesKey("secondary_model")
    val ARENA_CONNECTED = booleanPreferencesKey("arena_connected")
  }

  val preferences: Flow<BeeAiPreferences> =
    context.dataStore.data.map { prefs ->
      BeeAiPreferences(
        isDarkTheme = prefs[Keys.DARK_THEME] ?: false,
        chatMode =
          prefs[Keys.CHAT_MODE]?.let { runCatching { ChatMode.valueOf(it) }.getOrNull() }
            ?: ChatMode.DIRECT,
        modality =
          prefs[Keys.MODALITY]?.let { runCatching { Modality.valueOf(it) }.getOrNull() }
            ?: Modality.AUTO,
        primaryModelId = prefs[Keys.PRIMARY_MODEL] ?: "max",
        secondaryModelId = prefs[Keys.SECONDARY_MODEL] ?: "gemini-3.8-flash-high",
        arenaAccountConnected = prefs[Keys.ARENA_CONNECTED] ?: false,
      )
    }

  suspend fun setDarkTheme(enabled: Boolean) {
    context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
  }

  suspend fun setChatMode(mode: ChatMode) {
    context.dataStore.edit { it[Keys.CHAT_MODE] = mode.name }
  }

  suspend fun setModality(modality: Modality) {
    context.dataStore.edit { it[Keys.MODALITY] = modality.name }
  }

  suspend fun setSelectedModels(primaryId: String, secondaryId: String) {
    context.dataStore.edit {
      it[Keys.PRIMARY_MODEL] = primaryId
      it[Keys.SECONDARY_MODEL] = secondaryId
    }
  }

  suspend fun setArenaAccountConnected(connected: Boolean) {
    context.dataStore.edit { it[Keys.ARENA_CONNECTED] = connected }
  }
}
