package com.nexvora.quizlab.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities =
    [
      QuizEntity::class,
      QuestionEntity::class,
      ResultEntity::class,
      AttemptEntity::class,
      ModelEntity::class,
      DownloadEntity::class,
    ],
  version = 1,
  exportSchema = true,
)
abstract class QuizLabDatabase : RoomDatabase() {
  abstract fun quizDao(): QuizDao
  abstract fun questionDao(): QuestionDao
  abstract fun resultDao(): ResultDao
  abstract fun attemptDao(): AttemptDao
  abstract fun modelDao(): ModelDao
  abstract fun downloadDao(): DownloadDao

  companion object {
    fun create(context: Context): QuizLabDatabase =
      Room.databaseBuilder(context, QuizLabDatabase::class.java, "quizlab.db").build()
  }
}
