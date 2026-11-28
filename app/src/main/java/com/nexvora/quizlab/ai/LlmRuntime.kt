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
import kotlinx.coroutines.CoroutineDispatcher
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

  /** Loads [model], replacing any previously loaded one. Throws [InferenceException] on failure. */
  suspend fun load(model: ModelEntity) {
    lock.withLock {
      if (loaded?.id == model.id && engine != null) return
      withContext(io) { releaseLocked() }
      _state.value = RuntimeState.Loading(model.id, model.name)
      try {
        withContext(io) {
          val path = model.path
          if (!File(path).exists()) throw InferenceException("Model file not found on disk.")
          val order = backendOrder(model.accelerators)
          var lastError: Throwable? = null
          for (name in order) {
            try {
              val backend = if (name == "gpu") Backend.GPU() else Backend.CPU()
              val e =
                Engine(
                  EngineConfig(
                    modelPath = path,
                    backend = backend,
                    maxNumTokens = model.maxTokens,
                    cacheDir = null,
                  )
                )
              e.initialize()
              engine = e
              loaded = model
              sampler =
                SamplerConfig(
                  topK = model.topK,
                  topP = model.topP,
                  temperature = model.temperature,
                )
              _state.value = RuntimeState.Ready(model.id, model.name, name.uppercase())
              return@withContext
            } catch (t: Throwable) {
              Log.w(TAG, "Backend $name failed: ${t.message}")
              lastError = t
            }
          }
          throw InferenceException(friendlyError(lastError), lastError)
        }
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

  override suspend fun generate(systemInstruction: String, prompt: String, maxTokens: Int?): String {
    val e = engine ?: throw InferenceException("No model is loaded.")
    val s = sampler
    return withContext(io) {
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
        val reply = conv.sendMessage(Contents.of(prompt))
        reply.toString()
      } catch (t: Throwable) {
        throw InferenceException(friendlyError(t), t)
      } finally {
        current.set(null)
        try {
          conv?.close()
        } catch (_: Throwable) {}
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

    /** Honours the catalog's accelerator order and always ends with CPU as a fallback. */
    fun backendOrder(accelerators: String): List<String> {
      val parsed =
        accelerators.split(',').map { it.trim().lowercase() }.filter { it == "gpu" || it == "cpu" }
      return (parsed + "cpu").distinct()
    }

    fun friendlyError(t: Throwable?): String {
      val m = t?.message.orEmpty()
      return when {
        m.contains("memory", ignoreCase = true) || t is OutOfMemoryError ->
          "The device ran out of memory loading this model. Try a smaller model."
        m.isBlank() -> "The model could not be initialised."
        else -> "Model error: ${m.take(300)}"
      }
    }
  }
}
