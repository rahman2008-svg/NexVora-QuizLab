package com.nexvora.quizlab.model

/** Facts about the device, read once from the OS. */
data class DeviceProfile(
  val androidSdk: Int,
  val totalRamBytes: Long,
  val freeStorageBytes: Long,
  val abis: List<String>,
) {
  val totalRamGb: Double
    get() = totalRamBytes / 1_073_741_824.0
}

enum class CompatLevel { COMPATIBLE, LIMITED, INCOMPATIBLE }

data class Compatibility(
  val level: CompatLevel,
  val reasons: List<String>,
) {
  val isBlocking: Boolean
    get() = level == CompatLevel.INCOMPATIBLE
}

object CompatibilityChecker {
  const val MIN_SDK = 31
  private const val STORAGE_HEADROOM = 1.10

  /**
   * Checks the model's documented requirements against the device. RAM is only compared when the
   * catalog documents a requirement; otherwise the result says it is undocumented.
   */
  fun check(
    model: CatalogModel,
    device: DeviceProfile,
    alreadyDownloaded: Boolean,
    cpuAlternatives: List<String> = emptyList(),
  ): Compatibility {
    val blocking = mutableListOf<String>()
    val soft = mutableListOf<String>()
    if (device.androidSdk < MIN_SDK) blocking += "Needs Android 12 (API 31) or newer."
    if (device.abis.none { it == "arm64-v8a" }) {
      blocking += "The on-device runtime ships for 64-bit ARM (arm64-v8a); this device reports ${device.abis.joinToString().ifEmpty { "no ABI" }}."
    }
    if (!alreadyDownloaded && device.freeStorageBytes < (model.sizeBytes * STORAGE_HEADROOM).toLong()) {
      blocking += "Not enough free storage: needs about ${formatBytes((model.sizeBytes * STORAGE_HEADROOM).toLong())}, ${formatBytes(device.freeStorageBytes)} free."
    }
    if (model.accelerators.none { it.trim().equals("cpu", ignoreCase = true) }) {
      blocking +=
        "This model is not declared CPU-compatible and QuizLab runs on CPU by default." +
          if (cpuAlternatives.isNotEmpty()) " Try ${cpuAlternatives.joinToString(" or ")} instead." else ""
    }
    val need = model.minRamGb
    if (need != null) {
      if (device.totalRamGb + 0.5 < need) {
        soft += "Documented RAM requirement is $need GB; this device has about ${String.format(java.util.Locale.US, "%.1f", device.totalRamGb)} GB. It may fail to load or be very slow."
      }
    } else {
      soft += "RAM requirement is not documented for this model."
    }
    val level =
      when {
        blocking.isNotEmpty() -> CompatLevel.INCOMPATIBLE
        soft.any { it.startsWith("Documented RAM") } -> CompatLevel.LIMITED
        else -> CompatLevel.COMPATIBLE
      }
    return Compatibility(level, blocking + soft)
  }

  /** Best model per tier among those the device can run without a RAM warning. */
  fun recommend(
    models: List<CatalogModel>,
    device: DeviceProfile,
    downloadedIds: Set<String>,
  ): Map<ModelTier, CatalogModel?> {
    val ok =
      models.filter {
        check(it, device, it.id in downloadedIds).level == CompatLevel.COMPATIBLE
      }
    return ModelTier.entries.associateWith { tier ->
      ok.filter { it.tier == tier }.maxByOrNull { it.sizeBytes }
    }
  }
}

fun formatBytes(bytes: Long): String {
  if (bytes < 1024) return "$bytes B"
  val units = arrayOf("KB", "MB", "GB", "TB")
  var v = bytes.toDouble()
  var i = -1
  while (v >= 1024 && i < units.lastIndex) {
    v /= 1024
    i++
  }
  return if (v >= 100) String.format(java.util.Locale.US, "%.0f %s", v, units[i]) else String.format(java.util.Locale.US, "%.1f %s", v, units[i])
}
