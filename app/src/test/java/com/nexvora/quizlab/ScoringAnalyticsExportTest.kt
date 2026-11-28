package com.nexvora.quizlab

import com.nexvora.quizlab.ai.Difficulty
import com.nexvora.quizlab.ai.GeneratedQuestion
import com.nexvora.quizlab.ai.QuestionType
import com.nexvora.quizlab.ai.QuizLanguage
import com.nexvora.quizlab.export.ExportFormatter
import com.nexvora.quizlab.export.ExportedQuiz
import com.nexvora.quizlab.quiz.AnalyticsCalc
import com.nexvora.quizlab.quiz.AnswerRecord
import com.nexvora.quizlab.quiz.ResultPoint
import com.nexvora.quizlab.quiz.Scoring
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoringAnalyticsExportTest {
  private fun mcq(q: String, ans: String) = GeneratedQuestion(q, listOf("a", "b", "c"), ans, "because", Difficulty.EASY, QuizLanguage.ENGLISH, QuestionType.MCQ)
  private val short = GeneratedQuestion("Define X", emptyList(), "x", "", Difficulty.EASY, QuizLanguage.ENGLISH, QuestionType.SHORT)
  private val tf = GeneratedQuestion("Sky is blue", listOf("True", "False"), "True", "", Difficulty.EASY, QuizLanguage.ENGLISH, QuestionType.TRUE_FALSE)

  @Test fun scoringCountsCorrectIncorrectSkipped() {
    val qs = listOf(mcq("1", "a"), mcq("2", "b"), tf, short)
    val answers = mapOf(0 to AnswerRecord("a"), 1 to AnswerRecord("c"), 3 to AnswerRecord("def", selfCorrect = true))
    val s = Scoring.score(qs, answers)
    assertEquals(4, s.total); assertEquals(2, s.correct); assertEquals(1, s.incorrect); assertEquals(1, s.skipped)
    assertEquals(50, s.percentage)
  }

  @Test fun shortWithoutSelfGradeIsSkipped() {
    val s = Scoring.score(listOf(short), mapOf(0 to AnswerRecord("typed but ungraded")))
    assertEquals(1, s.skipped); assertEquals(0, s.correct)
  }

  @Test fun emptyQuizPercentageIsZero() = assertEquals(0, Scoring.score(emptyList(), emptyMap()).percentage)

  @Test fun answersRoundTripThroughJson() {
    val a = mapOf(0 to AnswerRecord("x"), 2 to AnswerRecord("y", false))
    assertEquals(a, Scoring.decode(Scoring.encode(a)))
    assertTrue(Scoring.decode("garbage").isEmpty())
  }

  @Test fun analyticsSummary() {
    val zone = ZoneId.of("UTC")
    val today = LocalDate.of(2026, 11, 27)
    fun at(d: LocalDate) = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    val rs = listOf(
      ResultPoint("Math", 80, 100, at(today)),
      ResultPoint("Math", 60, 200, at(today.minusDays(1))),
      ResultPoint("", 100, 50, at(today.minusDays(10))),
    )
    val s = AnalyticsCalc.summarize(rs, today, zone)
    assertEquals(3, s.totalCompleted); assertEquals(80, s.averageAccuracy); assertEquals(100, s.bestScore); assertEquals(350, s.totalStudySeconds)
    assertEquals(setOf("Math", "General"), s.subjects.map { it.subject }.toSet())
    assertEquals(70, s.subjects.first { it.subject == "Math" }.averagePercent)
    assertEquals(7, s.week.size)
    assertEquals(80, s.week.last().averagePercent)
    assertNull(s.week.first().averagePercent)
    assertEquals(listOf(100, 60, 80), s.trend)
  }

  @Test fun analyticsEmpty() {
    val s = AnalyticsCalc.summarize(emptyList(), LocalDate.of(2026, 1, 1))
    assertEquals(0, s.totalCompleted); assertEquals(7, s.week.size)
  }

  private val quiz = ExportedQuiz(title = "Bio", topic = "Cells", subject = "Biology", language = "English", difficulty = "Easy", questions = listOf(mcq("Powerhouse?", "b"), short))

  @Test fun textExportIncludesAnswersWhenAsked() {
    val withA = ExportFormatter.toText(quiz, true)
    assertTrue(withA.contains("1. Powerhouse?")); assertTrue(withA.contains("B) b")); assertTrue(withA.contains("Answer: B) b")); assertTrue(withA.contains("Explanation: because"))
    val without = ExportFormatter.toText(quiz, false)
    assertFalse(without.contains("Answer:"))
  }

  @Test fun jsonExportIsValidAndComplete() {
    val j = ExportFormatter.toJson(quiz)
    val root = kotlinx.serialization.json.Json.parseToJsonElement(j) as kotlinx.serialization.json.JsonObject
    assertEquals("NexVora QuizLab", (root["app"] as kotlinx.serialization.json.JsonPrimitive).content)
    assertEquals(2, (root["questions"] as kotlinx.serialization.json.JsonArray).size)
  }
}
