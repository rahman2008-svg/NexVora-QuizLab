package com.nexvora.quizlab

import com.nexvora.quizlab.ai.Difficulty
import com.nexvora.quizlab.ai.QuestionType
import com.nexvora.quizlab.ai.QuizLanguage
import com.nexvora.quizlab.ai.QuizParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizParserTest {
  private fun parse(raw: String, type: QuestionType? = null) =
    QuizParser.parse(raw, QuizLanguage.ENGLISH, Difficulty.MEDIUM, type)

  @Test fun parsesValidMcq() {
    val r = parse("""{"questions":[{"type":"mcq","question":"Capital of Bangladesh?","options":["Dhaka","Sylhet","Khulna","Rajshahi"],"correctAnswer":"Dhaka","explanation":"Dhaka is the capital."}]}""")
    assertEquals(1, r.questions.size)
    val q = r.questions[0]
    assertEquals(QuestionType.MCQ, q.questionType)
    assertEquals(0, q.correctIndex)
    assertEquals("Dhaka is the capital.", q.explanation)
    assertTrue(r.rejected.isEmpty())
  }

  @Test fun stripsCodeFencesAndThinkBlocks() {
    val raw = "<think>hmm {not json}</think>\n```json\n{\"questions\":[{\"question\":\"2+2?\",\"options\":[\"3\",\"4\"],\"answer\":\"B\"}]}\n```"
    val r = parse(raw)
    assertEquals(1, r.questions.size)
    assertEquals("4", r.questions[0].correctAnswer)
  }

  @Test fun answerLetterAndNumberResolve() {
    val opts = listOf("a1", "b1", "c1")
    assertEquals("b1", QuizParser.resolveMcqAnswer("B", opts))
    assertEquals("c1", QuizParser.resolveMcqAnswer("(c)", opts))
    assertEquals("a1", QuizParser.resolveMcqAnswer("1", opts))
    assertNull(QuizParser.resolveMcqAnswer("zebra", opts))
  }

  @Test fun rejectsMcqWithAnswerNotInOptions() {
    val r = parse("""{"questions":[{"type":"mcq","question":"Q?","options":["x","y"],"correctAnswer":"z"}]}""")
    assertTrue(r.questions.isEmpty())
    assertEquals(1, r.rejected.size)
  }

  @Test fun rejectsMcqWithTooFewOrDuplicateOptions() {
    assertTrue(parse("""{"questions":[{"type":"mcq","question":"Q?","options":["x"],"correctAnswer":"x"}]}""").questions.isEmpty())
    assertTrue(parse("""{"questions":[{"type":"mcq","question":"Q?","options":["x","X"],"correctAnswer":"x"}]}""").questions.isEmpty())
  }

  @Test fun shortQuestionNeedsAnswer() {
    assertEquals(1, parse("""{"questions":[{"type":"short","question":"Define gravity.","correctAnswer":"A force of attraction."}]}""").questions.size)
    assertTrue(parse("""{"questions":[{"type":"short","question":"Define gravity."}]}""").questions.isEmpty())
  }

  @Test fun trueFalseNormalised() {
    val r = parse("""{"questions":[{"type":"true_false","question":"The sun is a star.","correctAnswer":"true"},{"type":"tf","question":"Fish fly.","correctAnswer":"মিথ্যা"}]}""")
    assertEquals(2, r.questions.size)
    assertEquals("True", r.questions[0].correctAnswer)
    assertEquals(listOf("True", "False"), r.questions[0].options)
    assertEquals("False", r.questions[1].correctAnswer)
  }

  @Test fun fallbackTypeUsedWhenMissing() {
    val r = parse("""[{"question":"Name a prime.","correctAnswer":"2"}]""", QuestionType.SHORT)
    assertEquals(QuestionType.SHORT, r.questions[0].questionType)
  }

  @Test fun malformedAndEmptyOutputsAreReported() {
    assertTrue(parse("Sorry, I can't do that.").questions.isEmpty())
    assertTrue(parse("{\"questions\": [ {\"question\": ").questions.isEmpty())
    assertTrue(parse("{\"foo\":1}").questions.isEmpty())
    assertNull(QuizParser.extractJson("no json here"))
  }

  @Test fun duplicatesDropped() {
    val q = """{"question":"Same?","options":["a","b"],"correctAnswer":"a"}"""
    val r = parse("""{"questions":[$q,$q]}""")
    assertEquals(1, r.questions.size)
    assertEquals(1, r.rejected.size)
  }

  @Test fun banglaTextSurvives() {
    val r = QuizParser.parse("""{"questions":[{"type":"mcq","question":"বাংলাদেশের রাজধানী কোথায়?","options":["ঢাকা","চট্টগ্রাম"],"correctAnswer":"ঢাকা","explanation":"ঢাকা রাজধানী।"}]}""", QuizLanguage.BANGLA, Difficulty.EASY, null)
    assertEquals("ঢাকা", r.questions[0].correctAnswer)
    assertNotNull(r.questions[0].explanation)
  }

  @Test fun braceInsideStringDoesNotBreakSlicing() {
    val r = parse("""Here: {"questions":[{"question":"What does } mean?","correctAnswer":"close brace","type":"short"}]} thanks""")
    assertEquals(1, r.questions.size)
  }
}
