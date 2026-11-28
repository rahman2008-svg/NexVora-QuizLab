package com.nexvora.quizlab.downloader

import java.io.File
import java.util.concurrent.atomic.AtomicReference

data class DownloadRequest(
  val url: String,
  val partFile: File,
  val finalFile: File,
  val expectedSize: Long,
  /** Trusted checksum from the catalog, if any. */
  val expectedSha256: String? = null,
  /** Bearer token, sent only to huggingface.co hosts, never to CDN redirect targets. */
  val authToken: String? = null,
)

data class DownloadProgress(
  val downloadedBytes: Long,
  val totalBytes: Long,
  val bytesPerSecond: Long,
  val etaSeconds: Long?,
) {
  val fraction: Float
    get() = if (totalBytes > 0) (downloadedBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f) else 0f
  val percent: Int
    get() = (fraction * 100).toInt()
}

enum class DownloadError(val userMessage: String) {
  NETWORK("Network error. Check your connection and retry; the download resumes where it stopped."),
  STORAGE_FULL("Not enough storage space to finish the download. Free some space and retry."),
  AUTH_REQUIRED("This model needs a Hugging Face access token. Add one in Settings → Model access."),
  LICENSE_NOT_ACCEPTED("Access denied. Accept the model's license on its Hugging Face page with the same account as your token, then retry."),
  HTTP("The server rejected the request."),
  SIZE_MISMATCH("The downloaded file size does not match the expected size. The partial file was discarded."),
  CHECKSUM_MISMATCH("The downloaded file failed SHA-256 verification. The file was discarded."),
  SERVER_CHANGED("The server's file no longer matches what this app expects. The partial file was discarded."),
  INVALID_MODEL("The file downloaded correctly but the on-device runtime could not accept it as a model."),
  UNKNOWN("The download failed unexpectedly."),
}

sealed interface DownloadResult {
  /** [sha256] is the computed hash; [verifiedAgainst] says what it was compared with, or null. */
  data class Success(val sha256: String, val verifiedAgainst: String?) : DownloadResult
  data object Paused : DownloadResult
  data object Cancelled : DownloadResult
  data class Failed(val error: DownloadError, val detail: String? = null) : DownloadResult
}

enum class StopReason { PAUSE, CANCEL }

/** Thread-safe stop signal read by the engine between chunks. */
class DownloadControl {
  private val ref = AtomicReference<StopReason?>(null)
  fun stop(reason: StopReason) = ref.set(reason)
  val stopReason: StopReason?
    get() = ref.get()
}

/** Persisted lifecycle of a model download. */
enum class DownloadPhase { IDLE, QUEUED, DOWNLOADING, PAUSED, VERIFYING, COMPLETED, FAILED }
