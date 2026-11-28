package com.nexvora.quizlab.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexvora.quizlab.ai.QuizLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "quizlab_settings")

enum class ThemeMode(val label: String) {
  DARK("Dark"),
  LIGHT("Light"),
  SYSTEM("System"),
}

data class AppSettings(
  val onboardingDone: Boolean = false,
  val theme: ThemeMode = ThemeMode.DARK,
  val defaultLanguage: QuizLanguage = QuizLanguage.ENGLISH,
  val notificationsEnabled: Boolean = true,
  val activeModelId: String? = null,
  val hfToken: String = "",
  /** Opt-in, experimental. Default false: inference uses the CPU backend. */
  val gpuEnabled: Boolean = false,
)

/** DataStore-backed preferences. */
class SettingsRepository(private val context: Context) {
  private object K {
    val onboarding = booleanPreferencesKey("onboarding_done")
    val theme = stringPreferencesKey("theme")
    val language = stringPreferencesKey("default_language")
    val notifications = booleanPreferencesKey("notifications")
    val activeModel = stringPreferencesKey("active_model_id")
    val hfToken = stringPreferencesKey("hf_token")
    val gpu = booleanPreferencesKey("gpu_enabled")
  }

  val settings: Flow<AppSettings> =
    context.dataStore.data.map { p ->
      AppSettings(
        onboardingDone = p[K.onboarding] ?: false,
        theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
        defaultLanguage =
          p[K.language]?.let { runCatching { QuizLanguage.valueOf(it) }.getOrNull() }
            ?: QuizLanguage.ENGLISH,
        notificationsEnabled = p[K.notifications] ?: true,
        activeModelId = p[K.activeModel],
        hfToken = p[K.hfToken].orEmpty(),
        gpuEnabled = p[K.gpu] ?: false,
      )
    }

  private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
    context.dataStore.edit { block(it) }
  }

  suspend fun setOnboardingDone() = edit { it[K.onboarding] = true }
  suspend fun setTheme(t: ThemeMode) = edit { it[K.theme] = t.name }
  suspend fun setDefaultLanguage(l: QuizLanguage) = edit { it[K.language] = l.name }
  suspend fun setNotifications(on: Boolean) = edit { it[K.notifications] = on }
  suspend fun setGpuEnabled(on: Boolean) = edit { it[K.gpu] = on }
  suspend fun setHfToken(token: String) = edit { it[K.hfToken] = token.trim() }
  suspend fun setActiveModel(id: String?) = edit {
    if (id == null) it.remove(K.activeModel) else it[K.activeModel] = id
  }
}
