package com.nexvora.quizlab.quiz

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Minimal projection of a stored result so analytics can be unit-tested without Room. */
data class ResultPoint(val subject: String, val percentage: Int, val timeSeconds: Long, val completedAt: Long)

data class SubjectStat(val subject: String, val attempts: Int, val averagePercent: Int)

data class DayStat(val date: LocalDate, val attempts: Int, val averagePercent: Int?)

data class AnalyticsSummary(
  val totalCompleted: Int,
  val averageAccuracy: Int,
  val bestScore: Int,
  val totalStudySeconds: Long,
  val subjects: List<SubjectStat>,
  val week: List<DayStat>,
  /** Percentages of the most recent attempts, oldest first, for the progress chart. */
  val trend: List<Int>,
)

object AnalyticsCalc {
  fun summarize(results: List<ResultPoint>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): AnalyticsSummary {
    if (results.isEmpty()) {
      val emptyWeek = (6 downTo 0).map { DayStat(today.minusDays(it.toLong()), 0, null) }
      return AnalyticsSummary(0, 0, 0, 0, emptyList(), emptyWeek, emptyList())
    }
    val subjects =
      results
        .groupBy { it.subject.ifBlank { "General" } }
        .map { (s, rs) -> SubjectStat(s, rs.size, Math.round(rs.map { it.percentage }.average().toFloat())) }
        .sortedByDescending { it.attempts }
    val byDay = results.groupBy { Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate() }
    val week =
      (6 downTo 0).map { back ->
        val d = today.minusDays(back.toLong())
        val rs = byDay[d].orEmpty()
        DayStat(d, rs.size, if (rs.isEmpty()) null else Math.round(rs.map { it.percentage }.average().toFloat()))
      }
    val trend = results.sortedBy { it.completedAt }.takeLast(10).map { it.percentage }
    return AnalyticsSummary(
      totalCompleted = results.size,
      averageAccuracy = Math.round(results.map { it.percentage }.average().toFloat()),
      bestScore = results.maxOf { it.percentage },
      totalStudySeconds = results.sumOf { it.timeSeconds },
      subjects = subjects,
      week = week,
      trend = trend,
    )
  }
}
