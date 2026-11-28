package com.nexvora.quizlab.quiz

import com.nexvora.quizlab.ai.GeneratedQuestion
import com.nexvora.quizlab.ai.QuestionType
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * The user's response to one question. For SHORT questions [selfCorrect] is the user's own
 * judgement after seeing the expected answer (free text cannot be graded reliably).
 */
@Serializable data class AnswerRecord(val answer: String = "", val selfCorrect: Boolean? = null)

data class ScoreSummary(
  val total: Int,
  val correct: Int,
  val incorrect: Int,
  val skipped: Int,
) {
  val percentage: Int
    get() = if (total == 0) 0 else Math.round(correct * 100f / total)
}

object Scoring {
  private val json = Json { ignoreUnknownKeys = true }
  private val ser = MapSerializer(Int.serializer(), AnswerRecord.serializer())

  fun isAnswered(q: GeneratedQuestion, a: AnswerRecord?): Boolean =
    when (q.questionType) {
      QuestionType.SHORT -> a?.selfCorrect != null
      else -> !a?.answer.isNullOrBlank()
    }

  fun isCorrect(q: GeneratedQuestion, a: AnswerRecord?): Boolean =
    when (q.questionType) {
      QuestionType.SHORT -> a?.selfCorrect == true
      else -> a != null && a.answer == q.correctAnswer
    }

  fun score(questions: List<GeneratedQuestion>, answers: Map<Int, AnswerRecord>): ScoreSummary {
    var correct = 0
    var incorrect = 0
    var skipped = 0
    questions.forEachIndexed { i, q ->
      val a = answers[i]
      when {
        !isAnswered(q, a) -> skipped++
        isCorrect(q, a) -> correct++
        else -> incorrect++
      }
    }
    return ScoreSummary(questions.size, correct, incorrect, skipped)
  }

  fun encode(answers: Map<Int, AnswerRecord>): String = json.encodeToString(ser, answers)

  fun decode(text: String): Map<Int, AnswerRecord> =
    try {
      json.decodeFromString(ser, text)
    } catch (e: Exception) {
      emptyMap()
    }
}
