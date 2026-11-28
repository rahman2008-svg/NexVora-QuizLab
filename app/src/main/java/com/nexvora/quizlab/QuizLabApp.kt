package com.nexvora.quizlab

import android.app.Application

class QuizLabApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }
}
