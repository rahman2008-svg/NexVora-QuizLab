package com.nexvora.quizlab

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.nexvora.quizlab.downloader.DownloadService
import com.nexvora.quizlab.ai.LlmRuntime
import com.nexvora.quizlab.ai.QuizGenerator
import com.nexvora.quizlab.data.QuizLabDatabase
import com.nexvora.quizlab.data.QuizRepository
import com.nexvora.quizlab.data.SettingsRepository
import com.nexvora.quizlab.downloader.DownloadManager
import com.nexvora.quizlab.export.ExportManager
import com.nexvora.quizlab.model.ModelRepository
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Manual dependency container (no DI framework, no network SDKs). */
class AppContainer(context: Context) {
  private val app = context.applicationContext
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  val database = QuizLabDatabase.create(app)
  val settings = SettingsRepository(app)
  val runtime = LlmRuntime(app)
  val models = ModelRepository(app, database, settings, runtime)
  val quizzes = QuizRepository(database)
  val exports = ExportManager(app)
  val generator = QuizGenerator(runtime)

  private val installedIds = AtomicReference<Set<String>>(emptySet())

  val downloads =
    DownloadManager(
      context = app,
      db = database,
      scope = scope,
      isInstalled = { it in installedIds.get() },
      tokenProvider = { settings.settings.first().hfToken },
      finisher = { m, f, sha, ref -> models.registerDownloaded(m, f, sha, ref) },
      onResult = { m, ok, text -> notifyResult(m.name, ok, text) },
    )

  /** Posts a download result notification when the user has alerts enabled and allowed notifications. */
  private suspend fun notifyResult(name: String, ok: Boolean, text: String) {
    if (!settings.settings.first().notificationsEnabled) return
    try {
      DownloadService.ensureChannel(app)
      val n =
        NotificationCompat.Builder(app, DownloadService.DONE_CHANNEL_ID)
          .setSmallIcon(if (ok) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
          .setContentTitle(if (ok) "Model downloaded" else "Download failed: $name")
          .setContentText(text)
          .setStyle(NotificationCompat.BigTextStyle().bigText(text))
          .setAutoCancel(true)
          .setContentIntent(
            PendingIntent.getActivity(app, 1, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
          )
          .build()
      app.getSystemService(NotificationManager::class.java).notify(name.hashCode(), n)
    } catch (_: SecurityException) {
      // Notification permission not granted: nothing to do.
    }
  }

  init {
    runtime.onGpuFailed = { scope.launch { settings.setGpuEnabled(false) } }
    scope.launch {
      var last: Boolean? = null
      settings.settings.map { it.gpuEnabled }.collect { gpu ->
        runtime.gpuEnabled = gpu
        // Backend preference changed: drop the loaded engine so the next use re-initialises.
        if (last != null && last != gpu && !runtime.isBusy) runtime.release()
        last = gpu
      }
    }
    scope.launch { models.installed.map { l -> l.map { it.id }.toSet() }.collect { installedIds.set(it) } }
    scope.launch { downloads.rehydrate(models.catalog) }
  }
}
