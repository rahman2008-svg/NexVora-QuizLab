package com.nexvora.quizlab.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.nexvora.quizlab.MainActivity
import com.nexvora.quizlab.QuizLabApp
import com.nexvora.quizlab.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.app.PendingIntent

/**
 * Foreground service that keeps the process alive and shows progress while a model downloads.
 * The download itself runs in [DownloadManager]; this service only mirrors its state.
 */
class DownloadService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var job: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    ensureChannel(this)
    startForeground(
      NOTIF_ID,
      build(this, "Preparing download…", 0, true),
      ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )
    if (job == null) {
      val app = application as QuizLabApp
      job =
        scope.launch {
          app.container.downloads.states.collect { map ->
            val active = map.values.filter { it.isActive }
            if (active.isEmpty()) {
              stopForeground(STOP_FOREGROUND_REMOVE)
              stopSelf()
            } else {
              val cur = active.firstOrNull { it.phase == DownloadPhase.DOWNLOADING } ?: active.first()
              val name = app.container.models.catalog.firstOrNull { it.id == cur.modelId }?.name ?: "model"
              val p = cur.progress
              val text =
                when (cur.phase) {
                  DownloadPhase.QUEUED -> "$name · queued"
                  DownloadPhase.VERIFYING -> "$name · verifying…"
                  else -> "$name · ${p?.percent ?: 0}%"
                }
              val nm = getSystemService(NotificationManager::class.java)
              nm.notify(NOTIF_ID, build(this@DownloadService, text, p?.percent ?: 0, p == null || cur.phase != DownloadPhase.DOWNLOADING))
            }
          }
        }
    }
    return START_NOT_STICKY
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }

  companion object {
    const val CHANNEL_ID = "model_downloads"
    const val DONE_CHANNEL_ID = "model_download_results"
    private const val NOTIF_ID = 4101

    fun ensureChannel(context: Context) {
      val nm = context.getSystemService(NotificationManager::class.java)
      nm.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, context.getString(R.string.download_channel_name), NotificationManager.IMPORTANCE_LOW)
          .apply { description = context.getString(R.string.download_channel_desc) }
      )
      nm.createNotificationChannel(
        NotificationChannel(DONE_CHANNEL_ID, "Download results", NotificationManager.IMPORTANCE_DEFAULT)
      )
    }

    private fun build(context: Context, text: String, percent: Int, indeterminate: Boolean): Notification {
      val open =
        PendingIntent.getActivity(
          context,
          0,
          Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
          PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
      return NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle("NexVora QuizLab")
        .setContentText(text)
        .setProgress(100, percent, indeterminate)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(open)
        .build()
    }
  }
}
