package com.nexvora.quizlab.model

object CatalogModelFixtures {
  fun model(
    id: String = "m1",
    sizeBytes: Long = 1_000_000_000L,
    ram: Int? = 6,
    tier: ModelTier = ModelTier.BALANCED,
  ) = CatalogModel(
    id = id, name = id, provider = "Test", modelId = "org/$id", version = "abc12345", commitHash = "abc12345abc12345",
    fileName = "$id.litertlm", format = ".litertlm", sizeBytes = sizeBytes, minRamGb = ram,
    downloadUrl = "https://huggingface.co/org/$id/resolve/abc12345abc12345/$id.litertlm", tier = tier,
  )
}
