package com.nexvora.quizlab

import com.nexvora.quizlab.downloader.DownloadEngine
import com.nexvora.quizlab.model.CatalogModel
import com.nexvora.quizlab.model.CatalogModelFixtures
import com.nexvora.quizlab.model.CompatLevel
import com.nexvora.quizlab.model.CompatibilityChecker
import com.nexvora.quizlab.model.DeviceProfile
import com.nexvora.quizlab.model.ModelCatalogParser
import com.nexvora.quizlab.model.ModelTier
import com.nexvora.quizlab.model.formatBytes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogCompatibilityTest {
  private val gb = 1_073_741_824L
  private fun device(sdk: Int = 35, ramGb: Long = 12, freeGb: Long = 50, abis: List<String> = listOf("arm64-v8a")) = DeviceProfile(sdk, ramGb * gb, freeGb * gb, abis)

  @Test fun bundledCatalogParsesAndEntriesAreSane() {
    val text = File("src/main/assets/model_catalog.json").readText()
    val models = ModelCatalogParser.parse(text)
    assertTrue(models.size >= 5)
    models.forEach { m ->
      assertTrue(m.fileName.endsWith(".litertlm"))
      assertTrue(m.downloadUrl.startsWith("https://huggingface.co/"))
      assertTrue(m.downloadUrl.contains(m.commitHash))
      assertTrue(m.downloadUrl.contains(m.fileName))
      assertTrue(m.sizeBytes > 100_000_000)
    }
    assertEquals(models.size, models.map { it.id }.toSet().size)
  }

  @Test fun malformedCatalogEntriesAreFilteredOut() {
    val good = CatalogModelFixtures.model()
    val bad = good.copy(id = "bad", fileName = "model.gguf")
    val json = kotlinx.serialization.json.Json.encodeToString(com.nexvora.quizlab.model.CatalogFile.serializer(), com.nexvora.quizlab.model.CatalogFile(models = listOf(good, bad)))
    assertEquals(listOf(good.id), ModelCatalogParser.parse(json).map { it.id })
  }

  @Test fun compatibleDevice() {
    val r = CompatibilityChecker.check(CatalogModelFixtures.model(sizeBytes = 2 * gb, ram = 6), device(), false)
    assertEquals(CompatLevel.COMPATIBLE, r.level)
  }

  @Test fun lowStorageBlocksDownload() {
    val r = CompatibilityChecker.check(CatalogModelFixtures.model(sizeBytes = 3 * gb), device(freeGb = 2), false)
    assertEquals(CompatLevel.INCOMPATIBLE, r.level); assertTrue(r.isBlocking)
    // Already downloaded: storage no longer matters.
    assertEquals(CompatLevel.COMPATIBLE, CompatibilityChecker.check(CatalogModelFixtures.model(sizeBytes = 3 * gb), device(freeGb = 2), true).level)
  }

  @Test fun oldAndroidOrWrongAbiBlocks() {
    assertEquals(CompatLevel.INCOMPATIBLE, CompatibilityChecker.check(CatalogModelFixtures.model(), device(sdk = 30), false).level)
    assertEquals(CompatLevel.INCOMPATIBLE, CompatibilityChecker.check(CatalogModelFixtures.model(), device(abis = listOf("x86_64")), false).level)
  }

  @Test fun lowRamIsLimitedNotBlocked() {
    val r = CompatibilityChecker.check(CatalogModelFixtures.model(ram = 8), device(ramGb = 4), false)
    assertEquals(CompatLevel.LIMITED, r.level); assertTrue(!r.isBlocking)
  }

  @Test fun undocumentedRamIsStatedNotAssumed() {
    val r = CompatibilityChecker.check(CatalogModelFixtures.model(ram = null), device(), false)
    assertTrue(r.reasons.any { it.contains("not documented") })
  }

  @Test fun recommendationsUseDeviceCapabilities() {
    val small = CatalogModelFixtures.model(id = "s", sizeBytes = gb / 2, ram = 6, tier = ModelTier.LIGHTWEIGHT)
    val big = CatalogModelFixtures.model(id = "b", sizeBytes = 4 * gb, ram = 12, tier = ModelTier.ADVANCED)
    val rec = CompatibilityChecker.recommend(listOf(small, big), device(ramGb = 6), emptySet())
    assertEquals("s", rec[ModelTier.LIGHTWEIGHT]?.id)
    assertNull(rec[ModelTier.ADVANCED])
  }

  @Test fun formatBytesReadable() {
    assertEquals("512 B", formatBytes(512)); assertEquals("1.0 KB", formatBytes(1024)); assertEquals("557 MB", formatBytes(584_417_280)); assertEquals("2.4 GB", formatBytes(2_588_147_712))
  }

  @Test fun huggingFaceHostCheckAndShaNormalisation() {
    assertTrue(DownloadEngine.isHuggingFaceHost("huggingface.co"))
    assertTrue(DownloadEngine.isHuggingFaceHost("cdn-lfs.huggingface.co"))
    assertTrue(!DownloadEngine.isHuggingFaceHost("evilhuggingface.co"))
    assertTrue(!DownloadEngine.isHuggingFaceHost("huggingface.co.evil.com"))
    val sha = "a".repeat(64)
    assertEquals(sha, DownloadEngine.normalizeSha("\"$sha\""))
    assertNull(DownloadEngine.normalizeSha("not-a-hash"))
    assertNotNull(DownloadEngine.parseContentRange("bytes 100-199/200"))
    assertNull(DownloadEngine.parseContentRange("garbage"))
  }

  @Test fun modelWithoutCpuIsBlockedWithSuggestion() {
    val gpuOnly = CatalogModelFixtures.model().copy(accelerators = listOf("gpu"))
    val r = CompatibilityChecker.check(gpuOnly, device(), false, listOf("Qwen2.5-1.5B-Instruct"))
    assertEquals(CompatLevel.INCOMPATIBLE, r.level)
    assertTrue(r.reasons.any { it.contains("Qwen2.5-1.5B-Instruct") })
  }

  @Test fun everyCatalogModelDeclaresCpu() {
    val models = ModelCatalogParser.parse(File("src/main/assets/model_catalog.json").readText())
    assertTrue(models.all { m -> m.accelerators.any { it.equals("cpu", true) } })
    val deepSeek = models.first { it.id.startsWith("deepseek") }
    assertEquals(CompatLevel.COMPATIBLE, CompatibilityChecker.check(deepSeek, device(), false).level)
  }
}
