package com.nexvora.quizlab.ai

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ToolProvider
import com.nexvora.quizlab.data.ModelEntity
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface RuntimeState {
  data object Idle : RuntimeState
  data class Loading(val modelId: String, val modelName: String) : RuntimeState
  data class Ready(val modelId: String, val modelName: String, val backend: String) : RuntimeState
  data class Generating(val modelId: String, val modelName: String, val backend: String) : RuntimeState
  data class Failed(val modelId: String, val message: String) : RuntimeState
}

/** Result of checking a model file with the real LiteRT-LM runtime. */
sealed interface ModelValidation {
  data object Valid : ModelValidation
  data class Invalid(val reason: String) : ModelValidation
}

/** Anything that can turn a prompt into text. Lets the quiz service be tested without a model. */
interface TextGenerator {
  suspend fun generate(systemInstruction: String, prompt: String, maxTokens: Int?): String
  fun cancel()
}

class InferenceException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Owns the single LiteRT-LM [Engine]. Loading and inference run on a background dispatcher, never
 * on the main thread. A fresh [Conversation] is created per prompt so quiz batches are independent.
 */
@OptIn(ExperimentalApi::class)
class LlmRuntime(
  private val context: Context,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : TextGenerator {
  private val _state = MutableStateFlow<RuntimeState>(RuntimeState.Idle)
  val state: StateFlow<RuntimeState> = _state.asStateFlow()

  private val lock = Mutex()
  private var engine: Engine? = null
  private var loaded: ModelEntity? = null
  private var sampler: SamplerConfig? = null
  private val current = AtomicReference<Conversation?>(null)
  private val guard = InferenceGuard()

  /** User preference (Settings). GPU is only attempted when this is true and [BackendPolicy] allows it. */
  @Volatile var gpuEnabled: Boolean = false

  /** Called when GPU fails so the app can switch the preference off. */
  @Volatile var onGpuFailed: (() -> Unit)? = null

  @Volatile private var gpuFailed = false
  @Volatile private var loadedBackend: BackendKind = BackendKind.CPU

  val isBusy: Boolean
    get() = guard.isRunning

  fun plannedBackend(accelerators: String): BackendDecision =
    BackendPolicy.decide(accelerators, gpuEnabled, BackendPolicy.deviceHasOpenCl(), gpuFailed)

  val loadedModelId: String?
    get() = loaded?.id

  /**
   * Checks that [file] is a model the integrated runtime recognises as an LLM. This does not rename
   * or convert anything: an incompatible file is reported as such.
   */
  suspend fun validate(file: File): ModelValidation =
    withContext(io) {
      if (!file.exists() || file.length() <= 0) return@withContext ModelValidation.Invalid("The file is missing or empty.")
      if (!file.name.endsWith(".litertlm", ignoreCase = true)) {
        return@withContext ModelValidation.Invalid(
          "Only LiteRT-LM (.litertlm) model files are supported. GGUF, GGML and plain TFLite files are different formats and cannot be loaded by this runtime."
        )
      }
      try {
        ModelInfo.from(file.absolutePath).use { info ->
          if (info is ModelInfo.Llm) ModelValidation.Valid
          else ModelValidation.Invalid("The file is a LiteRT-LM bundle but not a text language model.")
        }
      } catch (e: Throwable) {
        Log.w(TAG, "ModelInfo failed", e)
        ModelValidation.Invalid("The runtime could not read this file's metadata: ${e.message ?: "unknown error"}")
      }
    }

  /**
   * Loads [model] with the backend chosen by [BackendPolicy] (CPU unless GPU is opted in and
   * plausible), replacing any previously loaded model. Throws [InferenceException] on failure.
   */
  suspend fun load(model: ModelEntity) {
    lock.withLock {
      if (loaded?.id == model.id && engine != null) return
      if (guard.isRunning) throw InferenceException("A generation is running. Cancel it before switching models.")
      withContext(io) { releaseLocked() }
      val decision = plannedBackend(model.accelerators)
      if (!BackendPolicy.isRunnable(model.accelerators, decision)) {
        val msg = incompatibleMessage(model)
        _state.value = RuntimeState.Failed(model.id, msg)
        throw InferenceException(msg)
      }
      _state.value = RuntimeState.Loading(model.id, model.name)
      try {
        withContext(io) {
          if (!File(model.path).exists()) throw InferenceException("Model file not found on disk. Re-download or re-import it.")
          try {
            initEngine(model, decision.backend)
          } catch (t: Throwable) {
            if (decision.backend == BackendKind.GPU && BackendPolicy.listsCpu(model.accelerators)) {
              Log.w(TAG, "GPU init failed (${t.message}); falling back to CPU")
              markGpuFailed()
              initEngine(model, BackendKind.CPU)
            } else {
              throw t
            }
          }
        }
      } catch (e: CancellationException) {
        withContext(NonCancellable + io) { releaseLocked() }
        _state.value = RuntimeState.Idle
        throw e
      } catch (e: InferenceException) {
        _state.value = RuntimeState.Failed(model.id, e.message ?: "Model failed to load.")
        throw e
      } catch (t: Throwable) {
        val msg = friendlyError(t)
        _state.value = RuntimeState.Failed(model.id, msg)
        throw InferenceException(msg, t)
      }
    }
  }

  /** Builds and initialises the engine for exactly one backend. CPU never touches OpenCL. */
  private fun initEngine(model: ModelEntity, kind: BackendKind) {
    val e =
      Engine(
        EngineConfig(
          modelPath = model.path,
          backend = backendFor(kind),
          maxNumTokens = model.maxTokens,
          cacheDir = null,
        )
      )
    try {
      e.initialize()
    } catch (t: Throwable) {
      try { e.close() } catch (_: Throwable) {}
      throw t
    }
    engine = e
    loaded = model
    loadedBackend = kind
    sampler = SamplerConfig(topK = model.topK, topP = model.topP, temperature = model.temperature)
    _state.value = RuntimeState.Ready(model.id, model.name, kind.label)
  }

  private fun backendFor(kind: BackendKind): Backend = if (kind == BackendKind.GPU) Backend.GPU() else Backend.CPU()

  private fun markGpuFailed() {
    gpuFailed = true
    onGpuFailed?.invoke()
  }

  override suspend fun generate(systemInstruction: String, prompt: String, maxTokens: Int?): String {
    val model = loaded ?: throw InferenceException("No model is loaded.")
    return try {
      generateOnce(model, systemInstruction, prompt)
    } catch (e: InferenceException) {
      // A GPU runtime failure (e.g. OpenCL missing) must not leave the user without an answer:
      // switch permanently to CPU and retry once. CPU failures are reported as they are.
      if (loadedBackend == BackendKind.GPU && !e.isBusyError() && BackendPolicy.listsCpu(model.accelerators)) {
        Log.w(TAG, "GPU inference failed (${e.message}); retrying on CPU")
        markGpuFailed()
        lock.withLock { withContext(io) { releaseLocked() } }
        load(model)
        generateOnce(model, systemInstruction, prompt)
      } else {
        throw e
      }
    }
  }

  private fun InferenceException.isBusyError() = message?.startsWith("Another generation") == true

  private suspend fun generateOnce(model: ModelEntity, systemInstruction: String, prompt: String): String {
    val e = engine ?: throw InferenceException("No model is loaded.")
    val s = sampler
    return guard.run(
      timeoutMs = GENERATION_TIMEOUT_MS,
      onTimeout = { cancel() },
    ) {
      _state.value = RuntimeState.Generating(model.id, model.name, loadedBackend.label)
      try {
        withContext(io) {
          var conv: Conversation? = null
          try {
            conv =
              e.createConversation(
                ConversationConfig(
                  samplerConfig = s,
                  systemInstruction = Contents.of(systemInstruction),
                  tools = emptyList<ToolProvider>(),
                  initialMessages = emptyList<Message>(),
                )
              )
            current.set(conv)
            conv.sendMessage(Contents.of(prompt)).toString()
          } catch (t: Throwable) {
            throw InferenceException(friendlyError(t), t)
          } finally {
            current.set(null)
            try { conv?.close() } catch (_: Throwable) {}
          }
        }
      } finally {
        _state.value = RuntimeState.Ready(model.id, model.name, loadedBackend.label)
      }
    }
  }

  override fun cancel() {
    try {
      current.get()?.cancelProcess()
    } catch (t: Throwable) {
      Log.w(TAG, "cancel failed: ${t.message}")
    }
  }

  suspend fun release() {
    lock.withLock { withContext(io) { releaseLocked() } }
    _state.value = RuntimeState.Idle
  }

  private fun releaseLocked() {
    try {
      current.get()?.cancelProcess()
    } catch (_: Throwable) {}
    try {
      engine?.close()
    } catch (t: Throwable) {
      Log.w(TAG, "engine close failed: ${t.message}")
    }
    engine = null
    loaded = null
    sampler = null
  }

  companion object {
    private const val TAG = "QuizLabRuntime"

    const val GENERATION_TIMEOUT_MS = 10 * 60 * 1000L

    fun incompatibleMessage(model: ModelEntity) =
      "${model.name} is not declared CPU-compatible and GPU is not available, so it cannot run on this device. Choose a model whose catalog entry lists CPU (the Model Center marks these as compatible)."

    fun friendlyError(t: Throwable?): String {
      val m = t?.message.orEmpty()
      return when {
        m.contains("opencl", ignoreCase = true) ->
          "The GPU runtime (OpenCL) is not available on this device. QuizLab now runs on CPU; please try again."
        m.contains("memory", ignoreCase = true) || t is OutOfMemoryError ->
          "The device ran out of memory loading this model. Try a smaller model."
        m.isBlank() -> "The model could not be initialised."
        else -> "Model error: ${m.take(300)}"
      }
    }
  }
}
