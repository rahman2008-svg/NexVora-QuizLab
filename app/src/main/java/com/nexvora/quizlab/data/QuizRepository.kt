package com.nexvora.quizlab.data

import androidx.room.withTransaction
import com.nexvora.quizlab.ai.Difficulty
import com.nexvora.quizlab.ai.GeneratedQuestion
import com.nexvora.quizlab.ai.QuestionType
import com.nexvora.quizlab.ai.QuizLanguage
import com.nexvora.quizlab.quiz.AnswerRecord
import com.nexvora.quizlab.quiz.ScoreSummary
import com.nexvora.quizlab.quiz.Scoring
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

data class StoredQuiz(val quiz: QuizEntity, val questions: List<GeneratedQuestion>)

class QuizRepository(private val db: QuizLabDatabase) {
  private val json = Json { ignoreUnknownKeys = true }
  private val listSer = ListSerializer(String.serializer())

  val quizzes: Flow<List<QuizEntity>> = db.quizDao().observeAll()
  val results: Flow<List<ResultEntity>> = db.resultDao().observeAll()
  val attempts: Flow<List<AttemptEntity>> = db.attemptDao().observeAll()

  suspend fun saveQuiz(
    title: String,
    topic: String,
    subject: String,
    mode: String,
    difficulty: Difficulty,
    language: QuizLanguage,
    generatedBy: String,
    questions: List<GeneratedQuestion>,
  ): Long =
    db.withTransaction {
      val now = System.currentTimeMillis()
      val id =
        db.quizDao()
          .insert(
            QuizEntity(
              title = title.ifBlank { topic.take(60) },
              topic = topic,
              subject = subject,
              mode = mode,
              difficulty = difficulty.name,
              language = language.name,
              questionCount = questions.size,
              generatedBy = generatedBy,
              createdAt = now,
              updatedAt = now,
            )
          )
      db.questionDao()
        .insertAll(
          questions.mapIndexed { i, q ->
            QuestionEntity(
              quizId = id,
              position = i,
              type = q.questionType.name,
              question = q.question,
              optionsJson = json.encodeToString(listSer, q.options),
              correctAnswer = q.correctAnswer,
              explanation = q.explanation,
              difficulty = q.difficulty.name,
              language = q.language.name,
            )
          }
        )
      id
    }

  suspend fun load(id: Long): StoredQuiz? {
    val quiz = db.quizDao().get(id) ?: return null
    val qs =
      db.questionDao().forQuiz(id).map { e ->
        GeneratedQuestion(
          question = e.question,
          options = runCatching { json.decodeFromString(listSer, e.optionsJson) }.getOrDefault(emptyList()),
          correctAnswer = e.correctAnswer,
          explanation = e.explanation,
          difficulty = runCatching { Difficulty.valueOf(e.difficulty) }.getOrDefault(Difficulty.MEDIUM),
          language = runCatching { QuizLanguage.valueOf(e.language) }.getOrDefault(QuizLanguage.ENGLISH),
          questionType = runCatching { QuestionType.valueOf(e.type) }.getOrDefault(QuestionType.MCQ),
        )
      }
    return StoredQuiz(quiz, qs)
  }

  suspend fun rename(id: Long, title: String) =
    db.quizDao().rename(id, title.trim().ifBlank { "Untitled quiz" }, System.currentTimeMillis())

  suspend fun delete(id: Long) =
    db.withTransaction {
      db.attemptDao().delete(id)
      db.quizDao().delete(id)
    }

  suspend fun saveAttempt(quizId: Long, index: Int, answers: Map<Int, AnswerRecord>, elapsed: Long) =
    db.attemptDao().upsert(AttemptEntity(quizId, index, Scoring.encode(answers), elapsed, System.currentTimeMillis()))

  suspend fun attempt(quizId: Long): AttemptEntity? = db.attemptDao().get(quizId)

  suspend fun clearAttempt(quizId: Long) = db.attemptDao().delete(quizId)

  /** Stores the finished attempt and clears any unfinished one for the same quiz. */
  suspend fun saveResult(
    quiz: QuizEntity,
    score: ScoreSummary,
    answers: Map<Int, AnswerRecord>,
    seconds: Long,
  ): Long =
    db.withTransaction {
      db.attemptDao().delete(quiz.id)
      db.resultDao()
        .insert(
          ResultEntity(
            quizId = quiz.id,
            quizTitle = quiz.title,
            subject = quiz.subject,
            total = score.total,
            correct = score.correct,
            incorrect = score.incorrect,
            skipped = score.skipped,
            percentage = score.percentage,
            timeSeconds = seconds,
            completedAt = System.currentTimeMillis(),
            answersJson = Scoring.encode(answers),
          )
        )
    }

  suspend fun result(id: Long): ResultEntity? = db.resultDao().get(id)

  suspend fun clearHistory() = db.resultDao().clear()
}
