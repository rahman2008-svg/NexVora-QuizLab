package com.nexvora.quizlab.model

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.OpenableColumns
import com.nexvora.quizlab.ai.InferenceException
import com.nexvora.quizlab.ai.LlmRuntime
import com.nexvora.quizlab.ai.ModelValidation
import com.nexvora.quizlab.data.ModelEntity
import com.nexvora.quizlab.data.QuizLabDatabase
import com.nexvora.quizlab.data.SettingsRepository
import com.nexvora.quizlab.downloader.DownloadEngine
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class StorageInfo(val modelsBytes: Long, val partialBytes: Long, val freeBytes: Long, val totalBytes: Long)

sealed interface ImportResult {
  data class Imported(val model: ModelEntity) : ImportResult
  data class Rejected(val reason: String) : ImportResult
}

class ModelRepository(
  private val context: Context,
  private val db: QuizLabDatabase,
  private val settings: SettingsRepository,
  private val runtime: LlmRuntime,
) {
  /** Loaded once from assets/model_catalog.json. Empty only if the asset is missing/corrupt. */
  val catalog: List<CatalogModel> by lazy {
    try {
      ModelCatalogParser.parse(context.assets.open("model_catalog.json").bufferedReader().use { it.readText() })
    } catch (t: Throwable) {
      emptyList()
    }
  }

  val installed: Flow<List<ModelEntity>> = db.modelDao().observeAll()

  private val modelsDir get() = File(context.filesDir, "models").also { it.mkdirs() }
  private val downloadsDir get() = File(context.filesDir, "downloads").also { it.mkdirs() }

  fun deviceProfile(): DeviceProfile {
    val am = context.getSystemService(ActivityManager::class.java)
    val mi = ActivityManager.MemoryInfo()
    am.getMemoryInfo(mi)
    val free = StatFs(context.filesDir.absolutePath).availableBytes
    return DeviceProfile(Build.VERSION.SDK_INT, mi.totalMem, free, Build.SUPPORTED_ABIS.toList())
  }

  fun isOnMeteredNetwork(): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
    return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
  }

  fun hasNetwork(): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  fun storageInfo(installedModels: List<ModelEntity>): StorageInfo {
    val st = StatFs(context.filesDir.absolutePath)
    val partial = downloadsDir.listFiles()?.sumOf { it.length() } ?: 0L
    return StorageInfo(installedModels.sumOf { it.sizeBytes }, partial, st.availableBytes, st.totalBytes)
  }

  /** Called by the download manager once a file is complete and integrity-checked. */
  suspend fun registerDownloaded(model: CatalogModel, file: File, sha256: String, verifiedAgainst: String?): String? {
    when (val v = runtime.validate(file)) {
      is ModelValidation.Invalid -> return v.reason
      ModelValidation.Valid -> Unit
    }
    val note =
      when {
        verifiedAgainst == null -> "Size verified. No checksum was available from the server."
        model.sha256 != null -> "SHA-256 verified against the catalog checksum."
        else -> "SHA-256 verified against the hash published by the model host (Hugging Face LFS)."
      }
    db.modelDao()
      .upsert(
        ModelEntity(
          id = model.id,
          catalogId = model.id,
          name = model.name,
          provider = model.provider,
          version = model.version,
          fileName = model.fileName,
          path = file.absolutePath,
          sizeBytes = file.length(),
          source = "CATALOG",
          sha256 = sha256,
          checksumNote = note,
          maxTokens = model.maxTokens,
          topK = model.topK,
          topP = model.topP,
          temperature = model.temperature,
          accelerators = model.accelerators.joinToString(","),
          addedAt = System.currentTimeMillis(),
        )
      )
    return null
  }

  /** Copies a user-picked file into app storage and validates it with the real runtime. */
  suspend fun importModel(uri: Uri): ImportResult =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      var displayName = "model.litertlm"
      var declaredSize = -1L
      resolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
          val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val si = c.getColumnIndex(OpenableColumns.SIZE)
          if (ni >= 0) displayName = c.getString(ni) ?: displayName
          if (si >= 0 && !c.isNull(si)) declaredSize = c.getLong(si)
        }
      }
      val safeName = displayName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
      if (!safeName.endsWith(".litertlm", ignoreCase = true)) {
        return@withContext ImportResult.Rejected(
          "\"$displayName\" is not a .litertlm file. This app's runtime (LiteRT-LM) cannot load GGUF, GGML or plain TFLite files, and renaming them does not make them compatible."
        )
      }
      val free = StatFs(context.filesDir.absolutePath).availableBytes
      if (declaredSize > 0 && free < declaredSize * 11 / 10) {
        return@withContext ImportResult.Rejected("Not enough free storage to import this file (${formatBytes(declaredSize)} needed, ${formatBytes(free)} free).")
      }
      val id = "import-" + UUID.randomUUID().toString().take(8)
      val tmp = File(downloadsDir, "$id.part")
      val dest = File(File(modelsDir, id).also { it.mkdirs() }, safeName)
      try {
        resolver.openInputStream(uri)?.use { ins -> tmp.outputStream().use { out -> ins.copyTo(out, 64 * 1024) } }
          ?: return@withContext ImportResult.Rejected("Could not open the selected file.")
      } catch (e: Exception) {
        tmp.delete()
        dest.parentFile?.deleteRecursively()
        return@withContext ImportResult.Rejected("Copy failed: ${e.message ?: "I/O error"}. Check free storage and try again.")
      }
      if (!tmp.renameTo(dest)) {
        tmp.delete()
        dest.parentFile?.deleteRecursively()
        return@withContext ImportResult.Rejected("Could not store the file.")
      }
      when (val v = runtime.validate(dest)) {
        is ModelValidation.Invalid -> {
          dest.parentFile?.deleteRecursively()
          return@withContext ImportResult.Rejected(v.reason)
        }
        ModelValidation.Valid -> Unit
      }
      val sha = DownloadEngine.sha256Of(dest)
      val entity =
        ModelEntity(
          id = id,
          catalogId = null,
          name = safeName.removeSuffix(".litertlm"),
          provider = "Imported file",
          version = "local",
          fileName = safeName,
          path = dest.absolutePath,
          sizeBytes = dest.length(),
          source = "IMPORTED",
          sha256 = sha,
          checksumNote = "Imported by you; SHA-256 computed locally (no reference checksum to compare).",
          maxTokens = 1024,
          topK = 40,
          topP = 0.95,
          temperature = 0.8,
          accelerators = "cpu",
          addedAt = System.currentTimeMillis(),
        )
      db.modelDao().upsert(entity)
      ImportResult.Imported(entity)
    }

  /** Loads the model with the real runtime; only on success does it become the active model. */
  suspend fun activate(id: String): Result<Unit> {
    val m = db.modelDao().get(id) ?: return Result.failure(InferenceException("Model is not installed."))
    return try {
      runtime.load(m)
      settings.setActiveModel(id)
      Result.success(Unit)
    } catch (e: InferenceException) {
      Result.failure(e)
    }
  }

  suspend fun delete(id: String, activeId: String?) {
    val m = db.modelDao().get(id) ?: return
    if (runtime.loadedModelId == id || activeId == id) runtime.release()
    if (activeId == id) settings.setActiveModel(null)
    withContext(Dispatchers.IO) {
      val f = File(m.path)
      f.delete()
      f.parentFile?.takeIf { it.parentFile?.name == "models" }?.deleteRecursively()
    }
    db.modelDao().delete(id)
  }

  suspend fun get(id: String): ModelEntity? = db.modelDao().get(id)
}
