package com.nexvora.quizlab.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class ModelTier(val label: String) {
  LIGHTWEIGHT("Small / Lightweight"),
  BALANCED("Balanced"),
  ADVANCED("Advanced"),
}

/** A downloadable model entry. Every value comes from the catalog asset; nothing is invented. */
@Serializable
data class CatalogModel(
  val id: String,
  val name: String,
  val provider: String,
  val modelId: String,
  val version: String,
  val commitHash: String,
  val fileName: String,
  val format: String,
  val sizeBytes: Long,
  val minRamGb: Int? = null,
  val contextLength: Int? = null,
  val maxTokens: Int = 1024,
  val topK: Int = 40,
  val topP: Double = 0.95,
  val temperature: Double = 0.8,
  val accelerators: List<String> = listOf("cpu"),
  val multimodal: Boolean = false,
  val description: String = "",
  val license: String = "",
  val licenseUrl: String = "",
  val sourceUrl: String = "",
  val downloadUrl: String,
  val sha256: String? = null,
  val tier: ModelTier = ModelTier.BALANCED,
)

@Serializable
data class CatalogFile(val schema: Int = 1, val source: String = "", val models: List<CatalogModel>)

object ModelCatalogParser {
  private val json = Json { ignoreUnknownKeys = true; isLenient = true }

  fun parse(text: String): List<CatalogModel> =
    json.decodeFromString(CatalogFile.serializer(), text).models.filter { it.isWellFormed() }

  /** Rejects entries that could produce a broken or unsafe download. */
  fun CatalogModel.isWellFormed(): Boolean =
    id.isNotBlank() &&
      sizeBytes > 0 &&
      fileName.endsWith(".litertlm", ignoreCase = true) &&
      downloadUrl.startsWith("https://") &&
      !fileName.contains('/') &&
      !fileName.contains("..")
}
