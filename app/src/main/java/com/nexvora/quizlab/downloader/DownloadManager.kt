package com.nexvora.quizlab.downloader

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.nexvora.quizlab.data.DownloadEntity
import com.nexvora.quizlab.data.QuizLabDatabase
import com.nexvora.quizlab.model.CatalogModel
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class DownloadUiState(
  val modelId: String,
  val phase: DownloadPhase,
  val progress: DownloadProgress? = null,
  val error: DownloadError? = null,
  val detail: String? = null,
) {
  val isActive: Boolean
    get() = phase == DownloadPhase.QUEUED || phase == DownloadPhase.DOWNLOADING || phase == DownloadPhase.VERIFYING
}

/**
 * App-scoped download coordinator. One download runs at a time; the rest wait as QUEUED. State is
 * persisted in Room so it survives process death (an interrupted download comes back as PAUSED and
 * resumes from its .part file via an HTTP Range request).
 */
class DownloadManager(
  private val context: Context,
  private val db: QuizLabDatabase,
  private val scope: CoroutineScope,
  private val isInstalled: (String) -> Boolean,
  private val tokenProvider: suspend () -> String,
  /** Validates and registers a finished file. Returns null on success or a user-readable rejection. */
  private val finisher: suspend (CatalogModel, File, String, String?) -> String?,
  /** Called once per finished/failed download so the app can post a result notification. */
  private val onResult: suspend (CatalogModel, Boolean, String) -> Unit = { _, _, _ -> },
  private val engine: DownloadEngine = DownloadEngine(),
  private val maxConcurrent: Int = 1,
) {
  private val _states = MutableStateFlow<Map<String, DownloadUiState>>(emptyMap())
  val states: StateFlow<Map<String, DownloadUiState>> = _states.asStateFlow()

  private val semaphore = Semaphore(maxConcurrent)
  private val controls = ConcurrentHashMap<String, DownloadControl>()
  private val jobs = ConcurrentHashMap<String, Job>()
  private val lastPersist = ConcurrentHashMap<String, Long>()

  val downloadsDir: File
    get() = File(context.filesDir, "downloads").also { it.mkdirs() }

  val modelsDir: File
    get() = File(context.filesDir, "models").also { it.mkdirs() }

  fun partFile(model: CatalogModel) = File(downloadsDir, "${model.id}.part")

  fun finalFile(model: CatalogModel) = File(File(modelsDir, model.id).also { it.mkdirs() }, model.fileName)

  /** Restores persisted state after a restart. Interrupted downloads become PAUSED. */
  suspend fun rehydrate(catalog: List<CatalogModel>) {
    val rows = db.downloadDao().all()
    val map = mutableMapOf<String, DownloadUiState>()
    for (r in rows) {
      val m = catalog.firstOrNull { it.id == r.modelId }
      if (m == null || isInstalled(r.modelId)) {
        db.downloadDao().delete(r.modelId)
        continue
      }
      val phase = runCatching { DownloadPhase.valueOf(r.phase) }.getOrDefault(DownloadPhase.FAILED)
      val part = partFile(m)
      val bytes = if (part.exists()) part.length() else 0L
      val restored =
        when (phase) {
          DownloadPhase.DOWNLOADING, DownloadPhase.QUEUED, DownloadPhase.VERIFYING, DownloadPhase.PAUSED ->
            DownloadUiState(
              r.modelId,
              DownloadPhase.PAUSED,
              DownloadProgress(bytes, m.sizeBytes, 0, null),
            )
          DownloadPhase.FAILED ->
            DownloadUiState(
              r.modelId,
              DownloadPhase.FAILED,
              DownloadProgress(bytes, m.sizeBytes, 0, null),
              r.error?.let { e -> runCatching { DownloadError.valueOf(e) }.getOrNull() },
            )
          else -> null
        }
      if (restored != null) map[r.modelId] = restored else db.downloadDao().delete(r.modelId)
    }
    _states.value = map
  }

  /** Starts or resumes a download. Returns false if it is already running or installed. */
  @Synchronized
  fun start(model: CatalogModel): Boolean {
    if (isInstalled(model.id)) return false
    val cur = _states.value[model.id]
    if (cur != null && cur.isActive) return false
    val control = DownloadControl()
    controls[model.id] = control
    val startBytes = partFile(model).takeIf { it.exists() }?.length() ?: 0L
    setState(
      DownloadUiState(
        model.id,
        DownloadPhase.QUEUED,
        DownloadProgress(startBytes, model.sizeBytes, 0, null),
      ),
      persist = true,
    )
    ensureService()
    jobs[model.id] = scope.launch { semaphore.withPermit { run(model, control) } }
    return true
  }

  fun pause(modelId: String) {
    controls[modelId]?.stop(StopReason.PAUSE)
  }

  fun cancel(modelId: String, model: CatalogModel? = null) {
    val c = controls[modelId]
    if (c != null && (_states.value[modelId]?.isActive == true)) {
      c.stop(StopReason.CANCEL)
    } else {
      // Not running (paused or failed): clean up immediately.
      scope.launch { discard(modelId, model) }
    }
  }

  fun retry(model: CatalogModel) = start(model)

  private suspend fun discard(modelId: String, model: CatalogModel?) {
    File(downloadsDir, "$modelId.part").delete()
    db.downloadDao().delete(modelId)
    _states.update { it - modelId }
  }

  private suspend fun run(model: CatalogModel, control: DownloadControl) {
    val stop = control.stopReason
    if (stop == StopReason.CANCEL) {
      discard(model.id, model)
      return
    }
    if (stop == StopReason.PAUSE) {
      setState(
        DownloadUiState(model.id, DownloadPhase.PAUSED, DownloadProgress(partFile(model).let { if (it.exists()) it.length() else 0 }, model.sizeBytes, 0, null)),
        persist = true,
      )
      return
    }
    setState(DownloadUiState(model.id, DownloadPhase.DOWNLOADING, _states.value[model.id]?.progress), persist = true)
    val token = tokenProvider()
    val req =
      DownloadRequest(
        url = model.downloadUrl,
        partFile = partFile(model),
        finalFile = finalFile(model),
        expectedSize = model.sizeBytes,
        expectedSha256 = model.sha256,
        authToken = token.ifBlank { null },
      )
    val result =
      withContext(Dispatchers.IO) {
        engine.download(
          req,
          control,
          onVerifying = {
            setState(DownloadUiState(model.id, DownloadPhase.VERIFYING, _states.value[model.id]?.progress), persist = true)
          },
          onProgress = { p ->
            setState(DownloadUiState(model.id, DownloadPhase.DOWNLOADING, p), persist = false)
            val now = System.currentTimeMillis()
            val last = lastPersist[model.id] ?: 0L
            if (now - last > 2000) {
              lastPersist[model.id] = now
              scope.launch { persist(model.id, DownloadPhase.DOWNLOADING, p, null) }
            }
          },
        )
      }
    when (result) {
      is DownloadResult.Success -> {
        val rejection = finisher(model, req.finalFile, result.sha256, result.verifiedAgainst)
        if (rejection == null) {
          db.downloadDao().delete(model.id)
          _states.update { it - model.id }
          onResult(model, true, "${model.name} is ready. Open QuizLab to activate it.")
        } else {
          onResult(model, false, rejection)
          req.finalFile.delete()
          setState(
            DownloadUiState(model.id, DownloadPhase.FAILED, null, DownloadError.INVALID_MODEL, rejection),
            persist = true,
          )
        }
      }
      DownloadResult.Paused -> {
        val bytes = partFile(model).let { if (it.exists()) it.length() else 0L }
        setState(
          DownloadUiState(model.id, DownloadPhase.PAUSED, DownloadProgress(bytes, model.sizeBytes, 0, null)),
          persist = true,
        )
      }
      DownloadResult.Cancelled -> discard(model.id, model)
      is DownloadResult.Failed -> {
        Log.w(TAG, "Download failed: ${result.error} ${result.detail}")
        onResult(model, false, result.error.userMessage)
        val bytes = partFile(model).let { if (it.exists()) it.length() else 0L }
        setState(
          DownloadUiState(
            model.id,
            DownloadPhase.FAILED,
            DownloadProgress(bytes, model.sizeBytes, 0, null),
            result.error,
            result.detail,
          ),
          persist = true,
        )
      }
    }
    controls.remove(model.id)
    jobs.remove(model.id)
  }

  private fun setState(s: DownloadUiState, persist: Boolean) {
    _states.update { it + (s.modelId to s) }
    if (persist) scope.launch { persist(s.modelId, s.phase, s.progress, s.error) }
  }

  private suspend fun persist(id: String, phase: DownloadPhase, p: DownloadProgress?, err: DownloadError?) {
    db.downloadDao()
      .upsert(
        DownloadEntity(
          modelId = id,
          phase = phase.name,
          downloadedBytes = p?.downloadedBytes ?: 0,
          totalBytes = p?.totalBytes ?: 0,
          error = err?.name,
          updatedAt = System.currentTimeMillis(),
        )
      )
  }

  private fun ensureService() {
    try {
      ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
    } catch (t: Throwable) {
      // Foreground start can be refused (e.g. app in background). The download still runs while
      // the process lives; the UI shows its state.
      Log.w(TAG, "Could not start download service: ${t.message}")
    }
  }

  companion object {
    private const val TAG = "QuizLabDownloads"
  }
}
