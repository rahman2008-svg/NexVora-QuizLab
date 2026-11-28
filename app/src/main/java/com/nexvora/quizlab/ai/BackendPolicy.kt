package com.nexvora.quizlab.ai

import java.io.File

enum class BackendKind(val label: String) {
  CPU("CPU"),
  GPU("GPU"),
}

data class BackendDecision(val backend: BackendKind, val note: String?)

/**
 * Decides which LiteRT-LM backend to initialise. CPU is the default and never needs OpenCL.
 * GPU is used only when the user opted in, the model lists it, libOpenCL.so is present on the
 * device and GPU has not already failed. LiteRT-LM 0.18.1 exposes no GPU capability query, so the
 * OpenCL check is a plain file-presence test and a *necessary*, not sufficient, condition; a GPU
 * failure at run time falls back to CPU (see [LlmRuntime]).
 */
object BackendPolicy {
  const val GPU_UNAVAILABLE_MESSAGE =
    "GPU acceleration is unavailable on this device. NexVora QuizLab is using CPU inference."

  val OPENCL_PATHS =
    listOf(
      "/system/lib64/libOpenCL.so",
      "/system/vendor/lib64/libOpenCL.so",
      "/vendor/lib64/libOpenCL.so",
      "/system/lib64/egl/libOpenCL.so",
      "/odm/lib64/libOpenCL.so",
    ).distinct()

  fun openClAvailable(paths: List<String> = OPENCL_PATHS, exists: (String) -> Boolean = { File(it).exists() }): Boolean =
    paths.any(exists)

  private val openClOnThisDevice: Boolean by lazy { openClAvailable() }

  /** Cached result for the current device. */
  fun deviceHasOpenCl(): Boolean = openClOnThisDevice

  fun listsCpu(accelerators: String): Boolean = tokens(accelerators).contains("cpu")

  fun listsGpu(accelerators: String): Boolean = tokens(accelerators).contains("gpu")

  private fun tokens(accelerators: String) = accelerators.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }

  fun decide(
    accelerators: String,
    gpuOptIn: Boolean,
    openClAvailable: Boolean,
    gpuFailedBefore: Boolean,
  ): BackendDecision {
    if (!gpuOptIn) return BackendDecision(BackendKind.CPU, null)
    if (!listsGpu(accelerators)) return BackendDecision(BackendKind.CPU, "This model does not list GPU support.")
    if (!openClAvailable) return BackendDecision(BackendKind.CPU, GPU_UNAVAILABLE_MESSAGE)
    if (gpuFailedBefore) return BackendDecision(BackendKind.CPU, "GPU failed earlier on this device, so CPU is used.")
    return BackendDecision(BackendKind.GPU, null)
  }

  /** True when the model can run with the backend chosen by [decide]. */
  fun isRunnable(accelerators: String, decision: BackendDecision): Boolean =
    if (decision.backend == BackendKind.GPU) listsGpu(accelerators) else listsCpu(accelerators)
}
