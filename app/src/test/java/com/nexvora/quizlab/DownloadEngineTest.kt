package com.nexvora.quizlab

import com.nexvora.quizlab.downloader.DownloadControl
import com.nexvora.quizlab.downloader.DownloadEngine
import com.nexvora.quizlab.downloader.DownloadError
import com.nexvora.quizlab.downloader.DownloadRequest
import com.nexvora.quizlab.downloader.DownloadResult
import com.nexvora.quizlab.downloader.StopReason
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Exercises the real download engine against a local HTTP server (no mocks of the engine). */
class DownloadEngineTest {
  @get:Rule val tmp = TemporaryFolder()

  private lateinit var server: HttpServer
  private val data = ByteArray(1_500_000) { (it * 31 % 251).toByte() }
  private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
  private val dataSha get() = sha(data)

  // server behaviour knobs
  @Volatile private var ignoreRange = false
  @Volatile private var status = 0
  @Volatile private var wrongContentRange = false
  @Volatile private var linkedEtag: String? = null
  @Volatile private var lyingLength: Long? = null
  private val seenRange = CopyOnWriteArrayList<String?>()
  private val seenAuth = CopyOnWriteArrayList<String?>()

  private fun url(path: String = "/file") = "http://127.0.0.1:${server.address.port}$path"

  @Before fun start() {
    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/file") { ex -> serve(ex) }
    server.createContext("/redirect") { ex ->
      linkedEtag?.let { ex.responseHeaders.add("X-Linked-ETag", "\"$it\"") }
      ex.responseHeaders.add("Location", "/file")
      ex.sendResponseHeaders(302, -1); ex.close()
    }
    server.start()
  }

  @After fun stop() = server.stop(0)

  private fun serve(ex: HttpExchange) {
    seenRange.add(ex.requestHeaders.getFirst("Range"))
    seenAuth.add(ex.requestHeaders.getFirst("Authorization"))
    if (status != 0) { ex.sendResponseHeaders(status, -1); ex.close(); return }
    linkedEtag?.let { if (ex.requestURI.path == "/file") ex.responseHeaders.add("X-Linked-ETag", "\"$it\"") }
    val range = ex.requestHeaders.getFirst("Range")
    if (range != null && !ignoreRange) {
      val start = range.removePrefix("bytes=").removeSuffix("-").toInt()
      val body = data.copyOfRange(start, data.size)
      val reportedStart = if (wrongContentRange) start + 1 else start
      ex.responseHeaders.add("Content-Range", "bytes $reportedStart-${data.size - 1}/${data.size}")
      ex.sendResponseHeaders(206, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    } else {
      ex.sendResponseHeaders(200, lyingLength ?: data.size.toLong())
      ex.responseBody.use { it.write(data) }
    }
  }

  private fun req(
    path: String = "/file",
    size: Long = data.size.toLong(),
    sha: String? = null,
    token: String? = null,
    name: String = "m",
  ) = DownloadRequest(url(path), File(tmp.root, "$name.part"), File(tmp.root, "$name/$name.litertlm"), size, sha, token)

  private val engine = DownloadEngine(progressIntervalMs = 0)

  @Test fun fullDownloadVerifiesAndMovesIntoPlace() {
    val r = req(sha = dataSha)
    val result = engine.download(r, DownloadControl()) {}
    assertTrue(result is DownloadResult.Success)
    assertEquals(dataSha, (result as DownloadResult.Success).sha256)
    assertEquals(dataSha, result.verifiedAgainst)
    assertArrayEquals(data, r.finalFile.readBytes())
    assertFalse("temp file must be gone", r.partFile.exists())
  }

  @Test fun progressReportsBytesAndReachesTotal() {
    val seen = mutableListOf<Long>()
    val r = req()
    engine.download(r, DownloadControl()) { seen += it.downloadedBytes }
    assertTrue(seen.isNotEmpty()); assertEquals(data.size.toLong(), seen.last())
    assertEquals(seen, seen.sorted())
  }

  @Test fun checksumMismatchDiscardsFile() {
    val r = req(sha = "0".repeat(64))
    val result = engine.download(r, DownloadControl()) {}
    assertEquals(DownloadResult.Failed(DownloadError.CHECKSUM_MISMATCH, (result as DownloadResult.Failed).detail), result)
    assertFalse(r.finalFile.exists()); assertFalse(r.partFile.exists())
  }

  @Test fun serverPublishedHashIsUsedWhenNoCatalogChecksum() {
    linkedEtag = dataSha
    val result = engine.download(req(path = "/redirect"), DownloadControl()) {}
    assertTrue(result is DownloadResult.Success)
    assertEquals(dataSha, (result as DownloadResult.Success).verifiedAgainst)
  }

  @Test fun wrongServerPublishedHashIsRejected() {
    linkedEtag = "f".repeat(64)
    val r = req()
    val result = engine.download(r, DownloadControl()) {}
    assertTrue(result is DownloadResult.Failed && result.error == DownloadError.CHECKSUM_MISMATCH)
    assertFalse(r.finalFile.exists())
  }

  @Test fun sizeMismatchFromServerHeaderIsRejected() {
    val result = engine.download(req(size = data.size + 10L), DownloadControl()) {}
    assertTrue(result is DownloadResult.Failed && result.error == DownloadError.SIZE_MISMATCH)
  }

  @Test fun resumeUsesRangeAndProducesIdenticalFile() {
    val r = req(sha = dataSha)
    r.partFile.writeBytes(data.copyOfRange(0, 600_000))
    val result = engine.download(r, DownloadControl()) {}
    assertTrue(result is DownloadResult.Success)
    assertEquals("bytes=600000-", seenRange.first())
    assertArrayEquals(data, r.finalFile.readBytes())
  }

  @Test fun serverIgnoringRangeRestartsFromZeroWithoutCorruption() {
    ignoreRange = true
    val r = req(sha = dataSha)
    r.partFile.writeBytes(data.copyOfRange(0, 600_000))
    val result = engine.download(r, DownloadControl()) {}
    assertTrue(result is DownloadResult.Success)
    assertArrayEquals(data, r.finalFile.readBytes())
  }

  @Test fun mismatchedContentRangeIsRefusedAndPartialDiscarded() {
    wrongContentRange = true
    val r = req()
    r.partFile.writeBytes(data.copyOfRange(0, 600_000))
    val result = engine.download(r, DownloadControl()) {}
    assertTrue(result is DownloadResult.Failed && result.error == DownloadError.SERVER_CHANGED)
    assertFalse(r.partFile.exists()); assertFalse(r.finalFile.exists())
  }

  @Test fun pauseKeepsPartialThenResumeCompletes() {
    val r = req(sha = dataSha)
    val control = DownloadControl()
    val first = engine.download(r, control) { if (it.downloadedBytes in 1 until it.totalBytes) control.stop(StopReason.PAUSE) }
    assertEquals(DownloadResult.Paused, first)
    assertTrue(r.partFile.exists()); assertTrue(r.partFile.length() in 1 until data.size.toLong())
    assertFalse(r.finalFile.exists())
    val second = engine.download(r, DownloadControl()) {}
    assertTrue(second is DownloadResult.Success)
    assertArrayEquals(data, r.finalFile.readBytes())
  }

  @Test fun cancelStopsAndNeverRegistersFile() {
    val r = req()
    val control = DownloadControl()
    val result = engine.download(r, control) { control.stop(StopReason.CANCEL) }
    assertEquals(DownloadResult.Cancelled, result)
    assertFalse(r.finalFile.exists())
  }

  @Test fun authAndLicenseErrorsAreDistinguished() {
    status = 403
    assertEquals(DownloadError.AUTH_REQUIRED, (engine.download(req(), DownloadControl()) {} as DownloadResult.Failed).error)
    assertEquals(DownloadError.LICENSE_NOT_ACCEPTED, (engine.download(req(token = "hf_x"), DownloadControl()) {} as DownloadResult.Failed).error)
    status = 401
    assertEquals(DownloadError.AUTH_REQUIRED, (engine.download(req(), DownloadControl()) {} as DownloadResult.Failed).error)
  }

  @Test fun otherHttpErrorsReported() {
    status = 404
    val result = engine.download(req(), DownloadControl()) {}
    assertTrue(result is DownloadResult.Failed && result.error == DownloadError.HTTP)
  }

  @Test fun tokenIsNeverSentToNonHuggingFaceHosts() {
    engine.download(req(path = "/redirect", token = "hf_secret"), DownloadControl()) {}
    assertTrue(seenAuth.all { it == null })
  }

  @Test fun networkFailureKeepsPartialForResume() {
    val r = req()
    r.partFile.writeBytes(data.copyOfRange(0, 1000))
    server.stop(0)
    val result = engine.download(r, DownloadControl()) {}
    assertTrue(result is DownloadResult.Failed && result.error == DownloadError.NETWORK)
    assertEquals(1000L, r.partFile.length())
  }

  @Test fun insufficientStorageIsDetectedBeforeConnecting() {
    val result = engine.download(req(size = Long.MAX_VALUE / 4), DownloadControl()) {}
    assertTrue(result is DownloadResult.Failed && result.error == DownloadError.STORAGE_FULL)
    assertTrue(seenRange.isEmpty())
  }

  @Test fun completeButUnverifiedPartialIsVerifiedWithoutRedownload() {
    val r = req(sha = dataSha)
    r.partFile.writeBytes(data)
    val result = engine.download(r, DownloadControl()) {}
    assertTrue(result is DownloadResult.Success)
    assertTrue("no network request needed", seenRange.isEmpty())
  }

  @Test fun parsedContentRangeValues() {
    val cr = DownloadEngine.parseContentRange("bytes 10-99/100")!!
    assertEquals(10L, cr.start); assertEquals(100L, cr.total)
    assertNull(DownloadEngine.parseContentRange(null))
  }
}
