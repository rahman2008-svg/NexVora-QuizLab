package com.nexvora.quizlab.ai

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Allows one inference at a time and enforces a timeout. A blocking native call cannot be
 * interrupted by coroutine cancellation, so on timeout [onTimeout] must ask the engine to cancel
 * (LiteRT-LM: Conversation.cancelProcess()).
 */
class InferenceGuard {
  private val running = AtomicBoolean(false)

  val isRunning: Boolean
    get() = running.get()

  suspend fun <T> run(timeoutMs: Long, onTimeout: () -> Unit, block: suspend () -> T): T {
    if (!running.compareAndSet(false, true)) {
      throw InferenceException("Another generation is already running. Wait for it to finish or cancel it.")
    }
    var timedOut = false
    try {
      return coroutineScope {
        val watchdog =
          launch {
            delay(timeoutMs)
            timedOut = true
            onTimeout()
          }
        try {
          val result = block()
          if (timedOut) throw InferenceException(timeoutMessage(timeoutMs))
          result
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          if (timedOut) throw InferenceException(timeoutMessage(timeoutMs), e)
          throw e
        } finally {
          watchdog.cancel()
        }
      }
    } finally {
      running.set(false)
    }
  }

  companion object {
    fun timeoutMessage(timeoutMs: Long) =
      "The model took longer than ${timeoutMs / 1000} s and was stopped. CPU inference is slower than GPU; try fewer questions or a smaller model."
  }
}
