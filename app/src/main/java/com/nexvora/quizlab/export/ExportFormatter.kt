package com.nexvora.quizlab.export

import com.nexvora.quizlab.ai.GeneratedQuestion
import com.nexvora.quizlab.ai.QuestionType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ExportedQuiz(
  val app: String = "NexVora QuizLab",
  val formatVersion: Int = 1,
  val title: String,
  val topic: String,
  val subject: String,
  val language: String,
  val difficulty: String,
  val questions: List<GeneratedQuestion>,
)

/** Pure text builders for TXT and JSON export (PDF layout lives in PdfExporter). */
object ExportFormatter {
  private val json = Json { prettyPrint = true; encodeDefaults = true }

  fun toJson(quiz: ExportedQuiz): String = json.encodeToString(quiz)

  fun toText(quiz: ExportedQuiz, includeAnswers: Boolean = true): String =
    buildString {
      appendLine(quiz.title)
      appendLine("Topic: ${quiz.topic}")
      if (quiz.subject.isNotBlank()) appendLine("Subject: ${quiz.subject}")
      appendLine("Difficulty: ${quiz.difficulty} | Language: ${quiz.language}")
      appendLine("Questions: ${quiz.questions.size}")
      appendLine()
      quiz.questions.forEachIndexed { i, q ->
        appendLine("${i + 1}. ${q.question}")
        when (q.questionType) {
          QuestionType.SHORT -> Unit
          else ->
            q.options.forEachIndexed { oi, o -> appendLine("   ${'A' + oi}) $o") }
        }
        if (includeAnswers) {
          val ans =
            if (q.questionType == QuestionType.MCQ && q.correctIndex >= 0)
              "${'A' + q.correctIndex}) ${q.correctAnswer}"
            else q.correctAnswer
          appendLine("   Answer: $ans")
          if (q.explanation.isNotBlank()) appendLine("   Explanation: ${q.explanation}")
        }
        appendLine()
      }
      appendLine("Created with NexVora QuizLab")
    }
}
