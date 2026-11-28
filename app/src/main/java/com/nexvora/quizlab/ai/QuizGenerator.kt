package com.nexvora.quizlab.ai

import kotlinx.coroutines.CancellationException

sealed interface GenerationOutcome {
  data class Success(val questions: List<GeneratedQuestion>, val warnings: List<String>) : GenerationOutcome
  /** The model answered but fewer than [minimum] valid questions could be recovered. */
  data class Failure(val message: String, val partial: List<GeneratedQuestion>) : GenerationOutcome
}

/**
 * Produces quizzes with a [TextGenerator]. Never fabricates results: if the model fails or returns
 * nothing valid, the outcome is a [GenerationOutcome.Failure] the UI shows with a retry action.
 */
class QuizGenerator(private val generator: TextGenerator) {

  suspend fun generate(
    req: QuizRequest,
    onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
  ): GenerationOutcome {
    val plan = PromptBuilder.planTypes(req.mode, req.count)
    val all = mutableListOf<GeneratedQuestion>()
    val warnings = mutableListOf<String>()
    var batches = 0
    val totalBatches = plan.sumOf { batchSizes(it.second).size }
    for ((type, count) in plan) {
      var remaining = count
      for (size in batchSizes(count)) {
        // One retry per batch when the model returns too little valid output.
        var attempt = 0
        var got = emptyList<GeneratedQuestion>()
        while (attempt < 2 && got.size < size) {
          attempt++
          val prompt = PromptBuilder.build(req, type, size)
          val raw =
            try {
              generator.generate(PromptBuilder.SYSTEM_INSTRUCTION, prompt, null)
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              return GenerationOutcome.Failure(e.message ?: "Generation failed.", all.toList())
            }
          val parsed = QuizParser.parse(raw, req.language, req.difficulty, type)
          val fresh =
            parsed.questions.filter { q ->
              val key = q.question.lowercase().filter { it.isLetterOrDigit() }
              all.none { it.question.lowercase().filter { c -> c.isLetterOrDigit() } == key }
            }
          if (fresh.size > got.size) got = fresh
          if (parsed.rejected.isNotEmpty() && attempt == 2) {
            warnings += "${parsed.rejected.size} item(s) from the model were rejected as invalid."
          }
        }
        all += got.take(size)
        remaining -= size
        batches++
        onProgress(batches, totalBatches)
      }
    }
    if (all.isEmpty()) {
      return GenerationOutcome.Failure(
        "The model did not return any valid questions. Try again, use a larger model, or simplify the topic.",
        emptyList(),
      )
    }
    if (all.size < req.count) {
      warnings += "Requested ${req.count} questions but only ${all.size} passed validation."
    }
    return GenerationOutcome.Success(all, warnings.distinct())
  }

  companion object {
    /** Small batches keep on-device prompts short and JSON valid. */
    const val BATCH = 5

    fun batchSizes(count: Int): List<Int> {
      if (count <= 0) return emptyList()
      val full = count / BATCH
      val rest = count % BATCH
      return List(full) { BATCH } + (if (rest > 0) listOf(rest) else emptyList())
    }
  }
}
