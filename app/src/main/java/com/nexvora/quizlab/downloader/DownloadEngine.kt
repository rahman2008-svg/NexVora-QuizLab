package com.nexvora.quizlab.downloader

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest

/**
 * Streaming, resumable HTTP downloader. Blocking: call from Dispatchers.IO.
 *
 * - Streams in 64 KB chunks; the file is never held in memory.
 * - Resumes with an HTTP Range request and verifies the server honoured it (206 + matching
 *   Content-Range) before appending; otherwise restarts from zero.
 * - Follows redirects manually so the auth token is only sent to Hugging Face hosts.
 * - Writes to a temporary .part file and renames only after size and SHA-256 checks pass.
 */
class DownloadEngine(
  private val connectTimeoutMs: Int = 15_000,
  private val readTimeoutMs: Int = 30_000,
  private val progressIntervalMs: Long = 250,
  private val clock: () -> Long = System::currentTimeMillis,
) {

  fun download(
    req: DownloadRequest,
    control: DownloadControl,
    onVerifying: () -> Unit = {},
    onProgress: (DownloadProgress) -> Unit,
  ): DownloadResult {
    try {
      req.partFile.parentFile?.mkdirs()
      req.finalFile.parentFile?.mkdirs()
      var offset = if (req.partFile.exists()) req.partFile.length() else 0L
      if (offset > req.expectedSize) {
        req.partFile.delete()
        offset = 0
      }
      val freeNeeded = req.expectedSize - offset
      val usable = req.partFile.parentFile?.usableSpace ?: Long.MAX_VALUE
      if (usable < freeNeeded) return DownloadResult.Failed(DownloadError.STORAGE_FULL)

      var serverSha: String? = null
      if (offset < req.expectedSize) {
        val opened = openFollowingRedirects(req, offset)
        val conn = opened.conn
        try {
          val code = conn.responseCode
          serverSha = opened.linkedEtag?.let { normalizeSha(it) }
          when {
            code == 401 -> return DownloadResult.Failed(DownloadError.AUTH_REQUIRED, "HTTP 401")
            code == 403 ->
              return DownloadResult.Failed(
                if (req.authToken.isNullOrBlank()) DownloadError.AUTH_REQUIRED
                else DownloadError.LICENSE_NOT_ACCEPTED,
                "HTTP 403",
              )
            code == 416 -> {
              // Range not satisfiable: our partial file is unusable. Start over.
              req.partFile.delete()
              return DownloadResult.Failed(DownloadError.SERVER_CHANGED, "HTTP 416")
            }
            code !in 200..299 -> return DownloadResult.Failed(DownloadError.HTTP, "HTTP $code")
          }
          val append: Boolean
          val total: Long
          if (offset > 0 && code == 206) {
            val cr = parseContentRange(conn.getHeaderField("Content-Range"))
            if (cr == null || cr.start != offset || (cr.total != null && cr.total != req.expectedSize)) {
              req.partFile.delete()
              return DownloadResult.Failed(DownloadError.SERVER_CHANGED, "Content-Range mismatch")
            }
            append = true
            total = req.expectedSize
          } else {
            // Server ignored Range (200) or fresh download.
            val len = conn.contentLengthLong
            if (len > 0 && len != req.expectedSize) {
              return DownloadResult.Failed(
                DownloadError.SIZE_MISMATCH,
                "server reports $len bytes, expected ${req.expectedSize}",
              )
            }
            if (offset > 0) req.partFile.delete()
            offset = 0
            append = false
            total = req.expectedSize
          }
          val stopped = copyStream(conn, req, control, offset, append, total, onProgress)
          if (stopped != null) return stopped
        } finally {
          conn.disconnect()
        }
      }

      // Completed byte count; verify.
      onVerifying()
      val size = req.partFile.length()
      if (size != req.expectedSize) {
        req.partFile.delete()
        return DownloadResult.Failed(DownloadError.SIZE_MISMATCH, "got $size, expected ${req.expectedSize}")
      }
      val computed = sha256Of(req.partFile)
      val reference = req.expectedSha256?.lowercase() ?: serverSha
      if (reference != null && reference != computed) {
        req.partFile.delete()
        return DownloadResult.Failed(DownloadError.CHECKSUM_MISMATCH, "expected $reference, got $computed")
      }
      if (req.finalFile.exists()) req.finalFile.delete()
      if (!req.partFile.renameTo(req.finalFile)) {
        return DownloadResult.Failed(DownloadError.STORAGE_FULL, "could not move file into place")
      }
      return DownloadResult.Success(computed, reference)
    } catch (e: UnknownHostException) {
      return DownloadResult.Failed(DownloadError.NETWORK, e.message)
    } catch (e: SocketTimeoutException) {
      return DownloadResult.Failed(DownloadError.NETWORK, e.message)
    } catch (e: IOException) {
      val m = e.message.orEmpty()
      return if (m.contains("ENOSPC") || m.contains("No space left", ignoreCase = true)) {
        DownloadResult.Failed(DownloadError.STORAGE_FULL, m)
      } else {
        DownloadResult.Failed(DownloadError.NETWORK, m)
      }
    } catch (e: Exception) {
      return DownloadResult.Failed(DownloadError.UNKNOWN, e.message)
    }
  }

  private fun copyStream(
    conn: HttpURLConnection,
    req: DownloadRequest,
    control: DownloadControl,
    startOffset: Long,
    append: Boolean,
    total: Long,
    onProgress: (DownloadProgress) -> Unit,
  ): DownloadResult? {
    var downloaded = startOffset
    val buf = ByteArray(64 * 1024)
    var lastEmit = 0L
    var windowStart = clock()
    var windowBytes = 0L
    var speed = 0L
    conn.inputStream.use { input ->
      FileOutputStream(req.partFile, append).use { out ->
        while (true) {
          when (control.stopReason) {
            StopReason.PAUSE -> {
              out.flush()
              return DownloadResult.Paused
            }
            StopReason.CANCEL -> {
              out.flush()
              return DownloadResult.Cancelled
            }
            null -> Unit
          }
          val n = input.read(buf)
          if (n < 0) break
          out.write(buf, 0, n)
          downloaded += n
          windowBytes += n
          val now = clock()
          if (now - windowStart >= 1000) {
            val inst = windowBytes * 1000 / (now - windowStart)
            speed = if (speed == 0L) inst else (speed * 6 + inst * 4) / 10
            windowStart = now
            windowBytes = 0
          }
          if (now - lastEmit >= progressIntervalMs) {
            lastEmit = now
            onProgress(progress(downloaded, total, speed))
          }
        }
        out.flush()
      }
    }
    onProgress(progress(downloaded, total, speed))
    return null
  }

  private fun progress(downloaded: Long, total: Long, speed: Long): DownloadProgress {
    val remaining = (total - downloaded).coerceAtLeast(0)
    val eta = if (speed > 0) remaining / speed else null
    return DownloadProgress(downloaded, total, speed, eta)
  }

  private class Opened(val conn: HttpURLConnection, val linkedEtag: String?)

  private fun openFollowingRedirects(req: DownloadRequest, offset: Long): Opened {
    var url = URL(req.url)
    var linkedEtag: String? = null
    repeat(6) {
      val conn = url.openConnection() as HttpURLConnection
      conn.instanceFollowRedirects = false
      conn.connectTimeout = connectTimeoutMs
      conn.readTimeout = readTimeoutMs
      conn.setRequestProperty("User-Agent", "NexVoraQuizLab/1.0")
      conn.setRequestProperty("Accept-Encoding", "identity")
      if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
      if (!req.authToken.isNullOrBlank() && isHuggingFaceHost(url.host)) {
        conn.setRequestProperty("Authorization", "Bearer ${req.authToken}")
      }
      val code = conn.responseCode
      // Only the huggingface.co hop carries the LFS file hash; keep it across the CDN redirect.
      conn.getHeaderField("X-Linked-ETag")?.let { linkedEtag = it }
      if (code in 301..303 || code == 307 || code == 308) {
        val loc = conn.getHeaderField("Location") ?: return Opened(conn, linkedEtag)
        val next = URL(url, loc)
        if (next.protocol != "https" && next.protocol != "http") return Opened(conn, linkedEtag)
        conn.disconnect()
        url = next
        return@repeat
      }
      return Opened(conn, linkedEtag)
    }
    throw IOException("Too many redirects")
  }

  companion object {
    fun isHuggingFaceHost(host: String): Boolean =
      host == "huggingface.co" || host.endsWith(".huggingface.co")

    fun normalizeSha(raw: String): String? {
      val s = raw.trim().trim('"').removePrefix("W/").trim('"').lowercase()
      return if (s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' }) s else null
    }

    data class ContentRange(val start: Long, val end: Long, val total: Long?)

    fun parseContentRange(h: String?): ContentRange? {
      if (h == null) return null
      val m = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").matchEntire(h.trim()) ?: return null
      return ContentRange(
        m.groupValues[1].toLong(),
        m.groupValues[2].toLong(),
        m.groupValues[3].toLongOrNull(),
      )
    }

    fun sha256Of(file: File): String {
      val md = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { ins ->
        val buf = ByteArray(64 * 1024)
        while (true) {
          val n = ins.read(buf)
          if (n < 0) break
          md.update(buf, 0, n)
        }
      }
      return md.digest().joinToString("") { "%02x".format(it) }
    }
  }
}
