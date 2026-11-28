package com.nexvora.quizlab.ai

import kotlinx.serialization.Serializable

/** Per-question type stored in the database and in exports. */
@Serializable
enum class QuestionType(val label: String) {
  MCQ("MCQ"),
  SHORT("Short"),
  TRUE_FALSE("True/False"),
}

/** What the user asks the generator for. MIXED spreads questions over all [QuestionType]s. */
enum class QuestionMode(val label: String) {
  MCQ("MCQ"),
  SHORT("Short Q"),
  TRUE_FALSE("True/False"),
  MIXED("Mixed"),
}

@Serializable
enum class Difficulty(val label: String) {
  EASY("Easy"),
  MEDIUM("Medium"),
  HARD("Hard"),
}

@Serializable
enum class QuizLanguage(val label: String, val promptName: String) {
  BANGLA("বাংলা", "Bangla (Bengali, written in Bengali script)"),
  ENGLISH("English", "English"),
}

/**
 * One validated question. For MCQ, [options] has the choices and [correctAnswer] equals exactly one
 * of them. For TRUE_FALSE, [options] is ["True","False"] and [correctAnswer] is "True" or "False".
 * For SHORT, [options] is empty and [correctAnswer] is the expected answer.
 */
@Serializable
data class GeneratedQuestion(
  val question: String,
  val options: List<String>,
  val correctAnswer: String,
  val explanation: String,
  val difficulty: Difficulty,
  val language: QuizLanguage,
  val questionType: QuestionType,
) {
  val correctIndex: Int
    get() = options.indexOf(correctAnswer)
}

data class QuizRequest(
  val topic: String,
  val subject: String,
  val mode: QuestionMode,
  val difficulty: Difficulty,
  val count: Int,
  val language: QuizLanguage,
  val customInstructions: String,
)

/** Outcome of parsing raw model text. [rejected] explains every dropped question. */
data class ParseResult(val questions: List<GeneratedQuestion>, val rejected: List<String>)
