package com.nexvora.quizlab.ai

/** Builds structured prompts. The model is asked for JSON only; QuizParser validates the result. */
object PromptBuilder {
  const val SYSTEM_INSTRUCTION =
    "You are an exam-question writer. You reply with a single valid JSON object and nothing else: " +
      "no markdown, no commentary. Questions must be factually correct and self-contained."

  /** Splits [count] across types for MIXED mode (MCQ-heavy). Always sums to [count]. */
  fun planTypes(mode: QuestionMode, count: Int): List<Pair<QuestionType, Int>> =
    when (mode) {
      QuestionMode.MCQ -> listOf(QuestionType.MCQ to count)
      QuestionMode.SHORT -> listOf(QuestionType.SHORT to count)
      QuestionMode.TRUE_FALSE -> listOf(QuestionType.TRUE_FALSE to count)
      QuestionMode.MIXED -> {
        val tf = count / 4
        val short = count / 4
        val mcq = count - tf - short
        listOf(QuestionType.MCQ to mcq, QuestionType.TRUE_FALSE to tf, QuestionType.SHORT to short)
          .filter { it.second > 0 }
      }
    }

  fun build(req: QuizRequest, type: QuestionType, count: Int): String {
    val schema =
      when (type) {
        QuestionType.MCQ ->
          """{"questions":[{"type":"mcq","question":"...","options":["A text","B text","C text","D text"],"correctAnswer":"<exact text of the correct option>","explanation":"..."}]}"""
        QuestionType.TRUE_FALSE ->
          """{"questions":[{"type":"true_false","question":"<a statement>","correctAnswer":"True","explanation":"..."}]}"""
        QuestionType.SHORT ->
          """{"questions":[{"type":"short","question":"...","correctAnswer":"<concise expected answer>","explanation":"..."}]}"""
      }
    val typeRule =
      when (type) {
        QuestionType.MCQ -> "Each question has exactly 4 distinct options and exactly one correct option."
        QuestionType.TRUE_FALSE -> "Each question is a statement that is either True or False."
        QuestionType.SHORT -> "Each question can be answered in one to two sentences."
      }
    return buildString {
      appendLine("Write $count ${type.label} questions.")
      appendLine("Topic: ${req.topic.trim()}")
      if (req.subject.isNotBlank()) appendLine("Subject: ${req.subject.trim()}")
      appendLine("Difficulty: ${req.difficulty.label}")
      appendLine("Language: ${req.language.promptName}. Write questions, options and explanations in this language.")
      appendLine(typeRule)
      appendLine("Give a short explanation for every answer.")
      if (req.customInstructions.isNotBlank()) {
        appendLine("Extra instructions: ${req.customInstructions.trim()}")
      }
      appendLine("Reply with JSON in exactly this shape:")
      appendLine(schema)
    }
  }
}
