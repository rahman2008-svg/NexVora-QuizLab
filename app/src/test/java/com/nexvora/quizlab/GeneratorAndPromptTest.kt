package com.nexvora.quizlab

import com.nexvora.quizlab.ai.Difficulty
import com.nexvora.quizlab.ai.GenerationOutcome
import com.nexvora.quizlab.ai.InferenceException
import com.nexvora.quizlab.ai.PromptBuilder
import com.nexvora.quizlab.ai.QuestionMode
import com.nexvora.quizlab.ai.QuestionType
import com.nexvora.quizlab.ai.QuizGenerator
import com.nexvora.quizlab.ai.QuizLanguage
import com.nexvora.quizlab.ai.QuizRequest
import com.nexvora.quizlab.ai.TextGenerator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeGen(private val replies: (Int, String) -> String) : TextGenerator {
  var calls = 0
  override suspend fun generate(systemInstruction: String, prompt: String, maxTokens: Int?): String = replies(++calls, prompt)
  override fun cancel() {}
}

class GeneratorAndPromptTest {
  private fun req(mode: QuestionMode = QuestionMode.MCQ, n: Int = 5) =
    QuizRequest("Photosynthesis", "Biology", mode, Difficulty.EASY, n, QuizLanguage.ENGLISH, "")

  private fun mcqJson(prefix: String, n: Int) =
    """{"questions":[""" + (1..n).joinToString(",") { """{"type":"mcq","question":"$prefix $it?","options":["a","b","c","d"],"correctAnswer":"a","explanation":"e"}""" } + "]}"

  @Test fun mixedPlanSumsToCount() {
    for (n in 1..30) {
      val plan = PromptBuilder.planTypes(QuestionMode.MIXED, n)
      assertEquals(n, plan.sumOf { it.second })
    }
    assertEquals(listOf(QuestionType.MCQ to 10), PromptBuilder.planTypes(QuestionMode.MCQ, 10))
  }

  @Test fun batchSizes() {
    assertEquals(listOf(5, 5, 2), QuizGenerator.batchSizes(12))
    assertEquals(emptyList<Int>(), QuizGenerator.batchSizes(0))
  }

  @Test fun promptContainsRequestFields() {
    val p = PromptBuilder.build(req().copy(customInstructions = "Use SI units"), QuestionType.MCQ, 5)
    assertTrue(p.contains("Photosynthesis")); assertTrue(p.contains("Biology")); assertTrue(p.contains("Easy"))
    assertTrue(p.contains("Use SI units")); assertTrue(p.contains("correctAnswer"))
  }

  @Test fun successfulGeneration() = runBlocking {
    val g = QuizGenerator(FakeGen { _, _ -> mcqJson("Q", 5) })
    val out = g.generate(req())
    assertTrue(out is GenerationOutcome.Success)
    assertEquals(5, (out as GenerationOutcome.Success).questions.size)
  }

  @Test fun retriesOnceWhenFirstReplyInvalid() = runBlocking {
    val fake = FakeGen { call, _ -> if (call == 1) "not json" else mcqJson("Q", 5) }
    val out = QuizGenerator(fake).generate(req())
    assertEquals(2, fake.calls)
    assertTrue(out is GenerationOutcome.Success)
  }

  @Test fun failsHonestlyWhenModelNeverReturnsValidOutput() = runBlocking {
    val out = QuizGenerator(FakeGen { _, _ -> "I cannot help" }).generate(req())
    assertTrue(out is GenerationOutcome.Failure)
    assertTrue((out as GenerationOutcome.Failure).partial.isEmpty())
  }

  @Test fun inferenceErrorBecomesFailureNotFakeQuestions() = runBlocking {
    val gen = object : TextGenerator {
      override suspend fun generate(systemInstruction: String, prompt: String, maxTokens: Int?): String = throw InferenceException("engine crashed")
      override fun cancel() {}
    }
    val out = QuizGenerator(gen).generate(req())
    assertTrue(out is GenerationOutcome.Failure)
    assertEquals("engine crashed", (out as GenerationOutcome.Failure).message)
  }

  @Test fun partialResultWarnsAboutShortfall() = runBlocking {
    val out = QuizGenerator(FakeGen { _, _ -> mcqJson("Q", 3) }).generate(req(n = 5))
    out as GenerationOutcome.Success
    assertEquals(3, out.questions.size)
    assertTrue(out.warnings.any { it.contains("only 3") })
  }

  @Test fun duplicateQuestionsAcrossBatchesAreDropped() = runBlocking {
    val out = QuizGenerator(FakeGen { _, _ -> mcqJson("Same", 5) }).generate(req(n = 10))
    out as GenerationOutcome.Success
    assertEquals(5, out.questions.size)
  }

  @Test fun mixedModeProducesAllTypes() = runBlocking {
    val gen = FakeGen { call, p ->
      when {
        p.contains("True/False") -> """{"questions":[{"type":"tf","question":"T${call}a","correctAnswer":"True"},{"type":"tf","question":"T${call}b","correctAnswer":"False"}]}"""
        p.contains("Short") -> """{"questions":[{"type":"short","question":"S${call}a","correctAnswer":"x"},{"type":"short","question":"S${call}b","correctAnswer":"y"}]}"""
        else -> mcqJson("M$call-", 4)
      }
    }
    val out = QuizGenerator(gen).generate(req(QuestionMode.MIXED, 8))
    out as GenerationOutcome.Success
    assertEquals(setOf(QuestionType.MCQ, QuestionType.TRUE_FALSE, QuestionType.SHORT), out.questions.map { it.questionType }.toSet())
  }
}
