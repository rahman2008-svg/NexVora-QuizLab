package com.nexvora.quizlab.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "quizzes")
data class QuizEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val title: String,
  val topic: String,
  val subject: String,
  val mode: String,
  val difficulty: String,
  val language: String,
  val questionCount: Int,
  val generatedBy: String,
  val createdAt: Long,
  val updatedAt: Long,
)

@Entity(
  tableName = "questions",
  foreignKeys =
    [
      ForeignKey(
        entity = QuizEntity::class,
        parentColumns = ["id"],
        childColumns = ["quizId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("quizId")],
)
data class QuestionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val quizId: Long,
  val position: Int,
  val type: String,
  val question: String,
  val optionsJson: String,
  val correctAnswer: String,
  val explanation: String,
  val difficulty: String,
  val language: String,
)

@Entity(tableName = "results", indices = [Index("quizId"), Index("completedAt")])
data class ResultEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  /** Not a foreign key: results survive deletion of the quiz so analytics history is kept. */
  val quizId: Long,
  val quizTitle: String,
  val subject: String,
  val total: Int,
  val correct: Int,
  val incorrect: Int,
  val skipped: Int,
  val percentage: Int,
  val timeSeconds: Long,
  val completedAt: Long,
  val answersJson: String,
)

/** An unfinished attempt, so a quiz can be continued later. One per quiz. */
@Entity(tableName = "attempts")
data class AttemptEntity(
  @PrimaryKey val quizId: Long,
  val currentIndex: Int,
  val answersJson: String,
  val elapsedSeconds: Long,
  val updatedAt: Long,
)

/** A model file registered with the app (downloaded from the catalog or imported). */
@Entity(tableName = "models")
data class ModelEntity(
  @PrimaryKey val id: String,
  val catalogId: String?,
  val name: String,
  val provider: String,
  val version: String,
  val fileName: String,
  val path: String,
  val sizeBytes: Long,
  val source: String,
  val sha256: String?,
  val checksumNote: String?,
  val maxTokens: Int,
  val topK: Int,
  val topP: Double,
  val temperature: Double,
  val accelerators: String,
  val addedAt: Long,
)

@Entity(tableName = "downloads")
data class DownloadEntity(
  @PrimaryKey val modelId: String,
  val phase: String,
  val downloadedBytes: Long,
  val totalBytes: Long,
  val error: String?,
  val updatedAt: Long,
)
