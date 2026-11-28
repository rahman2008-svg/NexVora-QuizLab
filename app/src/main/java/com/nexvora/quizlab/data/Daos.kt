package com.nexvora.quizlab.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface QuizDao {
  @Insert suspend fun insert(quiz: QuizEntity): Long

  @Query("SELECT * FROM quizzes ORDER BY updatedAt DESC") fun observeAll(): Flow<List<QuizEntity>>

  @Query("SELECT * FROM quizzes WHERE id = :id") suspend fun get(id: Long): QuizEntity?

  @Query("UPDATE quizzes SET title = :title, updatedAt = :now WHERE id = :id")
  suspend fun rename(id: Long, title: String, now: Long)

  @Query("DELETE FROM quizzes WHERE id = :id") suspend fun delete(id: Long)

  @Query("SELECT COUNT(*) FROM quizzes") suspend fun count(): Int
}

@Dao
interface QuestionDao {
  @Insert suspend fun insertAll(items: List<QuestionEntity>)

  @Query("SELECT * FROM questions WHERE quizId = :quizId ORDER BY position")
  suspend fun forQuiz(quizId: Long): List<QuestionEntity>
}

@Dao
interface ResultDao {
  @Insert suspend fun insert(r: ResultEntity): Long

  @Query("SELECT * FROM results ORDER BY completedAt DESC") fun observeAll(): Flow<List<ResultEntity>>

  @Query("SELECT * FROM results WHERE id = :id") suspend fun get(id: Long): ResultEntity?

  @Query("DELETE FROM results") suspend fun clear()
}

@Dao
interface AttemptDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(a: AttemptEntity)

  @Query("SELECT * FROM attempts WHERE quizId = :quizId") suspend fun get(quizId: Long): AttemptEntity?

  @Query("SELECT * FROM attempts") fun observeAll(): Flow<List<AttemptEntity>>

  @Query("DELETE FROM attempts WHERE quizId = :quizId") suspend fun delete(quizId: Long)
}

@Dao
interface ModelDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(m: ModelEntity)

  @Query("SELECT * FROM models ORDER BY addedAt DESC") fun observeAll(): Flow<List<ModelEntity>>

  @Query("SELECT * FROM models WHERE id = :id") suspend fun get(id: String): ModelEntity?

  @Query("DELETE FROM models WHERE id = :id") suspend fun delete(id: String)
}

@Dao
interface DownloadDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(d: DownloadEntity)

  @Query("SELECT * FROM downloads") fun observeAll(): Flow<List<DownloadEntity>>

  @Query("SELECT * FROM downloads") suspend fun all(): List<DownloadEntity>

  @Query("SELECT * FROM downloads WHERE modelId = :id") suspend fun get(id: String): DownloadEntity?

  @Query("DELETE FROM downloads WHERE modelId = :id") suspend fun delete(id: String)
}
